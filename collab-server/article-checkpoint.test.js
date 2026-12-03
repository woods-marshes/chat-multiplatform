import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { TiptapTransformer } from '@hocuspocus/transformer';
import pg from 'pg';
import * as Y from 'yjs';
import { persistCheckpoint, storeDraftRoom } from './article-checkpoint.js';
import { revisionFromDocument, schemaExtensions } from './article-document.js';

const url = process.env.TEST_COLLAB_DATABASE_URL;

test('durable revisions survive reconnect, include deletions and exclude newer background updates', { skip: !url }, async () => {
  const schema = `draft_test_${randomUUID().replaceAll('-', '')}`;
  const admin = new pg.Pool({ connectionString: url });
  const config = { connectionString: url, options: `-c search_path=${schema}` };
  let pool = new pg.Pool(config);
  const doc = TiptapTransformer.toYdoc({ type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'text', text: 'AB' }] }] }, 'default', schemaExtensions);
  const restored = new Y.Doc();
  const stale = new Y.Doc();
  const articleId = randomUUID();
  const roomId = randomUUID();
  const userId = randomUUID();
  const requestId = randomUUID();
  try {
    await admin.query(`CREATE SCHEMA ${schema}`);
    await pool.query(`
      CREATE TABLE articles (id uuid PRIMARY KEY, author_id uuid NOT NULL, deleted_at timestamptz,
        title text, content jsonb, excerpt text, cover_image text, updated_at timestamptz, published_revision_id uuid);
      CREATE TABLE article_draft_rooms (id uuid PRIMARY KEY, article_id uuid REFERENCES articles, state bytea NOT NULL,
        updated_at timestamptz NOT NULL DEFAULT now(), retired_at timestamptz);
      CREATE TABLE article_revisions (id uuid PRIMARY KEY, article_id uuid NOT NULL REFERENCES articles, created_by uuid NOT NULL,
        created_at timestamptz NOT NULL, snapshot jsonb NOT NULL, draft_room_id uuid NOT NULL REFERENCES article_draft_rooms,
        checkpoint_request_id uuid NOT NULL, checkpoint_state bytea NOT NULL, parent_id uuid, UNIQUE (draft_room_id, checkpoint_request_id));
      CREATE TABLE article_branches (id uuid PRIMARY KEY, room_id uuid NOT NULL UNIQUE REFERENCES article_draft_rooms,
        article_id uuid NOT NULL REFERENCES articles, head_revision_id uuid REFERENCES article_revisions, editor_id uuid, review_revision_id uuid, review_status text);
    `);
    doc.getMap('article-metadata').set('title', 'My article');
    await pool.query('INSERT INTO articles (id, author_id, published_revision_id) VALUES ($1, $2, $1)', [articleId, userId]);
    await pool.query('INSERT INTO article_draft_rooms (id, article_id, state) VALUES ($1, $2, $3)',
      [roomId, articleId, Buffer.from(Y.encodeStateAsUpdate(doc))]);

    await pool.query('INSERT INTO article_branches (id,room_id,article_id,head_revision_id) VALUES ($1, $2, $1, NULL)', [articleId, roomId]);
    assert.equal(await persistCheckpoint(pool, { roomId, userId, requestId, document: doc, draft: true }), null);
    const { rows: [draft] } = await pool.query('SELECT title, published_revision_id FROM articles WHERE id = $1', [articleId]);
    assert.deepEqual(draft, { title: 'My article', published_revision_id: articleId });
    assert.equal((await pool.query('SELECT id FROM article_revisions')).rowCount, 0);

    Y.applyUpdate(stale, Y.encodeStateAsUpdate(doc));
    const tail = doc.getXmlFragment('default').get(0).get(0);
    tail.delete(1, 1);
    const later = new Y.Doc();
    let revision;
    try {
      Y.applyUpdate(later, Y.encodeStateAsUpdate(doc));
      later.getXmlFragment('default').get(0).get(0).insert(1, 'C');
      await storeDraftRoom(pool, roomId, later);
      revision = await persistCheckpoint(pool, { roomId, userId, requestId, document: doc });
    } finally {
      later.destroy();
    }

    await pool.end();
    pool = new pg.Pool(config);
    const result = await pool.query('SELECT snapshot, checkpoint_state FROM article_revisions WHERE id = $1', [revision]);
    assert.equal(result.rows[0].snapshot.content.content[0].content[0].text, 'A');
    assert.equal(result.rows[0].snapshot.title, 'My article');
    const frozen = new Y.Doc();
    try {
      Y.applyUpdate(frozen, result.rows[0].checkpoint_state);
      assert.deepEqual(JSON.parse(JSON.stringify(revisionFromDocument(frozen))), result.rows[0].snapshot);
    } finally {
      frozen.destroy();
    }
    const durable = await pool.query('SELECT state FROM article_draft_rooms WHERE id = $1', [roomId]);
    Y.applyUpdate(restored, durable.rows[0].state);
    assert.equal(revisionFromDocument(restored).content.content[0].content[0].text, 'AC');
    assert.equal(await persistCheckpoint(pool, { roomId, userId, requestId, document: restored }), revision);
    await assert.rejects(persistCheckpoint(pool, { roomId, userId, requestId: randomUUID(), document: stale }), /precedes/);
    assert.equal((await pool.query('SELECT id FROM article_revisions')).rowCount, 1);
    await assert.rejects(persistCheckpoint(pool, { roomId, userId: randomUUID(), requestId, document: restored }), /Inactive/);
    await pool.query('UPDATE article_draft_rooms SET retired_at = now() WHERE id = $1', [roomId]);
    await assert.rejects(persistCheckpoint(pool, { roomId, userId, requestId, document: restored }), /Inactive/);
  } finally {
    doc.destroy();
    restored.destroy();
    stale.destroy();
    await pool.end();
    try {
      await admin.query(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    } finally {
      await admin.end();
    }
  }
});
