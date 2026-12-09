import test from 'node:test';
import assert from 'node:assert/strict';
import { groupsFor } from '../src/highlight-groups.js';
const item=(id,start,end,extra={})=>({id, author:id,position:{block:0,start,end,quote:'x'},...extra});
test('outer range alone owns the marker, people are distinct and exact ownership is independent',()=>{
  const [g]=groupsFor([item('a',2,5,{canDelete:true}),item('b',2,5),item('outer',0,9),item('d',2,5,{discussion:true,commenters:['p','q']}),item('d2',3,5,{discussion:true,commenters:['p']}),item('hidden',0,10,{hidden:true})]);
  assert.equal(g.comments,2);assert.equal(g.highlights,3);assert.equal(g.mine,null);assert.equal(g.ids.length,5);assert.equal(g.selection.end,9);
});
test('crossing and legacy ranges never swallow other highlights',()=>{
  const a=item('a',0,5), b=item('b',3,8), c=item('legacy',0,12);c.position.endBlock=1;
  const out=groupsFor([a,b,c,item('inner',3,4)]);assert.deepEqual(out.map(g=>g.ids.sort()).sort(),[['a','inner'],['b','inner'],['legacy']].sort());
});
