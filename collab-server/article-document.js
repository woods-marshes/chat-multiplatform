import { Extension, getSchema } from '@tiptap/core';
import { TiptapTransformer } from '@hocuspocus/transformer';
import StarterKit from '@tiptap/starter-kit';
import Image from '@tiptap/extension-image';
import { TaskItem, TaskList } from '@tiptap/extension-list';
import TextAlign from '@tiptap/extension-text-align';
import Typography from '@tiptap/extension-typography';
import Highlight from '@tiptap/extension-highlight';
import Subscript from '@tiptap/extension-subscript';
import Superscript from '@tiptap/extension-superscript';
import HorizontalRule from '@tiptap/extension-horizontal-rule';
import { isDeepStrictEqual } from 'node:util';
import * as Y from 'yjs';

export const articleBlockTypes = ['paragraph', 'heading', 'blockquote', 'codeBlock', 'bulletList', 'orderedList', 'taskList', 'image', 'horizontalRule'];

const ArticleBlockIds = Extension.create({
  name: 'articleBlockIds',
  addGlobalAttributes() {
    return [{ types: articleBlockTypes, attributes: { blockId: { default: null } } }];
  },
});

export const schemaExtensions = [
  ArticleBlockIds,
  StarterKit.configure({ horizontalRule: false }),
  HorizontalRule,
  TextAlign.configure({ types: ['heading', 'paragraph'] }),
  TaskList,
  TaskItem.configure({ nested: true }),
  Highlight.configure({ multicolor: true }),
  Image,
  Typography,
  Superscript,
  Subscript,
];

const schema = getSchema(schemaExtensions);

function checkFields(value, type, keys) {
  if (!type || !value || typeof value !== 'object' || Array.isArray(value) ||
      Object.keys(value).some((key) => !keys.includes(key))) {
    throw new Error('Unsupported document field or type');
  }
  if (value.attrs !== undefined) {
    if (value.attrs === null || Array.isArray(value.attrs) || typeof value.attrs !== 'object' ||
        Object.keys(value.attrs).some((key) => !Object.hasOwn(type.attrs, key))) {
      throw new Error('Unsupported document attribute');
    }
  }
}

function safeLink(value) {
  if (typeof value !== 'string') return false;
  try { return ['http:', 'https:', 'mailto:', 'tel:'].includes(new URL(value, 'https://relative.invalid').protocol); }
  catch { return false; }
}

function safeMedia(value) {
  if (typeof value !== 'string') return false;
  if (/^data:image\/(?:png|jpe?g|gif|webp|avif);base64,[a-z0-9+/=]+$/i.test(value)) return true;
  try { return ['http:', 'https:'].includes(new URL(value, 'https://relative.invalid').protocol); }
  catch { return false; }
}

function checkDocumentFields(node) {
  const type = node?.type;
  checkFields(node, typeof type === 'string' && Object.hasOwn(schema.nodes, type) && schema.nodes[type], ['type', 'attrs', 'text', 'marks', 'content']);
  const isText = type === 'text';
  if (isText ? typeof node.text !== 'string' || Object.hasOwn(node, 'content') : Object.hasOwn(node, 'text')) {
    throw new Error('Unexpected text or content');
  }
  if ((Object.hasOwn(node, 'marks') && !Array.isArray(node.marks)) ||
      (Object.hasOwn(node, 'content') && !Array.isArray(node.content))) {
    throw new Error('Expected arrays for marks and content');
  }
  if (node.type === 'image' && !safeMedia(node.attrs?.src)) throw new Error('Unsupported image source');
  for (const mark of node.marks ?? []) {
    const markType = mark?.type;
    if (markType === 'link' && !safeLink(mark.attrs?.href)) throw new Error('Unsupported link destination');
    checkFields(mark, typeof markType === 'string' && Object.hasOwn(schema.marks, markType) && schema.marks[markType], ['type', 'attrs']);
  }
  for (const child of node.content ?? []) checkDocumentFields(child);
}

export function canonicalBody(json) {
  // The blank REST sentinel and an empty collaborative fragment have the same visible body.
  if (json && (isDeepStrictEqual(json, {}) || isDeepStrictEqual(json, { type: 'doc' }) ||
      isDeepStrictEqual(json, { type: 'doc', content: [] }))) {
    return schema.topNodeType.createAndFill().toJSON();
  }
  if (json?.type !== schema.topNodeType.name) throw new Error('Expected a document');
  checkDocumentFields(json);
  const node = schema.nodeFromJSON(json);
  node.check();
  return node.toJSON();
}

function projectLegacyYjs(state) {
  const document = new Y.Doc();
  try {
    const root = document.getXmlFragment('default');
    Y.applyUpdate(document, state);
    if (document.store.pendingStructs || document.store.pendingDs || root._map.size ||
        [...document.share.keys()].some((key) => key !== 'default')) {
      throw new Error('Incomplete or unsupported legacy state');
    }
    return canonicalBody(TiptapTransformer.fromYdoc(document, 'default'));
  } finally {
    document.destroy();
  }
}

export function classifyLegacyDraft(restBody, state) {
  let rest;
  let yjs;
  try {
    rest = canonicalBody(restBody);
  } catch {
    // An unknown field must be preserved, not silently stripped by the transformer.
  }
  if (state === null) return rest ? 'rest_only' : 'invalid_rest';
  try {
    yjs = projectLegacyYjs(state);
  } catch {
    return rest ? 'invalid_yjs' : 'invalid_both';
  }
  if (!rest) return 'invalid_rest';
  return isDeepStrictEqual(rest, yjs) ? 'matching' : 'diverged';
}

export function revisionFromDocument(document) {
  const root = document.getXmlFragment('default');
  const fields = document.getMap('article-metadata');
  if (document.store.pendingStructs || document.store.pendingDs || root._map.size ||
      [...document.share.keys()].some((key) => !['default', 'article-metadata'].includes(key)) || fields._length ||
      [...fields.keys()].some((key) => !['title', 'excerpt', 'coverImage'].includes(key))) {
    throw new Error('Incomplete or unsupported draft state');
  }
  const title = fields.get('title') ?? '';
  const excerpt = fields.get('excerpt') ?? null;
  const coverImage = fields.get('coverImage') ?? null;
  if (typeof title !== 'string' || title.length > 512 ||
      (excerpt !== null && (typeof excerpt !== 'string' || excerpt.length > 2000)) ||
      (coverImage !== null && (typeof coverImage !== 'string' || coverImage.length > 1024))) {
    throw new Error('Unsupported draft metadata');
  }
  const content = canonicalBody(TiptapTransformer.fromYdoc(document, 'default'));
  return { title: title.trim() || 'Untitled', content, excerpt, coverImage };
}

export function validateSnapshot(snapshot) {
  if (typeof snapshot.title !== 'string' || snapshot.title.length > 512 ||
      (snapshot.excerpt != null && (typeof snapshot.excerpt !== 'string' || snapshot.excerpt.length > 2000)) ||
      (snapshot.coverImage != null && (typeof snapshot.coverImage !== 'string' || snapshot.coverImage.length > 1024))) {
    throw new Error('Invalid article metadata');
  }
  const content = canonicalBody(snapshot.content);
  const ids = new Set();
  for (const node of content.content ?? []) {
    const id = node.attrs?.blockId;
    if (id == null) continue;
    if (typeof id !== 'string' || !/^[a-f0-9-]{36}$/.test(id) || ids.has(id)) throw new Error('Invalid block identity');
    ids.add(id);
  }
  return { title: snapshot.title.trim() || 'Untitled', excerpt: snapshot.excerpt ?? null, coverImage: snapshot.coverImage ?? null, content };
}

export function encodeSnapshot(snapshot) {
  const normalized = validateSnapshot(snapshot);
  const doc = TiptapTransformer.toYdoc(normalized.content, 'default', schemaExtensions);
  try {
    const metadata = doc.getMap('article-metadata');
    for (const key of ['title', 'excerpt', 'coverImage']) metadata.set(key, normalized[key]);
    return { state: Buffer.from(Y.encodeStateAsUpdate(doc)), snapshot: normalized };
  } finally {
    doc.destroy();
  }
}
