import { randomUUID } from 'node:crypto';
import { IncomingMessage, MessageType } from '@hocuspocus/server';
import * as Y from 'yjs';
import { revisionFromDocument } from './article-document.js';

export const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
export const checkpointPrefix = 'article-checkpoint:';

export function readCheckpointRequest(update) {
  const frame = new IncomingMessage(update);
  frame.readVarString();
  if (frame.readVarUint() !== MessageType.Stateless) return null;
  const request = frame.readVarString();
  if (!request.startsWith(checkpointPrefix)) return null;
  const value = request.slice(checkpointPrefix.length);
  const draft = value.startsWith('draft:');
  const requestId = draft ? value.slice(6) : value;
  return uuidPattern.test(requestId) ? { requestId, draft } : null;
}

export async function persistCheckpoint(pool, { roomId, userId, requestId, document, draft = false }) {
  // Capture before waiting on I/O; later room updates must not enter this revision.
  const captured = Buffer.from(Y.encodeStateAsUpdate(document));
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    const { rows: [room] } = await db.query(`
      SELECT r.article_id, r.state
      FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
      WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL AND (a.author_id = $2 OR EXISTS (SELECT 1 FROM article_branches b WHERE b.room_id=r.id AND b.editor_id=$2))
      FOR UPDATE OF a, r`, [roomId, userId]);
    if (!room) throw new Error('Inactive article draft');
    const { rows: [branch] } = await db.query(`SELECT id, head_revision_id FROM article_branches
      WHERE room_id = $1 AND article_id = $2 FOR UPDATE`, [roomId, room.article_id]);
    if (!branch) throw new Error('Inactive article branch');
    if (!draft) {
      const { rows: [previous] } = await db.query(`
        SELECT id FROM article_revisions WHERE draft_room_id = $1 AND checkpoint_request_id = $2 AND created_by = $3`,
        [roomId, requestId, userId]);
      if (previous) {
        await db.query('COMMIT');
        return previous.id;
      }
    }

    if (!draft && branch.head_revision_id) {
      const { rows: [parent] } = await db.query(`SELECT checkpoint_state FROM article_revisions
        WHERE id = $1 AND article_id = $2`, [branch.head_revision_id, room.article_id]);
      if (!parent?.checkpoint_state || !includesUpdate(captured, parent.checkpoint_state)) {
        throw new Error('Checkpoint precedes the branch head');
      }
    }

    const state = Buffer.from(Y.mergeUpdates([room.state, captured]));
    const projection = project(state);
    await db.query('UPDATE article_draft_rooms SET state = $2, updated_at = now() WHERE id = $1', [roomId, state]);
    if (branch.id === room.article_id) await db.query(`UPDATE articles SET title = $2, content = $3::jsonb, excerpt = $4, cover_image = $5, updated_at = now()
      WHERE id = $1`, [room.article_id, projection.title, JSON.stringify(projection.content), projection.excerpt, projection.coverImage]);
    const revisionId = draft ? null : randomUUID();
    if (revisionId) {
      await db.query(`
        INSERT INTO article_revisions (id, article_id, created_by, created_at, snapshot, draft_room_id, checkpoint_request_id, checkpoint_state, parent_id)
        VALUES ($1, $2, $3, now(), $4::jsonb, $5, $6, $7, $8)`,
        [revisionId, room.article_id, userId, JSON.stringify(project(captured)), roomId, requestId, captured, branch.head_revision_id]);
      await db.query(`UPDATE article_branches SET head_revision_id=$2,
        review_status=CASE WHEN review_revision_id IS NULL THEN review_status ELSE 'outdated' END WHERE id=$1`, [branch.id, revisionId]);
    }
    await db.query('COMMIT');
    return revisionId;
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally {
    db.release();
  }
}

function includesUpdate(state, required) {
  // A state vector does not witness deletion; compare the complete state before and after applying the parent.
  const doc = new Y.Doc({ gc: false });
  try {
    Y.applyUpdate(doc, state);
    const before = Buffer.from(Y.encodeStateAsUpdate(doc));
    Y.applyUpdate(doc, required);
    return before.equals(Y.encodeStateAsUpdate(doc));
  } finally {
    doc.destroy();
  }
}

function project(state) {
  const doc = new Y.Doc();
  try {
    Y.applyUpdate(doc, state);
    return revisionFromDocument(doc);
  } finally {
    doc.destroy();
  }
}

export async function storeDraftRoom(pool, roomId, document) {
  const db = await pool.connect();
  try {
    await db.query('BEGIN');
    const { rows: [room] } = await db.query(`
      SELECT r.state FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
      WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL FOR UPDATE OF a, r`, [roomId]);
    if (room) {
      // Idempotent CRDT merge keeps an older background flush from replacing a newer checkpoint.
      const state = Y.mergeUpdates([room.state, Y.encodeStateAsUpdate(document)]);
      await db.query('UPDATE article_draft_rooms SET state = $2, updated_at = now() WHERE id = $1', [roomId, Buffer.from(state)]);
    }
    await db.query('COMMIT');
  } catch (error) {
    await db.query('ROLLBACK');
    throw error;
  } finally {
    db.release();
  }
}
