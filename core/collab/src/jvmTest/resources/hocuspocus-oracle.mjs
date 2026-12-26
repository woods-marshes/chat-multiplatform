import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const nodeModules = process.argv[2];
const port = Number(process.argv[3]);
const serverModule = await import(
  pathToFileURL(join(nodeModules, '@hocuspocus/server/dist/hocuspocus-server.esm.js')).href
);
const { Server } = serverModule;

const server = new Server({
  name: 'integration-test-server',
  port,
  debounce: 50,
  maxDebounce: 200,
  async onConnect({ documentName }) {
    console.log('hook onConnect', documentName);
  },
  async onAuthenticate({ token, documentName }) {
    console.log('hook onAuthenticate', documentName, token);
    if (!token || token === 'denied') {
      const error = new Error('article-access-revoked');
      error.reason = 'article-access-revoked';
      throw error;
    }
    return { userId: 'integration-user' };
  },
  async onLoadDocument({ documentName }) {
    console.log('hook onLoadDocument', documentName);
    return null;
  },
  async onStoreDocument({ documentName, lastTransactionOrigin }) {
    console.log('hook onStoreDocument', documentName);
  },
  async beforeHandleMessage({ documentName, update }) {
    console.log('hook beforeHandleMessage', documentName, update?.byteLength ?? update?.length);
  },
});

await server.listen();
process.stdout.write('READY\n');

process.on('SIGTERM', async () => {
  await server.destroy();
  process.exit(0);
});
