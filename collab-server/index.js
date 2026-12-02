import { Server } from '@hocuspocus/server';
import { TiptapTransformer } from "@hocuspocus/transformer";
import pg from 'pg';
import dotenv from 'dotenv';

import StarterKit from '@tiptap/starter-kit';
import Image from '@tiptap/extension-image';
import { TaskItem, TaskList } from '@tiptap/extension-list';
import TextAlign from '@tiptap/extension-text-align';
import Typography from '@tiptap/extension-typography';
import Highlight from '@tiptap/extension-highlight';
import Subscript from '@tiptap/extension-subscript';
import Superscript from '@tiptap/extension-superscript';
import HorizontalRule from '@tiptap/extension-horizontal-rule';

import * as Y from 'yjs';

const backendSchemaExtensions = [
  StarterKit.configure({
    horizontalRule: false,
  }),
  HorizontalRule,
  TextAlign.configure({ types: ['heading', 'paragraph'] }),
  TaskList,
  TaskItem.configure({ nested: true }),
  Highlight.configure({ multicolor: true }),
  Image,
  Typography,
  Superscript,
  Subscript,
];

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

dotenv.config();

const dbPool = new pg.Pool({
  connectionString: process.env.DATABASE_URL,
  query_timeout: 3000,
});

const authorizationIntervalMs = 15_000;

async function authenticate(token, documentName) {
  if (!token || !UUID_REGEX.test(documentName)) throw new Error('Forbidden');
  const authUrl = process.env.KTOR_AUTH_URL || 'http://localhost:9051/v1/auth/verify';
  const response = await fetch(authUrl, {
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
    redirect: 'error',
    signal: AbortSignal.timeout(3000),
  });
  if (!response.ok) throw new Error('Unauthorized');
  const { userId } = await response.json();
  const result = await dbPool.query(
    'SELECT 1 FROM articles WHERE id = $1::uuid AND author_id = $2::uuid AND deleted_at IS NULL',
    [documentName, userId],
  );
  if (!result.rowCount) throw new Error('Forbidden');
  return userId;
}

const server = new Server({
  name: 'chat-collab-server',
  port: process.env.PORT || 1234,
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

  async beforeHandleMessage({ context, connection, documentName }) {
    try {
      if (await authenticate(context.token, documentName) !== context.userId) throw new Error('Forbidden');
    } catch {
      connection.close({ code: 4403, reason: 'Authorization no longer valid' });
      throw new Error('Forbidden');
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
          const ydoc = TiptapTransformer.toYdoc(contentJson, 'default', backendSchemaExtensions);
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
    const state = Y.encodeStateAsUpdate(document);
    await dbPool.query(
      `INSERT INTO yjs_documents (article_id, state, updated_at)
       SELECT id, $2, NOW() FROM articles WHERE id = $1::uuid AND deleted_at IS NULL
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