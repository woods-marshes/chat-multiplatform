export function groupsFor(annotations) {
  const items = annotations.filter(i => !i.hidden && !i.fullArticle && i.position);
  const groups = [];
  const sameBlock = (a,b) => a.block === b.block && (a.endBlock ?? a.block) === (b.endBlock ?? b.block);
  for (const item of [...items].sort((a,b) => a.position.block-b.position.block || a.position.start-b.position.start || b.position.end-a.position.end)) {
    const p = item.position;
    const single = (p.endBlock ?? p.block) === p.block;
    const parents = groups.filter(g => sameBlock(g.selection,p) && g.selection.start <= p.start && g.selection.end >= p.end && (single || (g.selection.start === p.start && g.selection.end === p.end)));
    if (!parents.length) groups.push({selection:p,items:[item]});
    else for (const g of parents) g.items.push(item);
  }
  return groups.map(({selection,items}) => ({selection, ids:items.map(i=>i.id), highlights:new Set(items.filter(i=>!i.discussion).map(i=>i.author)).size,
    comments:new Set(items.flatMap(i=>i.commenters ?? (i.messages ?? []).filter(m=>m.text!=null).map(m=>m.author))).size,
    mine:items.find(i=>i.canDelete && i.position.start===selection.start && i.position.end===selection.end)?.id ?? null}));
}
