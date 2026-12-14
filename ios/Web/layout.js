'use strict';
// Keys are permanent. Only the importer depends on the former Java enum order.
const modules={}, legacyKeys='VEHICLE TIRES FORCE INPUTS TIMES SHIFT SPEED GEAR RPM POWER TORQUE FUEL THROTTLE BRAKE STEERING LATERAL LONGITUDINAL TOTAL_G CURRENT LAST BEST'.split(' ');
function register(id,name,min,styles,draw,channel){
 if(modules[id])throw Error('Duplicate '+id);
 modules[id]={id,name,min,styles:styles.split('/'),draw,channel};
}
const groups=legacyKeys.slice(0,6), singles=legacyKeys.slice(6);
const presetNames=['综合仪表','中置驾驶舱','计时优先','分体赛车','双表驾驶舱','BMW M Power','法拉利','保时捷 Mission R'];
const split=['SHIFT','RPM','SPEED','GEAR','THROTTLE','BRAKE','TIRES','FORCE','TIMES'];
const presets=[
 [[0,1,10,10],[10,1,8,13],[18,1,6,13],[0,11,10,7],[10,14,14,4],[0,0,24,1]],
 [[8,1,9,12],[0,1,8,17],[17,1,7,12],[17,13,7,5],[8,13,9,5],[0,0,24,1]],
 [[0,1,9,10],[16,1,8,17],[9,1,7,12],[9,13,7,5],[0,11,9,7],[0,0,24,1]],
 [[0,0,24,1],[8,1,9,4],[8,5,5,6],[13,5,4,6],[8,11,5,4],[13,11,4,4],[0,1,8,14],[17,1,7,14],[0,15,24,3]],
 [[0,1,12,9],[0,10,12,12],[0,22,6,9],[6,22,6,9],[0,31,12,5],[0,0,12,1]],
 [[0,1,12,12],[5,13,7,17],[0,13,5,10],[0,23,5,7],[0,30,12,6],[0,0,12,1]],
 [[0,8,12,10],[5,18,7,18],[0,18,5,10],[0,28,5,8],[0,1,12,7],[0,0,12,1]],
 [[0,0,12,1],[0,1,12,4],[0,5,7,6],[7,5,5,6],[0,11,6,4],[6,11,6,4],[0,15,7,16],[7,15,5,16],[0,31,12,5]]
];

const clone=x=>JSON.parse(JSON.stringify(x)), clamp=(x,a,b)=>Math.max(a,Math.min(b,x));
function preset(index,name){
 const ids=index===3?split:groups;
 const d={name,wide:{},tall:{},looks:{},skin:'FLAT',flags:{},manual:{}};
 if(index>=4){
  const main=['TACH_DIAL','M_POWER','FERRARI','MISSION_R'][index-4];
  const list=index===4?[main,'MAX_GEAR','SPEED_DIAL','WHEEL','INPUTS','TIMES','SHIFT']:[main,'WHEEL','TIRES','INPUTS','TIMES','SHIFT'];
  const wide=index===4?[[0,1,9,12],[9,1,6,12],[15,1,9,12],[9,13,6,5],[0,13,9,5],[15,13,9,5],[0,0,24,1]]:[[6,1,12,12],[0,1,6,12],[18,1,6,17],[0,13,9,5],[9,13,9,5],[0,0,24,1]];
  const tall=index===4?[[0,1,6,10],[0,11,5,12],[6,1,6,10],[5,11,7,12],[0,23,12,6],[0,29,12,7],[0,0,12,1]]:[[0,1,12,11],[0,12,6,12],[6,12,6,12],[0,24,12,6],[0,30,12,6],[0,0,12,1]];
  list.forEach((id,i)=>{d.wide[id]=wide[i];d.tall[id]=tall[i]});return d
 }
 ids.forEach((id,i)=>{d.wide[id]=presets[index][i].slice();d.tall[id]=presets[index+4][i].slice()});
 d.looks.VEHICLE=[2,'',''];return d;
}
const size=k=>k==='wide'?[24,18]:[12,36];
function overlaps([x,y,w,h],[a,b,c,d]){return x<a+c&&a<x+w&&y<b+d&&b<y+h}
function valid(k,id,cell){
 const [w,h]=size(k),[a,b]=modules[id].min;
 return cell&&cell.length===4&&cell.every(Number.isInteger)&&cell[0]>=0&&cell[1]>=0&&cell[2]>=a&&cell[3]>=b&&cell[0]+cell[2]<=w&&cell[1]+cell[3]<=h;
}
function free(grid,id,c){return !Object.keys(grid).some(p=>p!==id&&overlaps(grid[p],c))}
function checkGrid(k,g){return Object.keys(g).every(p=>valid(k,p,g[p])&&free(g,p,g[p]))}
function pack(k,ids){
 const [w,h]=size(k), wide=w===24, y=wide?1:9, x=wide?12:0;
 const pos={SHIFT:[0,0,w,1],TIRES:[0,1,6,8],VEHICLE:[6,1,6,8],FORCE:[x,y,5,8],INPUTS:[x+5,y,7,5],TIMES:[x+5,y+5,7,3]};
 let grid={},n=0;
 ids.forEach(p=>{if(pos[p])grid[p]=pos[p];else{grid[p]=[4*(n%(w/4)),y+8+3*Math.floor(n/(w/4)),4,3];n++}});
 if(checkGrid(k,grid))return grid;
 // Preserve the legacy packing first. New shapes fall back to descending height.
 grid={};
 for(const id of ids.slice().sort((a,b)=>modules[b].min[1]-modules[a].min[1]||modules[b].min[0]-modules[a].min[0])){
  const [a,b]=modules[id].min;
  for(let row=0;row<=h-b&&!grid[id];row++)for(let col=0;col<=w-a;col++){
   const cell=[col,row,a,b];if(free(grid,id,cell)){grid[id]=cell;break}
  }
  if(!grid[id])return null
 }
 return grid;
}
function insert(k,g,id,at){
 const [w,h]=size(k), [mw,mh]=modules[id].min;
 let best=null,score=-Infinity;
 const maxW=id==='SHIFT'?w:Math.min(w,mw+3), maxH=id==='SHIFT'?1:mh+3;
 for(let y=0;y<=h-mh;y++)for(let x=0;x<=w-mw;x++){
  let c=[x,y,mw,mh];if(!free(g,id,c))continue;
  for(let a=mw;a<=Math.min(w-x,maxW);a++){
   for(let b=mh;b<=Math.min(h-y,maxH);b++){
    c=[x,y,a,b];if(!free(g,id,c))break;
    let rank=a*b;
    if(at)rank+=(at[0]>=x&&at[0]<x+a&&at[1]>=y&&at[1]<y+b?1000:0)-Math.hypot(at[0]-x-a/2,at[1]-y-b/2);
    if(rank>score){score=rank;best=c}
   }
  }
 }
 if(best)return Object.assign({},g,{[id]:best});
 const area=p=>g[p][2]*g[p][3];
 for(const p of Object.keys(g).sort((a,b)=>area(b)-area(a))){
  let [x,y,a,b]=g[p],[u,v]=modules[p].min;
  if(b>=v+mh&&a>=mw)return Object.assign({},g,{[p]:[x,y,a,b-mh],[id]:[x,y+b-mh,a,mh]});
  if(a>=u+mw&&b>=mh)return Object.assign({},g,{[p]:[x,y,a-mw,b],[id]:[x+a-mw,y,mw,b]});
 }
 return pack(k,Object.keys(g).concat(id));
}
function drag(k,g,id,dx,dy,resize,target){
 let [w,h]=size(k),[x,y,a,b]=g[id], [mw,mh]=modules[id].min, r=clone(g);
 if(!dx&&!dy)return g;
 if(!resize){
  if(id==='SHIFT'&&a===w&&(y===0||y+b===h)&&Math.abs(dy)>h/2){
   Object.keys(r).forEach(p=>r[p][1]+=y===0?-b:b);r[id][1]=y===0?h-b:0;
  }else if(target&&id!==target){
   r[id]=g[target];r[target]=g[id];
   if(!checkGrid(k,r)){
    let [u,v,c,d]=g[target];
    if(x===u&&a===c&&Math.abs(y-v)=== (y<v?b:d)){
     r[id]=[x,y<v?y+d:v,a,b];r[target]=[u,y<v?y:v+b,c,d];
    }else if(y===v&&b===d&&Math.abs(x-u)===(x<u?a:c)){
     r[id]=[x<u?x+c:u,y,a,b];r[target]=[x<u?x:u+a,v,c,d];
    }
   }
  }else r[id]=[clamp(x+dx,0,w-a),clamp(y+dy,0,h-b),a,b];
 }else{
  for(const axis of [0,1]){
   const delta=axis?dy:dx;
   for(let n=0;n<Math.abs(delta);n++){
    let next=clone(r),cell=next[id];cell[axis+2]+=Math.sign(delta);
    for(let p of Object.keys(next))if(p!==id&&overlaps(cell,next[p])){next[p][axis]++;next[p][axis+2]--}
    if(!checkGrid(k,next))break;r=next;
   }
  }
 }
 return checkGrid(k,r)?r:g;
}
function loadBook(old){
 if(old['pitwall.ui.1'])try{
  const b=JSON.parse(old['pitwall.ui.1']);
  if(b.items[b.active]&&b.items.every(d=>['wide','tall'].every(k=>checkGrid(k,d[k]))&&Object.keys(d.wide).sort().join()===Object.keys(d.tall).sort().join()))return b;
 }catch(e){}
 let d=preset(0,'我的仪表'),on=key=>old[key]!==false;
 const book={active:0,items:[d],theme:old.palette||'GREEN',maps:{}};
 if(!Object.keys(old).length)return book;
 d.skin=old.borderless?'CLEAR':old.dashboard_skin||'FLAT';
 for(const field of ['speed','engine','temperature','wear','work'])d.flags[field]=on(field);
 const show=[on('speed')||on('engine'),on('temperature')||on('wear')||on('work'),on('force'),on('input'),on('times'),on('shift_lights')];
 const ids=legacyKeys.filter((p,i)=>old['show_'+p]===undefined?!!show[i]:old['show_'+p]);
 for(const id of legacyKeys){
  const a=(old['look_'+id]||'').split(',');
  d.looks[id]=[+a[0]||(id==='VEHICLE'&&!a[0]?Math.max(0,['CLASSIC','ARC','GT'].indexOf(old.dashboard_dial)):0),a[1]||'',a[2]||''];
 }
 for(const k of ['wide','tall']){
  const cells=(old['dashboard_'+k]||'').split(',').map(Number);
  let g={};d.manual[k]=cells.length>=24;
  for(const id of ids){
   let i=legacyKeys.indexOf(id)*4,c=cells.slice(i,i+4);if(!valid(k,id,c))c=d[k][id];
   if(valid(k,id,c)&&free(g,id,c))g[id]=c;
  }
  for(const id of ids)if(!g[id])g=insert(k,g,id);
  d[k]=g;
 }
 return book;
}
