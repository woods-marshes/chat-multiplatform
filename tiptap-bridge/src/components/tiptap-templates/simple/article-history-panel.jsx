import { articleText, reviewStatusLabel } from '../../../article-strings.js';
import { changedBlocks } from '../../../article-version-diff.js';
import { useEffect, useMemo, useRef, useState } from 'react';

const prefix = 'article-history:';
let requestSequence = 0;

/** Proposal lifecycle, from "only a draft" to "merged into main". */
const STEPS = ['Proposal draft', 'Pending', 'Approved', 'Merged'];
const stepIndex = status => (status === 'merged' ? 3 : status === 'approved' ? 2 : status === 'pending' ? 1 : 0);

export function ArticleHistoryPanel({ provider, roomId, changeRoom, saveVersion, editor, title, collabSynced, hasRecovery, instance }) {
  const [open, setOpen] = useState(false);
  const [tab, setTab] = useState('versions');
  const drawer = useRef(null);
  useEffect(() => {
    const dialog = drawer.current; if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);
  const [data, setData] = useState(null);
  const [branchId, setBranchId] = useState('');
  const [name, setName] = useState('');
  const [reviewer, setReviewer] = useState('');
  const [editorName, setEditorName] = useState('');
  const [baseline, setBaseline] = useState('');
  const [right, setRight] = useState('');
  const [comparison, setComparison] = useState(null);
  const [preview, setPreview] = useState(null);
  const [resolutions, setResolutions] = useState({});
  const [manual, setManual] = useState({});
  const [error, setError] = useState('');
  const [status, setStatus] = useState('');
  const [busy, setBusy] = useState(false);
  const pending = useRef(new Map());
  const performing = useRef(false);

  useEffect(() => {
    if (!provider) return;
    const receive = ({ payload }) => {
      if (!payload.startsWith(prefix)) return;
      const reply = JSON.parse(payload.slice(prefix.length));
      const waiter = pending.current.get(reply.requestId);
      if (!waiter) return;
      pending.current.delete(reply.requestId);
      clearTimeout(waiter.timer);
      if (reply.error) waiter.reject(new Error(articleText(reply.error)));
      else waiter.resolve(reply.data);
    };
    provider.on('stateless', receive);
    return () => {
      provider.off('stateless', receive);
      for (const waiter of pending.current.values()) {
        clearTimeout(waiter.timer);
        waiter.reject(new Error(articleText("Editor disconnected.")));
      }
      pending.current.clear();
    };
  }, [provider]);

  function request(action, payload = {}) {
    return new Promise((resolve, reject) => {
      if (!provider?.synced) { reject(new Error(articleText("Wait for the editor to connect."))); return; }
      const requestId = String(++requestSequence);
      const timer = setTimeout(() => {
        pending.current.delete(requestId);
        reject(new Error(articleText("History request timed out. Refresh before retrying.")));
      }, 12_000);
      pending.current.set(requestId, { resolve, reject, timer });
      provider.flushPendingUpdates();
      provider.sendStateless(prefix + JSON.stringify({ ...payload, action, requestId }));
    });
  }

  async function refresh() {
    const list = await request('list');
    setData(list);
    setBranchId(old => list.branches.some(branch => branch.id === old && branch.id !== list.articleId) ? old : list.branches.find(b => b.id !== list.articleId && `draft:${b.room_id}` === roomId)?.id || list.branches.find(b => b.id !== list.articleId)?.id || '');
    return list;
  }

  async function perform(fn) {
    if (performing.current) return;
    performing.current = true;
    setBusy(true);
    setError('');
    setStatus('');
    try { await fn(); } catch (e) { setError(e.message); } finally { performing.current = false; setBusy(false); }
  }

  useEffect(() => { if (collabSynced) perform(refresh); }, [provider, roomId, collabSynced]);
  const selected = data?.branches.find(b => b.id === branchId);
  const main = data?.branches.find(b => b.id === data.articleId);
  const current = data?.branches.find(b => `draft:${b.room_id}` === roomId);
  const proposal = selected && selected.id !== data.articleId;
  const choices = () => Object.fromEntries((preview?.conflicts ?? []).filter(c => resolutions[c.key]?.side).map(c => [
    c.key, resolutions[c.key].side === 'manual' ? { side: 'manual', value: JSON.parse(manual[c.key] ?? JSON.stringify(c.main)) } : resolutions[c.key],
  ]));
  async function compare(a, b, view = data) {
    if (!b || a === b) return;
    const get = revisionId => request('revision', { revisionId });
    setPreview(null);
    const canCompareParent = !a || view?.owner || roomId?.startsWith('review:') || view?.revisions.some(r => r.id === a);
    const values = await Promise.all([a && canCompareParent ? get(a) : null, get(b)]);
    if (!canCompareParent) values[0] = values[1];
    setRight(b); setBaseline(a || ''); setComparison(values);
  }

  async function checkpoint() {
    if (!saveVersion) return;
    return new Promise((resolve, reject) => saveVersion(true, result => result ? resolve(result) : reject(new Error(articleText("Could not commit the draft.")))));
  }

  async function loadPreview(baseId) {
    const result = await request('preview', { branchId, baseId });
    setComparison(result.base ? [result.base, result.proposal] : null);
    setPreview(result);
    setResolutions({});
    setManual({});
  }

  const activeRevision = data?.revisions.find(r => r.id === right);
  const dateLabel = r => new Date(r.created_at).toLocaleString(document.documentElement.lang, { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
  useEffect(() => {
    if (!open || tab !== 'versions' || !data || busy || error || comparison) return;
    const revision = data.revisions.find(r => r.id === right) ?? data.revisions.find(r => r.id === current?.head_revision_id) ?? data.revisions[0];
    if (revision) perform(() => compare(revision.parent_id, revision.id));
  }, [open, tab, data, busy, error, comparison]);

  async function saveCheckpoint() {
    const id = await checkpoint();
    const list = await refresh();
    const r = list.revisions.find(r => r.id === id);
    if (r) await compare(r.parent_id, r.id, list);
  }
  function restore() {
    if (!confirm(articleText('Restore this version as a new main commit? The public version will not change.'))) return;
    perform(async () => {
      const result = await request('restore', { revisionId: right, targetId: main.head_revision_id });
      changeRoom(`draft:${result.roomId}`, true);
    });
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

  function importDraft() {
    try {
      const file = document.createElement('input');
      file.type = 'file'; file.accept = 'application/json';
      file.onchange = async () => {
        try {
          const draft = JSON.parse(await file.files[0].text());
          if (typeof draft.title !== 'string' || !draft.content || !confirm(articleText("Replace the active draft with the recovery file? Save or export this draft first."))) return;
          editor.commands.setContent(draft.content, { errorOnInvalidContent: true });
          const metadata = provider.document.getMap('article-metadata');
          metadata.set('title', draft.title);
          for (const key of ['excerpt', 'coverImage']) {
            if (typeof draft[key] === 'string' || draft[key] === null) metadata.set(key, draft[key]);
          }
        } catch { setError(articleText("Could not import this recovery file.")); }
      };
      file.click();
    } catch { setError(articleText("Could not open the recovery file.")); }
  }

  function inviteLink(path) {
    try { const url = new URL(instance || location.href); if (!['https:', 'http:'].includes(url.protocol)) return null; return url.origin + '/#' + path; } catch { return null; }
  }

  function copy(value) {
    perform(async () => {
      try { await navigator.clipboard.writeText(value); setStatus(articleText("Copied")); }
      catch { setStatus(articleText("Copy failed")); }
    });
  }

  const publishedRevision = data?.revisions.find(r => r.id === data.publishedRevisionId);
  const mainHead = data?.revisions.find(r => r.id === main?.head_revision_id);
  const proposals = (data?.branches ?? []).filter(b => b.id !== data.articleId);
  const proposalsOpen = proposals.filter(b => b.review_status !== 'merged').length;

  return <section className="article-history">
    <div className="article-history-actions">
      {current && current.id !== data.articleId && <strong className="branch-label">{articleText('Editing proposal')} · {current.name}</strong>}
      {roomId?.startsWith('review:') && <strong className="branch-label">{articleText('Article review')} · {articleText('Read only')}</strong>}
      {data?.owner && current && current.id !== main?.id && main && <button disabled={busy} onClick={()=>changeRoom('draft:'+main.room_id,true)}>{articleText('Return to main')}</button>}
      {current && current.id !== data.articleId && data.canEdit && <button className="primary" disabled={busy || !saveVersion} onClick={()=>perform(async()=>{ await new Promise((resolve,reject)=>saveVersion(false,r=>r===null?reject(new Error(articleText('Could not save the draft.'))):resolve())); })}>{articleText('Save Draft')}</button>}
      <button type="button" className="article-history-entry" aria-expanded={open} onClick={() => { setOpen(!open); if (!open) perform(refresh); }}>{articleText("History & proposals")}</button>
      {roomId?.startsWith('draft:') && hasRecovery && !collabSynced && <button type="button" onClick={downloadDraft}>{articleText("Export local draft")}</button>}
    </div>
    <dialog ref={drawer} className="article-history-panel" aria-label={articleText('History & proposals')} onClose={()=>setOpen(false)}>
      <header className="drawer-heading">
        <div><p className="history-eyebrow">{articleText('Article workspace')}</p><h2>{articleText('History & proposals')}</h2></div>
        <div className="history-header-actions">
          {data?.canEdit && tab === 'versions' && !!data.revisions.length && <button type="button" className="primary" disabled={busy || !saveVersion} onClick={() => perform(saveCheckpoint)}>{articleText('Save version')}</button>}
          <button type="button" className="history-close" onClick={() => setOpen(false)} aria-label={articleText('Close')}>×</button>
        </div>
      </header>

      {data && <div className="history-state">
        <div className="history-state-item"><span>{articleText('Main')}</span><strong>{mainHead ? dateLabel(mainHead) : articleText('No saved versions')}</strong></div>
        <div className="history-state-item"><span>{articleText('Published')}</span><strong>{publishedRevision ? dateLabel(publishedRevision) : articleText('Not published yet')}</strong></div>
        <div className="history-state-item"><span>{articleText('Proposals')}</span><strong>{proposals.length ? `${proposalsOpen} ${articleText('open')} / ${proposals.length}` : articleText('No proposals yet')}</strong></div>
      </div>}

      <div className="history-nav">
        <nav className="history-tabs" role="tablist" aria-label={articleText('History & proposals')}>{[['versions','Versions'],['proposals','Proposals']].map(([key,label]) =>
          <button type="button" role="tab" key={key} id={`history-tab-${key}`} aria-selected={tab === key} aria-pressed={tab === key} onClick={() => { setTab(key); setPreview(null); if (tab !== key) setComparison(null); }}>{articleText(label)}</button>)}</nav>
        <details className="history-overflow"><summary aria-label={articleText('More actions')}><svg width="20" height="20" viewBox="0 0 20 20" fill="currentColor" aria-hidden="true"><circle cx="4" cy="10" r="1.4"/><circle cx="10" cy="10" r="1.4"/><circle cx="16" cy="10" r="1.4"/></svg></summary>
          <div className="history-menu">
            <button type="button" disabled={busy} onClick={e => { e.currentTarget.closest('details').open = false; perform(refresh); }}>{articleText('Refresh')}</button>
            {data?.owner && data.revisions.find(r => r.id === main?.head_revision_id)?.merge_parent_id && <button type="button" disabled={busy} onClick={() => {
              if (confirm(articleText('Revert the current merge as a new commit? The published version will not change.'))) perform(async () => {
                const result = await request('revert', { revisionId: main.head_revision_id, targetId: main.head_revision_id });
                changeRoom(`draft:${result.roomId}`, true);
              });
            }}>{articleText('Revert latest merge')}</button>}
            {data?.owner && <>
              <button type="button" onClick={downloadDraft}>{articleText('Export local draft')}</button>
              <button type="button" disabled={busy || !editor} onClick={importDraft}>{articleText("Import recovery file")}</button>
            </>}
          </div>
        </details>
      </div>

      {error && <p className="history-notice history-notice-error" role="alert">{error}</p>}
      {status && <p className="history-notice" role="status">{status}</p>}
      {!data && !error && <p className="history-notice" role="status">{articleText(collabSynced ? 'Loading history' : 'Wait for the editor to connect.')}</p>}

      {data && tab === 'versions' && <div role="tabpanel" aria-labelledby="history-tab-versions" className="history-panel-body">
        <p className="history-hint">{articleText('Version hint')}</p>
        {!data.revisions.length ? <div className="history-empty">
          <svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true"><path d="M4 11a8 8 0 1 1 2 6m-2-6V5m0 6h6m2-4v5l3 2"/></svg>
          <h3>{articleText('No saved versions')}</h3><p>{articleText('First version hint')}</p>
          {data.canEdit && <button type="button" className="primary" disabled={busy || !saveVersion} onClick={() => perform(saveCheckpoint)}>{articleText('Save first version')}</button>}
        </div> : <div className="history-workspace">
          <aside className="history-timeline" aria-label={articleText('Versions')}><ul>
            {data.revisions.map(r => <li key={r.id}><button type="button" disabled={busy} aria-pressed={r.id === right} onClick={() => perform(() => compare(r.parent_id, r.id))}>
              <span className="history-dot" aria-hidden="true"/><span className="history-version-title">{r.title || articleText('Untitled')}</span>
              <small>{dateLabel(r)} · {r.author_name || articleText('Anonymous')}</small>
              <span className="history-badges">{r.id === current?.head_revision_id && <span>{articleText('Current')}</span>}{r.id === data.publishedRevisionId && <span>{articleText('Published')}</span>}{!r.parent_id && <span>{articleText('Initial version')}</span>}</span>
            </button></li>)}
          </ul></aside>
          <div className="history-detail" aria-busy={busy}>
            {comparison && activeRevision ? <><div className="history-detail-heading"><div><h3>{activeRevision.title || articleText('Untitled')}</h3><small>{dateLabel(activeRevision)} · {activeRevision.author_name || articleText('Anonymous')}</small></div>
              {data.owner && main?.head_revision_id && activeRevision.id !== main.head_revision_id && <button type="button" disabled={busy} onClick={restore}>{articleText('Restore to main')}</button>}</div>
              {data.revisions.some(r => r.id !== right && r.id !== activeRevision.parent_id) && <details className="history-baseline"><summary>{articleText('Choose another baseline')}</summary>
                <label>{articleText('Compare against')} <select value={baseline} disabled={busy} onChange={e => { const id = e.target.value; perform(() => compare(id, right)); }}>
                  {!data.revisions.some(r => r.id === activeRevision.parent_id) && <option value={activeRevision.parent_id ?? ''}>{articleText(activeRevision.parent_id ? 'Previous version' : 'Empty document')}</option>}
                  {data.revisions.filter(r => r.id !== right).map(r => <option key={r.id} value={r.id}>{dateLabel(r)} · {r.title || articleText('Untitled')}</option>)}
                </select></label></details>}
              {baseline && !data.owner && !roomId?.startsWith('review:') && !data.revisions.some(r => r.id === baseline) ? <div className="history-version-preview"><p>{articleText('Earlier version is not shared')}</p><strong>{comparison[1]?.title}</strong><div>{plain(comparison[1]?.content)}</div></div> : <SnapshotComparison values={comparison} oldLabel={baseline ? (data.revisions.find(r => r.id === baseline) ? dateLabel(data.revisions.find(r => r.id === baseline)) : articleText('Previous version')) : articleText('Empty document')} newLabel={dateLabel(activeRevision)} />}
            </> : <p className="history-notice">{articleText(busy ? 'Loading changes' : 'Choose a version to see changes')}</p>}
          </div>
        </div>}
      </div>}

      {data && tab === 'proposals' && <div role="tabpanel" aria-labelledby="history-tab-proposals" className="history-panel-body history-proposals">
        <p className="history-hint">{articleText('Proposal hint')}</p>
        {proposals.length ? <ul className="proposal-list">{proposals.map(b => <li key={b.id}><button type="button" aria-pressed={b.id === branchId} onClick={() => { setBranchId(b.id); setPreview(null); setComparison(null); }}><strong>{b.name}</strong><small>{b.review_status ? reviewStatusLabel(b.review_status) : articleText('Proposal draft')}</small></button></li>)}</ul> : <p className="history-notice">{articleText('No proposals yet')}</p>}
        {proposal && <div className="proposal-card">
          <ol className="proposal-steps" aria-label={articleText('Proposal progress')}>
            {STEPS.map((label, index) => <li key={label} aria-current={index === stepIndex(selected.review_status) ? 'step' : undefined} className={index <= stepIndex(selected.review_status) ? 'done' : ''}>{articleText(label)}</li>)}
          </ol>
          {selected.review_status === 'changes_requested' && <p className="history-notice history-notice-warn">{articleText('Changes requested')}</p>}
          {selected.review_status === 'outdated' && <p className="history-notice history-notice-warn">{articleText('A newer version needs review')}</p>}

          {data.owner && selected.id !== current?.id && selected.review_status !== 'merged' && <button type="button" disabled={busy || !provider?.synced} onClick={() => perform(async () => {
            await request('list');
            changeRoom(`draft:${selected.room_id}`);
          })}>{articleText("Open branch editor")}</button>}

          {data.owner && <div className="proposal-row">
            <input aria-label={articleText("Reviewer username")} value={reviewer} placeholder={articleText("Reviewer username (optional)")} onChange={e => setReviewer(e.target.value)} />
            <button type="button" disabled={busy || !selected.head_revision_id || ['pending','approved','merged'].includes(selected.review_status)} onClick={() => perform(async () => {
              await request('submit', { branchId, username: reviewer }); await refresh();
            })}>{articleText("Submit for review")}</button>
            {selected.review_revision_id && <button type="button" disabled={busy || selected.review_status === 'merged'} onClick={() => perform(async () => {
              await request('withdraw', { branchId }); await refresh();
            })}>{articleText("Withdraw review")}</button>}
          </div>}

          {selected.review_revision_id === selected.head_revision_id && selected.review_revision_id && selected.review_status === 'pending' &&
            (!data.owner || !selected.reviewer_id) && <div className="proposal-row">
              {[true, false].map(approve => <button key={String(approve)} type="button" className={approve ? 'primary' : ''} disabled={busy} onClick={() => perform(async () => {
                await request('review', { branchId, revisionId: selected.review_revision_id, approve }); await refresh();
              })}>{approve ? articleText("Approve") : articleText("Request changes")}</button>)}
            </div>}

          {data.owner && <details className="proposal-create"><summary>{articleText("Invite collaborators")}</summary>
            <div className="proposal-row">
              <input aria-label={articleText("Proposal editor username")} value={editorName} placeholder={articleText("Editor username")} onChange={e => setEditorName(e.target.value)} />
              <button type="button" disabled={busy || selected.review_status === 'merged'} onClick={() => perform(async () => {
                await request('invite', { branchId, username: editorName }); await refresh();
              })}>{editorName.trim() ? articleText("Invite editor") : articleText("Remove editor")}</button>
            </div>
          </details>}

          {(selected.review_revision_id || selected.editor_id) && <div className="proposal-links">
            {selected.reviewer_id && selected.review_revision_id && <div className="proposal-link"><span>{articleText("Review code:")}</span><code>{selected.review_revision_id}</code>
              <button type="button" disabled={busy} onClick={() => copy(selected.review_revision_id)}>{articleText("Copy")}</button>
              {inviteLink(`/articles/review/${selected.review_revision_id}`) && <a href={inviteLink(`/articles/review/${selected.review_revision_id}`)} target="_blank" rel="noreferrer">{articleText("Public link")}</a>}
            </div>}
            {selected.editor_id && <div className="proposal-link"><span>{articleText("Editor code:")}</span><code>draft:{selected.room_id}</code>
              <button type="button" disabled={busy} onClick={() => copy(`draft:${selected.room_id}`)}>{articleText("Copy")}</button>
              {inviteLink(`/articles/proposal/${selected.room_id}`) && <a href={inviteLink(`/articles/proposal/${selected.room_id}`)} target="_blank" rel="noreferrer">{articleText("Public link")}</a>}
            </div>}
          </div>}

          {data.owner && <button type="button" disabled={busy || selected.review_status === 'merged' || !main?.head_revision_id || !selected.head_revision_id}
            onClick={() => perform(() => loadPreview())}>{articleText("Preview merge")}</button>}
        </div>}

        {data.owner && (right || current?.head_revision_id) && <details className="proposal-create"><summary>{articleText('Create proposal')}</summary>
          <div className="proposal-row">
            <input aria-label={articleText("Proposal name")} value={name} placeholder={articleText("Proposal name")} onChange={e => setName(e.target.value)} />
            <button type="button" disabled={busy || !name.trim() || !(right || current?.head_revision_id)} onClick={() => perform(async () => {
              const next = await request('fork', { name, revisionId: right || current.head_revision_id });
              changeRoom(`draft:${next.roomId}`);
            })}>{articleText("Fork selected version")}</button>
          </div>
        </details>}

        {comparison && !preview && <SnapshotComparison values={comparison} />}
      </div>}

      {preview?.alternatives && <fieldset className="merge-fieldset"><legend>{articleText("Choose the common base for this merge")}</legend>
        {preview.alternatives.map(base => <button type="button" key={base.id} disabled={busy} onClick={() => perform(() => loadPreview(base.id))}>
          {base.title} · {base.id.slice(0, 8)}
        </button>)}
      </fieldset>}
      {preview?.conflicts && <div className="merge-conflicts">
        <h4>{articleText("Merge conflicts")}</h4>
        {preview.conflicts.map(conflict => <fieldset key={conflict.key} className="merge-fieldset">
          <legend>{articleText("Changed in both")}</legend>
          <div className="merge-sides">
            {['main', 'proposal'].map(side => <label key={side} className={`merge-side${resolutions[conflict.key]?.side === side ? ' chosen' : ''}`}>
              <input type="radio" name={`conflict-${conflict.key}`} value={side} checked={resolutions[conflict.key]?.side === side} onChange={() => setResolutions({ ...resolutions, [conflict.key]: { side } })} />
              <span className="merge-side-label">{articleText(side === 'main' ? 'Main' : 'Proposal')}</span>
              <pre>{typeof conflict[side] === "string" ? conflict[side] : plain(conflict[side]) || JSON.stringify(conflict[side])}</pre>
            </label>)}
          </div>
          <details className="merge-advanced"><summary>{articleText("Edit structured value")}</summary>
            <textarea aria-label={articleText("Manual resolution JSON")} value={manual[conflict.key] ?? JSON.stringify(conflict.main)}
              onChange={e => { setManual({ ...manual, [conflict.key]: e.target.value }); setResolutions({ ...resolutions, [conflict.key]: { side: 'manual' } }); }} />
          </details>
        </fieldset>)}
        {preview.conflicts.length > 0 && <button type="button" disabled={busy} onClick={() => perform(async () => {
          const result = await request('preview', { branchId, baseId: preview.baseId, resolutions: choices() });
          if (result.targetId !== preview.targetId || result.sourceId !== preview.sourceId) throw new Error(articleText("A branch changed. Reopen the preview."));
          setPreview({ ...result, conflicts: preview.conflicts });
        })}>{articleText("Preview resolutions")}</button>}
        <h4>{articleText("Merge preview")}</h4><SnapshotComparison values={[preview.main, preview.snapshot]} />
        <button type="button" className="primary" disabled={busy || selected?.review_status !== 'approved' || preview.conflicts.some(c => !resolutions[c.key]?.side)}
          onClick={() => perform(async () => {
            const result = await request('merge', { branchId, targetId: preview.targetId, sourceId: preview.sourceId, baseId: preview.baseId, resolutions: choices() });
            changeRoom(`draft:${result.roomId}`, true);
          })}>{articleText("Merge without publishing")}</button>
      </div>}
    </dialog>
  </section>;
}

function plain(node) {
  if (!node) return '';
  if (node.type === 'text') return node.text;
  if (node.type === 'image') return `[${articleText("Image")}: ${node.attrs?.alt ?? node.attrs?.src ?? ''}]`;
  if (node.type === 'hardBreak') return '\n';
  return (node.content ?? []).map(plain).join(node.type === 'paragraph' || node.type === 'heading' ? '' : '\n');
}

function SnapshotComparison({ values, oldLabel, newLabel }) {
  const [before, after] = values;
  const rows = useMemo(() => changedBlocks(before, after, plain), [before, after]);
  if (!rows.length) return <p className="history-identical" role="status">{articleText('No differences')}</p>;
  const count = kind => rows.filter(row => row.runs.some(run => run.kind === kind)).length;
  const render = (row, side) => {
    const removed = side === 'before';
    const kind = removed ? 'removed' : 'added';
    const value = row[side];
    const changed = row.runs.some(r => r.kind === kind) || (!!value && !row[removed ? 'after' : 'before']);
    return <div className={`diff-cell diff-${side}${changed ? ' diff-'+kind : ''}${value ? '' : ' diff-gap'}`}>
      {value && <><span className="diff-gutter" aria-hidden="true">{changed ? (removed ? '−' : '+') : ''}</span><div className="diff-text">
        <small className="diff-side-label">{articleText(removed ? 'Before' : 'After')} · {removed ? (oldLabel ?? before?.title ?? articleText('Empty document')) : (newLabel ?? after?.title)}</small>
        {value.index < 0 && <small>{articleText('Article title')}</small>}
        {row.runs.filter(r => r.kind === 'same' || r.kind === kind).map((r, i) => r.kind === 'same' ? <span key={i}>{r.text}</span> : removed ? <del key={i}>{r.text}</del> : <ins key={i}>{r.text}</ins>)}
      </div></>}
    </div>;
  };
  return <section className="article-history-comparison" aria-label={articleText('Compare')}>
    <div className="diff-summary"><span className="diff-add-stat">+ {count('added')} {articleText('Blocks with additions')}</span><span className="diff-del-stat">− {count('removed')} {articleText('Blocks with deletions')}</span></div>
    <div className="diff-head"><div><strong>{articleText('Before')}</strong><small>{oldLabel ?? before?.title ?? articleText('Empty document')}</small></div><div><strong>{articleText('After')}</strong><small>{newLabel ?? after?.title}</small></div></div>
    {rows.map((row,i) => <div className="diff-row" key={i}>
      {(row.moved || row.format) && <div className="diff-note">{[row.moved && articleText('Order changed'), row.format && articleText('Formatting or attributes changed')].filter(Boolean).join(' · ')}</div>}
      {render(row,'before')}{render(row,'after')}
    </div>)}
  </section>;
}
