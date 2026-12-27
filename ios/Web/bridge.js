'use strict';
(() => {
const native=location.protocol==='file:',C=window.Catalog,D=window.Dash;
const call=(op,k='',v='')=>window.prompt('PitwallLocal',JSON.stringify([op,k,String(v)]));
const warn=msg=>setTimeout(()=>window.note&&note(msg),0);
function get(key){try{return native?call('get',key):localStorage.getItem('pit.'+key)}catch(e){return null}}
function put(key,value){
 try{if(native){if(call('put',key,value)!=='1')throw Error()}else localStorage.setItem('pit.'+key,value);return true}
 catch(e){warn('本机保存失败，请检查可用空间或浏览器存储权限');return false}
}
function remove(key){if(native)call('remove',key);else localStorage.removeItem('pit.'+key)}
const prefs=Object.assign({port:5300,record:true,record_details:true,slip_glow:true},JSON.parse(get('options')||'{}'));
let address=location.hostname,error='',demo=false,start=0,last=null,seen=0,paused=false,revision=0,plan=null;
let laps=JSON.parse(get('index')||'[]'),sequence=Math.max(Date.now(),...laps.slice(0,10).map(l=>l[0]));
const labels=JSON.parse(get("n4names")||"{}");
const car=n=>n===70000001?"OutGauge":Math.trunc(n/10000000)===8?labels[n]||"车辆 #"+n%10000000:n>=50000000&&n<70000000?'地平线 '+Math.floor(n/10000000)+' · 车辆 #'+(n%10000000):C.cars[n]||('车辆 #'+n),track=n=>n===-7?"BeamNG.drive":Math.trunc(n/10000000)===-8?labels[n]||"AC EVO · 赛道 #"+(-n%10000000):[-5,-6].includes(n)?'地平线 '+(-n)+' · 布局不支持':C.tracks[n]||(n<0?'布局未知':'布局 #'+n);
const logs=new Map(),personal=JSON.parse(get('layouts')||'{}'),images=new Map();
const database=native?null:new Promise(resolve=>{
 try{
  const request=indexedDB.open('pitwall-291',1);
  request.onupgradeneeded=()=>request.result.createObjectStore('logs');
  request.onerror=()=>resolve(null);request.onsuccess=()=>resolve(request.result)
 }catch(e){resolve(null)}
});
function cache(id,rows){
 logs.set(id,rows);
 if(logs.size>8)logs.delete(logs.keys().next().value)
}
async function readLog(id){
 if(!id||logs.has(id)||id<0)return;
 const k='lap_'+id;
 if(native){const s=get(k);if(s)cache(id,JSON.parse(s));return}
 const db=await database;if(!db)return;
 await new Promise(resolve=>{
  const q=db.transaction('logs').objectStore('logs').get(id);
  q.onsuccess=()=>{if(q.result)cache(id,q.result);resolve()};q.onerror=()=>resolve()
 })
}
async function storeLog(id,rows){
 if(rows)cache(id,rows);else logs.delete(id);
 if(native){if(!rows){remove('lap_'+id);return true}return put('lap_'+id,JSON.stringify(rows))}
 const db=await database;if(!db)return false;
 return new Promise(resolve=>{
  const tx=db.transaction('logs','readwrite'),s=tx.objectStore('logs');
  if(rows)s.put(rows,id);else s.delete(id);
  tx.oncomplete=()=>resolve(true);tx.onabort=tx.onerror=()=>resolve(false)
 })
}
function commit(next){
 if(!put('index',JSON.stringify(next)))return false;
 laps=next;revision++;return true
}
function discard(ids,onlyLogs){
 const next=laps.flatMap(l=>!ids.has(l[0])?[l]:onlyLogs?[[...l.slice(0,6),0,false,...l.slice(8)]]:[]);
 if(!commit(next))return -1;
 for(const id of ids)storeLog(id,null);
 return ids.size
}
const recorder=D.recorder({config:prefs,save(e,estimated){
 const id=++sequence,rows=prefs.record_details?e.rows:[];
 const l=[id,e.track,e.car,e.no,Math.round(e.time*1000),Date.now(),rows.length,e.complete,estimated,track(e.track),car(e.car),e.carClass,e.pi];
 if(!commit([l,...laps]))return null;
 if(rows.length)storeLog(id,rows).then(ok=>{if(!ok){warn('驾驶日志写入失败，已保留圈速');discard(new Set([id]),true)}});
 return id
},remove(id){if(id)discard(new Set([id]),false)},official(id,time){
 const l=laps.find(l=>l[0]===id);if(l){l[4]=Math.round(time*1000);l[8]=false;commit(laps)}
}});
function reset(){last=null;seen=0;paused=false;recorder.clear();revision++}
function packets(messages){
 if(demo)return;
 for(const encoded of messages){
  const bytes=Uint8Array.from(atob(encoded),ch=>ch.charCodeAt(0)),p=D.decode(bytes,prefs.game);if(!p){error='数据格式不符，请在设置中更换游戏';continue}
  const now=Date.now();
  if(p.circuit&&labels[p.v[18]]!=="AC EVO · "+p.circuit||p.model&&labels[p.car]!==p.model){if(p.circuit)labels[p.v[18]]="AC EVO · "+p.circuit;if(p.model)labels[p.car]=p.model;put("n4names",JSON.stringify(labels))}
  if(recorder.ingest(p,now)){last=p;seen=now;paused=false;error=''}
  else paused=true
 }
}
function snapshot(){
 const now=Date.now(),p=demo?D.demo((now-start)/1000):last;
 const frozen=!!p&&!demo&&(paused||now-seen>1600||!!error);
 const state=demo?'演示数据':error||(!p?'等待游戏数据':frozen?(paused?'已冻结 · 暂停':'已冻结 · 遥测中断'):'实时接收');
 const out=[state,frozen,demo,!!p&&!frozen&&p.tires.some(w=>Math.abs(w[2])>1),revision];
 if(p)out.push(demo?'演示赛道':([-5,-6].includes(p.v[18])?'地平线 '+(-p.v[18]):track(p.v[18])),[-5,-6].includes(p.v[18])?'车辆 #'+(p.car>0?p.car%10000000:'未知'):car(p.car),p.car,p.stamp,p.v[18]===-7?[...p.v.slice(0,16),null,null,...p.v.slice(18)]:p.v,...p.tires);
 return JSON.stringify(out)
}
function listDemo(){
 return [0,1].map(i=>{
  const id=-2-i;
  if(!logs.has(id))cache(id,Array.from({length:1641},(_,n)=>{
   const p=D.demo(n*.05);p.v[12]=n*.05*(1+i*.015);return D.row(p)
  }));
  return [id,99999,3781,i+1,82000+i*1230,0,1641,true,false,'演示赛道',car(3781)]
 })
}
function calibration(a,b){
 const left=logs.get(a),right=logs.get(b),l=laps.find(x=>x[0]===a),r=laps.find(x=>x[0]===b);
 if(!l||!r||l[1]!==r[1]||l[1]<0||!left||!right||a===b||!l[7]||!r[7])return false;
 const projected=D.align(right,left);if(!projected)return false;
 const sections=[],meters=D.axis(left);let j=0,bad=0;
 for(let i=0;i<left.length;i+=Math.ceil(left.length/7900)){
  while(j+1<right.length&&projected[j+1]<meters[i])j++;
  const x=left[i],y=right[j],width=Math.hypot(x[1]-y[1],x[3]-y[3]);
  if(!(width>=2&&width<=45)||Math.abs(x[2]-y[2])>10){bad++;sections.push(null)}
  else sections.push([x[1],x[3],y[1],y[3],x[2],y[2]])
 }
 if(bad>sections.length*.15)return false;
 const key=l[1],next={...personal,[key]:{label:'本机双侧标定',world:true,sections}};
 if(!put('layouts',JSON.stringify(next)))return false;
 personal[key]=next[key];return true
}
function image(kind,id){
 const key=kind+'_'+id;
 if(!images.has(key))images.set(key,get(key)||'');
 return images.get(key)||(kind==='car'?'cars/'+(C.photos.includes(id)?id:'default')+'.png':'')
}
// A small key index keeps previously imported cars discoverable without an active feed.
function carKeys(){
 const keys=new Set(JSON.parse(get('importedCars')||'[]'));
 if(!native)for(const k of Object.keys(localStorage))if(/^pit[.]car_[1-9][0-9]*$/.test(k))keys.add(+k.slice(8));
 for(const k of images.keys())if(/^car_[1-9][0-9]*$/.test(k)&&images.get(k))keys.add(+k.slice(4));
 return keys
}
function customCars(){
 const keys=carKeys();
 if(native)for(const id of new Set(laps.map(l=>l[2])))if(id>0&&!keys.has(id)&&get('car_'+id))keys.add(id);
 return JSON.stringify(Array.from(keys).filter(id=>id>0).map(id=>[id,car(id)]))
}
function resetCar(id){
 if(!Number.isInteger(id)||id<=0)return false;
 try{
  const key='car_'+id,keys=carKeys();
  remove(key);if(get(key))return false;
  images.delete(key);keys.delete(id);
  put('importedCars',JSON.stringify([...keys]));
  return true
 }catch(e){return false}
}
function media(kind,id){
 if(kind==='export'){exportLayouts(personal,C.pack,native?call:null).catch(()=>warn('无法导出标定'));return}
 const input=document.createElement('input');input.type='file';input.accept='image/*';
 input.onchange=()=>{
  const file=input.files[0];if(!file)return;
  const img=new Image(),url=URL.createObjectURL(file);
  img.onerror=()=>{URL.revokeObjectURL(url);warn('无法读取图片')};
  img.onload=()=>{
   URL.revokeObjectURL(url);
   const ratio=Math.min(1,(kind==='car'?768:1600)/Math.max(img.naturalWidth,img.naturalHeight));
   const canvas=document.createElement('canvas');canvas.width=Math.round(img.naturalWidth*ratio);canvas.height=Math.round(img.naturalHeight*ratio);
   canvas.getContext('2d').drawImage(img,0,0,canvas.width,canvas.height);
   const value=canvas.toDataURL(kind==='car'?'image/png':'image/jpeg',.85),key=kind+'_'+id;
   if(value.length<50||!put(key,value))return;
   images.set(key,value);
   if(kind==='car'){const keys=carKeys();keys.add(id);put('importedCars',JSON.stringify([...keys]))}
   if(kind==='background')backgroundReady(id);else mediaReady(kind==='car',id)
  };
  img.src=url
 };
 input.click()
}
let safe;
window.fitSafe=()=>{
 if(!safe)return;
 if(native){insets(0,0,0,0);return}
 const style=getComputedStyle(safe);
 insets(...['Left','Top','Right','Bottom'].map(k=>parseFloat(style['padding'+k])||0))
};
window.Pit={native,packets,networkError:s=>error=s,
 config:()=>JSON.stringify({...prefs,'pitwall.ui.1':get('book')}),
 save:s=>put('book',s),frame:snapshot,
 address:()=>native?call('ip')||'未找到 Wi-Fi':address,
 option(k,v){
  if(k==='game'&&[0,5,6,7,8].includes(v)){prefs.game=v;put('options',JSON.stringify(prefs));demo=false;plan=null;error='';reset();return}
  prefs[k]=k==='port'?v:!!v;put('options',JSON.stringify(prefs));if(k==='port'){reset();if(native)call('port','',v)}},
 full(on){if(native)call('full','',+on)},
 source(on){demo=on;start=Date.now();plan=null;reset()},
 list:()=>JSON.stringify(demo?listDemo():laps),
 tracks:()=>JSON.stringify(Object.entries(C.tracks).map(([k,n])=>[+k,n])),
 load:async(a,b)=>{await Promise.all([readLog(a),readLog(b)])},
 data(a,b){
  const x=logs.get(a),y=b===-1?null:logs.get(b);
  if(!x||!x.length)return 'null';
  const ans=[x,D.axis(x)],items=demo?listDemo():laps;
  if(y&&a!==b&&items.find(l=>l[0]===a)?.[1]===items.find(l=>l[0]===b)?.[1]){
   const aligned=D.align(y,x);if(aligned)ans.push(y,aligned)
  }
  return JSON.stringify(ans)
 },
 prepare(type,selection){
  if(demo)return 0;
  const filter=JSON.parse(selection),ids=new Set(),groups=new Map();
  for(const l of laps){
   if(type==='selected'){if(filter.includes(l[0]))ids.add(l[0]);continue}
   if(!filter.every((arr,i)=>!arr.length||arr.includes(l[i+1])))continue;
   if(type==='LOGS'){if(l[6])ids.add(l[0]);continue}
   if(type!=='KEEP_FASTEST'||l[8]||l[1]<0||l[2]<0)continue;
   const key=l[1]+'/'+l[2],old=groups.get(key);
   if(!old)groups.set(key,l);
   else if(old[4]<=l[4])ids.add(l[0]);
   else{ids.add(old[0]);groups.set(key,l)}
  }
  plan={ids,only:type==='LOGS'};return ids.size
 },
 apply(){if(!plan||demo)return -1;const p=plan;plan=null;return discard(p.ids,p.only)},
 map(track,id){
  const src=personal[track]||C.bases[track]||{label:'暂无底图 · 仅显示实跑走线',world:true};
  const result=!src.world&&logs.has(id)?fitRoad(src,logs.get(id)):src;
  return JSON.stringify({...result,photo:!!image('aerial',track)})
 },calibrate:calibration,image,media,customCars,resetCar,photo:id=>image('car',id).startsWith('data:')?'自定义':C.photos.includes(id)?'车型图':'默认图',
 start(){
  safe=document.createElement('div');safe.id='safe';document.body.appendChild(safe);fitSafe();
  window.addEventListener('resize',fitSafe);
  if(native){call('port','',prefs.port);return}
  const channel=new EventSource('dash');
  channel.onmessage=e=>packets([e.data]);
  channel.addEventListener('info',e=>{
   const info=JSON.parse(e.data);address=info.host;prefs.port=options.port=info.port;ip=address;error=info.error||'';
   if(document.querySelector('#ip'))document.querySelector('#ip').textContent=ip
  });
  channel.onerror=()=>error='转发器未连接'
 }
};
})();

function fitRoad(src,rows){
 const failed={...src,label:src.label+' · 无可靠匹配，仅显示实跑'};
 let source=src.sections?src.sections.filter(Boolean).map(s=>[(s[0]+s[2])/2,(s[1]+s[3])/2]):[];
 if(!source.length&&src.paths){const p=src.paths[0];for(let i=0;i<p.length;i+=2)source.push([p[i],p[i+1]])}
 const lap=rows.filter(r=>Number.isFinite(r[1])&&Number.isFinite(r[3])).map(r=>[r[1],r[3]]);
 if(lap.length<40||source.length<30||rows[0][0]>2||Math.hypot(lap[0][0]-lap.at(-1)[0],lap[0][1]-lap.at(-1)[1])>125)return failed;
 function samples(points){
  const dist=[0];for(let i=1;i<points.length;i++)dist.push(dist[i-1]+Math.hypot(points[i][0]-points[i-1][0],points[i][1]-points[i-1][1]));
  let j=0;
  return Array.from({length:256},(_,i)=>{
   const m=i*dist.at(-1)/256;while(j<dist.length-2&&dist[j+1]<m)j++;
   const t=(m-dist[j])/(dist[j+1]-dist[j]||1);
   return points[j].map((v,k)=>v+t*(points[j+1][k]-v))
  })
 }
 const a=samples(source),b=samples(lap),avg=p=>[0,1].map(j=>p.reduce((sum,r)=>sum+r[j],0)/256),[x,y]=avg(a),[u,v]=avg(b);
 let best=Infinity,transform;
 for(let d=0;d<256;d++){
  let dot=0,cross=0,norm=0;
  for(let i=0;i<256;i++){
   const p=a[(i+d)%256],q=b[i],dx=p[0]-x,dy=p[1]-y;
   dot+=dx*(q[0]-u)+dy*(q[1]-v);cross+=dx*(q[1]-v)-dy*(q[0]-u);norm+=dx*dx+dy*dy
  }
  const c=dot/norm,s=cross/norm;
  if(src.sections&&Math.abs(Math.hypot(c,s)-1)>.06)continue;
  const project=(l,r)=>[u+c*(l-x)-s*(r-y),v+s*(l-x)+c*(r-y)];
  let score=0,max=0;
  for(let i=0;i<256;i++){
   const p=project(...a[(i+d)%256]),err=Math.hypot(p[0]-b[i][0],p[1]-b[i][1]);
   score+=err*err;max=Math.max(max,err)
  }
  if(max<48&&score<best){transform=project;best=score}
 }
 if(!transform||Math.sqrt(best/256)>16)return failed;
 const result={label:src.label+' · 按整圈估算对齐',world:true};
 if(src.sections)result.sections=src.sections.map(p=>p?[...transform(p[0],p[1]),...transform(p[2],p[3])]:null);
 else result.paths=src.paths.map(path=>{const q=[];for(let i=0;i<path.length;i+=2)q.push(...transform(path[i],path[i+1]));return q});
 return result
}
async function exportLayouts(personal,encoded,call){
 const base=Uint8Array.from(atob(encoded),c=>c.charCodeAt(0)),input=new DataView(base.buffer);
 const entries=new Map();let at=12;
 for(let n=input.getUint32(8);n;n--){
  const id=input.getUint32(at),len=input.getUint32(at+4);at+=8;entries.set(id,base.slice(at,at+len));at+=len
 }
 for(const [key,layout] of Object.entries(personal)){
  const data=new DataView(new ArrayBuffer(9+25*layout.sections.length));
  data.setUint32(0,1);data.setUint8(4,1);data.setUint32(5,layout.sections.length);
  let pos=9;
  for(const s of layout.sections){
   data.setUint8(pos++,s?1:0);
   if(s)for(const k of [0,4,1,2,5,3]){data.setFloat32(pos,s[k]);pos+=4}
  }
  const stream=new Blob([data.buffer.slice(0,pos)]).stream().pipeThrough(new CompressionStream('gzip'));
  entries.set(+key,new Uint8Array(await new Response(stream).arrayBuffer()))
 }
 const out=new DataView(new ArrayBuffer(12+[...entries.values()].reduce((n,b)=>n+8+b.length,0)));
 out.setUint32(0,0x50574d50);out.setUint32(4,1);out.setUint32(8,entries.size);at=12;
 for(const [key,bytes] of entries){out.setUint32(at,key);out.setUint32(at+4,bytes.length);new Uint8Array(out.buffer,at+8,bytes.length).set(bytes);at+=8+bytes.length}
 if(call){
  let s='';for(let i=0;i<at;i+=16384)s+=String.fromCharCode(...new Uint8Array(out.buffer,i,Math.min(16384,at-i)));
  if(call('export','',btoa(s))!=='1')throw Error('share')
 }else{
  const link=document.createElement('a');link.href=URL.createObjectURL(new Blob([out.buffer]));link.download='Pitwall.pitmaps';link.click();setTimeout(()=>URL.revokeObjectURL(link.href),30000)
 }
}
