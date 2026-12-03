import { Server } from '@hocuspocus/server';
import { TiptapTransformer } from "@hocuspocus/transformer";
import pg from 'pg';
import dotenv from 'dotenv';

import * as Y from 'yjs';
import { schemaExtensions } from './article-document.js';
import { checkpointPrefix, persistCheckpoint, readCheckpointRequest, storeDraftRoom, uuidPattern } from './article-checkpoint.js';

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

dotenv.config();

const dbPool = new pg.Pool({
  connectionString: process.env.DATABASE_URL,
  query_timeout: 3000,
});

const authorizationIntervalMs = 15_000;

function articleDraftRoomName(documentName) {
  const name = documentName.startsWith('draft:') ? documentName.slice(6) : null;
  return name && uuidPattern.test(name) ? name : null;
}

async function authenticate(token, documentName) {
  const draftRoom = articleDraftRoomName(documentName);
  if (!token || (!draftRoom && !UUID_REGEX.test(documentName))) throw new Error('Forbidden');
  const authUrl = process.env.KTOR_AUTH_URL || 'http://localhost:9051/v1/auth/verify';
  const response = await fetch(authUrl, {
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
    redirect: 'error',
    signal: AbortSignal.timeout(3000),
  });
  if (!response.ok) throw new Error('Unauthorized');
  const { userId } = await response.json();
  const result = await dbPool.query(
    draftRoom
      ? `SELECT 1 FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
         WHERE r.id = $1::uuid AND a.author_id = $2::uuid AND r.retired_at IS NULL AND a.deleted_at IS NULL`
      : `SELECT 1 FROM articles a WHERE a.id = $1::uuid AND a.author_id = $2::uuid AND a.deleted_at IS NULL
         AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)`,
    [draftRoom ?? documentName, userId],
  );
  if (!result.rowCount) throw new Error('Forbidden');
  return userId;
}

const server = new Server({
  name: 'chat-collab-server',
  port: Number(process.env.PORT ?? 1234),
  address: process.env.COLLAB_BIND_HOST,
  debounce: 2000,      // 防抖：2 秒内无人打字则落库
  maxDebounce: 10000,  // 强制落库：打字不停时，最长 10 秒强制备份一次

  async onAuthenticate({ token, documentName }) {
    return { userId: await authenticate(token, documentName), token, timer: null };
  },

  async connected({ context, connection, documentName }) {
    let checking = false;
    context.timer = setInterval(async () => {
      if (checking) return;
      checking = true;
      try {
        if (await authenticate(context.token, documentName) !== context.userId) throw new Error('Forbidden');
      } catch {
        clearInterval(context.timer);
        connection.close({ code: 4403, reason: 'Authorization no longer valid' });
      } finally {
        checking = false;
      }
    }, authorizationIntervalMs);
    context.timer.unref();
  },

  async beforeHandleMessage({ context, connection, documentName, document, update }) {
    try {
      if (await authenticate(context.token, documentName) !== context.userId) throw new Error('Forbidden');
    } catch {
      connection.close({ code: 4403, reason: 'Authorization no longer valid' });
      throw new Error('Forbidden');
    }
    const roomId = articleDraftRoomName(documentName);
    if (!roomId || connection.readOnly) return;
    const request = readCheckpointRequest(update);
    if (request === null) return;
    const { requestId, draft } = request;
    // Await in the ordered receive queue: onStateless is not awaited by Hocuspocus.
    try {
      const revisionId = await persistCheckpoint(dbPool, { roomId, userId: context.userId, requestId, document, draft });
      connection.sendStateless(checkpointPrefix + JSON.stringify({ requestId, revisionId }));
    } catch {
      connection.sendStateless(checkpointPrefix + JSON.stringify({ requestId, error: 'checkpoint_failed' }));
    }
  },

  async onTokenSync({ context, token, documentName }) {
    if (await authenticate(token, documentName) !== context.userId) throw new Error('Forbidden');
    context.token = token;
  },

  async onDisconnect({ context }) {
    clearInterval(context.timer);
  },

  async onLoadDocument({ documentName }) {
    const roomId = articleDraftRoomName(documentName);
    if (roomId) {
      const { rows: [room] } = await dbPool.query(`
        SELECT r.state FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
        WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL`, [roomId]);
      if (!room) throw new Error('Document unavailable');
      return room.state;
    }

    if (!UUID_REGEX.test(documentName)) {
      console.warn(`[onLoadDocument] Invalid UUID room name: "${documentName}". Skipping DB fetch.`);
      return null;
    }

    try {
      const res = await dbPool.query(
        'SELECT state FROM yjs_documents WHERE article_id = $1::uuid',
        [documentName]
      );
      if (res.rows[0]?.state) {
          return res.rows[0].state; 
      }
  
      const articleRes = await dbPool.query(
          'SELECT content FROM articles WHERE id = $1::uuid',
          [documentName]
      );
  
      const contentJson = articleRes.rows[0]?.content;
  
      if (contentJson && Object.keys(contentJson).length > 0) {
          const ydoc = TiptapTransformer.toYdoc(contentJson, 'default', schemaExtensions);
          return ydoc; 
      }
    } catch (e) {
      console.error('[onLoadDocument] Database query failed');
      throw new Error('Document unavailable', { cause: e });
    }

    return null;
  },

  // 存储文档 Hook
  async onStoreDocument({ documentName, document }) {
    const roomId = articleDraftRoomName(documentName);
    if (roomId) return storeDraftRoom(dbPool, roomId, document);
    const state = Y.encodeStateAsUpdate(document);
    await dbPool.query(
      `INSERT INTO yjs_documents (article_id, state, updated_at)
       SELECT a.id, $2, NOW() FROM articles a WHERE a.id = $1::uuid AND a.deleted_at IS NULL
         AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)
       ON CONFLICT (article_id) DO UPDATE SET state = $2, updated_at = NOW()`,
      [documentName, state]
    );
  }
});

server.listen().catch((e) => {
  // EADDRINUSE and hook failures arrive here; without this the container dies on an
  // unhandled rejection with a raw stack and no diagnosis.
  console.error('[collab-server] failed to start:', e.message);
  process.exit(1);
});