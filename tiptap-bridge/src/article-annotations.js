import { groupsFor } from './highlight-groups.js';
import { articleText } from './article-strings.js';
const blockSelector = ':scope > *';

function segments(block) {
  const nodes = [];
  const visit = node => {
    if (node.nodeType === 1 && node.hasAttribute("data-annotation-marker")) return;
    if (node.nodeType === 3) nodes.push({ node, text: node.data });
    else if (node.nodeName === 'BR' && !node.classList.contains('ProseMirror-trailingBreak')) nodes.push({ node, text: '\n' });
    else for (const child of node.childNodes) visit(child);
  };
  visit(block);
  return nodes;
}

function size(node) {
  if (node.nodeType === 1 && node.hasAttribute("data-annotation-marker")) return 0;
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
  const groups = groupsFor(model.annotations ?? []);
  const placements = groups.map(g=>({g, range:annotationRange(root,g.selection)})).filter(e=>e.range);
  const markers = [], splits = [];
  const showGroup = (g, rect, x) => { shown = true; emit({tool:payload(g.selection,g,rect,x,true)}); };
  function payload(selection,group,rect,x,existing) {
    const clamp = n => Math.max(0,Math.min(1,n));
    return {selection,group,existing,valid:(selection.endBlock ?? selection.block) === selection.block && selection.quote.length<=1000,
      x:clamp(x/window.innerWidth),top:clamp(rect.top/window.innerHeight),bottom:clamp(rect.bottom/window.innerHeight)};
  }
  // Insert empty, text-free controls in reverse order. Only undo our own text splits on disposal.
  for (const {g,range} of [...placements].sort((a,b)=>b.range.compareBoundaryPoints(window.Range.END_TO_END,a.range))) {
    if (!g.comments) continue;
    const button=document.createElement('button'); button.type='button';button.className='annotation-inline-marker';button.dataset.annotationMarker='';
    button.setAttribute('aria-label',articleText('Open comments')+' ('+g.comments+')');
    const end=range.cloneRange();end.collapse(false);const node=end.startContainer;
    if(node.nodeType===3){const tail=node.splitText(end.startOffset);tail.before(button);splits.push([node,tail]);} else end.insertNode(button);
    button.onclick=e=>{e.stopPropagation();emit({tool:null,openGroup:g});}; markers.push(button);
  }
  const ranges=placements.map(({g})=>({g,range:annotationRange(root,g.selection)})).filter(e=>e.range);
  const name='article-shared-annotation';const highlight=window.Highlight && new window.Highlight(...ranges.map(e=>e.range));
  const overlay=highlight ? null : document.createElement('div');
  const paint=()=>{if(!overlay)return;overlay.replaceChildren(...ranges.flatMap(({range})=>Array.from(range.getClientRects()).map(r=>{const el=document.createElement('span');Object.assign(el.style,{left:r.left+'px',top:r.top+'px',width:r.width+'px',height:r.height+'px'});return el})));};
  if(highlight)window.CSS.highlights.set(name,highlight);else{overlay.className='annotation-overlay';overlay.setAttribute('aria-hidden','true');document.body.append(overlay);paint();}
  let dragging=false, moved=false, startX=0,startY=0,frame=0,shown=false;
  const hideTool=()=>{if(shown){shown=false;emit({tool:null});}};
  const outside=e=>{if(!root.contains(e.target)&&!e.target.closest?.('.passage-menu'))hideTool();};
  document.addEventListener('pointerdown',outside);
  const onDown=e=>{if(e.button!==0)return;dragging=true;moved=false;startX=e.clientX;startY=e.clientY;};
  const onMove=e=>{if(dragging && Math.hypot(e.clientX-startX,e.clientY-startY)>3)moved=true;};
  function showSelection(){
    const sel=window.getSelection();if(!sel?.rangeCount||sel.isCollapsed)return false;const r=sel.getRangeAt(0);
    if(!root.contains(r.startContainer)||!root.contains(r.endContainer))return false;
    const rects=Array.from(r.getClientRects()).filter(r=>r.width&&r.height);const rect=sel.focusNode===r.startContainer && sel.focusOffset===r.startOffset?rects[0]:rects.at(-1);if(!rect)return false;
    const paragraph=n=>(n.nodeType===3?n.parentElement:n)?.closest?.('p,h1,h2,h3,h4,h5,h6,pre');
    const exact=readArticleSelection(root,sel);const selection=exact ?? {block:-1,start:0,end:0,quote:sel.toString()};
    if(!selection.quote.trim())return false;const tool=payload(selection,null,rect,(rect.left+rect.right)/2,false);
    tool.valid=!!exact && tool.valid && !!paragraph(r.startContainer) && paragraph(r.startContainer)===paragraph(r.endContainer);
    // A drag never shows counts, but toggling still uses exact ownership.
    tool.mine=(model.annotations??[]).find(i=>!i.hidden && i.canDelete && i.position?.block===selection.block && i.position.start===selection.start && i.position.end===selection.end)?.id ?? null;
    shown=true;emit({tool});return true;
  }
  const onUp=()=>{if(dragging){dragging=false;showSelection();}};
  // A cancelled pointer that moved was a scroll, not the long-press selection that opened it.
  const onCancel=()=>{if(dragging){dragging=false;if(!moved)showSelection();}};
  const onKey=()=>showSelection();
  const onClick=e=>{if(moved){moved=false;return;}if(!window.getSelection()?.isCollapsed||e.target.closest?.('a,button'))return;
    for(const {g,range} of ranges){const rect=Array.from(range.getClientRects()).find(r=>e.clientX>=r.left&&e.clientX<=r.right&&e.clientY>=r.top&&e.clientY<=r.bottom);if(rect){showGroup(g,rect,e.clientX);return;}}hideTool();};
  const invalidate=()=>{if(!shown&&!overlay)return;if(!frame)frame=window.requestAnimationFrame(()=>{frame=0;paint();hideTool();});};
  const selectionChange=()=>{if(!dragging && !showSelection())hideTool();};
  root.addEventListener('pointerdown',onDown);document.addEventListener('pointermove',onMove);document.addEventListener('pointerup',onUp);document.addEventListener('pointercancel',onCancel);root.addEventListener('keyup',onKey);document.addEventListener('selectionchange',selectionChange);root.addEventListener('click',onClick);
  window.addEventListener('resize',invalidate);window.addEventListener('scroll',invalidate,true);
  return ()=>{document.removeEventListener('pointerdown',outside);root.removeEventListener('pointerdown',onDown);document.removeEventListener('pointermove',onMove);document.removeEventListener('pointerup',onUp);document.removeEventListener('pointercancel',onCancel);root.removeEventListener('keyup',onKey);document.removeEventListener('selectionchange',selectionChange);root.removeEventListener('click',onClick);window.removeEventListener('resize',invalidate);window.removeEventListener('scroll',invalidate,true);if(frame)window.cancelAnimationFrame(frame);markers.forEach(b=>b.remove());for(const [head,tail] of splits.reverse())if(head.nextSibling===tail){head.appendData(tail.data);tail.remove();}overlay?.remove();if(highlight && window.CSS.highlights.get(name)===highlight)window.CSS.highlights.delete(name);};
}
