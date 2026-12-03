import assert from 'node:assert/strict';
import { test } from 'node:test';
import { mergeArticle, mergeBases } from './article-merge.js';

const block = (blockId, value) => ({ type: 'paragraph', attrs: { blockId }, content: [{ type: 'text', text: value }] });
const article = (...content) => ({ title: 'Article', content: { type: 'doc', content } });

test('independent text edits and moving a modified block can be combined', () => {
  const base = article(block('x', 'AB👩‍💻CD'), block('y', 'end'));
  const main = article(block('y', 'end'), block('x', 'XB👩‍💻CD'));
  const proposal = article(block('x', 'AB👩‍💻CY'), block('y', 'end'));
  const result = mergeArticle(base, main, proposal);
  assert.deepEqual(result.conflicts, []);
  assert.deepEqual(result.snapshot.content, article(block('y', 'end'), block('x', 'XB👩‍💻CY')).content);
});

test('a deleted block and a conflicting edit require an explicit choice', () => {
  const base = article(block('x', 'Old'), block('y', 'Keep'));
  const main = article(block('y', 'Keep'));
  const proposal = article(block('x', 'Edited'), block('y', 'Keep'));
  assert.deepEqual(mergeArticle(base, main, proposal).conflicts.map(c => c.key), ['block:x']);
  const result = mergeArticle(base, main, proposal, { 'block:x': { side: 'proposal' } });
  assert.deepEqual(result.conflicts, []);
  assert.deepEqual(result.snapshot.content, proposal.content);
});

test('independent insertions at the same position do not silently pick an order', () => {
  const base = article(block('a', 'A'), block('b', 'B'));
  const main = article(block('a', 'A'), block('x', 'X'), block('b', 'B'));
  const proposal = article(block('a', 'A'), block('y', 'Y'), block('b', 'B'));
  assert.deepEqual(mergeArticle(base, main, proposal).conflicts.map(c => c.key), ['order:document']);
});

test('merge bases retain incomparable common ancestors', () => {
  const graph = new Map([['root', []], ['a', ['root']], ['b', ['root']], ['c', ['a', 'b']], ['d', ['b', 'a']]]);
  assert.deepEqual(new Set(mergeBases(graph, 'c', 'd')), new Set(['a', 'b']));
});
