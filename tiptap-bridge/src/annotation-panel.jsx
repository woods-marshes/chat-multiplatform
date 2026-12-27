import { articleText } from './article-strings.js';
import { createPortal } from 'react-dom';
import { groupsFor } from './highlight-groups.js';
import { observeReadingBar } from './reading-bar.js';
import React, { useEffect, useLayoutEffect, useRef, useState } from 'react';

function ActionIcon({ path }) {
  return <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d={path}/></svg>;
}

export function AnnotationPanel({ model, tool, setTool, groupRequest, activeId, onFocus, onCommand, onSaved, onShare, rootRef }) {
  const [opened,setOpened] = useState(false);
  const [bar,setBar] = useState(true);
  const dialog = useRef(null);
  useEffect(() => observeReadingBar(rootRef.current, setBar), [rootRef]);
  useEffect(() => { const node = dialog.current; if(opened && !node.open) node.showModal(); if(!opened && node.open) node.close(); },[opened]);
  const close = () => { setOpened(false); onFocus(null); setConfirming(null); };
  const [filter,setFilter]=useState(null);
  const selection=tool?.valid?tool.selection:null;
  const [quoted, setQuoted] = useState(null);
  const composer = useRef(null);
  const [tab, setTab] = useState('article');
  const [text, setText] = useState('');
  const [pending, setPending] = useState(null);
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const [confirming, setConfirming] = useState(null);
  const [forwarding, setForwarding] = useState(false);
  const [conversation, setConversation] = useState('');
  const request = useRef(false);
  const panel = useRef(null);
  useEffect(()=>{if(!tool)return;const off=e=>{if(!e.target.closest?.('.passage-menu')&&!rootRef.current?.contains(e.target))setTool(null)};const esc=e=>{if(e.key==='Escape')setTool(null)};document.addEventListener('pointerdown',off);document.addEventListener('keydown',esc);return()=>{document.removeEventListener('pointerdown',off);document.removeEventListener('keydown',esc)}},[tool,rootRef,setTool]);
  function openRange(g,p){setFilter(g?.selection??null);setQuoted(p);setTab('selection');setText('');onFocus(null);setTool(null);setConfirming(null);setOpened(true)}
  useEffect(()=>{if(groupRequest)openRange(groupRequest.group,groupRequest.group.selection)},[groupRequest]);
  // Memoised so the reference stays stable: `items` feeds a useMemo below, and a fresh array on
  // every render made that memo recompute highlight groups on every keystroke and scroll.
  const items = React.useMemo(() => model?.annotations ?? [], [model]);
  const active = items.find(item => item.id === activeId);
  useEffect(() => {
    if (!active) return;

    setOpened(true); setTab(active.fullArticle ? 'article' : 'selection'); setConfirming(null);
    const frame = requestAnimationFrame(() => dialog.current?.querySelector('[data-focused=true]')?.scrollIntoView({block:'nearest'}));
    return () => cancelAnimationFrame(frame);
  }, [activeId, active?.fullArticle]);

  const execute = async (payload, success = '') => {
    if (request.current) return false;
    request.current = true;
    setBusy(true);
    setNotice('');
    try {
      if (!await onCommand(payload)) throw new Error(articleText("Could not complete the action. Refresh and try again."));
      setNotice(success);
      return true;
    } catch (e) { setNotice(articleText(e.message)); return false; }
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
    if (action === 'DISCUSS' || action === 'REATTACH' || action === 'HIGHLIGHT') { setQuoted(null); setTool(null); onSaved?.(); }
    return true;
  };

  const share = async mode => {
    if (!model?.shareUrl) return;
    if ((onShare || !navigator.share || mode === 'copy') && !await execute('share-ready')) return;
    try {
      if (onShare) await onShare(mode, model.shareUrl);
      else if (mode === 'share' && navigator.share) await navigator.share({ url: model.shareUrl });
      else await navigator.clipboard.writeText(model.shareUrl);
      setNotice(mode === 'copy' ? articleText("Link copied.") : articleText("Share link ready."));
    } catch (error) {
      if (error.name !== 'AbortError') setNotice(articleText("Select and copy the public link below."));
    }
  };

  function chooseTab(next) { setFilter(null);setTool(null);setTab(next); onFocus(null); setText(''); setQuoted(null); setConfirming(null); }
  const key=p=>p&&[p.block,p.start,p.endBlock??p.block,p.end].join(':');
  const currentGroup=React.useMemo(()=>filter && groupsFor(items).find(g=>key(g.selection)===key(filter)),[items,filter]);
  const selectedItems = items.filter(item=>!filter || currentGroup?.ids.includes(item.id)).filter(item => tab === 'moderation' ? item.hidden || item.reportCount > 0 : !item.hidden && Boolean(item.fullArticle) === (tab === 'article'));
  const pure = new Map();
  if(tab !== 'moderation') for(const item of selectedItems){if(!item.fullArticle && !item.discussion){const k=key(item.position??item.original.selection);if(!pure.has(k))pure.set(k,{people:new Set(),quote:item.original.selection.quote});pure.get(k).people.add(item.author)}}
  const canCompose = model?.canWrite && (active ? active.discussion && !active.resolved && !active.hidden : tab === 'article' || tab === 'selection' && quoted);
  const count = items.filter(i => i.discussion && !i.hidden).length + (model.older ? '+' : '');
  return <>
    {createPortal(<nav className="reader-action-bar" hidden={!bar} aria-label={articleText("Article interactions")}>
    {model?.shareUrl && <button type="button" disabled={busy || !model.canWrite} aria-label={articleText(model.liked?'Unlike':'Like')+' '+(model.likes??0)} aria-pressed={!!model.liked} onClick={() => send(model.liked ? 'UNLIKE' : 'LIKE')}>
        <ActionIcon path="M3 10h4v11H3z M7 11l5-8c2 0 3 1 2 4l-1 3h6c2 0 2 2 2 3l-2 7H7"/><span className="bar-label">{model.liked ? articleText("Unlike") : articleText("Like")}</span><span>{model.likes ?? 0}</span>
      </button>}
    <button className="comment-trigger" aria-label={articleText('Comments')+' '+count} onClick={()=>{chooseTab('article');setOpened(true)}}><ActionIcon path="M21 11a8 8 0 0 1-8 8H8l-5 3 1-6A8 8 0 1 1 21 11Z"/><span className="bar-label">{articleText('Comments')}</span><span>{count}</span></button>
      {model?.shareUrl && <><button type="button" disabled={busy || !model.canWrite} aria-label={articleText(model.saved?'Remove bookmark':'Bookmark')+' '+(model.saves??0)} aria-pressed={!!model.saved} onClick={() => send(model.saved ? 'UNSAVE' : 'SAVE')}>
        <ActionIcon path="M6 3h12v18l-6-4-6 4z"/><span className="bar-label">{model.saved ? articleText("Remove bookmark") : articleText("Bookmark")}</span><span>{model.saves ?? 0}</span>
      </button>
      <details className="annotation-share"><summary aria-label={articleText("Share")}><ActionIcon path="M14 3l7 6-7 6V11c-5 0-8 2-11 6 1-7 4-10 11-10z"/><span className="bar-label">{articleText("Share")}</span></summary><div className="annotation-actions">
      <button type="button" disabled={busy} onClick={() => share('copy')}>{articleText("Copy link")}</button>
      <button type="button" disabled={busy} onClick={() => share('share')}>{articleText("Share")}</button>
      {model.canWrite && <button type="button" disabled={busy} onClick={async () => { if(await execute('conversations')) { setForwarding(true);setOpened(true) } }}>{articleText("Forward to chat")}</button>}
      </div></details>
    </>}
    </nav>, document.body)}
    {tool && !opened && createPortal(<PassageMenu tool={tool} canWrite={model.canWrite} busy={busy}
      onCopy={async()=>{try{await navigator.clipboard.writeText(tool.selection.quote);setTool(null)}catch{setNotice(articleText('Copy failed'))}}}
      onMark={async()=>{const mine=tool.group?.mine??tool.mine; if(await send(mine?'DELETE':'HIGHLIGHT',mine?{threadId:mine}:{selection:tool.selection}))setTool(null)}}
      onComment={()=>openRange(tool.group,tool.selection)} />, document.body)}
    <dialog ref={dialog} className="reader-comments-dialog" aria-label={articleText('Comments')} onCancel={close} onClose={close} onClick={e=>{if(e.target===dialog.current) {const r=e.currentTarget.getBoundingClientRect(); if(e.clientX<r.left||e.clientX>r.right||e.clientY<r.top||e.clientY>r.bottom)close()}}}>
    <section ref={panel} className="article-annotations"><header className="annotation-head"><h2>{filter ? articleText('Highlight comments') : articleText('Comments')+' '+count}</h2><button onClick={close} aria-label={articleText('Close')}>×</button></header>
    {forwarding && <form onSubmit={async event => {
      event.preventDefault();
      if (conversation && await send('FORWARD', { conversationId: conversation }, articleText("Forwarded to chat."))) setForwarding(false);
    }}>
      <label>{articleText("Conversation")}{' '}<select value={conversation} onChange={event => setConversation(event.target.value)}>
        <option value="">{articleText("Choose an existing chat")}</option>
        {model?.conversations?.map(item => <option key={item.id} value={item.id}>{item.title}</option>)}
      </select></label>
      <button type="submit" disabled={busy || !conversation}>{articleText("Forward")}</button>
      <button type="button" onClick={() => setForwarding(false)}>{articleText("Cancel")}</button>
    </form>}
    {notice && <p role="status">{notice}</p>}
    {notice === articleText("Select and copy the public link below.") && model?.shareUrl && <input readOnly aria-label={articleText("Public article link")} value={model.shareUrl} onFocus={e => e.target.select()} />}
      {filter ? <blockquote className="range-quote">{filter.quote}</blockquote> : <div className="reader-tabs" role="tablist" aria-label={articleText('Comment types')}>
        {[['article','Article comments'],['selection','Highlight comments'],...(model.canModerate?[['moderation','Moderation']]:[])].map(([id,label],i,all)=><button key={id} id={'reader-tab-'+id} type="button" role="tab" aria-selected={id===tab} aria-controls="reader-tab-panel" tabIndex={id===tab?0:-1} onClick={()=>chooseTab(id)} onKeyDown={e=>{const n=all.length;const k={ArrowLeft:(i+n-1)%n,ArrowRight:(i+1)%n,Home:0,End:n-1}[e.key];if(k!==undefined){e.preventDefault();chooseTab(all[k][0]);e.currentTarget.parentElement.children[k].focus()}}}>{articleText(label)}</button>)}
      </div>}
      <div className="comment-scroll" id="reader-tab-panel" role={filter?undefined:"tabpanel"} aria-labelledby={filter?undefined:"reader-tab-"+tab}>
      {!model?.canWrite && <p>{articleText("Sign in to react or comment.")}</p>}
      {!selectedItems.length && <p className="annotation-empty">{articleText(tab === 'article' ? 'Be the first to comment.' : tab === 'selection' ? 'No discussions yet.' : 'No reports.')}</p>}
      {Array.from(pure,([k,mark])=>{
        const people=[...mark.people].join(articleText('List separator'));
        return <p className="pure-highlight" key={k}>{articleText('{people} highlighted “{quote}”').replace('{people}',people).replace('{quote}',mark.quote)}</p>;
      })}
      {selectedItems.filter(i=>tab==='moderation'||i.discussion||i.fullArticle).map(item => <article key={item.id} className="annotation-thread" data-focused={item.id === activeId}>
        <header><span className="annotation-avatar" aria-hidden="true">{Array.from(item.author)[0]}</span><strong>{item.author}</strong>{item.resolved && <small>{articleText('Resolved')}</small>}{item.hidden && <small>{articleText('Hidden by a moderator')}</small>}</header>
        {!item.fullArticle && <blockquote>{item.original.selection.quote}</blockquote>}
        {!item.fullArticle && !item.position && !item.hidden && <small>{articleText('Original text not located in this version.')}</small>}
        {item.olderMessage && <button disabled={busy} onClick={() => execute('replies:'+item.id)}>{articleText('Load older replies')}</button>}
        {item.messages?.map((message,index) => <div key={message.id} className={'annotation-message'+(index || item.olderMessage ? ' reply' : '')}>
          {(index > 0 || item.olderMessage || item.author !== message.author) && <strong>{message.author}</strong>}
          <p>{message.text ?? articleText('[Deleted message]')}</p>
          {message.canDelete && message.text != null && <span className="annotation-message-actions">
            {confirming === 'message:'+message.id
              ? <span className="annotation-confirm"><button className="annotation-link danger" disabled={busy} onClick={() => { setConfirming(null); send('DELETE',{threadId:item.id,messageId:message.id}); }}>{articleText('Confirm delete')}</button><button className="annotation-link" type="button" disabled={busy} onClick={() => setConfirming(null)}>{articleText('Cancel')}</button></span>
              : <button className="annotation-link danger" disabled={busy} onClick={() => setConfirming('message:'+message.id)}>{articleText('Delete message')}</button>}
          </span>}
        </div>)}
        <footer>
          {item.discussion && model.canWrite && !item.resolved && !item.hidden && <button onClick={() => { onFocus(item.id); requestAnimationFrame(()=>composer.current?.focus()); }}>{articleText('Reply')}</button>}
          <span className="annotation-thread-actions">
            {item.canDelete && (confirming === 'thread:'+item.id
              ? <span className="annotation-confirm"><button className="annotation-link danger" disabled={busy} onClick={() => { setConfirming(null); send('DELETE',{threadId:item.id}); }}>{articleText('Confirm removal')}</button><button className="annotation-link" type="button" disabled={busy} onClick={() => setConfirming(null)}>{articleText('Cancel')}</button></span>
              : <button className="annotation-link danger" disabled={busy} onClick={() => setConfirming('thread:'+item.id)}>{articleText(item.fullArticle ? 'Delete' : 'Remove highlight')}</button>)}
            {model.canWrite && !item.isMine && !item.hidden && <button className="annotation-link" type="button" disabled={busy} onClick={()=>send('REPORT',{threadId:item.id},articleText('Report submitted.'))}>{articleText('Report')}</button>}
            {model.canModerate && <button className="annotation-link" type="button" disabled={busy} onClick={()=>send(item.hidden?'RESTORE':'HIDE',{threadId:item.id})}>{articleText(item.hidden?'Restore visibility':'Hide interaction')}</button>}
            {!item.fullArticle && item.canManage && item.discussion && !item.hidden && <button className="annotation-link" type="button" disabled={busy} onClick={()=>send(item.resolved?'REOPEN':'RESOLVE',{threadId:item.id})}>{articleText(item.resolved?'Reopen':'Resolve')}</button>}
            {!item.fullArticle && item.canManage && selection && !item.hidden && <button className="annotation-link" type="button" disabled={busy} onClick={()=>send('REATTACH',{threadId:item.id,selection})}>{articleText('Reattach to selection')}</button>}
          </span>
        </footer>
      </article>)}
      {model?.older && <button disabled={busy} onClick={()=>execute('older')}>{articleText('Load older interactions')}</button>}
      {active && <button onClick={()=>onFocus(null)}>{articleText('Back to annotations')}</button>}
      </div>
      {canCompose && <form className="comment-composer" onSubmit={event => {
        event.preventDefault();
        if (active) send('REPLY', { threadId: active.id, text });
        else if (tab === 'article') send('COMMENT', { text });
        else send('DISCUSS', { selection: quoted, text });
      }}>
        {quoted && !filter && !active && <blockquote>{quoted.quote}</blockquote>}
        <label>{active ? articleText("Reply") : tab === 'article' ? articleText("Article comment") : articleText("Discussion")} <textarea ref={composer} value={text} maxLength={4000} onChange={event => setText(event.target.value)} /></label>
        <button type="submit" disabled={busy || !text.trim()}>{active ? articleText("Send reply") : tab === 'article' ? articleText("Post article comment") : articleText("Start discussion")}</button>
      </form>}
    </section></dialog>
  </>;
}

function PassageMenu({tool,canWrite,busy,onCopy,onMark,onComment}) {
  const menuRef=useRef(null);
  const [position,setPosition]=useState({left:0,top:0,above:false,tip:0,ready:false});
  useLayoutEffect(()=>{
    const menu=menuRef.current; if(!menu)return;
    const place=()=>{
      const rect=menu.getBoundingClientRect();
      const x=tool.x*innerWidth, top=tool.top*innerHeight, bottom=tool.bottom*innerHeight;
      const above=top>=rect.height+16;
      const left=Math.min(Math.max(8,x-rect.width/2),Math.max(8,innerWidth-rect.width-8));
      setPosition({left,top:above?top-rect.height-10:bottom+10,above,tip:Math.max(10,Math.min(rect.width-10,x-left)),ready:true});
    };
    place(); addEventListener('resize',place);
    return ()=>removeEventListener('resize',place);
  },[tool]);
  const options=[['Copy','M8 8h12v13H8z M5 16H3V3h12v2',onCopy,false],['Highlight','M3 20h18 M5 16l2-6L17 1l5 5-10 10z',onMark,!canWrite||!tool.valid],['Comments','M21 12a8 8 0 0 1-8 8H8l-5 2 1-6a8 8 0 1 1 17-4z',onComment,!tool.valid||(!canWrite&&!tool.existing)]];
  return <div ref={menuRef} className={'passage-menu '+(position.above?'above':'below')} role="group" aria-label={articleText('Select a passage')} style={{left:position.left,top:position.top,'--tip':position.tip+'px',visibility:position.ready?'visible':'hidden'}} onMouseDown={e=>e.preventDefault()}>
    <svg className="passage-tip" width="20" height="8" viewBox="0 0 20 8" aria-hidden="true"><path d="M0 0C4 0 7.5 7.5 10 7.5S16 0 20 0Z"/></svg>
    <div className="passage-actions">
      {options.map(([label,path,click,disabled],i)=><button key={label} aria-label={articleText(label)} aria-pressed={i===1?Boolean(tool.group?.mine??tool.mine):undefined} disabled={disabled||busy} onClick={click}><ActionIcon path={path}/><span>{tool.existing&&i>0?(i===1?tool.group.highlights:tool.group.comments):articleText(label)}</span></button>)}
    </div>
    {!tool.valid&&<small>{articleText('Select within one paragraph')}</small>}
  </div>;
}
