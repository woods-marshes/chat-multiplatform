import { Server } from '@hocuspocus/server';
import pg from 'pg';
import dotenv from 'dotenv';

import * as Y from 'yjs';
import { IncomingMessage, MessageType } from '@hocuspocus/server';
import { articleHistory, historyPrefix, persistRoomUpdate } from './article-history.js';
import { checkpointPrefix, persistCheckpoint, readCheckpointRequest, storeDraftRoom } from './article-checkpoint.js';
import { accessError, articleDraftRoomName, authenticate, loadArticleDocument, reviewRoomName, storeLegacyDocument } from './article-access.js';

dotenv.config();

const dbPool = new pg.Pool({
  connectionString: process.env.DATABASE_URL,
  query_timeout: 3000,
});

const authorizationIntervalMs = 15_000;
const heartbeatPingPrefix = 'article-ping:';
const heartbeatPongPrefix = 'article-pong:';
const hocuspocusAuthTokenType = 0;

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
    const access = await authenticate(dbPool, token, documentName);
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
        if ((await authenticate(dbPool, context.token, documentName)).userId !== context.userId) throw accessError();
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
      if ((await authenticate(dbPool, token, documentName)).userId !== context.userId) throw accessError();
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
      if ((await authenticate(dbPool, context.token, documentName)).userId !== context.userId) throw accessError();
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
    if ((await authenticate(dbPool, context.token, documentName)).userId !== context.userId) throw accessError();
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
    const state = await loadArticleDocument(dbPool, documentName);
    if (articleDraftRoomName(documentName)) editorTiming('room-load', started);
    return state;
  },

  // 存储文档 Hook
  async onStoreDocument({ documentName, document }) {
    if (reviewRoomName(documentName)) return;
    const roomId = articleDraftRoomName(documentName);
    if (roomId) return storeDraftRoom(dbPool, roomId, document);
    const state = Y.encodeStateAsUpdate(document);
    await storeLegacyDocument(dbPool, documentName, state);
  }
});

server.listen().catch((e) => {
  // EADDRINUSE and hook failures arrive here; without this the container dies on an
  // unhandled rejection with a raw stack and no diagnosis.
  console.error('[collab-server] failed to start:', e.message);
  process.exit(1);
});
