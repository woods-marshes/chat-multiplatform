import { pathToFileURL } from 'node:url';
import pg from 'pg';
import { classifyLegacyDraft } from './article-document.js';

const SELECT_SOURCE = `
  SELECT a.id, a.content, y.state
  FROM articles a LEFT JOIN yjs_documents y ON y.article_id = a.id
  WHERE a.deleted_at IS NULL AND ($1::uuid IS NULL OR a.id > $1)
  ORDER BY a.id LIMIT 100`;

const INSERT_CANDIDATE = `
  INSERT INTO article_draft_migration_candidates (article_id, source_status, legacy_rest, legacy_yjs)
  SELECT a.id, $2, jsonb_build_object('title', a.title, 'content', a.content, 'excerpt', a.excerpt, 'coverImage', a.cover_image), y.state
  FROM articles a LEFT JOIN yjs_documents y ON y.article_id = a.id WHERE a.id = $1 AND a.deleted_at IS NULL
  ON CONFLICT (article_id) DO NOTHING`;

export async function inventoryArticleDrafts(pool, { preserve = false } = {}) {
  const db = await pool.connect();
  const counts = { scanned: 0, preserved: 0, alreadyPreserved: 0, byStatus: {} };
  try {
    await db.query(preserve ? 'BEGIN ISOLATION LEVEL REPEATABLE READ' : 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY');
    if (preserve) {
      // Do not silently snapshot one half of a pair while either legacy writer is active.
      await db.query('LOCK TABLE articles, yjs_documents IN SHARE MODE NOWAIT');
      await db.query('LOCK TABLE article_draft_migration_candidates IN SHARE ROW EXCLUSIVE MODE NOWAIT');
    }
    let cursor = null;
    while (true) {
      const { rows } = await db.query(SELECT_SOURCE, [cursor]);
      if (!rows.length) break;
      for (const row of rows) {
        const status = classifyLegacyDraft(row.content, row.state);
        counts.scanned++;
        counts.byStatus[status] = (counts.byStatus[status] ?? 0) + 1;
        if (preserve) {
          const result = await db.query(INSERT_CANDIDATE, [row.id, status]);
          if (result.rowCount) counts.preserved++;
          else {
            // Unchanged retries are idempotent; a resumed legacy writer requires explicit intervention.
            const match = await db.query(`
              SELECT 1 FROM article_draft_migration_candidates c
              JOIN articles a ON a.id = c.article_id
              LEFT JOIN yjs_documents y ON y.article_id = a.id
              WHERE a.id = $1 AND a.deleted_at IS NULL
                AND c.legacy_rest = jsonb_build_object('title', a.title, 'content', a.content, 'excerpt', a.excerpt, 'coverImage', a.cover_image)
                AND c.legacy_yjs IS NOT DISTINCT FROM y.state`, [row.id]);
            if (!match.rowCount) throw new Error('Legacy draft changed after it was preserved');
            counts.alreadyPreserved++;
          }
        }
      }
      cursor = rows.at(-1).id;
    }
    await db.query('COMMIT');
    return counts;
  } catch (e) {
    await db.query('ROLLBACK');
    throw e;
  } finally {
    db.release();
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const args = process.argv.slice(2);
  const preserve = args[0] === '--preserve' && args[1] === '--legacy-writers-stopped' && args.length === 2;
  if (!process.env.DATABASE_URL || (args.length && !preserve)) {
    console.error('Set DATABASE_URL. The default is read-only; preservation requires --preserve --legacy-writers-stopped.');
    process.exitCode = 1;
  } else {
    const pool = new pg.Pool({ connectionString: process.env.DATABASE_URL, connectionTimeoutMillis: 5000 });
    try {
      console.log(JSON.stringify(await inventoryArticleDrafts(pool, { preserve })));
    } catch (e) {
      console.error(e.message === 'Legacy draft changed after it was preserved' ? e.message :
        `Draft inventory failed${e.code ? ` (${e.code})` : ''}. No partial preservation was committed.`);
      process.exitCode = 1;
    } finally {
      await pool.end();
    }
  }
}
