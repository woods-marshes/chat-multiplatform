// Visual walkthrough: registers, creates a space, edits the directory and captures screenshots.
// Temporary helper for manual UI review; not part of the committed test suite.
import { chromium } from 'playwright';
import { mkdir } from 'node:fs/promises';

const BASE = process.env.SMOKE_BASE_URL ?? 'http://127.0.0.1:9051';
const OUT = process.env.SHOTS_DIR ?? '.';
const suffix = Math.random().toString(36).slice(2, 8);
const pageErrors = [];
const consoleErrors = [];

await mkdir(OUT, { recursive: true });
// The Playwright build in this workspace expects a newer browser revision than the one already
// installed, so drive the installed Chromium directly instead of downloading another copy.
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

  await page.goto(`${BASE}/#/login`, { waitUntil: 'domcontentloaded' });
  await page.locator('.auth-card').waitFor({ timeout: 20000 });
  if (await page.locator('.auth-input').count() < 3) {
    await page.locator('p.auth-toggle a').click();
  }
  await shot('00-register');
  await page.locator('.auth-input').nth(0).fill(`walk-${suffix}`);
  await page.locator('input[type=email]').fill(`walk-${suffix}@test.local`);
  await page.locator('input[type=password]').fill('walk-password-123');
  await Promise.all([
    page.waitForResponse(r => r.url().includes('/v1/auth/register'), { timeout: 20000 }),
    page.locator('button.auth-submit').click(),
  ]);

  await page.goto(`${BASE}/#/spaces`, { waitUntil: 'domcontentloaded' });
  await page.locator('.space-inline-form').first().locator('input').waitFor({ timeout: 20000 });
  await page.waitForTimeout(800);
  await shot('01-spaces-home');

  const createForm = page.locator('.space-inline-form').first();
  await createForm.locator('input').fill(`Walkthrough ${suffix}`);
  await createForm.locator('button').click();
  await page.waitForFunction(() => /^#\/spaces\/[0-9a-f-]{36}\/manage$/.test(window.location.hash), null, { timeout: 20000 });
  await page.locator('.space-pipeline').waitFor({ timeout: 20000 });
  await page.waitForTimeout(500);
  await shot('02-workspace-draft');

  const directory = page.locator('.space-collection').first();
  await directory.locator('.space-inline-form').nth(0).locator('button').nth(0).click();
  const editor = page.locator('.space-entry-editor');
  await editor.waitFor({ timeout: 20000 });
  await shot('03-entry-editor');
  await editor.locator('input').first().fill('Part one');
  await editor.locator('button').first().click();
  await page.locator('.space-directory-entry').first().waitFor({ timeout: 20000 });
  await page.locator('.space-badge.is-emphasis').first().waitFor({ timeout: 20000 });
  await page.waitForTimeout(300);
  await shot('04-unsaved-badge');

  await directory.locator('.space-inline-form').nth(1).locator('button').nth(0).click();
  await page.locator('.space-badge.is-emphasis').first().waitFor({ state: 'detached', timeout: 20000 });
  await page.waitForTimeout(300);
  await shot('05-saved');

  // Narrow viewport: the rebuilt layout must not overflow horizontally.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  console.log(`narrow horizontal overflow: ${overflow}px`);
  await shot('06-workspace-narrow');

  const hash = await page.evaluate(() => window.location.hash);
  const spaceId = hash.split('/')[2];
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto(`${BASE}/#/spaces/${spaceId}`, { waitUntil: 'domcontentloaded' });
  await page.waitForTimeout(1500);
  await shot('07-reader-unreleased');

  console.log(`page errors: ${pageErrors.length}`);
  for (const e of pageErrors) console.log(`  pageerror: ${e}`);
  console.log(`console errors: ${consoleErrors.length}`);
  for (const e of consoleErrors.slice(0, 10)) console.log(`  console: ${e}`);
  console.log('WALKTHROUGH DONE');
} catch (error) {
  console.error(`WALKTHROUGH FAIL: ${error.message}`);
  for (const e of pageErrors) console.error(`  pageerror: ${e}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
