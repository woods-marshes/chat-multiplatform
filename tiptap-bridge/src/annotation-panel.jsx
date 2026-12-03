import React, { useEffect, useRef, useState } from 'react';

export function AnnotationPanel({ model, selection, activeId, onFocus, onCommand, onSaved }) {
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [pending, setPending] = useState(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const request = useRef(null);
  const active = model?.annotations?.find(item => item.id === activeId);
  useEffect(() => { if (activeId) setOpen(true); }, [activeId]);
  const send = async (action, fields = {}) => {
    if (request.current) return;
    const payload = { action, ...fields };
    const signature = JSON.stringify(payload);
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = bytes[6] & 15 | 64;
    bytes[8] = bytes[8] & 63 | 128;
    const hex = [...bytes].map(b => b.toString(16).padStart(2, '0')).join('');
    const id = pending?.signature === signature ? pending.id : `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    request.current = id;
    setBusy(true);
    setPending({ signature, id });
    setError('');
    try {
      const success = await onCommand(JSON.stringify({ requestId: id, ...payload }));
      if (success !== true) throw new Error('Could not save. Check access, refresh, and try again.');
      setPending(null);
      setText('');
      if (action === 'DISCUSS' || action === 'REATTACH') onSaved?.();
    } catch (e) { setError(e.message); }
    finally { request.current = null; setBusy(false); }
  };
  return <aside className="article-annotations" aria-label="Article annotations">
    <div className="annotation-actions">
      <button type="button" aria-expanded={open} onClick={() => setOpen(!open)}>Annotations ({model?.annotations?.length ?? 0})</button>
      <button type="button" onClick={async () => { if (!await onCommand('refresh')) setError('Could not load annotations.'); else setError(''); }}>Refresh</button>
      {selection && model?.canWrite && <>
        <button type="button" disabled={busy} onClick={() => send('HIGHLIGHT', { selection })}>Highlight for all readers</button>
        <button type="button" onClick={() => { onFocus(null); setOpen(true); }}>Discuss selection</button>
      </>}
    </div>
    {error && <p role="alert">{error}</p>}
    {open && <div>
      {!model?.canWrite && <p>Sign in to highlight or reply.</p>}
      {model?.annotations?.map(item => <button type="button" className="annotation-item" key={item.id} onClick={() => onFocus(item.id)}>
        {item.discussion ? 'Discussion' : 'Highlight'} · {item.author}: {item.original.selection.quote}{!item.position ? ' (not located)' : ''}
      </button>)}
      {active && <section>
        <blockquote>{active.original.selection.quote}</blockquote>
        {!active.position && <p>Original text not located in this version.</p>}
        {active.resolved && <p>Resolved</p>}
        {active.messages?.map(message => <div key={message.id} className="annotation-message">
          <strong>{message.author}</strong>: {message.text ?? '[Deleted message]'}{' '}
          {message.canDelete && message.text != null && <button type="button" disabled={busy} onClick={() => send('DELETE', { threadId: active.id, messageId: message.id })}>Delete message</button>}
        </div>)}
        <div className="annotation-actions">
          <button type="button" onClick={() => onFocus(null)}>Back to annotations</button>
          {active.canDelete && <button type="button" disabled={busy} onClick={() => send('DELETE', { threadId: active.id })}>Remove highlight</button>}
          {active.canManage && active.discussion && <button type="button" disabled={busy} onClick={() => send(active.resolved ? 'REOPEN' : 'RESOLVE', { threadId: active.id })}>{active.resolved ? 'Reopen' : 'Resolve'}</button>}
          {active.canManage && selection && <button type="button" disabled={busy} onClick={() => send('REATTACH', { threadId: active.id, selection })}>Reattach to selection</button>}
        </div>
      </section>}
      {model?.canWrite && (active?.discussion && !active.resolved || !active && selection) && <form onSubmit={event => {
        event.preventDefault();
        if (active) send('REPLY', { threadId: active.id, text });
        else send('DISCUSS', { selection, text });
      }}>
        <label>{active ? 'Reply' : 'Discussion'} <textarea value={text} maxLength={4000} onChange={event => setText(event.target.value)} /></label>
        <button type="submit" disabled={busy || !text.trim()}>{active ? 'Send reply' : 'Start discussion'}</button>
      </form>}
    </div>}
  </aside>;
}
