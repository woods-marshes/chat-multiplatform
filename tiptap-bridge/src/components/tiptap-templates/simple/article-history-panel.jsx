import { useEffect, useRef, useState } from 'react';

const prefix = 'article-history:';
let requestSequence = 0;

export function ArticleHistoryPanel({ provider, roomId, changeRoom, saveVersion, editor, title, collabSynced, hasRecovery }) {
  const [open, setOpen] = useState(false);
  const [data, setData] = useState(null);
  const [branchId, setBranchId] = useState('');
  const [name, setName] = useState('');
  const [reviewer, setReviewer] = useState('');
  const [editorName, setEditorName] = useState('');
  const [left, setLeft] = useState('');
  const [right, setRight] = useState('');
  const [comparison, setComparison] = useState(null);
  const [preview, setPreview] = useState(null);
  const [resolutions, setResolutions] = useState({});
  const [manual, setManual] = useState({});
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');
  const [busy, setBusy] = useState(false);
  const pending = useRef(new Map());

  useEffect(() => {
    if (!provider) return;
    const receive = ({ payload }) => {
      if (!payload.startsWith(prefix)) return;
      const reply = JSON.parse(payload.slice(prefix.length));
      const waiter = pending.current.get(reply.requestId);
      if (!waiter) return;
      pending.current.delete(reply.requestId);
      clearTimeout(waiter.timer);
      if (reply.error) waiter.reject(new Error(reply.error));
      else waiter.resolve(reply.data);
    };
    provider.on('stateless', receive);
    return () => {
      provider.off('stateless', receive);
      for (const waiter of pending.current.values()) {
        clearTimeout(waiter.timer);
        waiter.reject(new Error('Editor disconnected.'));
      }
      pending.current.clear();
    };
  }, [provider]);

  function request(action, payload = {}) {
    return new Promise((resolve, reject) => {
      if (!provider?.synced) { reject(new Error('Wait for the editor to connect.')); return; }
      const requestId = String(++requestSequence);
      const timer = setTimeout(() => {
        pending.current.delete(requestId);
        reject(new Error('History request timed out. Refresh before retrying.'));
      }, 12_000);
      pending.current.set(requestId, { resolve, reject, timer });
      provider.flushPendingUpdates();
      provider.sendStateless(prefix + JSON.stringify({ ...payload, action, requestId }));
    });
  }

  async function refresh() {
    const list = await request('list');
    setData(list);
    setBranchId(old => list.branches.some(branch => branch.id === old) ? old : list.branches.find(b => `draft:${b.room_id}` === roomId)?.id || list.branches[0]?.id || '');
  }

  async function perform(fn) {
    if (busy) return;
    setBusy(true);
    setError('');
    setStatus('');
    try { await fn(); } catch (e) { setError(e.message); } finally { setBusy(false); }
  }

  const selected = data?.branches.find(b => b.id === branchId);
  const main = data?.branches.find(b => b.id === data.articleId);
  const current = data?.branches.find(b => `draft:${b.room_id}` === roomId);
  const proposal = selected && selected.id !== data.articleId;
  const choices = () => Object.fromEntries((preview?.conflicts ?? []).filter(c => resolutions[c.key]?.side).map(c => [
    c.key, resolutions[c.key].side === 'manual' ? { side: 'manual', value: JSON.parse(manual[c.key] ?? JSON.stringify(c.main)) } : resolutions[c.key],
  ]));
  async function compare(a, b) {
    if (!b) return;
    const get = revisionId => request('revision', { revisionId, branchId });
    setPreview(null);
    setComparison(await Promise.all([a ? get(a) : null, get(b)]));
  }

  async function checkpoint() {
    if (!saveVersion) return;
    await new Promise((resolve, reject) => saveVersion(true, result => result ? resolve(result) : reject(new Error('Could not commit the draft.'))));
  }

  async function loadPreview(baseId) {
    const result = await request('preview', { branchId, baseId });
    setComparison(result.base ? [result.base, result.proposal] : null);
    setPreview(result);
    setResolutions({});
    setManual({});
  }

  function downloadDraft() {
    if (!editor) return;
    const metadata = provider.document.getMap('article-metadata');
    const draft = { title, content: editor.getJSON(), excerpt: metadata.get('excerpt') ?? null, coverImage: metadata.get('coverImage') ?? null };
    const file = URL.createObjectURL(new Blob([JSON.stringify(draft, null, 2)], { type: 'application/json' }));
    const link = document.createElement('a');
    link.href = file;
    link.download = 'article-recovery.json';
    link.click();
    setTimeout(() => URL.revokeObjectURL(file), 1000);
  }

  return <section className="article-history">
    <div className="article-history-actions">
      <button type="button" className="article-history-entry" onClick={() => { setOpen(!open); if (!open) perform(refresh); }}>History &amp; proposals</button>
      {roomId?.startsWith('draft:') && hasRecovery && !collabSynced && <button type="button" onClick={downloadDraft}>Export local draft</button>}
    </div>
    {open && <div className="article-history-panel">
      {error && <p role="alert">{error}</p>}
      {status && <p role="status">{status}</p>}
      <div className="article-history-actions">
        <button type="button" disabled={busy} onClick={() => perform(refresh)}>Refresh</button>
        {data?.canEdit && <>
          <button type="button" disabled={busy || !saveVersion} onClick={() => perform(async () => {
            await new Promise((resolve, reject) => saveVersion(false, result => result === null ? reject(new Error('Could not save the draft.')) : resolve()));
            setStatus('Draft saved');
          })}>Save branch draft</button>
          <button type="button" disabled={busy || !saveVersion} onClick={() => perform(async () => { await checkpoint(); await refresh(); })}>Commit version</button>
        </>}
        {data?.owner && <button type="button" disabled={busy || !saveVersion || !editor} onClick={async () => {
          try {
            const file = document.createElement('input');
            file.type = 'file'; file.accept = 'application/json';
            file.onchange = async () => {
              try {
                const draft = JSON.parse(await file.files[0].text());
                if (typeof draft.title !== 'string' || !draft.content || !confirm('Replace the active draft with the recovery file? Save or export this draft first.')) return;
                editor.commands.setContent(draft.content, { errorOnInvalidContent: true });
                const metadata = provider.document.getMap('article-metadata');
                metadata.set('title', draft.title);
                for (const key of ['excerpt', 'coverImage']) {
                  if (typeof draft[key] === 'string' || draft[key] === null) metadata.set(key, draft[key]);
                }
              } catch { setError('Could not import this recovery file.'); }
            };
            file.click();
          } catch { setError('Could not open the recovery file.'); }
        }}>Import recovery file</button>}
      </div>
      {data && <>
        <label>Branch <select value={branchId} onChange={e => { setBranchId(e.target.value); setPreview(null); setComparison(null); }}>
          {data.branches.map(b => <option key={b.id} value={b.id}>{b.name}{b.review_status ? ` · ${b.review_status}` : ''}</option>)}
        </select></label>
        {data.owner && selected && selected.id !== current?.id && selected.review_status !== 'merged' && <button type="button" disabled={busy || !provider?.synced} onClick={() => perform(async () => {
          await request('list');
          changeRoom(`draft:${selected.room_id}`);
        })}>Open branch editor</button>}
        {data.owner && <div className="article-history-actions">
          <input aria-label="Proposal name" value={name} placeholder="Proposal name" onChange={e => setName(e.target.value)} />
          <button type="button" disabled={busy || !name.trim() || !(right || current?.head_revision_id)} onClick={() => perform(async () => {
            const next = await request('fork', { name, revisionId: right || current.head_revision_id });
            changeRoom(`draft:${next.roomId}`);
          })}>Fork selected version</button>
        </div>}
        {proposal && <div className="article-history-actions">
          {data.owner && <><input aria-label="Reviewer username" value={reviewer} placeholder="Reviewer username (optional)" onChange={e => setReviewer(e.target.value)} />
            <button type="button" disabled={busy || !selected.head_revision_id || selected.review_status === 'merged'} onClick={() => perform(async () => {
              await request('submit', { branchId, username: reviewer }); await refresh();
            })}>Submit for review</button>
            {selected.review_revision_id && <button type="button" disabled={busy || selected.review_status === 'merged'} onClick={() => perform(async () => {
              await request('withdraw', { branchId }); await refresh();
            })}>Withdraw review</button>}
            {selected.reviewer_id && selected.review_revision_id && <output title={`#/articles/review/${selected.review_revision_id}`}>Review code: {selected.review_revision_id}</output>}
            <input aria-label="Proposal editor username" value={editorName} placeholder="Editor username" onChange={e => setEditorName(e.target.value)} />
            <button type="button" disabled={busy || selected.review_status === 'merged'} onClick={() => perform(async () => {
              await request('invite', { branchId, username: editorName }); await refresh();
            })}>{editorName.trim() ? 'Invite editor' : 'Remove editor'}</button>
            {selected.editor_id && <output title={`#/articles/proposal/${selected.room_id}`}>Editor code: draft:{selected.room_id}</output>}</>}
          {selected.review_revision_id === selected.head_revision_id && selected.review_revision_id && selected.review_status !== 'merged' &&
            (!data.owner || !selected.reviewer_id) && [true, false].map(approve => <button key={String(approve)} type="button" disabled={busy} onClick={() => perform(async () => {
              await request('review', { branchId, revisionId: selected.review_revision_id, approve }); await refresh();
            })}>{approve ? 'Approve' : 'Request changes'}</button>)}
          {data.owner && <button type="button" disabled={busy || selected.review_status === 'merged' || !main?.head_revision_id || !selected.head_revision_id}
            onClick={() => perform(() => loadPreview())}>Preview merge</button>}
        </div>}
        <RevisionGraph revisions={data.revisions} branches={data.branches} />
        <div className="article-history-versions">
          {data.revisions.map(r => <div key={r.id} className={r.merge_parent_id ? 'article-history-merge' : 'article-history-revision'}>
            <button type="button" disabled={busy} onClick={() => perform(async () => {
              setLeft(r.parent_id ?? ''); setRight(r.id); await compare(r.parent_id, r.id);
            })}>{r.title} · {r.id.slice(0, 8)}</button>
            <small>{r.parent_id ? `← ${r.parent_id.slice(0, 8)}` : 'Root'} {r.merge_parent_id ? `↖ ${r.merge_parent_id.slice(0, 8)}` : ''} {r.id === data.publishedRevisionId ? ' · Published' : ''}</small>
          </div>)}
        </div>
        <div className="article-history-actions">
          {[['Before', left, setLeft], ['After', right, setRight]].map(([label, value, change]) => <label key={label}>{label} <select value={value} onChange={e => change(e.target.value)}>
            <option value="">Select version</option>{data.revisions.map(r => <option key={r.id} value={r.id}>{r.title} · {r.id.slice(0, 8)}</option>)}
          </select></label>)}
          <button type="button" disabled={busy || !right} onClick={() => perform(() => compare(left, right))}>Compare</button>
          {data.owner && <button type="button" disabled={busy || !right || !main?.head_revision_id} onClick={() => {
            if (confirm('Restore this version as a new main commit? The public version will not change.')) perform(async () => {
              const result = await request('restore', { revisionId: right, targetId: main.head_revision_id }); changeRoom(`draft:${result.roomId}`, true);
            });
          }}>Restore to main</button>}
          {data.owner && data.revisions.find(r => r.id === main?.head_revision_id)?.merge_parent_id && <button type="button" disabled={busy} onClick={() => {
            if (confirm('Revert the current merge as a new commit? The published version will not change.')) perform(async () => {
              const result = await request('revert', { revisionId: main.head_revision_id, targetId: main.head_revision_id });
              changeRoom(`draft:${result.roomId}`, true);
            });
          }}>Revert latest merge</button>}
        </div>
      </>}
      {comparison && <SnapshotComparison values={comparison} />}
      {preview?.alternatives && <fieldset><legend>Choose the common base for this merge</legend>
        {preview.alternatives.map(base => <button type="button" key={base.id} disabled={busy} onClick={() => perform(() => loadPreview(base.id))}>
          {base.title} · {base.id.slice(0, 8)}
        </button>)}</fieldset>}
      {preview?.conflicts && <>
        {preview.conflicts.map(conflict => <fieldset key={conflict.key}>
          <legend>{conflict.key}</legend>
          <div className="article-history-diff">{['base', 'main', 'proposal'].map(side => <pre key={side}>{side}: {JSON.stringify(conflict[side], null, 2)}</pre>)}</div>
          <label>Resolve <select value={resolutions[conflict.key]?.side ?? ''} onChange={e => setResolutions({ ...resolutions, [conflict.key]: { side: e.target.value } })}>
            <option value="">Choose</option><option value="main">Use main</option><option value="proposal">Use proposal</option><option value="manual">Edit structured value</option>
          </select></label>
          {resolutions[conflict.key]?.side === 'manual' && <textarea aria-label="Manual resolution JSON" value={manual[conflict.key] ?? JSON.stringify(conflict.main)}
            onChange={e => setManual({ ...manual, [conflict.key]: e.target.value })} />}
        </fieldset>)}
        {preview.conflicts.length > 0 && <button type="button" disabled={busy} onClick={() => perform(async () => {
          const result = await request('preview', { branchId, baseId: preview.baseId, resolutions: choices() });
          if (result.targetId !== preview.targetId || result.sourceId !== preview.sourceId) throw new Error('A branch changed. Reopen the preview.');
          setPreview({ ...result, conflicts: preview.conflicts });
        })}>Preview resolutions</button>}
        <h4>Merge preview</h4><SnapshotComparison values={[preview.main, preview.snapshot]} />
        <button type="button" disabled={busy || selected?.review_status !== 'approved' || preview.conflicts.some(c => !resolutions[c.key]?.side)}
          onClick={() => perform(async () => {
            const result = await request('merge', { branchId, targetId: preview.targetId, sourceId: preview.sourceId, baseId: preview.baseId, resolutions: choices() });
            changeRoom(`draft:${result.roomId}`, true);
          })}>Merge without publishing</button>
      </>}
    </div>}
  </section>;
}

function RevisionGraph({ revisions, branches }) {
  if (!revisions.length) return null;
  const positions = new Map();
  const active = [...new Set(branches.map(b => b.head_revision_id).filter(Boolean))];
  for (const [row, r] of revisions.entries()) {
    let lane = active.indexOf(r.id);
    if (lane < 0) { lane = active.length; active.push(r.id); }
    positions.set(r.id, { x: 10 + lane * 14, y: 12 + row * 20 });
    active[lane] = r.parent_id;
    if (r.merge_parent_id && !active.includes(r.merge_parent_id)) active.push(r.merge_parent_id);
  }
  return <details><summary>Revision graph ({revisions.length})</summary>
    <svg role="img" aria-label="Commit and merge parent links" width="100%" height={revisions.length * 20 + 10}>
      {revisions.flatMap(r => [r.parent_id, r.merge_parent_id].filter(id => positions.has(id)).map(id => {
        const a = positions.get(r.id), b = positions.get(id);
        return <line key={`${r.id}:${id}`} x1={a.x} x2={b.x} y1={a.y} y2={b.y} stroke="currentColor" strokeDasharray={id === r.merge_parent_id ? '3 2' : undefined} />;
      }))}
      {revisions.map(r => {
        const { x, y } = positions.get(r.id);
        return <g key={r.id}><circle cx={x} cy={y} r="3" fill="currentColor" /><title>{r.title} · {r.id.slice(0, 8)}</title></g>;
      })}
    </svg>
  </details>;
}

function plain(node) {
  if (!node) return '';
  if (node.type === 'text') return node.text;
  if (node.type === 'image') return `[Image: ${node.attrs?.alt ?? node.attrs?.src ?? ''}]`;
  if (node.type === 'hardBreak') return '\n';
  return (node.content ?? []).map(plain).join(node.type === 'paragraph' || node.type === 'heading' ? '' : '\n');
}

function SnapshotComparison({ values }) {
  const [before, after] = values;
  const oldBlocks = before?.content?.content ?? [];
  const newBlocks = after?.content?.content ?? [];
  const key = (node, i) => node.attrs?.blockId ?? `position:${i}`;
  const old = new Map(oldBlocks.map((node, i) => [key(node, i), node]));
  const now = new Map(newBlocks.map((node, i) => [key(node, i), node]));
  const keys = [...new Set([...old.keys(), ...now.keys()])];
  const oldOrder = new Map([...old.keys()].map((id, index) => [id, index]));
  const newOrder = new Map([...now.keys()].map((id, index) => [id, index]));
  const moved = (id) => oldOrder.get(id) !== newOrder.get(id);
  const details = node => node && JSON.stringify(node);
  return <div className="article-history-comparison">
    <div className="article-history-diff"><strong>Before: {before?.title ?? '—'}</strong><strong>After: {after?.title ?? '—'}</strong></div>
    {keys.map(id => {
      const a = old.get(id), b = now.get(id);
      if (details(a) === details(b) && !moved(id)) return null;
      return <div className="article-history-diff" key={id}>
        <pre>{a ? `− ${plain(a)}` : '—'}</pre><pre>{b ? `+ ${plain(b)}` : '—'}</pre>
        {a && b && plain(a) === plain(b) && <details><summary>{details(a) === details(b) ? 'Order changed' : 'Formatting or attributes changed'}</summary><pre>{details(a)}\n{details(b)}</pre></details>}
      </div>;
    })}
  </div>;
}
