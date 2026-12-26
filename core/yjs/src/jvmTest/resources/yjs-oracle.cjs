'use strict'

// Node.js oracle used by jvmTest to verify wire compatibility with Yjs 13.6.x.
// Reads one JSON request from stdin and writes one JSON response to stdout.
// Usage: node yjs-oracle.cjs <path-to-node_modules-containing-yjs>

const path = require('path')

const nodeModules = process.argv[2]
if (!nodeModules) throw new Error('node_modules path argument is required')

const Y = require(path.join(nodeModules, 'yjs'))
const syncProtocol = require(path.join(nodeModules, 'y-protocols', 'dist', 'sync.cjs'))
const awarenessProtocol = require(path.join(nodeModules, 'y-protocols', 'dist', 'awareness.cjs'))
const encoding = require(path.join(nodeModules, 'lib0', 'encoding'))
const decoding = require(path.join(nodeModules, 'lib0', 'decoding'))
const { TiptapTransformer } = require(path.join(nodeModules, '@hocuspocus', 'transformer'))

const toBase64 = (bytes) => Buffer.from(bytes).toString('base64')
const fromBase64 = (text) => new Uint8Array(Buffer.from(text, 'base64'))

function statesToJson(awareness) {
  const result = {}
  for (const clientId of [...awareness.getStates().keys()].sort((a, b) => a - b)) {
    result[String(clientId)] = awareness.getStates().get(clientId)
  }
  return result
}

function inspect(doc) {
  const xml = doc.getXmlFragment('default')
  const first = xml.get(0)
  const firstText = first && typeof first.get === 'function' ? first.get(0) : null
  const firstDelta = firstText && typeof firstText.toDelta === 'function' ? firstText.toDelta() : null
  return {
    roots: [...doc.share.keys()].sort(),
    xmlString: xml.toString(),
    xmlJson: xml.toJSON(),
    tiptapJson: JSON.stringify(TiptapTransformer.fromYdoc(doc, 'default')),
    mapJson: JSON.stringify(doc.getMap('article-metadata').toJSON()),
    tagsJson: JSON.stringify(doc.getArray('tags').toJSON()),
    notes: doc.getText('notes').toString(),
    firstDeltaJson: JSON.stringify(firstDelta),
    pending: Boolean(doc.store.pendingStructs || doc.store.pendingDs),
  }
}

function applyAll(updates) {
  const doc = new Y.Doc()
  for (const update of updates) Y.applyUpdate(doc, fromBase64(update))
  return doc
}

function createJsDoc() {
  const doc = new Y.Doc()
  doc.clientID = 222222
  const xml = doc.getXmlFragment('default')
  const paragraph = new Y.XmlElement('paragraph')
  paragraph.setAttribute('blockId', 'p-js')
  const text = new Y.XmlText()
  text.insert(0, 'Hello from JS', { bold: {} })
  paragraph.insert(0, [text])
  xml.insert(0, [paragraph])

  const second = new Y.XmlElement('paragraph')
  second.setAttribute('blockId', 'p-js-2')
  const secondText = new Y.XmlText()
  secondText.insert(0, 'Second paragraph')
  second.insert(0, [secondText])
  xml.insert(1, [second])

  const map = doc.getMap('article-metadata')
  map.set('title', 'JS Title')
  map.set('version', 2)
  map.set('stats', { words: 3, published: false })

  const tags = doc.getArray('tags')
  tags.insert(0, ['alpha', 'beta'])

  doc.getText('notes').insert(0, 'Shared note')
  return doc
}

const handlers = {
  // Applies every base64 update in order and returns the observable document state.
  inspect(request) {
    return inspect(applyAll(request.updates || []))
  },

  // JS applies a Kotlin-encoded document, reports what it sees, edits it, and returns a full update.
  'kotlin-edit-js-reply'(request) {
    const doc = applyAll([request.update])
    doc.clientID = 333333
    const initial = inspect(doc)
    const xml = doc.getXmlFragment('default')
    const paragraph = xml.get(0)
    const text = paragraph.get(0)
    text.insert(text.length, ' (edited in JS)', { italic: {} })
    paragraph.setAttribute('data-js', 'yes')
    doc.getMap('article-metadata').set('reviewedBy', 'js')
    return {
      initial,
      replyUpdate: toBase64(Y.encodeStateAsUpdate(doc)),
    }
  },

  // Creates a deterministic JS document from scratch for Kotlin to consume.
  'create-js-doc'() {
    const doc = createJsDoc()
    return {
      update: toBase64(Y.encodeStateAsUpdate(doc)),
      stateVector: toBase64(Y.encodeStateVector(doc)),
      inspection: inspect(doc),
    }
  },

  // Applies a shared base, performs deterministic local edits, and returns only its own delta.
  'js-concurrent'(request) {
    const base = applyAll([request.baseUpdate])
    const baseStateVector = Y.encodeStateVector(base)
    const doc = applyAll([request.baseUpdate])
    doc.clientID = request.clientID
    const paragraph = doc.getXmlFragment('default').get(0)
    const text = paragraph.get(0)
    // Concurrent edits: insert at the same position as Kotlin, delete the shared prefix, format,
    // update a paragraph attribute, and change a map key.
    text.insert(5, ' big')
    text.delete(0, 5)
    text.format(0, 5, { italic: {} })
    paragraph.setAttribute('data-js', 'yes')
    doc.getMap('article-metadata').set('reviewedBy', 'js')
    doc.getMap('article-metadata').set('shared', 'changed-by-js')
    return {
      jsUpdate: toBase64(Y.encodeStateAsUpdate(doc, baseStateVector)),
      fullUpdate: toBase64(Y.encodeStateAsUpdate(doc)),
    }
  },

  // Applies update sets in the given order and returns the converged state.
  converge(request) {
    return inspect(applyAll(request.updates || []))
  },

  // Applies a Kotlin text update containing multi-byte UTF-8 and UTF-16 surrogate pairs.
  'unicode-text-roundtrip'(request) {
    const doc = applyAll([request.update])
    const text = doc.getText('unicode')
    const before = { text: text.toString(), length: text.length }
    text.insert(4, '!', { bold: {} })
    text.insert(text.length, '终')
    const after = { text: text.toString(), length: text.length }
    return {
      before,
      after,
      update: toBase64(Y.encodeStateAsUpdate(doc)),
    }
  },

  // Applies a Yjs V2 update in JS and re-encodes the state as V2.
  'v2-roundtrip'(request) {
    const doc = new Y.Doc()
    Y.applyUpdateV2(doc, fromBase64(request.update))
    return {
      inspection: inspect(doc),
      update: toBase64(Y.encodeStateAsUpdateV2(doc)),
    }
  },

  // Creates a y-protocols awareness update for one client.
    'awareness-js-create'() {
    const doc = new Y.Doc()
    doc.clientID = 777777
    const awareness = new awarenessProtocol.Awareness(doc)
    try {
      awareness.setLocalState({
        user: { name: 'Bob' },
        cursor: { anchor: 1, head: 3 },
        active: true,
        count: 42,
      })
      return {
        update: toBase64(awarenessProtocol.encodeAwarenessUpdate(awareness, [awareness.clientID])),
        statesJson: JSON.stringify(statesToJson(awareness)),
      }
    } finally {
      awareness.destroy()
      doc.destroy()
    }
  },

  // Applies a Kotlin-encoded awareness update in JS and reports states plus a re-encoded update.
  'awareness-js-apply'(request) {
    const doc = new Y.Doc()
    doc.clientID = 888888
    const awareness = new awarenessProtocol.Awareness(doc)
    try {
      awareness.setLocalState(null)
      awarenessProtocol.applyAwarenessUpdate(awareness, fromBase64(request.update), 'remote')
      return {
        statesJson: JSON.stringify(statesToJson(awareness)),
        update: toBase64(
          awarenessProtocol.encodeAwarenessUpdate(awareness, [...awareness.getStates().keys()]),
        ),
      }
    } finally {
      awareness.destroy()
      doc.destroy()
    }
  },

  // Produces a y-protocols sync step 1 message for a document created from the update.
  'sync-js-step1'(request) {
    const doc = applyAll([request.update])
    const encoder = encoding.createEncoder()
    syncProtocol.writeSyncStep1(encoder, doc)
    return { step1: toBase64(encoding.toUint8Array(encoder)) }
  },

  // Feeds a y-protocols sync message produced by Kotlin into JS and returns the resulting state.
  'sync-js-apply'(request) {
    const doc = applyAll([request.update])
    const encoder = encoding.createEncoder()
    const decoder = decoding.createDecoder(fromBase64(request.message))
    let applied = false
    while (decoding.hasContent(decoder)) {
      syncProtocol.readSyncMessage(decoder, encoder, doc, 'remote')
      applied = true
    }
    return {
      inspection: inspect(doc),
      reply: toBase64(encoding.toUint8Array(encoder)),
      applied,
    }
  },
}

async function main() {
  let input = ''
  process.stdin.setEncoding('utf8')
  for await (const chunk of process.stdin) input += chunk
  const request = JSON.parse(input || '{}')
  const handler = handlers[request.mode]
  if (!handler) throw new Error(`unknown oracle mode: ${request.mode}`)
  const response = handler(request)
  process.stdout.write(JSON.stringify(response))
}

main().catch((error) => {
  process.stderr.write(`${error && error.stack ? error.stack : error}\n`)
  process.exit(1)
})
