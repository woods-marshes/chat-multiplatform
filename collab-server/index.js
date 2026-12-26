import { Server } from '@hocuspocus/server';
import { TiptapTransformer } from "@hocuspocus/transformer";
import pg from 'pg';
import dotenv from 'dotenv';

import * as Y from 'yjs';
import { IncomingMessage, MessageType } from '@hocuspocus/server';
import { articleHistory, historyPrefix, persistRoomUpdate } from './article-history.js';
import { schemaExtensions } from './article-document.js';
import { checkpointPrefix, persistCheckpoint, readCheckpointRequest, storeDraftRoom, uuidPattern } from './article-checkpoint.js';

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

dotenv.config();

const dbPool = new pg.Pool({
  connectionString: process.env.DATABASE_URL,
  query_timeout: 3000,
});

const authorizationIntervalMs = 15_000;
const heartbeatPingPrefix = 'article-ping:';
const heartbeatPongPrefix = 'article-pong:';
const hocuspocusAuthTokenType = 0;

function articleDraftRoomName(documentName) {
  const name = documentName.startsWith('draft:') ? documentName.slice(6) : null;
  return name && uuidPattern.test(name) ? name : null;
}

function reviewRoomName(name) {
  const revision = name.startsWith('review:') ? name.slice(7) : '';
  return uuidPattern.test(revision) ? revision : null;
}

function accessError(reason = 'article-access-revoked') {
  return Object.assign(new Error(reason), { reason });
}

async function authenticate(token, documentName) {
  try {
    return await verifyAccess(token, documentName);
  } catch (error) {
    throw accessError(error.reason === 'article-access-revoked' ? error.reason : 'article-auth-unavailable');
  }
}

async function verifyAccess(token, documentName) {
  const review = reviewRoomName(documentName);
  const draftRoom = articleDraftRoomName(documentName);
  if (!token) throw accessError('article-auth-unavailable');
  if (!review && !draftRoom && !UUID_REGEX.test(documentName)) throw accessError();
  const authUrl = process.env.KTOR_AUTH_URL || 'http://localhost:9051/v1/auth/verify';
  const response = await fetch(authUrl, {
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
    redirect: 'error',
    signal: AbortSignal.timeout(3000),
  });
  // A rejected/expired access token is recoverable by refreshing it; it does not prove that
  // article access itself was revoked (only the permission query below can establish that).
  if (response.status === 401 || response.status === 403) throw accessError('article-auth-unavailable');
  if (!response.ok) throw accessError('article-auth-unavailable');
  const { userId } = await response.json();
  const result = await dbPool.query(
    review
      ? `SELECT false AS writable FROM article_branches b JOIN articles a ON a.id=b.article_id
         WHERE b.review_revision_id=$1 AND b.reviewer_id=$2 AND a.deleted_at IS NULL`
      : draftRoom
      ? `SELECT true AS writable FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
         WHERE r.id = $1::uuid AND r.retired_at IS NULL AND a.deleted_at IS NULL
         AND (a.author_id = $2::uuid OR EXISTS (SELECT 1 FROM article_branches b WHERE b.room_id=r.id AND b.editor_id=$2::uuid))`
      : `SELECT 1 FROM articles a WHERE a.id = $1::uuid AND a.author_id = $2::uuid AND a.deleted_at IS NULL
         AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)`,
    [review ?? draftRoom ?? documentName, userId],
  );
  if (!result.rowCount) throw accessError();
  return { userId, writable: !review && (!draftRoom || result.rows[0].writable) };
}

function editorTiming(phase, started) {
  if (process.env.ARTICLE_EDITOR_METRICS === '1') {
    console.info(JSON.stringify({ event: 'article-editor', phase, ms: Math.round(performance.now() - started) }));
  }
}

const server = new Server({
  name: 'chat-collab-server',
  port: Number(process.env.PORT ?? 1234),
  address: process.env.COLLAB_BIND_HOST,
  debounce: 2000,      // 防抖：2 秒内无人打字则落库
  maxDebounce: 10000,  // 强制落库：打字不停时，最长 10 秒强制备份一次

  async onAuthenticate({ token, documentName, connectionConfig }) {
    const started = performance.now();
    const access = await authenticate(token, documentName);
    connectionConfig.readOnly = !access.writable;
    editorTiming("authenticate", started);
    return { ...access, token, timer: null };
  },

  async connected({ context, connection, documentName }) {
    let checking = false;
    context.timer = setInterval(async () => {
      if (checking) return;
      checking = true;
      try {
        if ((await authenticate(context.token, documentName)).userId !== context.userId) throw accessError();
      } catch (error) {
        clearInterval(context.timer);
        connection.close({ reason: error.reason ?? 'article-auth-unavailable' });
      } finally {
        checking = false;
      }
    }, authorizationIntervalMs);
    context.timer.unref();
  },

  async beforeHandleMessage({ context, connection, documentName, document, update }) {
    const frame = new IncomingMessage(update);
    frame.readVarString();
    const messageType = frame.readVarUint();
    // Token sync frames carry a replacement token. Verify it synchronously here so subsequent
    // queued frames already use the new context.token instead of racing the async onTokenSync hook.
    if (messageType === MessageType.Auth) {
      const authType = frame.readVarUint();
      if (authType !== hocuspocusAuthTokenType) return;
      const token = frame.readVarString();
      if ((await authenticate(token, documentName)).userId !== context.userId) throw accessError();
      context.token = token;
      return;
    }
    if (messageType === MessageType.Stateless) {
      const payload = frame.readVarString();
      if (payload.startsWith(heartbeatPingPrefix)) {
        // Application-level heartbeat keeps idle Hocuspocus connections alive and gives the client
        // a real round-trip signal; it does not touch document state or auth writes.
        connection.sendStateless(heartbeatPongPrefix + payload.slice(heartbeatPingPrefix.length));
        return;
      }
      if ((await authenticate(context.token, documentName)).userId !== context.userId) throw accessError();
      const roomId = articleDraftRoomName(documentName);
      const reviewId = reviewRoomName(documentName);
      if (!roomId && !reviewId) return;
      if (payload.startsWith(historyPrefix)) {
        let requestId;
        try {
          if (payload.length > 2_000_000) throw new Error('History request is too large.');
          const command = JSON.parse(payload.slice(historyPrefix.length));
          requestId = command.requestId;
          const data = await articleHistory(dbPool, { roomId, reviewId, userId: context.userId, command });
          connection.sendStateless(historyPrefix + JSON.stringify({ requestId, data }));
        } catch (error) {
          connection.sendStateless(historyPrefix + JSON.stringify({ requestId, error: error.code ? 'History request failed.' : error.message }));
        }
        return;
      }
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
      return;
    }
    if ((await authenticate(context.token, documentName)).userId !== context.userId) throw accessError();
  },

  async beforeSync({ documentName, connection, context, type, payload }) {
    const roomId = articleDraftRoomName(documentName);
    if (roomId && !connection.readOnly && (type === 1 || type === 2)) {
      await persistRoomUpdate(dbPool, roomId, context.userId, payload);
    }
  },

  async onTokenSync() {
    // beforeHandleMessage verifies and stores replacement tokens synchronously, before any queued
    // message runs. Hocuspocus invokes this hook without awaiting it, so it must stay a no-op and
    // never overwrite a newer token verified in the meantime.
  },

  async onDisconnect({ context }) {
    clearInterval(context.timer);
  },

  async onLoadDocument({ documentName }) {
    const started = performance.now();
    const review = reviewRoomName(documentName);
    if (review) {
      const { rows: [row] } = await dbPool.query('SELECT checkpoint_state FROM article_revisions WHERE id=$1', [review]);
      if (!row?.checkpoint_state) throw new Error('Review snapshot unavailable');
      return row.checkpoint_state;
    }
    const roomId = articleDraftRoomName(documentName);
    if (roomId) {
      const { rows: [room] } = await dbPool.query(`
        SELECT r.state FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
        WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL`, [roomId]);
      if (!room) throw new Error('Document unavailable');
      editorTiming('room-load', started);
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
    if (reviewRoomName(documentName)) return;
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