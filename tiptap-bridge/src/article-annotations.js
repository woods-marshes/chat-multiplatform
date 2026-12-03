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
  const block = blocks.findIndex(node => node.contains(range.startContainer) && node.contains(range.endContainer));
  if (block < 0) return null;
  const element = blocks[block];
  const start = offsetIn(element, range.startContainer, range.startOffset);
  const end = offsetIn(element, range.endContainer, range.endOffset);
  const quote = segments(element).map(x => x.text).join('').slice(start, end);
  return start >= 0 && end > start && quote.trim() && quote.length <= 1000 ? { block, start, end, quote } : null;
}

function annotationRange(root, position) {
  const block = root.children[position.block];
  if (!block) return null;
  const items = segments(block);
  const text = items.map(x => x.text).join('');
  if (text.slice(position.start, position.end) !== position.quote) return null;
  const range = block.ownerDocument.createRange();
  const point = (offset, assign) => {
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
  return point(position.start, (node, offset) => range.setStart(node, offset)) &&
    point(position.end, (node, offset) => range.setEnd(node, offset)) ? range : null;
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
    if (overlay) {
      overlay.remove();
      window.removeEventListener('resize', refreshOverlay);
      window.removeEventListener('scroll', refreshOverlay, true);
    }
    document.removeEventListener('selectionchange', onSelection);
    if (highlight && window.CSS.highlights.get(highlightName) === highlight) window.CSS.highlights.delete(highlightName);
  };
}
