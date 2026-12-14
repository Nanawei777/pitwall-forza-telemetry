const assert=require('node:assert/strict');
global.window=global;
require('../Web/telemetry.js');
function packet(len,lap,time,prev,elapsed,steer=0){
 const b=Buffer.alloc(len);
 b.writeInt32LE(1,0);b.writeInt32LE(3781,212);b.writeInt32LE(5,216);b.writeInt32LE(795,220);b.writeInt32LE(Math.round(elapsed*1000),4);
 for(const [k,v] of [[8,8500],[16,5900],[244,50],[232,time*50],[280,elapsed*50],[256,212],[292,time],[288,prev],[296,elapsed]])b.writeFloatLE(v,k);
 b.writeUInt16LE(lap,300);b.writeInt8(steer,308);b[307]=5;
 if(len===331){b.writeFloatLE(.125,311);b.writeInt32LE(32,327)}
 return b
}
for(const len of [311,331])for(const s of [-128,-64,0,64,127]){
 const p=Dash.decode(packet(len,0,1,0,1,s));
 assert.equal(p.pi,795);assert.equal(p.carClass,5);assert.equal(p.v[8],s/(s<0?128:127));assert.equal(p.v[0],180);assert.equal(p.tires[0][0],100);
 assert.equal(p.v[18],len===331?32:-1);assert.equal(p.tires[0][1],len===331?.875:NaN);
 assert.equal(Dash.row(p).length,33)
}
assert.equal(Dash.decode(Buffer.alloc(232)),null);
for(const game of [5,6]){
 const fm=packet(311,2,4,10,24,-128),fh=Buffer.alloc(324);
 fm.copy(fh,0,0,232);fm.copy(fh,244,232);fh[319]=11;
 const p=Dash.decode(fh,game);
 assert.equal(Dash.decode(fh),null);assert.equal(Dash.decode(fm,game),null);
 assert.equal(p.v[0],180);assert.equal(p.v[1],255);assert.equal(p.v[8],-1);
 assert.equal(p.v[18],-game);assert.equal(p.xyz[0],200);assert.equal(p.v[12],4);
 assert.equal(p.tires[0][0],100);assert(Number.isNaN(p.tires[0][1]));
 assert.equal(Dash.row(p)[7],0);assert.equal(p.car,game*10000000+3781);
}
let saved=[],removed=[],now=0;
const r=Dash.recorder({config:{record:true,record_details:true},
 save(e,estimated){saved.push({...e,estimated});return saved.length},
 remove(id){removed.push(id)},official(id,t){saved[id-1].time=t;saved[id-1].estimated=false}});
function send(lap,t,last,on=true){
 const p=Dash.decode(packet(331,lap,t,last,10*lap+t));p.on=on;return r.ingest(p,now+=50)
}
for(let i=0;i<200;i++){if(i===67){assert.equal(send(0,3.3,0,false),false);now+=4000}send(0,i/20,0)}
send(1,0,10);assert.equal(saved[0].pi,795);assert.equal(saved[0].carClass,5);assert.equal(saved[0].time,10);assert(saved[0].complete);assert.equal(saved[0].rows.length,200);
send(1,1,10);send(0,7,0);assert.deepEqual(removed,[1]);
for(let n=141;n<200;n++)send(0,n/20,0);
send(1,.01,0);assert(saved[1].estimated);send(1,.06,10);assert(!saved[1].estimated);
send(1,.10,10); // Only 40 ms after .06, so this packet must not create a new sample.
for(let i=2;i<200;i++)send(1,i/20+.01,10);
for(let i=0;i<4;i++)send(0,0,9.99,false);
assert.equal(saved.length,3);assert.equal(saved[2].rows.length,200);
const sampled=saved[2].rows.map(row=>Math.round(row[0]*1000));
assert(!sampled.includes(100),'40 ms after the previous sample must be skipped');
assert.deepEqual(sampled,Array.from({length:200},(_,i)=>10+50*i));
assert(Dash.align(saved[0].rows,saved[1].rows));
assert.equal(Dash.align(saved[0].rows,saved[1].rows.slice().reverse()),null);
console.log('PASS Dash 311/331, signed Steer, missing fields, pause, rewind, late time, finish, dedup, alignment');

for(const mode of ['paused','cleared','active']){
 r.clear();saved=[];
 for(let i=0;i<200;i++)send(3,i/20,11);
 if(mode==='active')send(3,10,10);
 else {send(0,0,0,mode==='cleared');send(0,0,10,mode==='cleared')}
 send(0,0,10,false);
 assert.equal(saved.length,1,mode);assert.equal(saved[0].time,10);
 assert.equal(saved[0].no,4);assert.equal(saved[0].rows.length,200);assert(!saved[0].estimated)
}
console.log('PASS delayed final with no next lap, cleared clocks and repeat results')
