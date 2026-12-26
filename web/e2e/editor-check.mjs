// Temporary check for the collaborative editor: does the cloud draft actually persist?
import { chromium } from 'playwright';
import { mkdir } from 'node:fs/promises';

const BASE = process.env.SMOKE_BASE_URL ?? 'http://127.0.0.1:9051';
const OUT = process.env.SHOTS_DIR ?? '.';
const suffix = Math.random().toString(36).slice(2, 8);
const pageErrors = [];
const consoleErrors = [];

await mkdir(OUT, { recursive: true });
const executablePath = process.env.CHROMIUM_PATH;
const browser = await chromium.launch(executablePath ? { executablePath } : {});
try {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const page = await context.newPage();
  page.on('pageerror', e => pageErrors.push(String(e)));
  page.on('console', m => {
    if (m.type() === 'error' && !m.text().includes('favicon')) consoleErrors.push(m.text());
  });
  const shot = async name => {
    await page.screenshot({ path: `${OUT}/${name}.png`, fullPage: true });
    console.log(`shot: ${name}`);
  };

  // Register.
  await page.goto(`${BASE}/#/login`, { waitUntil: 'domcontentloaded' });
  await page.locator('.auth-card').waitFor({ timeout: 20000 });
  if (await page.locator('.auth-input').count() < 3) await page.locator('p.auth-toggle a').click();
  await page.locator('.auth-input').nth(0).fill(`editor-${suffix}`);
  await page.locator('input[type=email]').fill(`editor-${suffix}@test.local`);
  await page.locator('input[type=password]').fill('editor-password-123');
  await Promise.all([
    page.waitForResponse(r => r.url().includes('/v1/auth/register'), { timeout: 20000 }),
    page.locator('button.auth-submit').click(),
  ]);

  // Create a blank article and capture its id from the API response.
  const createdPromise = page.waitForResponse(r => r.url().includes('/v1/articles/create-blank'), { timeout: 30000 });
  await page.goto(`${BASE}/#/articles/new`, { waitUntil: 'domcontentloaded' });
  const created = await createdPromise;
  const createdBody = await created.json().catch(() => null);
  console.log(`create-blank status=${created.status()} body=${JSON.stringify(createdBody).slice(0, 200)}`);

  await page.waitForSelector('.ProseMirror', { timeout: 30000 });
  await page.waitForTimeout(3000);
  await shot('10-editor-empty');
  console.log(`--- status before typing ---\n${(await page.locator('.editor-page').innerText()).slice(0, 400)}`);

  const marker = `cloud-draft-check-${suffix}`;
  await page.locator('.ProseMirror').click();
  await page.keyboard.type(marker, { delay: 20 });

  // The provider debounces 2s and forces a flush at 10s; give it room.
  await page.waitForTimeout(15000);
  await shot('11-editor-after-typing');
  console.log(`--- status after typing ---\n${(await page.locator('.editor-page').innerText()).slice(0, 400)}`);

  // A reload proves the text came back from the server, not from local recovery.
  await page.reload({ waitUntil: 'domcontentloaded' });
  await page.waitForSelector('.ProseMirror', { timeout: 30000 });
  await page.waitForTimeout(4000);
  const afterReload = await page.locator('.ProseMirror').innerText();
  console.log(`marker present after reload: ${afterReload.includes(marker)}`);
  console.log(`--- editor content after reload ---\n${afterReload.slice(0, 300)}`);
  await shot('12-editor-after-reload');

  // Save a version through the real button.
  const saveVersion = page.getByRole('button', { name: /保存版本|Save version/ });
  if (await saveVersion.count() > 0) {
    const revisionPromise = page.waitForResponse(r => /checkpoint|revision|publish/.test(r.url()), { timeout: 30000 }).catch(() => null);
    await saveVersion.first().click();
    const revision = await revisionPromise;
    console.log(`save version response: ${revision ? `${revision.status()} ${revision.url()}` : 'no matching response'}`);
    await page.waitForTimeout(4000);
    await shot('13-after-save-version');
    console.log(`--- status after saving a version ---\n${(await page.locator('.editor-page').innerText()).slice(0, 400)}`);
  } else {
    console.log('no "Save version" button found');
    await shot('13-no-save-button');
  }

  console.log(`page errors: ${pageErrors.length}`);
  for (const e of pageErrors) console.log(`  pageerror: ${e}`);
  console.log(`console errors: ${consoleErrors.length}`);
  for (const e of consoleErrors.slice(0, 10)) console.log(`  console: ${e}`);
  console.log('EDITOR CHECK DONE');
} catch (error) {
  console.error(`EDITOR CHECK FAIL: ${error.message}`);
  for (const e of pageErrors) console.error(`  pageerror: ${e}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
