import { isDeepStrictEqual as equal } from 'node:util';

const graphemes = new Intl.Segmenter(undefined, { granularity: 'grapheme' });

function textTokens(content) {
  if (!content.every(node => node.type === 'text')) return null;
  return content.flatMap(node => Array.from(graphemes.segment(node.text), ({ segment }) =>
    ({ text: segment, marks: node.marks ?? [] })));
}

function textNodes(tokens) {
  const output = [];
  for (const token of tokens) {
    const last = output.at(-1);
    if (last && equal(last.marks ?? [], token.marks)) last.text += token.text;
    else output.push({ type: 'text', text: token.text, ...(token.marks.length ? { marks: token.marks } : {}) });
  }
  return output;
}

function edits(base, variant) {
  let start = 0;
  let end = base.length;
  let right = variant.length;
  while (start < end && start < right && equal(base[start], variant[start])) start++;
  while (end > start && right > start && equal(base[end - 1], variant[right - 1])) { end--; right--; }
  const n = end - start;
  const m = right - start;
  if (!n || !m) return n || m ? [{ start, end, tokens: variant.slice(start, right) }] : [];
  // shortcut: treat very large changed spans as a single edit; use a linear-space diff if large overlaps become common.
  if ((n + 1) * (m + 1) > 1_000_000) return [{ start, end, tokens: variant.slice(start, right) }];
  const stride = m + 1;
  const lcs = new Uint32Array((n + 1) * stride);
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      const k = i * stride + j;
      lcs[k] = equal(base[i + start], variant[j + start]) ? lcs[k + stride + 1] + 1 : Math.max(lcs[k + 1], lcs[k + stride]);
    }
  }
  const changes = [];
  let i = 0;
  let j = 0;
  let change;
  while (i < n || j < m) {
    if (i < n && j < m && equal(base[i + start], variant[j + start])) {
      change = undefined;
      i++;
      j++;
    } else {
      if (!change) {
        change = { start: i + start, end: i + start, tokens: [] };
        changes.push(change);
      }
      if (j < m && (i === n || lcs[i * stride + j + 1] > lcs[(i + 1) * stride + j])) change.tokens.push(variant[start + j++]);
      else change.end = start + ++i;
    }
  }
  return changes;
}

function mergeText(base, main, proposal) {
  let a = textTokens(base);
  const b = textTokens(main);
  const c = textTokens(proposal);
  if (!a || !b || !c) return null;
  const left = edits(a, b);
  const right = edits(a, c);
  for (const x of left) {
    for (const y of right) {
      if (!equal(x, y) && (x.start === y.start || (x.start < y.end && y.start < x.end))) return null;
    }
  }
  const changes = left.concat(right.filter(y => !left.some(x => equal(x, y)))).sort((x, y) => y.start - x.start);
  for (const { start, end, tokens } of changes) {
    a = a.slice(0, start).concat(tokens, a.slice(end));
  }
  return textNodes(a);
}

function indexed(blocks) {
  const ids = blocks.map(block => block.attrs?.blockId);
  return ids.every(id => typeof id === 'string' && id.length > 0) && new Set(ids).size === ids.length
    ? new Map(ids.map((id, i) => [id, blocks[i]])) : null;
}

export function mergeArticle(base, main, proposal, resolutions = {}) {
  const conflicts = [];
  const resolve = (key, before, left, right, force = false) => {
    if (!force && (equal(left, right) || equal(before, right))) return left;
    if (!force && equal(before, left)) return right;
    const resolution = Object.hasOwn(resolutions, key) ? resolutions[key] : null;
    if (resolution?.side === 'main') return left;
    if (resolution?.side === 'proposal') return right;
    if (resolution?.side === 'manual' && Object.hasOwn(resolution, 'value')) return resolution.value;
    conflicts.push({ key, base: before ?? null, main: left ?? null, proposal: right ?? null });
    return left;
  };
  const mergeBlock = (before, left, right, id) => {
    if (equal(left, right) || equal(before, right)) return left;
    if (equal(before, left)) return right;
    if (!before || !left || !right || left.type !== before.type || right.type !== before.type) {
      return resolve(`block:${id}`, before, left, right);
    }
    const contentKey = `text:${id}`;
    const { content: beforeContent = [], ...beforeNode } = before;
    const { content: leftContent = [], ...leftNode } = left;
    const { content: rightContent = [], ...rightNode } = right;
    const attrs = {};
    for (const key of new Set([...Object.keys(beforeNode.attrs ?? {}), ...Object.keys(leftNode.attrs ?? {}), ...Object.keys(rightNode.attrs ?? {})])) {
      const value = resolve(`attr:${id}:${key}`, beforeNode.attrs?.[key], leftNode.attrs?.[key], rightNode.attrs?.[key]);
      if (value !== undefined) attrs[key] = value;
    }
    const marks = resolve(`marks:${id}`, beforeNode.marks, leftNode.marks, rightNode.marks);
    const content = equal(leftContent, rightContent) || equal(beforeContent, rightContent) ? leftContent
      : equal(beforeContent, leftContent) ? rightContent
      : mergeText(beforeContent, leftContent, rightContent) ?? resolve(contentKey, beforeContent, leftContent, rightContent);
    return { type: left.type, attrs, ...(marks?.length ? { marks } : {}), ...(content?.length ? { content } : {}) };
  };
  const mergeBlocks = (before, left, right, key) => {
    if (equal(left, right) || equal(before, right)) return left;
    if (equal(before, left)) return right;
    const a = indexed(before);
    const b = indexed(left);
    const c = indexed(right);
    if (!a || !b || !c) return resolve(`structure:${key}`, before, left, right);
    const all = [...new Set([...a.keys(), ...b.keys(), ...c.keys()])];
    const merged = new Map(all.map(id => [id, mergeBlock(a.get(id), b.get(id), c.get(id), id)]).filter(([, node]) => node != null));
    const kept = [...merged.keys()];
    const pos = [a, b, c].map(map => new Map([...map.keys()].map((id, i) => [id, i])));
    const edge = new Map(kept.map(id => [id, []]));
    const degree = new Map(kept.map(id => [id, 0]));
    let ambiguous = false;
    // An agreed relative order or a one-sided move adds a constraint. Incompatible destinations form a cycle.
    for (let i = 0; i < kept.length; i++) for (let j = i + 1; j < kept.length; j++) {
      const x = kept[i];
      const y = kept[j];
      const [v, l, r] = pos.map(p => p.has(x) && p.has(y) ? p.get(x) < p.get(y) : null);
      const order = l === r || r === null ? l : l === null || l === v ? r : r === v ? l : null;
      if (order === null) {
        if (l !== null && r !== null) ambiguous = true;
        continue;
      }
      edge.get(order ? x : y).push(order ? y : x);
      const next = order ? y : x;
      degree.set(next, degree.get(next) + 1);
    }
    const order = [];
    const ready = kept.filter(id => degree.get(id) === 0);
    while (ready.length) {
      if (ready.length > 1) ambiguous = true;
      const id = ready.shift();
      order.push(id);
      for (const target of edge.get(id)) {
        degree.set(target, degree.get(target) - 1);
        if (degree.get(target) === 0) ready.push(target);
      }
    }
    if (!ambiguous && order.length === kept.length) return order.map(id => merged.get(id));
    const selected = resolve(`order:${key}`, [...a.keys()], [...b.keys()], [...c.keys()], true);
    if (!Array.isArray(selected) || selected.some(id => typeof id !== 'string')) throw new Error('Order must be a list of block IDs.');
    return [...new Set([...selected, ...kept])].filter(id => merged.has(id)).map(id => merged.get(id));
  };
  const content = mergeBlocks(base.content.content ?? [], main.content.content ?? [], proposal.content.content ?? [], 'document');
  return {
    conflicts,
    snapshot: {
      title: resolve('title', base.title, main.title, proposal.title),
      excerpt: resolve('excerpt', base.excerpt, main.excerpt, proposal.excerpt),
      coverImage: resolve('coverImage', base.coverImage, main.coverImage, proposal.coverImage),
      content: { type: 'doc', content },
    },
  };
}

export function mergeBases(graph, left, right) {
  const ancestors = head => {
    const seen = new Set();
    const stack = [head];
    while (stack.length) {
      const id = stack.pop();
      if (seen.has(id)) continue;
      if (!graph.has(id)) throw new Error('Missing revision');
      seen.add(id);
      stack.push(...graph.get(id));
    }
    return seen;
  };
  const ancestorsRight = ancestors(right);
  const common = new Set([...ancestors(left)].filter(id => ancestorsRight.has(id)));
  const shadowed = new Set();
  for (const id of common) {
    for (const parent of graph.get(id)) {
      if (common.has(parent)) shadowed.add(parent);
    }
  }
  return [...common].filter(id => !shadowed.has(id));
}
