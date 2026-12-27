import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { articleText, reviewStatusLabel } from '../src/article-strings.js';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const repoRoot = path.resolve(root, '..');
const stringsFile = path.join(root, 'src', 'article-strings.js');
const source = fs.readFileSync(stringsFile, 'utf8');

function tableEntries(body) {
  const pattern = /"((?:[^"\\]|\\.)*)"\s*:\s*"((?:[^"\\]|\\.)*)"/g;
  return [...body.matchAll(pattern)].map((match) => [
    JSON.parse(`"${match[1]}"`),
    JSON.parse(`"${match[2]}"`),
  ]);
}

function tableBody(name) {
  const start = source.indexOf(`const ${name} = {`);
  assert.notEqual(start, -1, `missing ${name} table`);
  const end = source.indexOf('\n};', start);
  assert.notEqual(end, -1, `unterminated ${name} table`);
  return source.slice(start, end);
}

function walk(directory, extensions) {
  const files = [];
  for (const entry of fs.readdirSync(directory)) {
    const full = path.join(directory, entry);
    const stat = fs.statSync(full);
    if (stat.isDirectory()) files.push(...walk(full, extensions));
    else if (extensions.some((extension) => full.endsWith(extension))) files.push(full);
  }
  return files;
}

function literalKeys(text) {
  const keys = [];
  for (const match of text.matchAll(/articleText\(\s*"((?:[^"\\]|\\.)*)"/g)) {
    keys.push(JSON.parse(`"${match[1]}"`));
  }
  for (const match of text.matchAll(/articleText\(\s*'((?:[^'\\]|\\.)*)'/g)) {
    keys.push(match[1].replace(/\\'/g, "'"));
  }
  return keys;
}

const zh = tableEntries(tableBody('zh'));
const en = tableEntries(tableBody('en'));
const zhMap = new Map(zh);
const enKeys = en.map(([key]) => key);

test('article labels default to Chinese and respect an English host', () => {
  assert.equal(articleText('Article comments'), '全文评论');
  assert.equal(articleText('Save Draft', 'zh-CN'), '保存草稿');
  assert.equal(articleText('Save Draft', 'en-GB'), 'Save Draft');
  assert.equal(articleText('LoadFeed', 'en'), 'Could not load the article feed.');
  assert.equal(reviewStatusLabel('changes_requested'), '需修改');
  assert.equal(articleText('Proposal progress'), '提案进度');
  assert.equal(articleText('By author · {author}').replace('{author}', 'Lin'), '作者 · Lin');
  assert.equal(articleText('{people} highlighted “{quote}”', 'zh-CN').replace('{people}', 'A、B').replace('{quote}', '文本'), 'A、B 画了「文本」');
  assert.equal(articleText('List separator', 'en'), ', ');
});

test('the zh table has unique keys with non-empty values and covers required keys', () => {
  const counts = new Map();
  for (const [key, value] of zh) {
    counts.set(key, (counts.get(key) ?? 0) + 1);
    assert.ok(value.length > 0, `empty zh value for ${key}`);
  }
  const duplicates = [...counts].filter(([, count]) => count > 1).map(([key]) => key);
  assert.deepEqual(duplicates, []);
  assert.equal(zhMap.get('Proposal progress'), '提案进度');
  assert.equal(zhMap.get('Close'), '关闭');
  assert.equal(zhMap.get('Login'), '登录');
  assert.equal(zhMap.get('By author · {author}'), '作者 · {author}');
  assert.equal(zhMap.get('Numbering enabled'), '恢复自动编号');
  assert.equal(zhMap.get('Numbering disabled'), '取消自动编号');
});

test('every English overlay key exists in zh and every literal articleText key is translated', () => {
  assert.deepEqual(enKeys.filter((key) => !zhMap.has(key)), []);

  const missing = [];
  const references = [];
  for (const file of walk(path.join(root, 'src'), ['.js', '.jsx', '.ts', '.tsx'])) {
    if (file === stringsFile) continue;
    references.push(...literalKeys(fs.readFileSync(file, 'utf8')));
  }
  const webKotlin = path.join(repoRoot, 'web', 'src', 'jsMain', 'kotlin');
  if (fs.existsSync(webKotlin)) {
    for (const file of walk(webKotlin, ['.kt'])) {
      references.push(...literalKeys(fs.readFileSync(file, 'utf8')));
    }
  }
  for (const key of references) {
    if (!zhMap.has(key)) missing.push(key);
  }
  assert.deepEqual([...new Set(missing)], []);
});
