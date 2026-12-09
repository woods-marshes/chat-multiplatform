import assert from 'node:assert/strict';
import { test } from 'node:test';
import { articleText, reviewStatusLabel } from '../src/article-strings.js';

test('article labels default to Chinese and respect an English host', () => {
  assert.equal(articleText('Article comments'), '全文评论');
  assert.equal(articleText('Save Draft', 'zh-CN'), '保存草稿');
  assert.equal(articleText('Save Draft', 'en-GB'), 'Save Draft');
  assert.equal(articleText('LoadFeed', 'en'), 'Could not load the article feed.');
  assert.equal(reviewStatusLabel('changes_requested'), '需修改');
});
