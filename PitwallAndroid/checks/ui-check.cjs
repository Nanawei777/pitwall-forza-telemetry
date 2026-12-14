const fs=require('fs'),vm=require('vm'),assert=require('assert');
const src=['layout','instruments','appearance','motorsport','review'].map(n=>fs.readFileSync(__dirname+'/../app/src/main/assets/ui/'+n+'.js','utf8')).join('\n');
const tests=`
assert.deepEqual([0,1,10,11,255].map(g=>fmt(1,g)),['R','1','10','N','N']);
assert.equal(Object.keys(modules).length,28);
for(const p of Object.keys(modules))assert.equal(modules[p].styles.length,3);
let seed=12345,rand=n=>((seed=(Math.imul(seed,1664525)+1013904223)>>>0)%n);
for(let k of ['wide','tall']){
 for(let i=0;i<presetNames.length;i++)assert(checkGrid(k,preset(i,'test')[k]));
 let g=preset(1,'test')[k],moved=drag(k,g,'TIRES',5,3,false,'FORCE');
 if(k==='wide'){assert.deepEqual(moved.TIRES,g.FORCE);assert.deepEqual(moved.FORCE,g.TIRES)}
 else {assert.deepEqual(moved,g);moved=drag(k,g,'INPUTS',0,-8,false,'FORCE');assert.deepEqual(moved.INPUTS,g.FORCE);assert.deepEqual(moved.FORCE,g.INPUTS)}
 for(let p of singles){g=insert(k,g,p,null);assert(checkGrid(k,g))}
 for(let p of Object.keys(modules).slice(21)){const h=insert(k,g,p,null);if(h)assert(checkGrid(k,h))}
 g=preset(5,'race')[k];for(const p of Object.keys(modules).slice(21))if(!g[p]){g=insert(k,g,p,null);assert(checkGrid(k,g))}
 const keys=Object.keys(g);
 for(let i=0;i<2500;i++){
  let p=keys[rand(keys.length)],target=keys[rand(keys.length)];
  g=drag(k,g,p,rand(15)-7,rand(15)-7,rand(2),target);
  assert(checkGrid(k,g));
 }
}
const old=preset(3,'old'),prefs={dashboard_grid:true};
for(let id of legacyKeys)prefs['show_'+id]=!!old.wide[id];
for(let k of ['tall','wide'])prefs['dashboard_'+k]=legacyKeys.map(id=>old[k][id]||[0,0,6,8]).join();
prefs.look_SPEED='2,GLASS,BLUE';
const migrated=loadBook(prefs);
assert.deepEqual(migrated.items[0].wide,old.wide);
assert.deepEqual(migrated.items[0].tall,old.tall);
assert.deepEqual(migrated.items[0].looks.SPEED,[2,'GLASS','BLUE']);
assert.equal(pedal({8:2,9:2}),'制动');assert.equal(pedal({8:1.99,9:1.99}),'滑行');assert.equal(pedal({8:2,9:0}),'给油');
const r={axis:[],rows:[],ref:[],aligned:[]};
for(let i=0;i<100;i++){
 r.rows.push([i*.11,i,0,0]); r.axis.push(i);
 if(i%2===0||i===99){r.ref.push([i*.1,i,0,0]);r.aligned.push(i)}
}
compareAt(r);
assert(Math.abs(r.deltas[51]-.51)<.0001);assert(r.losses.length===1);
r.rows[35][32]=1;compareAt(r);assert.equal(r.deltas[35],null);
for(let i=0;i<123;i++){let f=[];f[9]=[];f[8]=i;sample(f);sample(f)}
assert.equal(historyData.length,100);
console.log('PASS 28 instruments, 84 variants, 16 preset orientations, swaps, 5000 edits, upgrade, 2% pedals, position delta, gaps, 100 samples');
`;
vm.runInNewContext(src+'\n'+tests,{assert,console,Image:class{}});
