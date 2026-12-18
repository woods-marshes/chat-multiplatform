import React, { useCallback, useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { SimpleEditor } from '@/components/tiptap-templates/simple/simple-editor';
import '@/index.css';
import { mergeUpdates } from 'yjs';

performance.mark('article-editor:shell-start');

function EditorApp() {
  const [config, setConfig] = useState(null);
  const save = useRef(null);
  const command = useRef(null);
  const storage = useRef(new Map());
  const storageSequence = useRef(0);
  const onSaveReady = useCallback(handler => {
    save.current = handler;
    window.kmpJsBridge?.callNative('onSaveReady', { ready: handler !== null });
  }, []);
  const nativeCommands = useCallback(handler => { command.current = handler; }, []);
  const storageRequest = useCallback((key, update, version) => new Promise((resolve, reject) => {
    const id = ++storageSequence.current;
    const timer = setTimeout(() => { storage.current.delete(id); reject(new Error('storage-timeout')); }, 2500);
    storage.current.set(id, (ok, snapshot, revision) => {
      clearTimeout(timer);
      if (!ok) reject(new Error('storage-unavailable'));
      else resolve({ snapshot: snapshot ? Uint8Array.from(atob(snapshot), c => c.charCodeAt(0)) : undefined, revision });
    });
    let data;
    if (update) {
      let binary = '';
      for (let offset = 0; offset < update.length; offset += 8192) {
        binary += String.fromCharCode(...update.subarray(offset, offset + 8192));
      }
      data = btoa(binary);
    }
    window.kmpJsBridge?.callNative('onEditorRecovery', { id, key, data, version });
  }), []);
  const cache = useRef(new Map());
  const recoveryHost = useCallback(async (key, update) => {
    let current = cache.current.get(key);
    if (!current || !update) {
      current = await storageRequest(key);
      cache.current.set(key, current);
    }
    if (!update) return current.snapshot;
    for (let attempt = 0; attempt < 3; attempt++) {
      const combined = current.snapshot ? mergeUpdates([current.snapshot, update]) : update;
      if (combined.byteLength > 8 * 1024 * 1024) throw new Error('recovery-too-large');
      const result = await storageRequest(key, combined, current.revision ?? '');
      if (result.revision !== null) {
        cache.current.set(key, { snapshot: combined, revision: result.revision });
        return;
      }
      current = await storageRequest(key);
    }
    throw new Error('concurrent-storage-write');
  }, [storageRequest]);
  const shellPhase = useCallback(phase => {
    window.kmpJsBridge?.callNative('onEditorPhase', { phase, elapsed: Math.round(performance.now()) });
  }, []);

  useEffect(() => {
    window.__editorShell = {
      initialize: (_title, _content, options) => setConfig(current => current ?? JSON.parse(options ?? 'null')),
      updateToken: token => setConfig(current => current?.token === token || !current ? current : { ...current, token }),
      command: (action, payload) => command.current?.(action, payload),
      recoveryResult: (id, ok, data, version) => {
        const reply = storage.current.get(id);
        storage.current.delete(id);
        reply?.(ok, data, version);
      },
      save: (requestId, publish) => {
        const done = revision => window.kmpJsBridge?.callNative('onSaveResult', { requestId, revision });
        if (save.current) save.current(requestId, publish, done);
        else done(null);
      },
    };
    const notify = () => {
      if (!window.kmpJsBridge) return false;
      performance.mark('article-editor:bridge-ready');
      window.kmpJsBridge.callNative('onEditorReady', {});
      return true;
    };
    const ready = notify() ? null : setInterval(() => { if (notify()) clearInterval(ready); }, 25);
    return () => {
      clearInterval(ready);
      for (const reply of storage.current.values()) reply(false);
      storage.current.clear();
      delete window.__editorShell;
    };
  }, []);

  return config && <SimpleEditor {...config} onMainRoomChanged={room => window.kmpJsBridge?.callNative('onMainRoomChanged', { room })} nativeCommands={nativeCommands} shellPhase={shellPhase}
    recoveryHost={config.useHostStorage ? recoveryHost : undefined} onSaveReady={onSaveReady} />;
}

createRoot(document.getElementById('root')).render(<EditorApp />);
