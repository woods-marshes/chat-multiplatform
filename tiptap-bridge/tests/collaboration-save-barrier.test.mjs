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
  const auth = createServer((req, res) => {
    if (req.url !== '/v1/auth/verify' || req.headers.authorization !== `Bearer ${token}`) {
      res.writeHead(401).end();
      return;
    }
    res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({ userId: author }));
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

  async function connect(wsUrl) {
    const doc = new Y.Doc();
    let provider;
    await waitFor('Collaboration client did not sync', done => {
      provider = new HocuspocusProvider({ url: wsUrl, name: `draft:${room}`, document: doc, token, flushDelay: 500,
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

  try {
    await db.query(`CREATE SCHEMA ${schema}`);
    await pool.query(`
      CREATE TABLE articles (id uuid PRIMARY KEY, author_id uuid, deleted_at timestamptz,
        title text, content jsonb, excerpt text, cover_image text, updated_at timestamptz);
      CREATE TABLE article_draft_rooms (id uuid PRIMARY KEY, article_id uuid REFERENCES articles, state bytea NOT NULL,
        updated_at timestamptz DEFAULT now(), retired_at timestamptz);
      CREATE TABLE article_revisions (id uuid PRIMARY KEY, article_id uuid REFERENCES articles, created_by uuid,
        created_at timestamptz, snapshot jsonb, draft_room_id uuid REFERENCES article_draft_rooms,
        checkpoint_request_id uuid, checkpoint_state bytea, UNIQUE (draft_room_id, checkpoint_request_id));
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

    await stopService();
    const recovered = await connect(await startService());
    assert.equal(text(recovered.document).toString(), 'AC');
    assert.deepEqual(await sendCheckpoint(recovered, request), ack);
    assert.equal((await pool.query('SELECT id FROM article_revisions')).rowCount, 2);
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
