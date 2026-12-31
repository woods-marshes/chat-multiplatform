// Browser smoke test for the web client.
//
// This script starts nothing: CI builds the Ktor fat jar (which embeds the web bundle under
// `static`) and runs it, so the SPA and the API share one origin. The flow covers the screens
// that were rebuilt from scratch — the spaces home and its create-book prompt, the workspace
// directory with its new-volume prompt, the unsaved-changes badge, saving, and the publish
// stack — and fails on any uncaught page error.
//
// Selectors are structural (classes, input types, DOM order) because every label is localised.
import { chromium } from 'playwright';
import { mkdir, writeFile } from 'node:fs/promises';

const BASE = process.env.SMOKE_BASE_URL ?? 'http://127.0.0.1:9051';
const ARTIFACTS = process.env.SMOKE_ARTIFACTS ?? '.';
const suffix = Math.random().toString(36).slice(2, 8);

const pageErrors = [];
const consoleErrors = [];
const resourceFailures = [];

function check(condition, message) {
  if (!condition) throw new Error(message);
}

// Local runs may need to drive an already installed Chromium when the bundled revision is
// missing; CI never sets this and keeps the default download.
const executablePath = process.env.CHROMIUM_PATH;
const browser = await chromium.launch(executablePath ? { executablePath } : {});
try {
  const context = await browser.newContext();
  const page = await context.newPage();
  page.on('pageerror', error => pageErrors.push(String(error)));
  page.on('console', message => {
    if (message.type() !== 'error') return;
    const text = message.text();
    // A missing favicon and other resource 404s are noise here; the API contract has its own tests.
    if (text.includes('favicon') || text.includes('Failed to load resource')) {
      resourceFailures.push(text);
      return;
    }
    consoleErrors.push(text);
  });

  // 1. Register a fresh account through the real form.
  await page.goto(`${BASE}/#/login`, { waitUntil: 'domcontentloaded' });
  await page.locator('.auth-card').waitFor({ timeout: 20000 });
  if (await page.locator('.auth-input').count() < 3) {
    await page.locator('p.auth-toggle a').click();
  }
  await page.locator('.auth-input').nth(0).fill(`smoke-${suffix}`);
  await page.locator('input[type=email]').fill(`smoke-${suffix}@test.local`);
  await page.locator('input[type=password]').fill('smoke-password-123');
  const [registered] = await Promise.all([
    page.waitForResponse(response => response.url().includes('/v1/auth/register'), { timeout: 20000 }),
    page.locator('button.auth-submit').click(),
  ]);
  check(registered.ok(), `register returned ${registered.status()}`);
  // Wait for the auth page's own post-register navigation before changing routes,
  // otherwise its pending navigate can overwrite the hash while the form is filled.
  await page.waitForFunction(
    () => window.location.hash === '' || window.location.hash === '#/',
    null,
    { timeout: 20000 },
  );

  // 2. Create a book from the spaces home's empty-state action and modal prompt.
  await page.goto(`${BASE}/#/spaces`, { waitUntil: 'domcontentloaded' });
  const createBook = page.locator('.space-empty .btn-primary');
  await createBook.waitFor({ timeout: 20000 });
  await createBook.click();
  const createDialog = page.locator('.space-modal');
  await createDialog.waitFor({ timeout: 20000 });
  const bookTitle = `Smoke ${suffix}`;
  await createDialog.locator('.space-input').fill(bookTitle);
  await createDialog.locator('.space-modal-actions .btn-primary').click();
  await page.waitForFunction(
    () => /^#\/spaces\/[0-9a-f-]{36}\/manage$/.test(window.location.hash),
    null,
    { timeout: 20000 },
  );

  // 3. The rebuilt workspace must render its header and four owner tabs with no error banner.
  await page.locator('.space-workspace-header').waitFor({ timeout: 20000 });
  await page.waitForFunction(
    expected => document.querySelector('.space-workspace-header h1')?.textContent?.trim() === expected,
    bookTitle,
    { timeout: 20000 },
  );
  check(await page.locator('.space-tabs .space-tab').count() === 4, 'owner workspace must show four tabs');
  check(await page.locator('.space-toolbar').count() === 1, 'directory toolbar must render');
  check(await page.locator('.space-notice.is-error').count() === 0, 'workspace must not render an error');

  // 4. Add a volume through the toolbar prompt; the unsaved-changes badge must appear.
  await page.locator('.space-toolbar-actions button').last().click();
  const volumeDialog = page.locator('.space-modal');
  await volumeDialog.waitFor({ timeout: 20000 });
  await volumeDialog.locator('.space-input').fill('Part one');
  await volumeDialog.locator('.space-modal-actions .btn-primary').click();
  const volumeRow = page.locator('.space-entry-row.space-volume-row');
  await volumeRow.first().waitFor({ timeout: 20000 });
  check(await volumeRow.count() === 1, 'the new volume must appear in the directory');
  check((await volumeRow.first().innerText()).includes('Part one'), 'the new volume must keep its label');
  await page.locator('.space-toolbar .space-badge.is-warning').waitFor({ timeout: 20000 });

  // 5. Save the directory; the unsaved badge must clear while the volume stays.
  await page.locator('.space-toolbar-actions button').first().click();
  await page.locator('.space-toolbar .space-badge.is-warning').waitFor({ state: 'detached', timeout: 20000 });
  check(await volumeRow.count() === 1, 'the saved volume must stay in the directory');

  // 6. The publish tab must render the rebuilt publish stack from the saved book data.
  await page.locator('.space-tabs .space-tab').nth(2).click();
  await page.locator('.space-publish-stack').waitFor({ timeout: 20000 });
  check(await page.locator('.space-publish-stack .space-card').count() >= 2, 'publish stack must render its cards');
  check(await page.locator('.space-book-info-form .space-input').inputValue() === bookTitle, 'publish tab must keep the book title');
  check(await page.locator('.space-notice.is-error').count() === 0, 'publish tab must not render an error');

  check(pageErrors.length === 0, `uncaught page errors: ${pageErrors.join(' | ')}`);
  check(consoleErrors.length === 0, `console errors: ${consoleErrors.join(' | ')}`);
  console.log(`SMOKE PASS (space ${suffix})`);
  if (resourceFailures.length > 0) {
    console.log(`note: ${resourceFailures.length} resource load failures (not fatal)`);
  }
} catch (error) {
  console.error(`SMOKE FAIL: ${error.message}`);
  if (pageErrors.length > 0) console.error(`page errors: ${pageErrors.join(' | ')}`);
  if (consoleErrors.length > 0) console.error(`console errors: ${consoleErrors.join(' | ')}`);
  try {
    const page = browser.contexts()[0]?.pages()[0];
    if (page) {
      await mkdir(ARTIFACTS, { recursive: true });
      await page.screenshot({ path: `${ARTIFACTS}/smoke-failure.png`, fullPage: true });
      await writeFile(`${ARTIFACTS}/smoke-failure.html`, await page.content());
      console.error(`diagnostics written to ${ARTIFACTS}`);
    }
  } catch {
    // Diagnostics are best effort; the failure message above is the signal.
  }
  process.exitCode = 1;
} finally {
  await browser.close();
}
