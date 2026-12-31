import { TiptapTransformer } from '@hocuspocus/transformer';
import { schemaExtensions } from './article-document.js';
import { uuidPattern } from './article-checkpoint.js';

const legacyUuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function articleDraftRoomName(documentName) {
  const name = documentName.startsWith('draft:') ? documentName.slice(6) : null;
  return name && uuidPattern.test(name) ? name : null;
}

export function reviewRoomName(name) {
  const revision = name.startsWith('review:') ? name.slice(7) : '';
  return uuidPattern.test(revision) ? revision : null;
}

export function accessError(reason = 'article-access-revoked') {
  return Object.assign(new Error(reason), { reason });
}

export async function authenticate(pool, token, documentName, options) {
  try {
    return await verifyAccess(pool, token, documentName, options);
  } catch (error) {
    throw accessError(error.reason === 'article-access-revoked' ? error.reason : 'article-auth-unavailable');
  }
}

export async function verifyAccess(pool, token, documentName, { fetchImpl = fetch, authUrl = process.env.KTOR_AUTH_URL || 'http://localhost:9051/v1/auth/verify' } = {}) {
  const review = reviewRoomName(documentName);
  const draftRoom = articleDraftRoomName(documentName);
  if (!token) throw accessError('article-auth-unavailable');
  if (!review && !draftRoom && !legacyUuidPattern.test(documentName)) throw accessError();
  const response = await fetchImpl(authUrl, {
    headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
    redirect: 'error',
    signal: AbortSignal.timeout(3000),
  });
  // A rejected/expired access token is recoverable by refreshing it; it does not prove that
  // article access itself was revoked (only the permission query below can establish that).
  if (response.status === 401 || response.status === 403) throw accessError('article-auth-unavailable');
  if (!response.ok) throw accessError('article-auth-unavailable');
  const { userId } = await response.json();
  const result = await pool.query(
    review
      ? `SELECT false AS writable FROM article_branches b JOIN articles a ON a.id=b.article_id
         WHERE b.review_revision_id=$1 AND b.reviewer_id=$2 AND a.deleted_at IS NULL`
      : draftRoom
      ? `SELECT true AS writable FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
         WHERE r.id = $1::uuid AND r.retired_at IS NULL AND a.deleted_at IS NULL
         AND (a.author_id = $2::uuid OR EXISTS (SELECT 1 FROM article_branches b WHERE b.room_id=r.id AND b.editor_id=$2::uuid))`
      : `SELECT 1 FROM articles a WHERE a.id = $1::uuid AND a.author_id = $2::uuid AND a.deleted_at IS NULL
         AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)`,
    [review ?? draftRoom ?? documentName, userId],
  );
  if (!result.rowCount) throw accessError();
  return { userId, writable: !review && (!draftRoom || result.rows[0].writable) };
}

export async function loadArticleDocument(pool, documentName) {
  const review = reviewRoomName(documentName);
  if (review) {
    const { rows: [row] } = await pool.query(`
      SELECT r.checkpoint_state FROM article_revisions r JOIN articles a ON a.id = r.article_id
      WHERE r.id = $1 AND a.deleted_at IS NULL`, [review]);
    if (!row?.checkpoint_state) throw new Error('Review snapshot unavailable');
    return row.checkpoint_state;
  }
  const roomId = articleDraftRoomName(documentName);
  if (roomId) {
    const { rows: [room] } = await pool.query(`
      SELECT r.state FROM article_draft_rooms r JOIN articles a ON a.id = r.article_id
      WHERE r.id = $1 AND r.retired_at IS NULL AND a.deleted_at IS NULL`, [roomId]);
    if (!room) throw new Error('Document unavailable');
    return room.state;
  }
  if (!legacyUuidPattern.test(documentName)) {
    console.warn(`[onLoadDocument] Invalid UUID room name: "${documentName}". Skipping DB fetch.`);
    return null;
  }
  let result;
  try {
    result = await pool.query(`
      SELECT y.state, a.content FROM articles a LEFT JOIN yjs_documents y ON y.article_id = a.id
      WHERE a.id = $1::uuid AND a.deleted_at IS NULL
        AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)`, [documentName]);
  } catch (e) {
    console.error('[onLoadDocument] Database query failed');
    throw new Error('Document unavailable', { cause: e });
  }
  const article = result.rows[0];
  if (!article) throw new Error('Document unavailable');
  if (article.state) return article.state;
  const contentJson = article.content;
  if (contentJson && Object.keys(contentJson).length > 0) {
    return TiptapTransformer.toYdoc(contentJson, 'default', schemaExtensions);
  }
  return null;
}

export async function storeLegacyDocument(pool, documentName, state) {
  const result = await pool.query(
    `INSERT INTO yjs_documents (article_id, state, updated_at)
     SELECT a.id, $2, NOW() FROM articles a WHERE a.id = $1::uuid AND a.deleted_at IS NULL
       AND NOT EXISTS (SELECT 1 FROM article_draft_rooms r WHERE r.article_id = a.id)
     ON CONFLICT (article_id) DO UPDATE SET state = $2, updated_at = NOW()`,
    [documentName, state],
  );
  return result.rowCount ?? 0;
}
