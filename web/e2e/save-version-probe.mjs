// Temporary probe: what happens on the wire when "Save version" is clicked?
import { chromium } from 'playwright';
import { mkdir } from 'node:fs/promises';

const BASE = process.env.SMOKE_BASE_URL ?? 'http://127.0.0.1:9051';
const OUT = process.env.SHOTS_DIR ?? '.';
const suffix = Math.random().toString(36).slice(2, 8);
const pageErrors = [];

await mkdir(OUT, { recursive: true });
const executablePath = process.env.CHROMIUM_PATH;
const browser = await chromium.launch(executablePath ? { executablePath } : {});
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await context.newPage();
  page.on('pageerror', e => pageErrors.push(String(e)));

  const frames = [];
  page.on('websocket', ws => {
    console.log(`ws open: ${ws.url()}`);
    ws.on('framesent', f => frames.push({ dir: 'sent', len: f.payload.length, payload: f.payload }));
    ws.on('framereceived', f => frames.push({ dir: 'recv', len: f.payload.length, payload: f.payload }));
    ws.on('close', () => console.log('ws closed'));
  });

  await page.goto(`${BASE}/#/login`, { waitUntil: 'domcontentloaded' });
  await page.locator('.auth-card').waitFor({ timeout: 20000 });
  if (await page.locator('.auth-input').count() < 3) await page.locator('p.auth-toggle a').click();
  await page.locator('.auth-input').nth(0).fill(`probe-${suffix}`);
  await page.locator('input[type=email]').fill(`probe-${suffix}@test.local`);
  await page.locator('input[type=password]').fill('probe-password-123');
  await Promise.all([
    page.waitForResponse(r => r.url().includes('/v1/auth/register'), { timeout: 20000 }),
    page.locator('button.auth-submit').click(),
  ]);

  const createdPromise = page.waitForResponse(r => r.url().includes('/v1/articles/create-blank'), { timeout: 30000 });
  await page.goto(`${BASE}/#/articles/new`, { waitUntil: 'domcontentloaded' });
  const created = await createdPromise;
  const articleId = (await created.json()).id;
  console.log(`article id: ${articleId}`);

  await page.waitForSelector('.ProseMirror', { timeout: 30000 });
  await page.waitForTimeout(2500);
  await page.locator('.ProseMirror').click();
  await page.keyboard.type(`probe-${suffix}`, { delay: 20 });
  await page.waitForTimeout(8000);

  const saveButton = page.locator('.editor-actions button', { hasText: /保存版本|Save version/ });
  console.log(`save button count: ${await saveButton.count()}`);
  console.log(`save button disabled before click: ${await saveButton.first().isDisabled()}`);
  const before = frames.length;
  await saveButton.first().click();
  await page.waitForTimeout(6000);

  const after = frames.slice(before);
  console.log(`frames after click: ${after.length}`);
  for (const f of after.slice(0, 12)) {
    const text = f.payload.toString('utf8').replace(/[^\x20-\x7E]/g, '.');
    console.log(`  ${f.dir} len=${f.len} ${text.slice(0, 160)}`);
  }

  const errorParagraph = await page.locator('.editor-page > p').allInnerTexts();
  console.log(`page paragraphs: ${JSON.stringify(errorParagraph).slice(0, 300)}`);
  console.log(`save button disabled after click: ${await saveButton.first().isDisabled()}`);
  console.log(`hash after click: ${await page.evaluate(() => window.location.hash)}`);
  await page.screenshot({ path: `${OUT}/30-after-save-version.png`, fullPage: true });

  console.log(`page errors: ${pageErrors.length}`);
  for (const e of pageErrors) console.log(`  pageerror: ${e}`);
  console.log(`ARTICLE_ID=${articleId}`);
  console.log('PROBE DONE');
} catch (error) {
  console.error(`PROBE FAIL: ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
