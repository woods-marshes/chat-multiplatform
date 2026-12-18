import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  articleImageErrorKey,
  articleImageErrorKeyForResponse,
  resolveUploadedImageUrl,
} from '../src/article-image.js'

test('maps Ktor image errors to localized notice keys', () => {
  assert.equal(articleImageErrorKeyForResponse(413, { type: 'FileTooLarge' }), 'The image exceeds the server size limit.')
  assert.equal(articleImageErrorKeyForResponse(500, { type: 'FileTooLarge' }), 'The image exceeds the server size limit.')
  assert.equal(articleImageErrorKeyForResponse(415, { type: 'UnsupportedFormat' }), 'Unsupported image format.')
  assert.equal(articleImageErrorKeyForResponse(422, { type: 'ProcessingFailed' }), 'Could not process this image.')
  assert.equal(articleImageErrorKeyForResponse(401, null), 'Sign in to upload images.')
  assert.equal(articleImageErrorKeyForResponse(429, null), 'Too many uploads. Try again later.')
  assert.equal(articleImageErrorKeyForResponse(503, null), 'Image upload failed. Check your connection and try again.')
})

test('maps upload exceptions and cancellation without leaking details', () => {
  const aborted = new Error('cancelled')
  aborted.name = 'AbortError'
  assert.equal(articleImageErrorKey(aborted), '')
  assert.equal(articleImageErrorKey(Object.assign(new Error('too large'), { key: 'Image is large' })), 'Image is large')
  assert.equal(articleImageErrorKey(Object.assign(new Error('denied'), { status: 403 })), 'Sign in to upload images.')
  assert.equal(articleImageErrorKey({ code: 'decode-failed' }), 'Image upload failed. Check your connection and try again.')
})

test('resolves server-relative upload paths against the configured API origin', () => {
  assert.equal(
    resolveUploadedImageUrl('/uploads/article/a.png', 'http://192.168.1.5:9051/v1/files/article-image'),
    'http://192.168.1.5:9051/uploads/article/a.png',
  )
  assert.equal(
    resolveUploadedImageUrl('https://cdn.example.com/a.png', 'http://127.0.0.1:9051/v1/files/article-image'),
    'https://cdn.example.com/a.png',
  )
})
