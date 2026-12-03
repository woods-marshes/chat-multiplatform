import React, { useCallback, useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { SimpleEditor } from '@/components/tiptap-templates/simple/simple-editor';
import '@/index.css';

function EditorApp() {
  const [config, setConfig] = useState(null);
  const save = useRef(null);
  const onSaveReady = useCallback(handler => {
    save.current = handler;
    window.kmpJsBridge?.callNative('onSaveReady', { ready: handler !== null });
  }, []);

  useEffect(() => {
    window.__editorShell = {
      initialize: (_title, _content, options) => setConfig(JSON.parse(options ?? 'null')),
      save: (requestId, publish) => {
        const done = revision => window.kmpJsBridge?.callNative('onSaveResult', { requestId, revision });
        if (save.current) save.current(requestId, publish, done);
        else done(null);
      },
    };
    const ready = setInterval(() => {
      if (!window.kmpJsBridge) return;
      window.kmpJsBridge.callNative('onEditorReady', {});
      clearInterval(ready);
    }, 50);
    return () => {
      clearInterval(ready);
      delete window.__editorShell;
    };
  }, []);

  return config && <SimpleEditor {...config} onSaveReady={onSaveReady} />;
}

createRoot(document.getElementById('root')).render(<EditorApp />);
