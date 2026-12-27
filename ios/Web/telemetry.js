'use strict';
(() => {
const ok=Number.isFinite;
function decode(bytes,game=0){
 const fh=game===5||game===6;
 if(!bytes||!(fh?bytes.byteLength===324:[311,331].includes(bytes.byteLength)))return null;
 // Both Horizon feeds insert 12 bytes after the physics block. Ignore the extra trailing byte.
 const offset=n=>fh&&n>=232?n+12:n;
 const d=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
 const i=n=>d.getInt32(n,true),f=n=>d.getFloat32(offset(n),true),b=n=>d.getUint8(offset(n));
 const tagged=bytes.byteLength===331&&b(224)===80&&b(225)===78&&b(226)===52;
 if(tagged!==(game===7||game===8))return null;
 if(tagged&&(b(227)!==game||Math.trunc(i(212)/10000000)!==game||(game===7?i(327)!==-7:Math.trunc(i(327)/10000000)!==-8)||i(228)<0||i(228)>30000||b(309)>2))return null;
 if(i(0)!==0&&i(0)!==1)return null;
 const ext=bytes.length===331,steer=d.getInt8(offset(308)),lat=-f(20)/9.80665,lon=-f(28)/9.80665;
 const fraction=x=>x>=0&&x<=1?x:NaN;
 const v=[f(244)*3.6,b(307)===11?255:b(307),f(16),f(248)/1000,f(252),fraction(f(276)),b(303)/255,b(304)/255,steer/(steer<0?128:127),
          lat,lon,Math.hypot(lat,lon),f(292),f(288),f(284),f(8),d.getUint16(offset(300),true)+1,b(302),ext?i(327):fh?-game:-1];
 if(tagged){v.push(i(228),b(309));if(game===7)v[8]=NaN}
 const name=(start,len)=>String.fromCharCode(...bytes.slice(start,start+len)).split("\0")[0].replace(/[^a-zA-Z0-9_. /-]/g,"").trim();
 const tires=[0,4,8,12].map(k=>[(f(256+k)-32)/1.8,ext?1-fraction(f(311+k)):NaN,f(180+k),fraction(f(68+k)),+!!i(116+k)]);
 const pi=i(220)>0&&i(220)<=999?i(220):-1,grade=i(216);
 return {model:game===8?name(32,33):"",circuit:game===8?name(132,48):"",carClass:grade>=0&&grade<=8&&(grade!==0||pi>0)?grade:-1,pi,on:i(0)===1,stamp:d.getUint32(4,true),car:fh&&i(212)>0?(i(212)<10000000?game*10000000+i(212):-1):i(212),v,tires,xyz:[f(232),f(236),f(240)],dist:f(280),race:f(296)}
}
function row(p,gap=false){
 const v=p.v,group=n=>p.tires.map(w=>w[n]);
 return [v[12],...p.xyz,p.dist,v[0],v[2],v[1]===255?0:v[1]===0?-1:v[1],v[6]*100,v[7]*100,v[8]*100,v[9],v[10],v[11],
  ...group(0),...group(1).map(n=>n*100),...group(2),0,group(4).reduce((v,x,i)=>v+(x<<i),0),...group(3).map(n=>n*100),+gap]
}
function axis(rows){
 const a=[0];
 for(let j=1;j<rows.length;j++){
  const x=rows[j],y=rows[j-1],dd=x[4]-y[4],step=dd>0&&dd<200?dd:Math.hypot(x[1]-y[1],x[3]-y[3]);
  a.push(a[j-1]+(ok(step)?step:0))
 }
 return a
}
// Monotone local position projection. Never compare two distant or reversed trajectories.
function align(ref,main){
 if(ref.length<10||main.length<10)return null;
 const a=axis(main),b=axis(ref),len=a[a.length-1],total=b[b.length-1];
 if(!(len>50&&total>50)||Math.abs(total-len)>len*.12)return null;
 let j=0,prev=0,bad=0;
 const points=ref.map((p,k)=>{
  const guess=b[k]*len/total;
  while(j+1<a.length&&a[j+1]<guess)j++;
  let best=Infinity,hit=guess;
  for(let n=Math.max(0,j-70);n<Math.min(j+71,main.length-1);n++){
   const l=main[n],r=main[n+1],dx=r[1]-l[1],dz=r[3]-l[3];
   const t=Math.max(0,Math.min(1,((p[1]-l[1])*dx+(p[3]-l[3])*dz)/(dx*dx+dz*dz||1)));
   const s=a[n]+t*(a[n+1]-a[n]);
   if(s<prev-.5)continue;
   const d=Math.hypot(p[1]-l[1]-dx*t,p[3]-l[3]-dz*t,p[2]-l[2])+.01*Math.abs(guess-s);
   if(d<best){best=d;hit=s}
  }
  if(best>35)bad++;
  return prev=Math.max(prev,hit)
 });
 return bad>ref.length*.12?null:points
}
function demo(t){
 const a=t/82*2*Math.PI,z=Math.sin(4*a),s=Math.sin(7*a),mph=168+76*z;
 return {on:true,car:3781,stamp:Math.round(t*1000),race:t,dist:3900*t/82,
  xyz:[490*Math.sin(a),0,690*Math.cos(a)+110*Math.sin(3*a)],
  v:[mph,Math.round(mph/45)+1,6400+1690*z,355+149*z,427,.63,Math.max(0,s),Math.max(0,-s*.78),.78*Math.sin(6*a),s*1.4,z,Math.hypot(s*1.4,z),t%82,82,81.25,8500,1+Math.floor(t/82),2,-1],
  tires:[0,1,2,3].map(i=>[83+5*i+4*s,.93-i*.02,Math.abs(s)*(.74+i*.094),.45+.15*z,+(i===0&&s>.9)])}
}
function recorder(io){
 let last=null,held=false,seen=0,pending=null,cross=[],log=[],partial=true,started=false,sealed=false,known=0;
 function clear(){sealed=false;known=0;last=null;held=false;pending=null;log=[];cross=[];partial=true;started=false}
 function finish(p,official){
  if(!io.config.record||!p||!(p.v[12]>1))return;
  const seconds=official>1&&Math.abs(official-p.v[12])<5?official:p.v[12];
  const entry={no:p.v[16],car:p.car,carClass:p.carClass,pi:p.pi,track:p.v[18],rows:log,complete:started&&!partial&&log.length>10,time:seconds};
  entry.id=io.save(entry,seconds!==official);
  cross.push(entry);
  if(cross.length>8)cross.shift();
  pending=seconds!==official?entry:null
 }
 function ingest(p,now){
  const v=p.v,old=last&&last.v;
  const compatible=last&&(p.car<=0||p.car===last.car)&&(v[18]<=0||v[18]===old[18]);
  const cleared=compatible&&old[12]>1.5&&v[12]===0&&p.race===0;
  const stopped=!p.on||cleared||p.car<=0&&v[18]<=0&&v[16]===1&&v[12]===0&&p.race===0;
  const official=compatible&&old[12]>1.5&&now-seen<5000&&
   (v[16]===1||v[16]===old[16]||v[16]===old[16]+1)&&
   (p.race===0||p.race>=last.race&&p.race-last.race<=5)&&
   (v[13]>1.5&&v[13]!==known&&Math.abs(v[13]-old[12])<1.5?v[13]:
    v[14]>1.5&&(old[14]===0||v[14]<old[14])&&Math.abs(v[14]-old[12])<.55?v[14]:0);
  if(pending&&v[13]>1&&v[13]!==known&&Math.abs(v[13]-pending.time)<4&&(p.car<=0||p.car===pending.car)&&(v[18]<=0||v[18]===pending.track)){
   io.official(pending.id,v[13]);pending=null
  }
  if(stopped){
   if(compatible&&!sealed&&now-seen<5000&&
      (v[16]===1||v[16]===old[16]||v[16]===old[16]+1)){
    const crossed=v[16]===old[16]+1;
    if(official||crossed){finish(last,official||0);sealed=true;log=[];partial=true;started=false}
   }
   held=true;return false
  }
  if(!ok(v[12])||!ok(p.race))return false;
  if(last&&(p.car!==last.car||v[18]!==old[18]||(p.race<1&&last.race>5&&v[16]===1&&v[12]<1)))clear();
  if(last){
   const dn=v[16]-old[16],dt=v[12]-old[12];
   if(sealed&&dn===0&&p.race>=last.race){held=true;return false}
   if(!sealed&&dn===0&&official&&p.race>=last.race){
    finish(last,official);sealed=true;log=[];partial=true;started=false;held=true;return false
   }
   if(dn<0||dt<-.15&&p.race<last.race-.05){
    sealed=false;known=v[13]>0?v[13]:0;
    while(cross.length&&cross[cross.length-1].no>=v[16]){
     const e=cross.pop();io.remove(e.id);
     if(e.no===v[16]){log=e.rows;partial=!e.complete;started=e.complete}
    }
    pending=null;
    log=log.filter(r=>r[0]<v[12]-.001);
    if(!log.length&&v[12]>1)partial=true
   }else if(dn===0&&dt < -3&&v[12]<1.5&&p.race>=last.race){
    held=true;return false
   }else if(dn===1){
    if(!sealed&&old[12]>1.5)finish(last,v[13]);
    sealed=false;
    log=[];partial=v[12]>1.1;started=!partial
   }else if(dn>1){sealed=false;log=[];partial=true;started=false}
  }else{started=v[12]<1.1;partial=!started}
  const prev=log[log.length-1],step=prev?v[12]-prev[0]:0;
  const gap=!!prev&&(step>.8||(!held&&now-seen>1600&&step>.2));
  if(gap)partial=true;
  if(io.config.record&&io.config.record_details&&(!prev||step>=.047)&&log.length<14000)log.push(row(p,gap));
  if(!io.config.record_details||!io.config.record||log.length>=14000)partial=true;
  if(v[13]>0)known=v[13];
  last=p;held=false;seen=now;return true
 }
 return {ingest,clear}
}
window.Dash={decode,row,axis,align,demo,recorder}
})();
