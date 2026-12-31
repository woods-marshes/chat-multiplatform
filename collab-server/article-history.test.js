import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { test } from 'node:test';
import { articleHistory, persistRoomUpdate } from './article-history.js';

function normalized(sql) {
  return sql.replace(/\s+/g, ' ').trim();
}

function fakePool(handler) {
  const calls = [];
  let releases = 0;
  return {
    calls,
    releases: () => releases,
    pool: {
      async connect() {
        return {
          async query(sql, params = []) {
            calls.push({ sql: normalized(sql), params });
            return handler(sql, params);
          },
          release() { releases++; },
        };
      },
    },
  };
}

test('live updates reject trashed or purged draft rooms before writing', async () => {
  const roomId = randomUUID();
  const userId = randomUUID();
  const { pool, calls, releases } = fakePool((sql) => {
    if (sql === 'BEGIN' || sql === 'ROLLBACK') return {};
    if (sql.includes('FROM article_draft_rooms r JOIN articles a')) return { rows: [] };
    throw new Error(`Unexpected query: ${normalized(sql)}`);
  });
  await assert.rejects(persistRoomUpdate(pool, roomId, userId, Buffer.from([1])), /Draft room changed/);
  assert.equal(releases(), 1);
  assert.equal(calls.filter(call => /^UPDATE\b/i.test(call.sql)).length, 0);
  assert.match(calls[1].sql, /FROM article_draft_rooms r JOIN articles a ON a\.id = r\.article_id WHERE r\.id = \$1 AND r\.retired_at IS NULL AND a\.deleted_at IS NULL AND \(a\.author_id=\$2 OR EXISTS \(SELECT 1 FROM article_branches b WHERE b\.room_id=r\.id AND b\.editor_id=\$2\)\) FOR UPDATE OF a, r/);
  assert.deepEqual(calls[1].params, [roomId, userId]);
  assert.equal(calls.at(-1).sql, 'ROLLBACK');
});

test('history actions reject trashed or purged draft rooms before branch queries or writes', async () => {
  const roomId = randomUUID();
  const userId = randomUUID();
  for (const action of ['list', 'fork', 'merge', 'restore', 'revert']) {
    const { pool, calls, releases } = fakePool((sql) => {
      if (sql === 'BEGIN' || sql === 'ROLLBACK') return {};
      if (sql.includes('FROM articles a JOIN article_draft_rooms r')) return { rows: [] };
      throw new Error(`Unexpected query: ${normalized(sql)}`);
    });
    await assert.rejects(
      articleHistory(pool, { roomId, userId, command: { action, revisionId: randomUUID(), targetId: randomUUID() } }),
      /Article unavailable/,
    );
    assert.equal(calls.length, 3, action);
    assert.equal(releases(), 1);
    assert.match(calls[1].sql, /WHERE r\.id=\$1 AND \(a\.author_id=\$2 OR EXISTS/);
    assert.match(calls[1].sql, /r\.retired_at IS NULL AND a\.deleted_at IS NULL FOR UPDATE OF a/);
    assert.deepEqual(calls[1].params, [roomId, userId]);
    assert.equal(calls.at(-1).sql, 'ROLLBACK');
  }
});

test('review history rejects trashed or purged review revisions before branch queries or writes', async () => {
  const reviewId = randomUUID();
  const userId = randomUUID();
  const { pool, calls, releases } = fakePool((sql) => {
    if (sql === 'BEGIN' || sql === 'ROLLBACK') return {};
    if (sql.includes('FROM articles a JOIN article_branches b')) return { rows: [] };
    throw new Error(`Unexpected query: ${normalized(sql)}`);
  });
  await assert.rejects(
    articleHistory(pool, { reviewId, userId, command: { action: 'list' } }),
    /Article unavailable/,
  );
  assert.equal(calls.length, 3);
  assert.equal(releases(), 1);
  assert.match(calls[1].sql, /WHERE b\.review_revision_id=\$1 AND b\.reviewer_id=\$2 AND a\.deleted_at IS NULL FOR UPDATE OF a/);
  assert.deepEqual(calls[1].params, [reviewId, userId]);
  assert.equal(calls.at(-1).sql, 'ROLLBACK');
});
