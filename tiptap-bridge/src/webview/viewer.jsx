import { useRef, useState, useEffect } from 'react';
import { observeReadingBar } from '../reading-bar.js';
import { bindArticleAnnotations } from '../article-annotations.js';
import { prepareViewerContent } from './viewer-protocol.js';
import { createRoot } from 'react-dom/client';
import { renderArticleContent } from '@/index';
import '@/index.css';
import '@/components/tiptap-templates/simple/simple-editor.scss';
import '@/components/tiptap-node/blockquote-node/blockquote-node.scss';
import '@/components/tiptap-node/code-block-node/code-block-node.scss';
import '@/components/tiptap-node/horizontal-rule-node/horizontal-rule-node.scss';
import '@/components/tiptap-node/list-node/list-node.scss';
import '@/components/tiptap-node/image-node/image-node.scss';
import '@/components/tiptap-node/heading-node/heading-node.scss';
import '@/components/tiptap-node/paragraph-node/paragraph-node.scss';

// This standalone WebView entry point mounts its own root; it is not a refresh boundary.
// eslint-disable-next-line react-refresh/only-export-components
function ViewerApp() {
  const [render, setRender] = useState({ content: null, requestId: null, status: null });

  const ref = useRef(null);
  const [header,setHeader] = useState(null);
  const [glass, setGlass] = useState(null);
  const [marks, setMarks] = useState(null);
  const send = command => window.kmpJsBridge?.callNative('onArticleAnnotation', {
    id: crypto.getRandomValues(new Uint32Array(2)).join('-'), command,
  });
  useEffect(() => {
    if (!marks || !ref.current) return;
    return bindArticleAnnotations(ref.current, marks, event => {

      if ('tool' in event) send('tool:' + JSON.stringify(event.tool && { ...event.tool, group:event.tool.group?.selection ?? null, quoteLength:event.tool.selection.quote.length }));
      if (event.openGroup) send('range:' + JSON.stringify(event.openGroup.selection));
    });
  }, [marks, render]);
  useEffect(() => {
    if (!ref.current || !render.status) return;
    return observeReadingBar(ref.current, visible => send(visible ? 'bar:show' : 'bar:hide'), true);
  }, [render]);
  // This acknowledges React commit, not native compositor presentation.
  useEffect(() => {
    if (render.requestId && window.kmpJsBridge) {
      window.kmpJsBridge.callNative("onViewerContentResult", {
        requestId: render.requestId,
        status: render.status,
      });
    }
  }, [render]);

  // Follow the system color scheme.
    useEffect(() => {
      const mediaQuery = window.matchMedia('(prefers-color-scheme: dark)');
      const updateTheme = () => {
        if (!document.documentElement.dataset.hostTheme) document.documentElement.classList.toggle('dark', mediaQuery.matches);
      };

      // Apply the initial theme.
      updateTheme();

      mediaQuery.addEventListener('change', updateTheme);
      return () => mediaQuery.removeEventListener('change', updateTheme);
    }, []);


  useEffect(() => {
    // Expose the shell protocol to Kotlin.
    window.__viewerShell = {
      setPassageGlass: setGlass,
      setHeader: value => setHeader(JSON.parse(value)),
      setAnnotations: value => setMarks(value ? JSON.parse(value) : null),
      annotationResult: () => {},
      // The optional request ID preserves older Android and Wasm callers.
      renderContent: (jsonStr, requestId = null) => {
        setRender(prepareViewerContent(jsonStr, requestId, value => renderArticleContent(value, true)));
      }
    };
    let readyTimer;
    let disposed = false;
    const notifyReady = () => {
      if (disposed) return;
      if (window.kmpJsBridge) {
        window.kmpJsBridge.callNative("onViewerReady", {});
      } else {
        readyTimer = setTimeout(notifyReady, 50);
      }
    };
    notifyReady();

    return () => {
      disposed = true;
      clearTimeout(readyTimer);
      delete window.__viewerShell;
    };
  }, []);

  const shellPadding = 'clamp(16px, 3vw, 40px)';
  const style = {
    padding: shellPadding,
    paddingBottom: `calc(${shellPadding} + ${marks ? '72px' : '0px'} + var(--viewer-safe-bottom, 0px))`,
    maxWidth: '72rem',
    margin: '0 auto',
    boxSizing: 'border-box',
  };

  return (
    <div className="article-view" style={style}>
      {glass && <div aria-hidden="true" className="native-passage-backdrop" style={{left:glass[0]*100+'vw',top:glass[1]*100+'vh',width:glass[2]*100+'vw',height:glass[3]*100+'vh'}} />}
      <div className="annotated-article">
        <div className="annotation-reading-column">
          {header && <header className="reader-byline"><h1>{header.title}</h1><small>{header.author}{header.date && ' · '+new Date(header.date).toLocaleDateString(document.documentElement.lang)}</small></header>}
          <div ref={ref} className="article-content tiptap ProseMirror">{render.content}</div>
        </div>

      </div>
    </div>
  );
}

createRoot(document.getElementById('root')).render(<ViewerApp />);
