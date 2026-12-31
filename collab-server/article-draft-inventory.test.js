import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import pg from 'pg';
import { inventoryArticleDrafts } from './article-draft-inventory.js';

const url = process.env.TEST_COLLAB_DATABASE_URL;

test('inventory is read-only and preserves exact inputs with atomic, idempotent retries', { skip: !url }, async () => {
  const schema = `draft_test_${randomUUID().replaceAll('-', '')}`;
  const admin = new pg.Pool({ connectionString: url });
  const pool = new pg.Pool({ connectionString: url, options: `-c search_path=${schema}` });
  try {
    await admin.query(`CREATE SCHEMA ${schema}`);
    await pool.query(`
      CREATE TABLE articles (id uuid PRIMARY KEY, title text, content jsonb, excerpt text, cover_image text, deleted_at timestamptz);
      CREATE TABLE yjs_documents (article_id uuid PRIMARY KEY REFERENCES articles(id), state bytea NOT NULL);
      CREATE TABLE article_draft_migration_candidates (
        article_id uuid PRIMARY KEY REFERENCES articles(id), source_status varchar(16) NOT NULL, legacy_rest jsonb NOT NULL, legacy_yjs bytea
      );
    `);
    const newDraft = '00000000-0000-0000-0000-000000000001';
    const unknown = '00000000-0000-0000-0000-000000000002';
    const deleted = '00000000-0000-0000-0000-000000000003';
    const precision = '00000000-0000-0000-0000-000000000004';
    const original = { type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'text', text: 'REST 草稿' }] }] };
    await pool.query("INSERT INTO articles VALUES ($1, 'REST title', $2, 'Excerpt', NULL, NULL), ($3, 'Deleted', '{}', NULL, NULL, now())",
      [unknown, JSON.stringify(original), deleted]);
    const state = Buffer.from([255, 0, 128]);
    await pool.query('INSERT INTO yjs_documents VALUES ($1, $2)', [unknown, state]);

    const dry = await inventoryArticleDrafts(pool);
    assert.deepEqual(dry, { scanned: 1, preserved: 0, alreadyPreserved: 0, byStatus: { invalid_yjs: 1 } });
    assert.equal((await pool.query('SELECT * FROM article_draft_migration_candidates')).rowCount, 0);
    assert.equal((await inventoryArticleDrafts(pool, { preserve: true })).preserved, 1);
    assert.equal((await inventoryArticleDrafts(pool, { preserve: true })).alreadyPreserved, 1);
    const saved = (await pool.query('SELECT * FROM article_draft_migration_candidates')).rows[0];
    assert.deepEqual(saved.legacy_rest, { title: 'REST title', content: original, excerpt: 'Excerpt', coverImage: null });
    assert.deepEqual(saved.legacy_yjs, state);

    await pool.query("INSERT INTO articles VALUES ($1, 'Future schema', $2, NULL, NULL, NULL)",
      [precision, '{"unknownNumber":9007199254740993}']);
    assert.equal((await inventoryArticleDrafts(pool, { preserve: true })).preserved, 1);
    const exact = await pool.query("SELECT legacy_rest #>> '{content,unknownNumber}' AS exact FROM article_draft_migration_candidates WHERE article_id = $1", [precision]);
    assert.equal(exact.rows[0].exact, '9007199254740993');
    assert.equal((await inventoryArticleDrafts(pool, { preserve: true })).alreadyPreserved, 2);

    const writer = await pool.connect();
    try {
      await writer.query('BEGIN');
      await writer.query("UPDATE articles SET title = 'Concurrent write' WHERE id = $1", [unknown]);
      await assert.rejects(inventoryArticleDrafts(pool, { preserve: true }), { code: '55P03' });
    } finally {
      await writer.query('ROLLBACK');
      writer.release();
    }
    await pool.query("INSERT INTO articles VALUES ($1, 'New draft', '{}', NULL, NULL, NULL)", [newDraft]);
    await pool.query("UPDATE articles SET title = 'Changed after preservation' WHERE id = $1", [unknown]);
    await assert.rejects(inventoryArticleDrafts(pool, { preserve: true }), /changed after it was preserved/);
    assert.equal((await pool.query('SELECT * FROM article_draft_migration_candidates')).rowCount, 2);
    const originals = (await pool.query('SELECT content, state FROM articles JOIN yjs_documents ON id = article_id WHERE id = $1', [unknown])).rows[0];
    assert.deepEqual(originals, { content: original, state });
  } finally {
    await pool.end();
    try {
      await admin.query(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    } finally {
      await admin.end();
    }
  }
});

function inventoryFakePool(scanRows) {
  const calls = [];
  let scans = 0;
  return {
    calls,
    async connect() {
      return {
        async query(sql, params = []) {
          const clean = sql.replace(/\s+/g, ' ').trim();
          calls.push({ sql: clean, params });
          if (clean.startsWith('BEGIN') || clean.startsWith('LOCK TABLE') || clean === 'COMMIT') return {};
          if (clean.startsWith('SELECT a.id, a.content, y.state')) {
            scans++;
            return { rows: scans === 1 ? scanRows : [] };
          }
          if (clean.startsWith('INSERT INTO article_draft_migration_candidates')) return { rowCount: 1 };
          throw new Error(`Unexpected query: ${clean}`);
        },
        release() {},
      };
    },
  };
}

test('inventory scan and preservation queries exclude trashed articles', async () => {
  const dry = inventoryFakePool([]);
  assert.deepEqual(await inventoryArticleDrafts(dry), { scanned: 0, preserved: 0, alreadyPreserved: 0, byStatus: {} });
  const scan = dry.calls.find(call => call.sql.startsWith('SELECT a.id, a.content, y.state'));
  assert.match(scan.sql, /WHERE a\.deleted_at IS NULL AND \(\$1::uuid IS NULL OR a\.id > \$1\)/);
  assert.deepEqual(scan.params, [null]);

  const articleId = randomUUID();
  const preserve = inventoryFakePool([{ id: articleId, content: {}, state: null }]);
  assert.deepEqual(await inventoryArticleDrafts(preserve, { preserve: true }), {
    scanned: 1,
    preserved: 1,
    alreadyPreserved: 0,
    byStatus: { rest_only: 1 },
  });
  const insert = preserve.calls.find(call => call.sql.startsWith('INSERT INTO article_draft_migration_candidates'));
  assert.match(insert.sql, /WHERE a\.id = \$1 AND a\.deleted_at IS NULL ON CONFLICT \(article_id\) DO NOTHING/);
  assert.deepEqual(insert.params, [articleId, 'rest_only']);
});
