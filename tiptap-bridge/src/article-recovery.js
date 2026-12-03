import * as Y from 'yjs';

export function recoveryKey(instance, actor, room) {
  return instance && actor && /^draft:[0-9a-f-]{36}$/i.test(room ?? '')
    ? JSON.stringify([instance, actor, room]) : null;
}

const MAX_SNAPSHOT = 8 * 1024 * 1024;

function browserStore(key, update) {
  return new Promise((resolve, reject) => {
    if (!globalThis.indexedDB) { reject(new Error('no-storage')); return; }
    const request = indexedDB.open('chat-article-recovery', 1);
    request.onupgradeneeded = () => request.result.createObjectStore('rooms');
    request.onerror = () => reject(request.error);
    request.onblocked = () => reject(new Error('storage-blocked'));
    request.onsuccess = () => {
      const db = request.result;
      const tx = db.transaction('rooms', update === undefined ? 'readonly' : 'readwrite');
      const store = tx.objectStore('rooms');
      const operation = store.get(key);
      operation.onsuccess = () => {
        if (update === undefined) return;
        try {
          const merged = operation.result ? Y.mergeUpdates([operation.result, update]) : update;
          if (merged.byteLength > MAX_SNAPSHOT) throw new Error('recovery-too-large');
          store.put(merged, key);
        } catch { tx.abort(); }
      };
      tx.oncomplete = () => { db.close(); resolve(operation.result); };
      tx.onabort = () => { db.close(); reject(tx.error); };
    };
  });
}

export function articleRecovery(key, doc, host) {
  let running = false;
  let queued = false;
  let stored = 0;
  let edited = 0;
  let pending = [];
  let listener;
  let timer = null;
  const write = async () => {
    if (running || !pending.length) return;
    running = true;
    let batch;
    try {
      while (pending.length) {
        batch = pending;
        pending = [];
        const version = edited;
        const snapshot = batch.length === 1 ? batch[0] : Y.mergeUpdates(batch);
        if (snapshot.byteLength > MAX_SNAPSHOT) throw new Error('recovery-too-large');
        if (host) await host(key, snapshot);
        else await browserStore(key, snapshot);
        stored = version;
        listener?.(stored === edited ? 'local' : 'storing');
      }
    } catch {
      if (batch) pending = [Y.mergeUpdates([...batch, ...pending])];
      listener?.('storage-error');
    } finally { running = false; }
  };
  const flush = () => {
    clearTimeout(timer);
    timer = null;
    queued = false;
    void write();
  };
  const update = bytes => {
    pending.push(bytes);
    edited++;
    if (queued) return;
    listener?.('storing');
    queued = true;
    if (host) timer = setTimeout(flush, 80);
    else queueMicrotask(flush);
  };
  const close = () => {
    listener = undefined;
    doc.off('update', update);
    globalThis.removeEventListener?.('pagehide', flush);
    flush();
  };
  return {
    async restore() {
      if (!key) return false;
      const snapshot = host ? await host(key) : await browserStore(key);
      if (!snapshot) return false;
      if (!(snapshot instanceof Uint8Array) || snapshot.byteLength > MAX_SNAPSHOT) throw new Error('invalid-recovery');
      Y.applyUpdate(doc, snapshot, 'local-recovery');
      return true;
    },
    start(onState) { if (key) { listener = onState; doc.on('update', update); globalThis.addEventListener?.('pagehide', flush); } },
    close,
  };
}
