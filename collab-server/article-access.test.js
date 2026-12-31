import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { TiptapTransformer } from '@hocuspocus/transformer';
import * as Y from 'yjs';
import { canonicalBody } from './article-document.js';
import { articleDraftRoomName, authenticate, loadArticleDocument, reviewRoomName, storeLegacyDocument, verifyAccess } from './article-access.js';

const normalize = (sql) => sql.replace(/\s+/g, ' ').trim();
const body = (text) => ({ type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'text', text }] }] });
const userId = randomUUID();
const token = 'access-token';
const okAuth = async () => ({ status: 200, ok: true, json: async () => ({ userId }) });

function fakePool(handler) {
  const calls = [];
  return {
    calls,
    async query(sql, params = []) {
      calls.push({ sql: normalize(sql), params });
      return handler(sql, params);
    },
  };
}

test('review load joins articles and filters trashed or purged rows', async () => {
  const revisionId = randomUUID();
  const state = Buffer.from([1, 2, 3]);
  const pool = fakePool(() => ({ rows: [{ checkpoint_state: state }] }));
  assert.equal(await loadArticleDocument(pool, `review:${revisionId}`), state);
  assert.equal(pool.calls.length, 1);
  assert.deepEqual(pool.calls[0].params, [revisionId]);
  assert.match(pool.calls[0].sql, /FROM article_revisions r JOIN articles a ON a\.id = r\.article_id WHERE r\.id = \$1 AND a\.deleted_at IS NULL/);
  await assert.rejects(loadArticleDocument(fakePool(() => ({ rows: [] })), `review:${revisionId}`), /Review snapshot unavailable/);
});

test('draft load filters trashed articles and retired rooms', async () => {
  const roomId = randomUUID();
  const state = Buffer.from([4]);
  const pool = fakePool(() => ({ rows: [{ state }] }));
  assert.equal(await loadArticleDocument(pool, `draft:${roomId}`), state);
  assert.deepEqual(pool.calls[0].params, [roomId]);
  assert.match(pool.calls[0].sql, /JOIN articles a ON a\.id = r\.article_id WHERE r\.id = \$1 AND r\.retired_at IS NULL AND a\.deleted_at IS NULL/);
  await assert.rejects(loadArticleDocument(fakePool(() => ({ rows: [] })), `draft:${roomId}`), /Document unavailable/);
});

test('legacy load joins articles and rejects trashed, purged or migrated rooms', async () => {
  const articleId = randomUUID();
  const state = Buffer.from([5, 6]);
  const active = fakePool(() => ({ rows: [{ state, content: body('old') }] }));
  assert.equal(await loadArticleDocument(active, articleId), state);
  assert.deepEqual(active.calls[0].params, [articleId]);
  assert.match(active.calls[0].sql, /FROM articles a LEFT JOIN yjs_documents y ON y\.article_id = a\.id WHERE a\.id = \$1::uuid AND a\.deleted_at IS NULL AND NOT EXISTS \(SELECT 1 FROM article_draft_rooms r WHERE r\.article_id = a\.id\)/);
  await assert.rejects(loadArticleDocument(fakePool(() => ({ rows: [] })), articleId), /Document unavailable/);
});

test('legacy load builds a document from REST content and keeps blank articles empty', async () => {
  const articleId = randomUUID();
  const content = body('REST only');
  const doc = await loadArticleDocument(fakePool(() => ({ rows: [{ state: null, content }] })), articleId);
  assert.ok(doc instanceof Y.Doc);
  try {
    assert.deepEqual(canonicalBody(TiptapTransformer.fromYdoc(doc, 'default')), canonicalBody(content));
  } finally {
    doc.destroy();
  }
  assert.equal(await loadArticleDocument(fakePool(() => ({ rows: [{ state: null, content: {} }] })), articleId), null);
});

test('legacy load keeps invalid room warnings and query failures fail closed', async () => {
  const warnings = [];
  const warn = console.warn;
  const error = console.error;
  console.warn = (message) => warnings.push(message);
  console.error = () => {};
  try {
    let queried = false;
    const invalid = await loadArticleDocument(fakePool(() => { queried = true; return { rows: [] }; }), 'not-a-uuid');
    assert.equal(invalid, null);
    assert.equal(queried, false);
    assert.match(warnings[0], /Invalid UUID room name/);
    const articleId = randomUUID();
    await assert.rejects(
      loadArticleDocument(fakePool(() => { throw new Error('database down'); }), articleId),
      (failure) => failure.message === 'Document unavailable' && failure.cause.message === 'database down',
    );
  } finally {
    console.warn = warn;
    console.error = error;
  }
});

test('legacy store only writes active, unmigrated articles', async () => {
  const articleId = randomUUID();
  const state = Buffer.from([9]);
  const active = fakePool(() => ({ rowCount: 1 }));
  assert.equal(await storeLegacyDocument(active, articleId, state), 1);
  assert.deepEqual(active.calls[0].params, [articleId, state]);
  assert.match(active.calls[0].sql, /INSERT INTO yjs_documents \(article_id, state, updated_at\) SELECT a\.id, \$2, NOW\(\) FROM articles a WHERE a\.id = \$1::uuid AND a\.deleted_at IS NULL AND NOT EXISTS \(SELECT 1 FROM article_draft_rooms r WHERE r\.article_id = a\.id\) ON CONFLICT \(article_id\) DO UPDATE SET state = \$2, updated_at = NOW\(\)/);
  const missing = fakePool(() => ({ rowCount: 0 }));
  assert.equal(await storeLegacyDocument(missing, articleId, state), 0);
});

test('access checks deleted_at for review, draft and legacy rooms', async () => {
  const revisionId = randomUUID();
  const roomId = randomUUID();
  const articleId = randomUUID();
  const reviewPool = fakePool(() => ({ rowCount: 1, rows: [{ writable: false }] }));
  assert.deepEqual(await verifyAccess(reviewPool, token, `review:${revisionId}`, { fetchImpl: okAuth }), { userId, writable: false });
  assert.deepEqual(reviewPool.calls[0].params, [revisionId, userId]);
  assert.match(reviewPool.calls[0].sql, /FROM article_branches b JOIN articles a ON a\.id=b\.article_id WHERE b\.review_revision_id=\$1 AND b\.reviewer_id=\$2 AND a\.deleted_at IS NULL/);

  const draftPool = fakePool(() => ({ rowCount: 1, rows: [{ writable: true }] }));
  assert.deepEqual(await verifyAccess(draftPool, token, `draft:${roomId}`, { fetchImpl: okAuth }), { userId, writable: true });
  assert.deepEqual(draftPool.calls[0].params, [roomId, userId]);
  assert.match(draftPool.calls[0].sql, /FROM article_draft_rooms r JOIN articles a ON a\.id = r\.article_id WHERE r\.id = \$1::uuid AND r\.retired_at IS NULL AND a\.deleted_at IS NULL AND \(a\.author_id = \$2::uuid OR EXISTS/);

  const legacyPool = fakePool(() => ({ rowCount: 1, rows: [{}] }));
  assert.deepEqual(await verifyAccess(legacyPool, token, articleId, { fetchImpl: okAuth }), { userId, writable: true });
  assert.deepEqual(legacyPool.calls[0].params, [articleId, userId]);
  assert.match(legacyPool.calls[0].sql, /FROM articles a WHERE a\.id = \$1::uuid AND a\.author_id = \$2::uuid AND a\.deleted_at IS NULL AND NOT EXISTS/);
});

test('access rejects missing rows and distinguishes revoked from unavailable auth', async () => {
  const articleId = randomUUID();
  const empty = fakePool(() => ({ rowCount: 0, rows: [] }));
  await assert.rejects(verifyAccess(empty, token, articleId, { fetchImpl: okAuth }), (error) => error.reason === 'article-access-revoked');
  await assert.rejects(authenticate(empty, token, articleId, { fetchImpl: okAuth }), (error) => error.reason === 'article-access-revoked');
  const rejected = async () => ({ status: 401, ok: false });
  await assert.rejects(authenticate(empty, token, articleId, { fetchImpl: rejected }), (error) => error.reason === 'article-auth-unavailable');
  const offline = async () => { throw new Error('network down'); };
  await assert.rejects(authenticate(empty, token, articleId, { fetchImpl: offline }), (error) => error.reason === 'article-auth-unavailable');
  await assert.rejects(verifyAccess(empty, '', articleId, { fetchImpl: okAuth }), (error) => error.reason === 'article-auth-unavailable');
});

test('room name helpers keep draft and review identifiers separate', () => {
  const id = randomUUID();
  assert.equal(articleDraftRoomName(`draft:${id}`), id);
  assert.equal(articleDraftRoomName(`review:${id}`), null);
  assert.equal(reviewRoomName(`review:${id}`), id);
  assert.equal(reviewRoomName(`draft:${id}`), null);
  assert.equal(articleDraftRoomName(`draft:${id.toUpperCase()}`), null);
});
