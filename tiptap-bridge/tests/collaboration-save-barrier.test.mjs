import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { once } from 'node:events';
import { createServer } from 'node:http';
import { createRequire } from 'node:module';
import { createInterface } from 'node:readline';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { HocuspocusProvider } from '@hocuspocus/provider';
import * as Y from 'yjs';

const url = process.env.TEST_COLLAB_DATABASE_URL;
const serverDir = fileURLToPath(new URL('../../collab-server/', import.meta.url));
const prefix = 'article-checkpoint:';

function waitFor(label, subscribe) {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error(label)), 5000);
    subscribe(value => {
      clearTimeout(timer);
      resolve(value);
    });
  });
}

test('two real collaboration clients capture deletions and retry the same checkpoint after a process restart', {
  skip: !url, timeout: 30_000,
}, async () => {
  const { Pool } = createRequire(new URL('../../collab-server/package.json', import.meta.url))('pg');
  const schema = `room_test_${randomUUID().replaceAll('-', '')}`;
  const isolatedUrl = new URL(url);
  isolatedUrl.searchParams.set('options', `-c search_path=${schema}`);
  const db = new Pool({ connectionString: url });
  const pool = new Pool({ connectionString: isolatedUrl.href });
  const article = randomUUID();
  const room = randomUUID();
  const author = randomUUID();
  const request = randomUUID();
  const token = randomUUID();
  const reviewer = randomUUID();
  const reviewToken = randomUUID();
  const auth = createServer((req, res) => {
    if (req.url !== '/v1/auth/verify' || ![`Bearer ${token}`, `Bearer ${reviewToken}`].includes(req.headers.authorization)) {
      res.writeHead(401).end();
      return;
    }
    res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({ userId: req.headers.authorization === `Bearer ${reviewToken}` ? reviewer : author }));
  });
  let service;
  const providers = [];

  async function startService() {
    const child = spawn(process.execPath, ['index.js'], {
      cwd: serverDir,
      env: { ...process.env, NODE_ENV: 'development', PORT: '0', COLLAB_BIND_HOST: '127.0.0.1',
        DATABASE_URL: isolatedUrl.href, KTOR_AUTH_URL: `http://127.0.0.1:${auth.address().port}/v1/auth/verify` },
      stdio: ['ignore', 'pipe', 'inherit'],
    });
    service = { child, exited: once(child, 'exit') };
    const lines = createInterface({ input: child.stdout });
    return waitFor('Collaboration server did not listen', done => lines.on('line', line => {
      const match = /WebSocket: (ws:\/\/127\.0\.0\.1:\d+)/.exec(line);
      if (match) done(match[1]);
    }));
  }

  async function stopService() {
    for (const provider of providers.splice(0)) {
      provider.destroy();
      provider.document.destroy();
    }
    if (!service) return;
    service.child.kill();
    await service.exited;
    service = undefined;
  }

  async function connect(wsUrl, name = `draft:${room}`, accessToken = token) {
    const doc = new Y.Doc();
    let provider;
    await waitFor('Collaboration client did not sync', done => {
      provider = new HocuspocusProvider({ url: wsUrl, name, document: doc, token: accessToken, flushDelay: 500,
        onSynced: ({ state }) => { if (state) done(); } });
      providers.push(provider);
    });
    return provider;
  }

  function text(doc) {
    return doc.getXmlFragment('default').get(0).get(0);
  }

  function sendCheckpoint(provider, id) {
    const ack = waitFor('Checkpoint did not acknowledge', done => provider.on('stateless', ({ payload }) => {
      if (!payload.startsWith(prefix)) return;
      const reply = JSON.parse(payload.slice(prefix.length));
      if (reply.requestId === id) done(reply);
    }));
    provider.flushPendingUpdates();
    provider.sendStateless(prefix + id);
    return ack;
  }

  function history(provider, action, fields = {}) {
    const requestId = randomUUID();
    const prefix = 'article-history:';
    const response = waitFor(`No reply for ${action}`, done => {
      const receive = ({ payload }) => {
        if (!payload.startsWith(prefix)) return;
        const reply = JSON.parse(payload.slice(prefix.length));
        if (reply.requestId !== requestId) return;
        provider.off('stateless', receive);
        done(reply);
      };
      provider.on('stateless', receive);
    });
    provider.flushPendingUpdates();
    provider.sendStateless(prefix + JSON.stringify({ ...fields, requestId, action }));
    return response;
  }

  try {
    await db.query(`CREATE SCHEMA ${schema}`);
    await pool.query(`
      CREATE TABLE users (id uuid PRIMARY KEY, username text NOT NULL);
      CREATE TABLE articles (id uuid PRIMARY KEY, author_id uuid, deleted_at timestamptz, published_revision_id uuid,
        title text, content jsonb, excerpt text, cover_image text, updated_at timestamptz);
      CREATE TABLE article_draft_rooms (id uuid PRIMARY KEY, article_id uuid REFERENCES articles, state bytea NOT NULL,
        updated_at timestamptz DEFAULT now(), retired_at timestamptz);
      CREATE TABLE article_revisions (id uuid PRIMARY KEY, article_id uuid REFERENCES articles, created_by uuid,
        created_at timestamptz, snapshot jsonb, draft_room_id uuid REFERENCES article_draft_rooms,
        checkpoint_request_id uuid, checkpoint_state bytea, parent_id uuid, merge_parent_id uuid, UNIQUE (draft_room_id, checkpoint_request_id));
      CREATE TABLE article_branches (id uuid PRIMARY KEY, room_id uuid NOT NULL UNIQUE REFERENCES article_draft_rooms,
        article_id uuid NOT NULL REFERENCES articles, head_revision_id uuid REFERENCES article_revisions,
        name text, editor_id uuid, reviewer_id uuid, review_revision_id uuid, review_status text);
    `);
    const seed = new Y.Doc();
    try {
      seed.getMap('article-metadata').set('title', 'Draft');
      const paragraph = new Y.XmlElement('paragraph');
      const body = new Y.XmlText();
      body.insert(0, 'AB');
      paragraph.insert(0, [body]);
      seed.getXmlFragment('default').insert(0, [paragraph]);
      await pool.query('INSERT INTO articles (id, author_id) VALUES ($1, $2)', [article, author]);
      await pool.query('INSERT INTO article_draft_rooms (id, article_id, state) VALUES ($1, $2, $3)',
        [room, article, Buffer.from(Y.encodeStateAsUpdate(seed))]);
    } finally {
      seed.destroy();
    }
    await pool.query("INSERT INTO article_branches (id,room_id,article_id,name) VALUES ($1, $2, $1, 'main')", [article, room]);
    await pool.query("INSERT INTO users VALUES ($1, 'reviewer')", [reviewer]);
    await new Promise(resolve => auth.listen(0, '127.0.0.1', resolve));
    const endpoint = await startService();
    const writer = await connect(endpoint);
    const reader = await connect(endpoint);
    const peerText = text(reader.document);
    const peer = waitFor('Peer did not see both edits', done => peerText.observe(() => {
      if (peerText.toString() === 'AC') done();
    }));
    const body = text(writer.document);
    body.delete(1, 1);
    const first = sendCheckpoint(writer, request);
    body.insert(1, 'C');
    writer.flushPendingUpdates();
    const [ack] = await Promise.all([first, peer]);
    assert.ok(ack.revisionId);
    const { rows: [saved] } = await pool.query('SELECT snapshot FROM article_revisions WHERE id = $1', [ack.revisionId]);
    assert.equal(saved.snapshot.title, 'Draft');
    assert.equal(saved.snapshot.content.content[0].content[0].text, 'A');
    const second = await sendCheckpoint(writer, randomUUID());
    assert.ok(second.revisionId);
    const { rows: [next] } = await pool.query('SELECT parent_id FROM article_revisions WHERE id = $1', [second.revisionId]);
    assert.equal(next.parent_id, ack.revisionId);

    await stopService();
    const nextEndpoint = await startService();
    const recovered = await connect(nextEndpoint);
    assert.equal(text(recovered.document).toString(), 'AC');
    assert.deepEqual(await sendCheckpoint(recovered, request), ack);
    assert.equal((await pool.query('SELECT id FROM article_revisions')).rowCount, 2);
    const fork = await history(recovered, 'fork', { revisionId: second.revisionId, name: 'Copy edit' });
    assert.ok(fork.data?.roomId, fork.error);
    const branchId = fork.data.roomId;
    assert.ok((await history(recovered, 'invite', { branchId, username: 'reviewer' })).data);
    const proposal = await connect(nextEndpoint, `draft:${branchId}`, reviewToken);
    text(proposal.document).delete(1, 1);
    text(proposal.document).insert(1, 'B');
    const proposed = await sendCheckpoint(proposal, randomUUID());
    assert.ok(proposed.revisionId, proposed.error);
    text(recovered.document).delete(1, 1);
    text(recovered.document).insert(1, 'D');
    const main = await sendCheckpoint(recovered, randomUUID());
    assert.ok(main.revisionId, main.error);
    assert.ok((await history(recovered, 'submit', { branchId, username: 'reviewer' })).data);
    const invited = await connect(nextEndpoint, `review:${proposed.revisionId}`, reviewToken);
    assert.equal(text(invited.document).toString(), 'AB');
    assert.equal((await history(invited, 'revision', { branchId, revisionId: second.revisionId })).data.content.content[0].content[0].text, 'AC');
    assert.ok((await history(invited, 'review', { branchId, revisionId: proposed.revisionId, approve: true })).data);
    const preview = await history(recovered, 'preview', { branchId });
    assert.ok(preview.data, preview.error);
    assert.equal(preview.data.conflicts.length, 1);
    const merge = { branchId, targetId: main.revisionId, sourceId: proposed.revisionId, baseId: preview.data.baseId,
      resolutions: { [preview.data.conflicts[0].key]: { side: 'proposal' } } };
    text(recovered.document).insert(2, '!');
    assert.match((await history(recovered, 'merge', merge)).error, /unsubmitted/);
    const afterEdit = await sendCheckpoint(recovered, randomUUID());
    assert.ok(afterEdit.revisionId, afterEdit.error);
    assert.match((await history(recovered, 'merge', merge)).error, /Main changed/);
    const newer = await history(recovered, 'preview', { branchId });
    const combined = await history(recovered, 'merge', { ...merge, targetId: newer.data.targetId,
      resolutions: Object.fromEntries(newer.data.conflicts.map(c => [c.key, { side: 'proposal' }])) });
    assert.ok(combined.data?.revisionId, combined.error);
    const mergedEditor = await connect(nextEndpoint, `draft:${combined.data.roomId}`);
    assert.equal(text(mergedEditor.document).toString(), 'AB');
    const { rows: [merged] } = await pool.query('SELECT parent_id,merge_parent_id FROM article_revisions WHERE id=$1', [combined.data.revisionId]);
    assert.deepEqual(merged, { parent_id: afterEdit.revisionId, merge_parent_id: proposed.revisionId });
    assert.equal((await pool.query('SELECT published_revision_id FROM articles WHERE id=$1', [article])).rows[0].published_revision_id, null);
    const close = waitFor('Retired editor did not receive a document close', done => {
      mergedEditor.on('close', ({ event }) => done(event));
    });
    const reverted = await history(mergedEditor, 'revert', { revisionId: combined.data.revisionId, targetId: combined.data.revisionId });
    assert.ok(reverted.data?.roomId, reverted.error);
    const restored = await connect(nextEndpoint, `draft:${reverted.data.roomId}`);
    assert.equal(text(restored.document).toString(), 'AD!');
    const { rows: [revert] } = await pool.query('SELECT parent_id,merge_parent_id FROM article_revisions WHERE id=$1', [reverted.data.revisionId]);
    assert.deepEqual(revert, { parent_id: combined.data.revisionId, merge_parent_id: null });
    mergedEditor.sendStateless('check-access');
    const event = await close;
    assert.equal(event.code, 1000);
    assert.equal(event.reason, 'article-access-revoked');
  } finally {
    await stopService();
    if (auth.listening) await new Promise(resolve => auth.close(resolve));
    await pool.end();
    try {
      await db.query(`DROP SCHEMA IF EXISTS ${schema} CASCADE`);
    } finally {
      await db.end();
    }
  }
});
