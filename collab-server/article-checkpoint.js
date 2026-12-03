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
      WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL AND a.author_id = $2
      FOR UPDATE OF a, r`, [roomId, userId]);
    if (!room) throw new Error('Inactive article draft');
    if (!draft) {
      const { rows: [previous] } = await db.query(`
        SELECT id FROM article_revisions WHERE draft_room_id = $1 AND checkpoint_request_id = $2 AND created_by = $3`,
        [roomId, requestId, userId]);
      if (previous) {
        await db.query('COMMIT');
        return previous.id;
      }
    }

    const state = Buffer.from(Y.mergeUpdates([room.state, captured]));
    const projection = project(state);
    await db.query('UPDATE article_draft_rooms SET state = $2, updated_at = now() WHERE id = $1', [roomId, state]);
    await db.query(`UPDATE articles SET title = $2, content = $3::jsonb, excerpt = $4, cover_image = $5, updated_at = now()
      WHERE id = $1`, [room.article_id, projection.title, JSON.stringify(projection.content), projection.excerpt, projection.coverImage]);
    const revisionId = draft ? null : randomUUID();
    if (revisionId) {
      await db.query(`
        INSERT INTO article_revisions (id, article_id, created_by, created_at, snapshot, draft_room_id, checkpoint_request_id, checkpoint_state)
        VALUES ($1, $2, $3, now(), $4::jsonb, $5, $6, $7)`,
        [revisionId, room.article_id, userId, JSON.stringify(project(captured)), roomId, requestId, captured]);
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
