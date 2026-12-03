const blockSelector = ':scope > *';

function segments(block) {
  const nodes = [];
  const visit = node => {
    if (node.nodeType === 3) nodes.push({ node, text: node.data });
    else if (node.nodeName === 'BR' && !node.classList.contains('ProseMirror-trailingBreak')) nodes.push({ node, text: '\n' });
    else for (const child of node.childNodes) visit(child);
  };
  visit(block);
  return nodes;
}

function size(node) {
  if (node.nodeType === 3) return node.data.length;
  if (node.nodeName === 'BR' && !node.classList.contains('ProseMirror-trailingBreak')) return 1;
  return Array.from(node.childNodes).reduce((sum, child) => sum + size(child), 0);
}

function offsetIn(block, node, offset) {
  let count = node.nodeType === 3 ? offset : Array.from(node.childNodes).slice(0, offset).reduce((sum, child) => sum + size(child), 0);
  while (node !== block) {
    let previous = node.previousSibling;
    while (previous) { count += size(previous); previous = previous.previousSibling; }
    node = node.parentNode;
    if (!node) return -1;
  }
  return count;
}

export function readArticleSelection(root, selection) {
  if (!selection || !selection.rangeCount || selection.isCollapsed) return null;
  const range = selection.getRangeAt(0);
  const blocks = [...root.querySelectorAll(blockSelector)];
  const first = blocks.findIndex(node => node.contains(range.startContainer));
  const last = blocks.findIndex(node => node.contains(range.endContainer));
  if (first < 0 || last < first || last - first > 15) return null;
  const start = offsetIn(blocks[first], range.startContainer, range.startOffset);
  const end = offsetIn(blocks[last], range.endContainer, range.endOffset);
  if (start < 0 || end < 0) return null;
  const quote = selectionText(blocks.slice(first, last + 1), start, end);
  return quote.trim() && quote.length <= 1000 ? { block: first, start, end, quote, ...(first !== last && { endBlock: last }) } : null;
}

function selectionText(blocks, start, end) {
  return blocks.map((block, i) => {
    const text = segments(block).map(segment => segment.text).join('');
    return text.slice(i ? 0 : start, i === blocks.length - 1 ? end : undefined);
  }).join('\n');
}

function annotationRange(root, position) {
  const last = position.endBlock ?? position.block;
  const blocks = Array.from(root.children).slice(position.block, last + 1);
  const block = blocks[0];
  if (!block || blocks.length !== last - position.block + 1 || selectionText(blocks, position.start, position.end) !== position.quote) return null;
  const range = block.ownerDocument.createRange();
  const point = (items, offset, assign) => {
    for (const item of items) {
      const length = item.text.length;
      if (offset <= length && item.node.nodeType === 3) { assign(item.node, offset); return true; }
      if (offset <= length && item.node.nodeName === 'BR') {
        assign(item.node.parentNode, Array.from(item.node.parentNode.childNodes).indexOf(item.node) + offset);
        return true;
      }
      offset -= length;
    }
    return false;
  };
  return point(segments(block), position.start, (node, offset) => range.setStart(node, offset)) &&
    point(segments(blocks.at(-1)), position.end, (node, offset) => range.setEnd(node, offset)) ? range : null;
}

export function bindArticleAnnotations(root, model, emit) {
  const document = root.ownerDocument;
  const window = document.defaultView;
  const ranges = new Map();
  const ordered = [...(model.annotations ?? [])].sort((a, b) => Number(Boolean(b.discussion)) - Number(Boolean(a.discussion)));
  for (const item of ordered) {
    const range = item.position && annotationRange(root, item.position);
    if (range) ranges.set(item.id, range);
  }
  const bubbles = document.createElement('div');
  bubbles.className = 'annotation-overlay annotation-bubbles';
  document.body.append(bubbles);
  const refreshBubbles = () => {
    const groups = new Map();
    for (const item of ordered) {
      if (!item.discussion || item.hidden || !item.messageCount) continue;
      const rect = Array.from(ranges.get(item.id)?.getClientRects() ?? []).at(-1);
      if (!rect || rect.bottom < 0 || rect.top >= window.innerHeight) continue;
      const key = Math.round(rect.top / 12);
      const group = groups.get(key) ?? { rect, item, count: 0 };
      group.rect = group.rect.right > rect.right ? group.rect : rect;
      group.count += item.messageCount;
      groups.set(key, group);
    }
    bubbles.replaceChildren(...Array.from(groups.values(), ({ rect, item, count }) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'annotation-bubble';
      button.textContent = `💬 ${count}`;
      button.setAttribute('aria-label', `Open ${count} comments`);
      button.style.top = `${rect.top}px`;
      button.style.left = `${Math.min(rect.right + 5, window.innerWidth - 49)}px`;
      button.onclick = () => emit({ threadId: item.id });
      return button;
    }));
  };
  let frame = 0;
  const scheduleBubbles = () => {
    if (!frame) frame = window.requestAnimationFrame(() => { frame = 0; refreshBubbles(); });
  };
  refreshBubbles();
  window.addEventListener('resize', scheduleBubbles);
  window.addEventListener('scroll', scheduleBubbles, true);
  const layout = window.ResizeObserver && new window.ResizeObserver(scheduleBubbles);
  layout?.observe(root);
  root.addEventListener('load', scheduleBubbles, true);
  const highlightName = 'article-shared-annotation';
  const highlight = window.Highlight && new window.Highlight(...ranges.values());
  if (highlight) window.CSS.highlights.set(highlightName, highlight);
  const overlay = !highlight && document.createElement('div');
  let refreshOverlay;
  if (overlay) {
    overlay.className = 'annotation-overlay';
    overlay.setAttribute('aria-hidden', 'true');
    document.body.append(overlay);
    refreshOverlay = () => {
      overlay.replaceChildren(...[...ranges.values()].flatMap(range => [...range.getClientRects()]).map(rect => {
        const mark = document.createElement('span');
        Object.assign(mark.style, { left: `${rect.x}px`, top: `${rect.y}px`, width: `${rect.width}px`, height: `${rect.height}px` });
        return mark;
      }));
    };
    refreshOverlay();
    window.addEventListener('resize', refreshOverlay);
    window.addEventListener('scroll', refreshOverlay, true);
  }
  const onSelection = () => {
    const selection = window.getSelection();
    if (selection?.anchorNode && !root.contains(selection.anchorNode)) return;
    emit({ selection: readArticleSelection(root, selection) });
  };
  const onClick = event => {
    if (!window.getSelection()?.isCollapsed || event.target.closest?.('a')) return;
    for (const [id, range] of ranges) {
      if (Array.from(range.getClientRects()).some(r => event.clientX >= r.left && event.clientX <= r.right && event.clientY >= r.top && event.clientY <= r.bottom)) {
        emit({ threadId: id });
        break;
      }
    }
  };
  const focused = model.focus?.id && ranges.get(model.focus.id);
  if (focused) focused.startContainer.parentElement?.scrollIntoView({ block: 'center' });
  root.addEventListener('click', onClick);
  document.addEventListener('selectionchange', onSelection);
  return () => {
    root.removeEventListener('click', onClick);
    root.removeEventListener('load', scheduleBubbles, true);
    window.removeEventListener('resize', scheduleBubbles);
    window.removeEventListener('scroll', scheduleBubbles, true);
    layout?.disconnect();
    if (frame) window.cancelAnimationFrame(frame);
    bubbles.remove();
    if (overlay) {
      overlay.remove();
      window.removeEventListener('resize', refreshOverlay);
      window.removeEventListener('scroll', refreshOverlay, true);
    }
    document.removeEventListener('selectionchange', onSelection);
    if (highlight && window.CSS.highlights.get(highlightName) === highlight) window.CSS.highlights.delete(highlightName);
  };
}
