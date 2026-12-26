import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { randomUUID } from 'node:crypto';

const nodeModules = process.argv[2];
const port = Number(process.argv[3]);
const serverModule = await import(
  pathToFileURL(join(nodeModules, '@hocuspocus/server/dist/hocuspocus-server.esm.js')).href
);
const { Server } = serverModule;
const articleId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';

const server = new Server({
  name: 'native-editor-test-server',
  port,
  debounce: 50,
  maxDebounce: 200,
  async onAuthenticate({ token }) {
    if (!token || token === 'denied') {
      const error = new Error('article-access-revoked');
      error.reason = 'article-access-revoked';
      throw error;
    }
    return { userId: 'user-1' };
  },
  async onStateless({ payload, connection }) {
    if (payload.startsWith('article-checkpoint:')) {
      const value = payload.slice('article-checkpoint:'.length);
      const draft = value.startsWith('draft:');
      const requestId = draft ? value.slice('draft:'.length) : value;
      connection.sendStateless(
        'article-checkpoint:' +
          JSON.stringify({ requestId, revisionId: draft ? null : '22222222-2222-4222-8222-222222222222' }),
      );
      return;
    }
    if (!payload.startsWith('article-history:')) return;
    const command = JSON.parse(payload.slice('article-history:'.length));
    let data = {};
    if (command.action === 'list') {
      data = {
        owner: true,
        canEdit: true,
        articleId,
        publishedRevisionId: null,
        branches: [
          {
            id: articleId,
            room_id: 'room-main',
            name: 'main',
            head_revision_id: 'rev-1',
            review_revision_id: null,
            review_status: 'draft',
            reviewer_id: null,
            editor_id: null,
            reviewer: null,
          },
        ],
        revisions: [
          {
            id: 'rev-1',
            parent_id: null,
            merge_parent_id: null,
            created_at: '2026-01-01T00:00:00Z',
            created_by: 'user-1',
            author_name: 'Author',
            title: 'Draft title',
          },
        ],
      };
    } else if (command.action === 'revision') {
      data = {
        title: 'Draft title',
        content: {
          type: 'doc',
          content: [
            {
              type: 'paragraph',
              attrs: { blockId: 'p1' },
              content: [{ type: 'text', text: 'Hello' }],
            },
          ],
        },
        excerpt: null,
        coverImage: null,
      };
    } else if (command.action === 'fork') {
      data = { roomId: '33333333-3333-4333-8333-333333333333' };
    } else if (command.action === 'preview') {
      const hasResolutions = command.resolutions && Object.keys(command.resolutions).length > 0;
      data = {
        conflicts: hasResolutions ? [] : [{ key: 'title', base: 'Old', main: 'Main', proposal: 'Proposal' }],
        snapshot: {
          title: hasResolutions ? 'Resolved' : 'Main',
          content: {
            type: 'doc',
            content: [
              {
                type: 'paragraph',
                attrs: { blockId: 'p1' },
                content: [{ type: 'text', text: 'Merged body' }],
              },
            ],
          },
          excerpt: null,
          coverImage: null,
        },
        targetId: 'target-1',
        sourceId: 'source-1',
        baseId: 'base-1',
        base: { title: 'Old', content: { type: 'doc', content: [] }, excerpt: null, coverImage: null },
        main: { title: 'Main', content: { type: 'doc', content: [] }, excerpt: null, coverImage: null },
        proposal: { title: 'Proposal', content: { type: 'doc', content: [] }, excerpt: null, coverImage: null },
      };
    } else if (command.action === 'merge') {
      data = { roomId: randomUUID(), revisionId: randomUUID() };
    }
    connection.sendStateless(
      'article-history:' + JSON.stringify({ requestId: command.requestId, data }),
    );
  },
});

await server.listen();
process.stdout.write('READY\n');

process.on('SIGTERM', async () => {
  await server.destroy();
  process.exit(0);
});
