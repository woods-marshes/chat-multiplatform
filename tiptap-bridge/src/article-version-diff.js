const segmenter = typeof Intl.Segmenter === 'function' ? new Intl.Segmenter(undefined, { granularity: 'grapheme' }) : null;
const units = text => segmenter ? Array.from(segmenter.segment(text), part => part.segment) : Array.from(text);

export function textChanges(before, after) {
  const a = units(before), b = units(after);
  const runs = [];
  const push = (kind, text) => {
    if (!text) return;
    if (runs.at(-1)?.kind === kind) runs.at(-1).text += text;
    else runs.push({ kind, text });
  };
  let start = 0, end = 0;
  while (start < Math.min(a.length, b.length) && a[start] === b[start]) start++;
  while (end < Math.min(a.length, b.length) - start && a[a.length - 1 - end] === b[b.length - 1 - end]) end++;
  push('same', a.slice(0, start).join(''));
  const x = a.slice(start, a.length - end), y = b.slice(start, b.length - end);
  if (!x.length || !y.length || x.length * y.length > 200_000) {
    // shortcut: mark the middle of oversized replacements as one change, until a linear-space diff is needed.
    push('removed', x.join('')); push('added', y.join(''));
  } else {
    const stride = y.length + 1;
    const lengths = new Uint32Array((x.length + 1) * stride);
    for (let i = x.length - 1; i >= 0; i--) for (let j = y.length - 1; j >= 0; j--) {
      const p = i * stride + j;
      lengths[p] = x[i] === y[j] ? 1 + lengths[p + stride + 1] : Math.max(lengths[p + stride], lengths[p + 1]);
    }
    let i = 0, j = 0;
    while (i < x.length || j < y.length) {
      if (i < x.length && j < y.length && x[i] === y[j]) { push('same', x[i++]); j++; }
      else if (i < x.length && (j === y.length || lengths[(i + 1) * stride + j] >= lengths[i * stride + j + 1])) push('removed', x[i++]);
      else push('added', y[j++]);
    }
  }
  if (end) push('same', a.slice(-end).join(''));
  return runs;
}

export function changedBlocks(before, after, plain) {
  const blocks = (snapshot) => (snapshot?.content?.content ?? []).map((node, index) => ({ node, index, text: plain(node) }));
  const old = blocks(before), next = blocks(after);
  const pairs = new Map(), matched = new Set();
  const connect = (i, b) => { pairs.set(b.index, old[i]); matched.add(i); };
  const ids = new Map(old.filter(a => a.node.attrs?.blockId).map(a => [a.node.attrs.blockId, a.index]));
  for (const b of next) {
    const i = ids.get(b.node.attrs?.blockId);
    if (i !== undefined && !matched.has(i)) connect(i, b);
  }
  // Legacy blocks do not have IDs. Match identical text before falling back to position.
  const legacy = new Map();
  for (const a of old) if (!matched.has(a.index)) {
    const key = a.node.type + '\0' + a.text;
    if (!legacy.has(key)) legacy.set(key, []);
    legacy.get(key).push(a.index);
  }
  for (const b of next) if (!pairs.has(b.index)) {
    const list = legacy.get(b.node.type + '\0' + b.text);
    while (list?.length && matched.has(list[0])) list.shift();
    const i = list?.[0];
    if (i !== undefined && (!old[i].node.attrs?.blockId || !b.node.attrs?.blockId)) connect(i, b);
  }
  for (const b of next) if (!pairs.has(b.index)) {
    const a = old[b.index];
    if (a && !matched.has(a.index) && a.node.type === b.node.type && (!a.node.attrs?.blockId || !b.node.attrs?.blockId)) connect(a.index, b);
  }
  const oldOrder = old.filter(a => matched.has(a.index));
  let rank = 0;
  const rows = [];
  const add = (a, b, moved = false) => {
    const format = !!(a && b && a.text === b.text && JSON.stringify(a.node) !== JSON.stringify(b.node));
    if (a && b && a.text === b.text && !moved && !format) return;
    rows.push({ before: a, after: b, moved, format, runs: textChanges(a?.text ?? '', b?.text ?? '') });
  };
  if ((before?.title ?? '') !== (after?.title ?? '')) {
    const title = (s) => s ? { index: -1, text: s.title ?? '' } : null;
    add(title(before), title(after));
  }
  let cursor = 0;
  for (const b of next) {
    const a = pairs.get(b.index);
    if (a) {
      while (cursor < a.index) { if (!matched.has(cursor)) add(old[cursor], null); cursor++; }
    }
    add(a, b, !!a && oldOrder[rank++].index !== a.index);
  }
  while (cursor < old.length) { if (!matched.has(cursor)) add(old[cursor], null); cursor++; }
  return rows;
}
