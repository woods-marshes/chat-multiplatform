import test from 'node:test';
import assert from 'node:assert/strict';
import { changedBlocks, textChanges } from '../src/article-version-diff.js';

const block = (id, text, type = 'paragraph') => ({ type, attrs: { blockId: id }, text });
const doc = (...content) => ({ content: { content } });
const diff = (a, b) => changedBlocks(a, b, n => n.text);

test('Chinese sentences preserve context and isolate replacements without splitting emojis', () => {
  assert.deepEqual(textChanges('欢迎来到🌄，今天读旧稿。', '欢迎来到🌄，今天读新稿。'), [
    { kind: 'same', text: '欢迎来到🌄，今天读' }, { kind: 'removed', text: '旧' },
    { kind: 'added', text: '新' }, { kind: 'same', text: '稿。' },
  ]);
  assert.equal(textChanges('👍🏽', '👍🏻').length, 2);
});

test('inserting a paragraph does not recolor existing paragraphs or mark them as moved', () => {
  const a = block('a', '甲'), b = block('b', '乙'), c = block('c', '丙');
  const rows = diff(doc(a, b), doc(a, c, b));
  assert.deepEqual(rows.map(r => [r.before?.text, r.after.text, r.moved]), [[undefined, '丙', false]]);
});

test('structural changes and actual reordering are distinguishable from text edits', () => {
  const a = block('a', '甲'), b = block('b', '乙');
  assert.deepEqual(diff(doc(a, b), doc(b, block('a', '甲', 'heading'))).map(r => [r.moved, r.format]), [[true, false], [true, true]]);
  assert.deepEqual(diff(doc(a), doc(a)), []);
});

test('oversized comparisons keep common edges and reconstruct both versions', () => {
  const a = '前' + '旧'.repeat(501) + '尾', b = '前' + '新'.repeat(501) + '尾';
  const runs = textChanges(a, b);
  assert.equal(runs.filter(r => r.kind !== 'added').map(r => r.text).join(''), a);
  assert.equal(runs.filter(r => r.kind !== 'removed').map(r => r.text).join(''), b);
});
