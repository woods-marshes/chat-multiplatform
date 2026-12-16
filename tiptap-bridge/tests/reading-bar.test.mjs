import test from 'node:test';
import assert from 'node:assert/strict';
import { readingBarVisible as next } from '../src/reading-bar.js';

test('downward reading hides the bar; scrolling up or reaching the end shows it', () => {
  assert.equal(next(undefined, 0, 0, false), true);
  assert.equal(next(true, 0, 120, false), false);
  assert.equal(next(false, 120, 80, false), true);
  assert.equal(next(false, 120, 118, false), false);
  assert.equal(next(false, 80, 300, true), true);
  assert.equal(next(undefined, 0, 0, true), true);
});
