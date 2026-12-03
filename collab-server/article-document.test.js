import { test } from 'node:test';
import assert from 'node:assert/strict';
import { TiptapTransformer } from '@hocuspocus/transformer';
import * as Y from 'yjs';
import { classifyLegacyDraft, schemaExtensions } from './article-document.js';

const body = (text) => ({ type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'text', text }] }] });

function binary(json) {
  const doc = TiptapTransformer.toYdoc(json, 'default', schemaExtensions);
  try {
    return Buffer.from(Y.encodeStateAsUpdate(doc));
  } finally {
    doc.destroy();
  }
}

test('classification compares visible bodies without rewriting either source', () => {
  const rest = body('你好👩‍💻');
  const state = binary(rest);
  const bytes = Buffer.from(state);
  assert.equal(classifyLegacyDraft(rest, state), 'matching');
  assert.equal(classifyLegacyDraft(body('独立保存的草稿'), state), 'diverged');
  assert.equal(classifyLegacyDraft(rest, null), 'rest_only');
  assert.deepEqual(state, bytes);
});

test('blank bodies and omitted schema defaults do not create false conflicts', () => {
  const blank = new Y.Doc();
  try {
    assert.equal(classifyLegacyDraft({}, Y.encodeStateAsUpdate(blank)), 'matching');
  } finally {
    blank.destroy();
  }
  const formatted = { type: 'doc', content: [{ type: 'paragraph', content: [
    { type: 'text', text: 'bold', marks: [{ type: 'bold' }] },
    { type: 'text', text: ' link', marks: [{ type: 'link', attrs: { href: 'https://example.com/' } }] },
  ] }] };
  assert.equal(classifyLegacyDraft(formatted, binary(formatted)), 'matching');
});

test('invalid or unsupported sources cannot be silently selected', () => {
  const good = body('draft');
  const unknownAttribute = body('draft');
  unknownAttribute.content[0].attrs = { futureBlockId: 'do-not-drop' };
  const unsupported = new Y.Doc();
  try {
    const unknown = new Y.XmlElement('unknownNode');
    unsupported.getXmlFragment('default').insert(0, [unknown]);
    assert.equal(classifyLegacyDraft(good, Y.encodeStateAsUpdate(unsupported)), 'invalid_yjs');
  } finally {
    unsupported.destroy();
  }
  assert.equal(classifyLegacyDraft(unknownAttribute, binary(good)), 'invalid_rest');
  assert.equal(classifyLegacyDraft(unknownAttribute, null), 'invalid_rest');
  assert.equal(classifyLegacyDraft(good, Buffer.from([255])), 'invalid_yjs');
  assert.equal(classifyLegacyDraft(null, Buffer.from([255])), 'invalid_both');
});

test('a legacy root storing map data is not an empty manuscript', () => {
  const doc = new Y.Doc();
  try {
    doc.getMap('default').set('title', 'Preserve me');
    assert.equal(classifyLegacyDraft({}, Y.encodeStateAsUpdate(doc)), 'invalid_yjs');
  } finally {
    doc.destroy();
  }
});

test('an update missing its causal predecessors is not a valid complete legacy state', () => {
  const doc = TiptapTransformer.toYdoc(body('before'), 'default', schemaExtensions);
  try {
    const base = Y.encodeStateVector(doc);
    const text = doc.getXmlFragment('default').get(0).get(0);
    text.insert(6, ' after');
    assert.equal(classifyLegacyDraft(body('before after'), Y.encodeStateAsUpdate(doc, base)), 'invalid_yjs');
  } finally {
    doc.destroy();
  }
});
