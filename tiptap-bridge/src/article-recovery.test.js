import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as Y from 'yjs';
import { articleRecovery, recoveryKey } from './article-recovery.js';

const room = 'draft:00000000-0000-0000-0000-000000000001';
const tick = () => new Promise(resolve => setTimeout(resolve, 115));

function store() {
  const rows = new Map();
  return async (key, update) => {
    const old = rows.get(key);
    if (!update) return old;
    rows.set(key, old ? Y.mergeUpdates([old, update]) : update);
  };
}

test('an offline deletion survives reopening and is isolated by instance, account and generation', async () => {
  const host = store();
  const key = recoveryKey('https://server-a/v1/', 'account-a', room);
  const original = new Y.Doc();
  const recovery = articleRecovery(key, original, host);
  assert.equal(await recovery.restore(), false);
  recovery.start(() => {});
  original.getText().insert(0, '第一段 👩‍💻');
  await tick();
  original.getText().delete(0, 4);
  await tick();
  recovery.close();
  const next = new Y.Doc();
  assert.equal(await articleRecovery(key, next, host).restore(), true);
  assert.equal(next.getText().toString(), '👩‍💻');
  for (const other of [
    recoveryKey('https://server-a/v1/', 'account-b', room),
    recoveryKey('https://server-b/v1/', 'account-a', room),
    recoveryKey('https://server-a/v1/', 'account-a', room.replace('1', '2')),
    recoveryKey('https://server-a/v1/', 'account-a', room.replace('draft:', 'review:')),
  ]) {
    assert.equal(await articleRecovery(other, new Y.Doc(), host).restore(), false);
  }
});

test('does not claim local durability before writing and retries a failed batch with the next edit', async () => {
  const underlying = store();
  let resume;
  let fail = true;
  const host = async (key, data) => {
    if (fail && data) {
      fail = false;
      await new Promise(resolve => { resume = resolve; });
      throw new Error('disk');
    }
    return underlying(key, data);
  };
  const key = recoveryKey('https://a', 'user', room);
  const doc = new Y.Doc();
  const states = [];
  const recovery = articleRecovery(key, doc, host);
  recovery.start(value => states.push(value));
  doc.getText().insert(0, 'lost? ');
  await tick();
  assert.deepEqual(states, ['storing']);
  resume();
  await tick();
  assert.equal(states.at(-1), 'storage-error');
  doc.getText().insert(6, 'no.');
  await tick();
  assert.equal(states.at(-1), 'local');
  recovery.close();
  const restored = new Y.Doc();
  await articleRecovery(key, restored, host).restore();
  assert.equal(restored.getText().toString(), 'lost? no.');
});
