import { randomUUID } from 'node:crypto';
import * as Y from 'yjs';
import { encodeSnapshot } from './article-document.js';
import { mergeArticle, mergeBases } from './article-merge.js';
import { uuidPattern } from './article-checkpoint.js';

export const historyPrefix = 'article-history:';

function sameState(left, right) {
  function canonical(bytes) {
    const doc = new Y.Doc();
    try {
      Y.applyUpdate(doc, bytes);
      if (doc.store.pendingStructs || doc.store.pendingDs) return null;
      return Buffer.from(Y.encodeStateAsUpdate(doc));
    } finally { doc.destroy(); }
  }
  const a = canonical(left);
  const b = canonical(right);
  return !!a && !!b && a.equals(b);
}

export async function persistRoomUpdate(pool, roomId, userId, update) {
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    const { rows: [room] } = await db.query(`SELECT r.state FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
      WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL
      AND (a.author_id=$2 OR EXISTS (SELECT 1 FROM article_branches b WHERE b.room_id=r.id AND b.editor_id=$2))
      FOR UPDATE OF a, r`, [roomId, userId]);
    if (!room) throw new Error('Draft room changed. Reopen the editor.');
    const state = Buffer.from(Y.mergeUpdates([room.state, update]));
    if (state.length > 25_000_000) throw new Error('Draft exceeds its size limit.');
    if (!state.equals(room.state)) await db.query('UPDATE article_draft_rooms SET state = $2 WHERE id = $1', [roomId, state]);
    await db.query('COMMIT');
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally { db.release(); }
}

export async function articleHistory(pool, { roomId, reviewId, userId, command }) {
  if (!command || typeof command.action !== 'string' || (command.branchId != null && !uuidPattern.test(command.branchId))) {
    throw new Error('Invalid history request.');
  }
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    const { rows: [access] } = await db.query(reviewId ? `SELECT a.id, a.author_id, a.published_revision_id
      FROM articles a JOIN article_branches b ON b.article_id=a.id
      WHERE b.review_revision_id=$1 AND b.reviewer_id=$2 AND a.deleted_at IS NULL FOR UPDATE OF a`
      : `SELECT a.id, a.author_id, a.published_revision_id FROM articles a JOIN article_draft_rooms r ON r.article_id=a.id
      WHERE r.id=$1 AND (a.author_id=$2 OR EXISTS (SELECT 1 FROM article_branches b WHERE b.room_id=r.id AND b.editor_id=$2)) AND r.retired_at IS NULL AND a.deleted_at IS NULL FOR UPDATE OF a`, [reviewId ?? roomId, userId]);
    if (!access) throw new Error('Article unavailable.');
    const article = access.id;
    const owner = !reviewId && access.author_id === userId;
    const { rows: branches } = await db.query(`SELECT b.id,b.room_id,b.name,b.head_revision_id,b.review_revision_id,b.review_status,b.reviewer_id,b.editor_id,
      u.username AS reviewer FROM article_branches b LEFT JOIN users u ON u.id=b.reviewer_id
      WHERE b.article_id=$1 AND ($2 OR (b.review_revision_id=$3 AND b.reviewer_id=$4) OR (b.room_id=$5 AND b.editor_id=$4)) ORDER BY (b.id=$1) DESC,b.name`,
      [article, owner, reviewId ?? null, userId, roomId ?? null]);
    const main = branches.find(b => b.id === article);
    const editorBranch = roomId && branches.find(b => b.room_id === roomId && b.editor_id === userId);
    const selected = branches.find(b => b.id === command.branchId);
    const assignedReview = reviewId && branches.find(b => b.review_revision_id === reviewId && b.reviewer_id === userId);
    const revision = async id => {
      if (typeof id !== 'string' || !uuidPattern.test(id)) throw new Error('Select a revision first.');
      const { rows: [row] } = await db.query(`SELECT r.* FROM article_revisions r WHERE r.article_id=$1 AND r.id=$2`, [article, id]);
      if (!row || !owner && row.id !== editorBranch?.head_revision_id && row.id !== reviewId && !(assignedReview && (await db.query('SELECT 1 FROM article_revisions WHERE id=$1 AND parent_id=$2', [reviewId, row.id])).rowCount)) throw new Error('Revision unavailable.');
      return row;
    };
    let result;
    switch (command.action) {
      case 'list': {
        const { rows: revisions } = await db.query(`SELECT id,parent_id,merge_parent_id,created_at,created_by,
          (SELECT username FROM users WHERE users.id=article_revisions.created_by) AS author_name,
          snapshot->>'title' AS title FROM article_revisions WHERE article_id=$1
          AND ($2 OR id=$3 OR id=$4)
          ORDER BY created_at DESC,id DESC`, [article, owner, reviewId ?? null, editorBranch?.head_revision_id ?? null]);
        result = { owner, canEdit: owner || !!editorBranch, articleId: article, publishedRevisionId: access.published_revision_id, branches, revisions };
        break;
      }
      case 'revision': result = (await revision(command.revisionId)).snapshot; break;
      case 'fork': {
        if (!owner) throw new Error('Only the author can create proposals.');
        const base = await revision(command.revisionId);
        const name = typeof command.name === 'string' ? command.name.trim() : '';
        if (!name || name.length > 80 || name.toLowerCase() === 'main' || branches.some(b => b.name === name)) throw new Error('Choose a distinct proposal name.');
        const id = randomUUID();
        const state = base.checkpoint_state;
        if (!state) throw new Error('Create a new checkpoint before forking this version.');
        await db.query('INSERT INTO article_draft_rooms (id,article_id,state,updated_at) VALUES ($1,$2,$3,now())', [id, article, state]);
        await db.query(`INSERT INTO article_branches (id,article_id,room_id,name,head_revision_id) VALUES ($1,$2,$1,$3,$4)`, [id, article, name, base.id]);
        result = { roomId: id };
        break;
      }
      case 'invite': {
        if (!owner || !selected || selected.id === article || selected.review_status === 'merged') throw new Error('Choose an open proposal.');
        const username = typeof command.username === 'string' ? command.username.trim() : '';
        const user = username ? (await db.query('SELECT id FROM users WHERE username=$1', [username])).rows[0] : null;
        if (username && !user) throw new Error('Editor not found.');
        await db.query('UPDATE article_branches SET editor_id=$2 WHERE id=$1', [selected.id, user?.id ?? null]);
        result = { roomId: selected.room_id };
        break;
      }
      case 'withdraw': {
        if (!owner || !selected || selected.id === article || selected.review_status === 'merged') throw new Error('Choose an open proposal.');
        await db.query("UPDATE article_branches SET reviewer_id=NULL,review_revision_id=NULL,review_status='withdrawn' WHERE id=$1", [selected.id]);
        break;
      }
      case 'submit': {
        if (!owner || !selected || selected.id === article || !selected.head_revision_id || selected.review_status === 'merged') throw new Error('Select a proposal with a saved version.');
        const username = typeof command.username === 'string' ? command.username.trim() : '';
        const reviewer = username ? (await db.query('SELECT id FROM users WHERE username=$1', [username])).rows[0]?.id : null;
        if (username && !reviewer) throw new Error('Reviewer not found.');
        await db.query(`UPDATE article_branches SET reviewer_id=$2,review_revision_id=head_revision_id,review_status='pending' WHERE id=$1`, [selected.id, reviewer]);
        break;
      }
      case 'review': {
        if (typeof command.approve !== 'boolean') throw new Error('Choose a review decision.');
        if (!selected || selected.review_status === 'merged' || !selected.review_revision_id || selected.review_revision_id !== selected.head_revision_id ||
            command.revisionId !== selected.head_revision_id || (selected.reviewer_id ? selected.reviewer_id !== userId : !owner)) {
          throw new Error('This version is no longer awaiting your review.');
        }
        const status = command.approve === true ? 'approved' : 'changes_requested';
        await db.query('UPDATE article_branches SET review_status=$2 WHERE id=$1', [selected.id, status]);
        break;
      }
      case 'preview':
      case 'merge':
      case 'restore':
      case 'revert': {
        if (!owner || !main?.head_revision_id) throw new Error('Commit a main version first.');
        const target = await revision(main.head_revision_id);
        const restoring = command.action === 'restore' || command.action === 'revert';
        let source;
        let candidate;
        if (restoring) {
          source = await revision(command.revisionId);
          if (command.action === 'revert') {
            if (source.id !== target.id || !source.merge_parent_id) throw new Error('Only the current merge can be reverted directly. Restore a version to undo an older change.');
            candidate = (await revision(source.parent_id)).snapshot;
          } else {
            candidate = source.snapshot;
          }
        } else {
          if (!selected || selected.id === article || !selected.head_revision_id || selected.review_status === 'merged') throw new Error('Choose an open proposal.');
          source = await revision(selected.head_revision_id);
          const { rows: graph } = await db.query('SELECT id,parent_id,merge_parent_id FROM article_revisions WHERE article_id=$1', [article]);
          const bases = mergeBases(new Map(graph.map(r => [r.id, [r.parent_id, r.merge_parent_id].filter(Boolean)])), target.id, source.id);
          if (bases.length < 1) throw new Error('These versions have no common base.');
          if (bases.length > 1 && command.action === 'preview' && !command.baseId) {
            const alternatives = await Promise.all(bases.map(async id => ({ id, title: (await revision(id)).snapshot.title })));
            result = { alternatives, targetId: target.id, sourceId: source.id };
            break;
          }
          const baseId = command.baseId ?? bases[0];
          if (!bases.includes(baseId)) throw new Error('Choose a valid common base.');
          const base = await revision(baseId);
          const resolutions = command.resolutions ?? {};
          const merged = mergeArticle(base.snapshot, target.snapshot, source.snapshot, resolutions);
          if (command.action === 'preview') {
            result = { ...merged, targetId: target.id, sourceId: source.id, baseId: base.id, base: base.snapshot, main: target.snapshot, proposal: source.snapshot };
            break;
          }
          if (selected.review_status !== 'approved' || selected.review_revision_id !== source.id) throw new Error('The current proposal version needs approval.');
          if (command.sourceId !== source.id || command.baseId !== base.id || merged.conflicts.length) throw new Error('Reopen the merge preview and resolve every conflict.');
          candidate = merged.snapshot;
        }
        if (command.targetId !== target.id) throw new Error('Main changed. Reopen the preview.');
        for (const [branch, version] of restoring ? [[main, target]] : [[main, target], [selected, source]]) {
          const { rows: [room] } = await db.query('SELECT state FROM article_draft_rooms WHERE id=$1 AND retired_at IS NULL FOR UPDATE', [branch.room_id]);
          if (!room || !version.checkpoint_state || !sameState(room.state, version.checkpoint_state)) {
            throw new Error(`Commit unsubmitted edits in ${branch.name} before retrying.`);
          }
        }
        const { snapshot, state } = encodeSnapshot(candidate);
        const nextRoom = randomUUID();
        const next = randomUUID();
        await db.query('INSERT INTO article_draft_rooms (id,article_id,state,updated_at) VALUES ($1,$2,$3,now())', [nextRoom, article, state]);
        await db.query(`INSERT INTO article_revisions (id,article_id,created_by,created_at,snapshot,draft_room_id,checkpoint_state,parent_id,merge_parent_id)
          VALUES ($1,$2,$3,now(),$4,$5,$6,$7,$8)`, [next, article, userId, snapshot, nextRoom, state, target.id, restoring ? null : source.id]);
        await db.query('UPDATE article_draft_rooms SET retired_at=now() WHERE id=$1', [main.room_id]);
        await db.query('UPDATE article_branches SET room_id=$2,head_revision_id=$3 WHERE id=$1', [article, nextRoom, next]);
        if (!restoring) {
          await db.query("UPDATE article_branches SET review_status='merged',editor_id=NULL WHERE id=$1", [selected.id]);
          await db.query('UPDATE article_draft_rooms SET retired_at=now() WHERE id=$1', [selected.room_id]);
        }
        await db.query('UPDATE articles SET title=$2,content=$3,excerpt=$4,cover_image=$5,updated_at=now() WHERE id=$1',
          [article, snapshot.title, snapshot.content, snapshot.excerpt, snapshot.coverImage]);
        result = { roomId: nextRoom, revisionId: next };
        break;
      }
      default: throw new Error('Unknown article history action.');
    }
    await db.query('COMMIT');
    return result ?? {};
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally { db.release(); }
}
