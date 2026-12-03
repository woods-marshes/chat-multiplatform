import React, { useEffect, useRef, useState } from 'react';

export function AnnotationPanel({ model, selection, activeId, onFocus, onCommand, onSaved, onShare, tabRequest }) {
  const [open, setOpen] = useState(false);
  const [tab, setTab] = useState('selection');
  const [text, setText] = useState('');
  const [pending, setPending] = useState(null);
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const [forwarding, setForwarding] = useState(false);
  const [conversation, setConversation] = useState('');
  const request = useRef(false);
  const panel = useRef(null);
  useEffect(() => {
    if (!tabRequest) return;
    chooseTab(tabRequest.tab);
    panel.current?.scrollIntoView({ block: "start" });
  }, [tabRequest]);
  const items = model?.annotations ?? [];
  const active = items.find(item => item.id === activeId);
  useEffect(() => {
    if (!active) return;
    setOpen(true);
    setTab(active.fullArticle ? 'article' : 'selection');
  }, [activeId, active?.fullArticle]);

  const execute = async (payload, success = '') => {
    if (request.current) return false;
    request.current = true;
    setBusy(true);
    setNotice('');
    try {
      if (!await onCommand(payload)) throw new Error('Could not complete the action. Refresh and try again.');
      setNotice(success);
      return true;
    } catch (e) { setNotice(e.message); return false; }
    finally { request.current = false; setBusy(false); }
  };

  const send = async (action, fields = {}, success = '') => {
    if (request.current) return false;
    const payload = { action, ...fields };
    const signature = JSON.stringify(payload);
    const bytes = crypto.getRandomValues(new Uint8Array(16));
    bytes[6] = bytes[6] & 15 | 64;
    bytes[8] = bytes[8] & 63 | 128;
    const hex = [...bytes].map(b => b.toString(16).padStart(2, '0')).join('');
    const id = pending?.signature === signature ? pending.id : `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
    setPending({ signature, id });
    if (!await execute(JSON.stringify({ requestId: id, ...payload }), success)) return false;
    setPending(null);
    if (['DISCUSS', 'COMMENT', 'REPLY'].includes(action)) setText('');
    if (action === 'DISCUSS' || action === 'REATTACH') onSaved?.();
    return true;
  };

  const share = async mode => {
    if (!model?.shareUrl) return;
    if ((onShare || !navigator.share || mode === 'copy') && !await execute('share-ready')) return;
    try {
      if (onShare) await onShare(mode, model.shareUrl);
      else if (mode === 'share' && navigator.share) await navigator.share({ url: model.shareUrl });
      else await navigator.clipboard.writeText(model.shareUrl);
      setNotice(mode === 'copy' ? 'Link copied.' : 'Share link ready.');
    } catch (error) {
      if (error.name !== 'AbortError') setNotice('Select and copy the public link below.');
    }
  };

  function chooseTab(next) { setTab(next); onFocus(null); setOpen(true); setText(''); }
  const selectedItems = items.filter(item => tab === 'moderation' ? item.hidden || item.reportCount > 0 : !item.hidden && Boolean(item.fullArticle) === (tab === 'article'));
  const canCompose = model?.canWrite && (active ? active.discussion && !active.resolved && !active.hidden : tab === 'article' || tab === 'selection' && selection);
  return <aside ref={panel} className="article-annotations" aria-label="Article interactions">
    {model?.shareUrl && <div className="annotation-actions">
      <button type="button" disabled={busy || !model.canWrite} aria-pressed={!!model.liked} onClick={() => send(model.liked ? 'UNLIKE' : 'LIKE')}>
        {model.liked ? 'Unlike' : 'Like'} ({model.likes ?? 0})
      </button>
      <button type="button" disabled={busy || !model.canWrite} aria-pressed={!!model.saved} onClick={() => send(model.saved ? 'UNSAVE' : 'SAVE')}>
        {model.saved ? 'Remove bookmark' : 'Bookmark'} ({model.saves ?? 0})
      </button>
      <button type="button" disabled={busy} onClick={() => share('copy')}>Copy link</button>
      <button type="button" disabled={busy} onClick={() => share('share')}>Share</button>
      {model.canWrite && <button type="button" disabled={busy} onClick={async () => setForwarding(await execute('conversations'))}>Forward to chat</button>}
    </div>}
    {forwarding && <form onSubmit={async event => {
      event.preventDefault();
      if (conversation && await send('FORWARD', { conversationId: conversation }, 'Forwarded to chat.')) setForwarding(false);
    }}>
      <label>Conversation <select value={conversation} onChange={event => setConversation(event.target.value)}>
        <option value="">Choose an existing chat</option>
        {model?.conversations?.map(item => <option key={item.id} value={item.id}>{item.title}</option>)}
      </select></label>
      <button type="submit" disabled={busy || !conversation}>Forward</button>
      <button type="button" onClick={() => setForwarding(false)}>Cancel</button>
    </form>}
    <div className="annotation-actions">
      <button type="button" aria-expanded={open} onClick={() => setOpen(!open)}>Annotations ({items.filter(item => !item.hidden).length})</button>
      <button type="button" onClick={() => execute('refresh')} disabled={busy}>Refresh</button>
      {selection && model?.canWrite && <>
        <button type="button" disabled={busy} onClick={() => send('HIGHLIGHT', { selection })}>Highlight for all readers</button>
        <button type="button" onClick={() => chooseTab('selection')}>Discuss selection</button>
      </>}
    </div>
    {notice && <p role="status">{notice}</p>}
    {notice.startsWith('Select and copy') && model?.shareUrl && <input readOnly aria-label="Public article link" value={model.shareUrl} onFocus={e => e.target.select()} />}
    {open && <div>
      <div className="annotation-tabs" aria-label="Comment types">
        <button type="button" aria-pressed={tab === 'article'} onClick={() => chooseTab('article')}>Article comments</button>
        <button type="button" aria-pressed={tab === 'selection'} onClick={() => chooseTab('selection')}>Highlight comments</button>
        {model?.canModerate && <button type="button" aria-pressed={tab === 'moderation'} onClick={() => chooseTab('moderation')}>Moderation</button>}
      </div>
      {!model?.canWrite && <p>Sign in to highlight or reply.</p>}
      {selectedItems.map(item => <button type="button" className="annotation-item" key={item.id} onClick={() => onFocus(item.id)}>
        {item.fullArticle ? 'Article comment' : item.discussion ? 'Discussion' : 'Highlight'} · {item.author}: {item.fullArticle ? item.messages?.[0]?.text ?? '[Deleted message]' : item.original.selection.quote}
        {!item.fullArticle && !item.position && !item.hidden ? ' (not located)' : ''}{item.hidden ? ' (hidden)' : ''}{item.reportCount ? ` · ${item.reportCount} reports` : ''}
      </button>)}
      {model?.older && <button type="button" disabled={busy} onClick={() => execute('older')}>Load older interactions</button>}
      {active && <section>
        {!active.fullArticle && <blockquote>{active.original.selection.quote}</blockquote>}
        {!active.fullArticle && !active.position && !active.hidden && <p>Original text not located in this version.</p>}
        {active.hidden && <p>Hidden by a moderator</p>}
        {active.resolved && <p>Resolved</p>}
        {active.olderMessage && <button type="button" disabled={busy} onClick={() => execute(`replies:${active.id}`)}>Load older replies</button>}
        {active.messages?.map(message => <div key={message.id} className="annotation-message">
          <strong>{message.author}</strong>: {message.text ?? '[Deleted message]'}{' '}
          {message.canDelete && message.text != null && <button type="button" disabled={busy} onClick={() => send('DELETE', { threadId: active.id, messageId: message.id })}>Delete message</button>}
        </div>)}
        <div className="annotation-actions">
          <button type="button" onClick={() => onFocus(null)}>Back to annotations</button>
          {active.canDelete && <button type="button" disabled={busy} onClick={() => send('DELETE', { threadId: active.id })}>Remove highlight</button>}
          {model?.canWrite && !active.hidden && <button type="button" disabled={busy} onClick={() => send('REPORT', { threadId: active.id }, 'Report submitted.')}>Report</button>}
          {model?.canModerate && <button type="button" disabled={busy} onClick={() => send(active.hidden ? 'RESTORE' : 'HIDE', { threadId: active.id })}>{active.hidden ? 'Restore visibility' : 'Hide interaction'}</button>}
          {active.canManage && active.discussion && !active.hidden && <button type="button" disabled={busy} onClick={() => send(active.resolved ? 'REOPEN' : 'RESOLVE', { threadId: active.id })}>{active.resolved ? 'Reopen' : 'Resolve'}</button>}
          {active.canManage && selection && !active.fullArticle && !active.hidden && <button type="button" disabled={busy} onClick={() => send('REATTACH', { threadId: active.id, selection })}>Reattach to selection</button>}
        </div>
      </section>}
      {canCompose && <form onSubmit={event => {
        event.preventDefault();
        if (active) send('REPLY', { threadId: active.id, text });
        else if (tab === 'article') send('COMMENT', { text });
        else send('DISCUSS', { selection, text });
      }}>
        <label>{active ? 'Reply' : tab === 'article' ? 'Article comment' : 'Discussion'} <textarea value={text} maxLength={4000} onChange={event => setText(event.target.value)} /></label>
        <button type="submit" disabled={busy || !text.trim()}>{active ? 'Send reply' : tab === 'article' ? 'Post article comment' : 'Start discussion'}</button>
      </form>}
    </div>}
  </aside>;
}

export function AnnotationFooter({ onOpen }) {
  return <footer className="annotation-tabs" aria-label="Article discussion">
    <button type="button" onClick={() => onOpen('article')}>Article comments</button>
    <button type="button" onClick={() => onOpen('selection')}>Highlight comments</button>
  </footer>;
}
