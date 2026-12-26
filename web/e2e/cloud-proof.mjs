// Temporary check: prove the draft lives on the server, not only in local recovery.
// A second, clean browser context has no local storage, so anything it shows came from the server.
import { chromium } from 'playwright';
import { mkdir } from 'node:fs/promises';

const BASE = process.env.SMOKE_BASE_URL ?? 'http://127.0.0.1:9051';
const OUT = process.env.SHOTS_DIR ?? '.';
const suffix = Math.random().toString(36).slice(2, 8);
const username = `proof-${suffix}`;
const password = 'proof-password-123';
const marker = `server-side-marker-${suffix}`;
const pageErrors = [];

await mkdir(OUT, { recursive: true });
const executablePath = process.env.CHROMIUM_PATH;
const browser = await chromium.launch(executablePath ? { executablePath } : {});

async function signIn(page, register) {
  await page.goto(`${BASE}/#/login`, { waitUntil: 'domcontentloaded' });
  await page.locator('.auth-card').waitFor({ timeout: 20000 });
  const inputs = page.locator('.auth-input');
  if (register && await inputs.count() < 3) await page.locator('p.auth-toggle a').click();
  await inputs.nth(0).fill(username);
  await page.locator('input[type=email]').fill(`${username}@test.local`);
  await page.locator('input[type=password]').fill(password);
  await Promise.all([
    page.waitForResponse(r => r.url().includes(register ? '/v1/auth/register' : '/v1/auth/login'), { timeout: 20000 }),
    page.locator('button.auth-submit').click(),
  ]);
}

try {
  // Context A: create the article and type into it.
  const contextA = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const pageA = await contextA.newPage();
  pageA.on('pageerror', e => pageErrors.push(`A: ${e}`));
  await signIn(pageA, true);

  const createdPromise = pageA.waitForResponse(r => r.url().includes('/v1/articles/create-blank'), { timeout: 30000 });
  await pageA.goto(`${BASE}/#/articles/new`, { waitUntil: 'domcontentloaded' });
  const created = await createdPromise;
  const articleId = (await created.json()).id;
  console.log(`article id: ${articleId}`);

  await pageA.waitForSelector('.ProseMirror', { timeout: 30000 });
  await pageA.waitForTimeout(2000);
  await pageA.locator('.ProseMirror').click();
  await pageA.keyboard.type(marker, { delay: 20 });
  await pageA.waitForTimeout(15000);
  const statusA = await pageA.locator('.editor-page').innerText();
  console.log(`--- context A status ---\n${statusA.split('\n').filter(Boolean).slice(0, 6).join(' | ')}`);
  await pageA.screenshot({ path: `${OUT}/20-context-a.png`, fullPage: true });

  // Context B: clean storage, same account. Anything visible here came from the server.
  const contextB = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const pageB = await contextB.newPage();
  pageB.on('pageerror', e => pageErrors.push(`B: ${e}`));
  await signIn(pageB, false);
  await pageB.goto(`${BASE}/#/articles/${articleId}/edit`, { waitUntil: 'domcontentloaded' });
  await pageB.waitForSelector('.ProseMirror', { timeout: 30000 });
  await pageB.waitForTimeout(6000);
  const contentB = await pageB.locator('.ProseMirror').innerText();
  console.log(`marker visible in clean context: ${contentB.includes(marker)}`);
  console.log(`--- context B content ---\n${contentB.slice(0, 300)}`);
  const statusB = await pageB.locator('.editor-page').innerText();
  console.log(`--- context B status ---\n${statusB.split('\n').filter(Boolean).slice(0, 6).join(' | ')}`);
  await pageB.screenshot({ path: `${OUT}/21-context-b-clean.png`, fullPage: true });

  // Save a version from the clean context and report what the UI says afterwards.
  const saveVersion = pageB.getByRole('button', { name: /保存版本|Save version/ });
  if (await saveVersion.count() > 0) {
    await saveVersion.first().click();
    await pageB.waitForTimeout(6000);
    console.log(`--- after save version ---\n${(await pageB.locator('.editor-page').innerText()).split('\n').filter(Boolean).slice(0, 8).join(' | ')}`);
    await pageB.screenshot({ path: `${OUT}/22-after-save-version.png`, fullPage: true });
  }

  console.log(`page errors: ${pageErrors.length}`);
  for (const e of pageErrors) console.log(`  pageerror: ${e}`);
  console.log(`ARTICLE_ID=${articleId}`);
  console.log('CLOUD PROOF DONE');
} catch (error) {
  console.error(`CLOUD PROOF FAIL: ${error.message}`);
  for (const e of pageErrors) console.error(`  pageerror: ${e}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
