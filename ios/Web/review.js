'use strict';
let review=null;
const series=[['车速','km/h',5],['踏板','%',8,9],['转向','%',10],['转速','RPM',6],['挡位','挡',7],['G 力','G',11,12,13],['胎温','°C',14,15,16,17],['剩余胎况','%',18,19,20,21],['综合滑移','',22,23,24,25],['悬架','%',28,29,30,31]];
const channelNames=['','','','','','车速','转速','挡位','油门','制动','转向','横向','纵向','总 G',...wheels,...wheels,...wheels,...wheels,null,null,...wheels];
function pedal(r){return r[9]>=2?'制动':r[8]>=2?'给油':'滑行'}
function slipping(r){return [22,23,24,25].some(k=>Math.abs(r[k])>1)}
function nearest(axis,value){
 let a=0,b=axis.length-1;
 while(a<b){let m=(a+b)>>1;if(axis[m]<value)a=m+1;else b=m}
 return a&&value-axis[a-1]<axis[a]-value?a-1:a
}
function compareAt(r){
 let ref=r.ref,axis=r.aligned,j=0;
 r.deltas=[];r.offset=[];r.losses=[];
 let begin=0;
 for(let i=0;i<r.rows.length;i++){
  const row=r.rows[i],m=r.axis[i];
  while(j+1<axis.length&&axis[j]<m)j++;
  const p=j&&axis[j]>m?j-1:j,t=clamp((m-axis[p])/(axis[j]-axis[p]||1),0,1);
  const at=k=>ref[p][k]+t*(ref[j][k]-ref[p][k]);
  let ok=!row[32]&&!ref[j][32]&&[1,2,3].every(k=>finite(row[k])&&finite(ref[j][k])&&finite(ref[p][k]))&&Math.hypot(row[1]-at(1),row[3]-at(3))<=35&&Math.abs(row[2]-at(2))<10;
  r.deltas.push(ok?row[0]-at(0):null);r.offset.push(ok?(t>.5?j:p):-1);
  if(i===0||!ok||!finite(r.deltas[i-1])){begin=i;continue}
  if(i===r.rows.length-1||pedal(row)!==pedal(r.rows[begin])){
   let loss=r.deltas[i]-r.deltas[begin];
   if(finite(r.deltas[begin])&&loss>=.05&&m-r.axis[begin]>=1)r.losses.push({start:begin,end:i,loss});
   begin=i
  }
 }
 r.losses.sort((a,b)=>b.loss-a.loss);r.losses=r.losses.slice(0,3)
}
function stopReview(){if(review)review.play=false;review=null}
async function openReview(l,ref=null){
 const before=review;await Pit.load(l[0],ref&&ref[0]);if(tab!==1||review!==before)return;
 const data=JSON.parse(Pit.data(l[0],ref?ref[0]:-1));
 if(!data)return note('日志已清理或数据不完整');
 if(ref&&!data[2])return note('两圈走线不足以按位置对齐');
 const base=[-5,-6].includes(l[1])?{label:'地平线 '+(-l[1])+' · 实跑走线 · 不支持赛道底图和同布局对比'}:JSON.parse(Pit.map(l[1],l[0],false));
 for(const samples of [data[0],data[2]])if(samples)for(const row of samples)if(row[7]===11)row[7]=0;
 const saved=book.maps[l[1]];
 const previous=review&&review.lap[0]===l[0]?review:null;
 const i=previous?Math.min(previous.i,data[0].length-1):0;
 stopReview();
 review={lap:l,base,rows:data[0],axis:data[1],ref:data[2],aligned:data[3],other:ref,i,rate:1,time:data[0][i][0],focus:'',z:1,x:0,y:0,adjust:saved||null};
 review.times=review.rows.map(r=>r[0]);review.span=review.axis[review.axis.length-1]||1;
 review.range=previous?.range||{start:0,size:review.span};
 review.scales=new Map();review.chartScroll=previous?.chartScroll||{};
 if(ref)compareAt(review);
 loadAerial();render()
}
function loadAerial(){
 const r=review;
 if(r.base.photo){r.image=new Image();r.image.onload=drawReview;r.image.src=Pit.image('aerial',r.lap[1])}
}
function pickOther(){
 const r=review,l=r.lap;
 let list=records.filter(o=>o[0]!==l[0]&&l[1]>=0&&o[1]===l[1]&&o[6]&&o[7]);
 let body=r.ref?btn('移除对比',()=>openReview(l)):'';
 if(!l[7]||!list.length)body+='<p>需要同一布局的两圈完整采样。</p>';
 else for(const o of list)body+=btn(clock(o[4]/1000)+' · 第 '+o[3]+' 圈 · '+performanceLabel(o)+' · '+o[10],()=>openReview(l,o));
 dialog('同布局对比',body)
}
function chooseEdge(left){
 const r=review,ls=records.filter(l=>l[1]===r.lap[1]&&l[1]>=0&&l[7]&&l[6]&&l!==left);
 if(ls.length<(left?1:2))return note('需先沿同方向左右边缘各完整录制一圈');
 dialog(left?'选右侧沿边圈':'选左侧沿边圈',ls.map(l=>btn(clock(l[4]/1000)+' · 第 '+l[3]+' 圈 · '+dateOf(l),()=>{
  if(!left)return chooseEdge(l);
  confirmBox('保存双侧标定','将替换本布局原有的本机标定。只使用同方向的两圈。',async()=>{
   await Pit.load(left[0],l[0]);if(review!==r)return;
   if(!Pit.calibrate(left[0],l[0]))return note('两侧未连续匹配，请检查方向与采样');
   delete book.maps[l[1]];save();openReview(r.lap,r.other);note('双侧标定已保存')
  })
 })).join(''))
}
function gallery(){
 let tracks=JSON.parse(Pit.tracks());
 dialog('赛道布局 · '+tracks.length,tracks.map(([id,name])=>btn(name,()=>{
  const base=JSON.parse(Pit.map(id,-1,false));
  dialog(name,'<div class="plot" style="height:48vh;flex:none"><canvas id="preview"></canvas></div><p>'+esc(base.label)+'</p>',btn('其他布局',gallery),gallery);
  const ctx=context($('#preview'));if(ctx){let bounds=mapBounds(base,[]);road(ctx,base,projection(ctx,bounds,{z:1,x:0,y:0}))}
 })).join(''))
}
function mapOptions(){
 const r=review,l=r.lap,key=l[1];if(key<0)return note('本圈缺少布局编号');
 let body='<p>'+esc(r.base.label)+'</p>'+btn('重新自动对齐',()=>{
  closeDialog();r.base=JSON.parse(Pit.map(key,l[0],true));delete book.maps[key];save();r.adjust=null;render();note(r.base.label)
 });
 if(r.base.paths||r.base.sections)body+=btn('微调底图',()=>beginAdjust(false));
 if(r.base.photo)body+=btn('调整俯视图',()=>beginAdjust(true));
 body+=btn('导入俯视图并对齐',()=>{closeDialog();Pit.media('aerial',key)})+btn('用沿边日志标定宽度',()=>chooseEdge(null))+btn(r.hide?'显示底图':'隐藏底图',()=>{r.hide=!r.hide;closeDialog();drawReview()});
 dialog('赛道底图',body)
}
function beginAdjust(photo){
 let r=review;closeDialog();pause();r.hide=false;r.focus='map';r.z=1;r.x=r.y=0;
 r.edit=r.adjust&&r.adjust.photo===photo?clone(r.adjust):{photo,x:0,y:0,a:0,k:1};
 if(photo)loadAerial();render();note('拖动底图 · 双指缩放和旋转')
}
function reviewPage(){
 const r=review,l=r.lap;
 let s='<div class="row">'+btn('‹ 返回',goBack,'chip')+'<div class="grow"><b>'+clock(l[4]/1000)+(l[8]?' 估算':'')+'</b> <small>第 '+l[3]+' 圈'+(!l[7]?' · 部分采样':'')+'</small></div>'+(l[1]<0?'':btn('底图',mapOptions,'chip')+btn(r.ref?'更换对比':'对比',pickOther,'chip'))+btn(full?'退出':'全屏',()=>{full=!full;render()},'chip')+'</div>';
 s+='<div class="review"><section class="mapbox '+(r.focus==='map'?'focus':'')+'">';
 if(r.edit)s+='<div class="row">'+btn('取消',()=>{delete r.edit;r.focus='';render()})+btn('↺ 1°',()=>{r.edit.a-=Math.PI/180;drawReview()})+btn('↻ 1°',()=>{r.edit.a+=Math.PI/180;drawReview()})+btn('保存对齐',()=>{r.adjust=book.maps[l[1]]=r.edit;save();delete r.edit;r.focus='';render();note('仅此布局已保存')},'primary')+'</div>';
 s+='<div class="mini">'+esc(r.edit?'手动校准中':r.adjust?r.adjust.photo?'自定义俯视图':'手动对齐':r.base.label)+'</div><div class="plot"><canvas id="map"></canvas>'+(!r.edit?btn(r.focus==='map'?'收起':'放大',()=>{r.focus=r.focus?'':'map';render()},'chip'):'')+'</div>';
 if(!r.edit)s+='<div class="row equal">'+btn(r.play?'暂停':'播放',togglePlay,'chip play-lap')+btn(r.rate+'×',()=>{r.rate=r.rate===4?1:r.rate*2;render()},'chip')+btn('局部',()=>{r.follow=true;r.z=6;drawReview()},'chip')+btn('全图',()=>{pause();r.follow=false;r.z=1;r.x=r.y=0;drawReview()},'chip')+'</div>';
 s+='<input class="slider" type="range" id="scrub" min="0" max="'+(r.rows.length-1)+'" value="'+r.i+'"><div id="readout" class="reading"></div></section>';
 s+='<section class="charts"><div class="box stack"><h3>'+esc(l[9])+'</h3><p><b class="grade">'+performanceLabel(l)+'</b> '+esc(l[10])+'</p><div class="mini"><span class="accent">━ 给油</span>　┄ 滑行　<span style="color:'+red+'">━ 制动</span>　<span style="color:'+gold+'">● 滑移</span></div><p class="chart-help">双指缩放曲线 · 放大后左右拖动 · 轻点定位</p>';
 if(r.ref){
  s+='<p style="color:'+cyan+'">虚线对比　'+clock(r.other[4]/1000)+' · 第 '+r.other[3]+' 圈</p><h3>估算损时 · 按位置</h3>';
  for(const a of r.losses)s+=btn(pedal(r.rows[a.start])+'   '+Math.round(r.axis[a.start])+'–'+Math.round(r.axis[a.end])+' m    +'+a.loss.toFixed(3)+' s',()=>{seek(a.start);r.follow=true;r.z=5;drawReview();$('.review').scrollTop=0});
  s+='<p>正值表示主圈较慢。按踏板状态分段，操作与损时的因果需结合曲线判断。</p>'
 }
 s+='</div>';
 const charts=r.ref?[['估算时间差','s',-1],...series]:series;
 for(const [title,unit,...fields] of charts){
  if(fields[0]===18&&[-5,-6].includes(l[1])){s+='<p class="box">剩余胎况 · 不支持</p>';continue}
  const focused=r.focus===title;
  s+='<div class="box '+(focused?'focus':'')+'"><div class="row"><h3 class="grow">'+title+' <small>'+unit+'</small></h3>'+btn('全圈',()=>{r.range={start:0,size:r.span};drawPlots(r)},'chip range-reset')+btn(focused?'收起':'放大',()=>{r.focus=focused?'':title;render()},'chip')+'</div><div class="mini channel" data-cols="'+fields+'"></div><div class="plot"><canvas data-cols="'+fields+'"></canvas></div></div>'
 }
 return s+'</section></div>'
}
function pause(){if(!review)return;review.play=false;review.follow=false}
function seek(i){
 let r=review;const wasPlaying=r.play;pause();r.i=i;r.time=r.times[i];revealSample(r);if(wasPlaying)render();drawReview()
}
function togglePlay(){
 let r=review;
 if(r.play){pause();render();return}
 if(r.i===r.rows.length-1){r.i=0;r.time=r.times[0]}
 revealSample(r,true);r.play=r.follow=true;r.z=Math.max(r.z,4);render();let then=performance.now();
 function tick(now){
  if(!r.play||r!==review)return;
  r.time+=Math.max(0,now-then)*r.rate/1000;then=now;
  while(r.i+1<r.rows.length&&r.times[r.i+1]<=r.time)r.i++;
  revealSample(r,true);
  if(r.i===r.rows.length-1){r.play=false;render();return}
  drawReview();requestAnimationFrame(tick)
 }
 requestAnimationFrame(tick)
}
function mapBounds(base,rows){
 let a=Infinity,b=-Infinity,u=Infinity,v=-Infinity;
 function point(x,y){if(!finite(x)||!finite(y))return;a=Math.min(a,x);b=Math.max(b,x);u=Math.min(u,y);v=Math.max(v,y)}
 if(rows.length)for(const l of rows)point(l[1],l[3]);
 else if(base.sections){for(const s of base.sections)if(s)point(s[0],s[1])}
 else if(base.paths)for(let path of base.paths)for(let i=0;i<path.length;i+=2)point(path[i],path[i+1]);
 return finite(a)?[(a+b)/2,(u+v)/2,Math.max(1,b-a),Math.max(1,v-u)]:[0,0,100,100]
}
function projection(ctx,b,r){
 const {w,h}=ctx,k=.86*Math.min(w/b[2],h/b[3])*r.z;
 let x=w/2+r.x-k*b[0],y=h/2+r.y+k*b[1];
 if(r.follow){
  let row=r.rows[r.i],next=r.rows[r.i+1],f=next&&r.play&&!next[32]?clamp((r.time-row[0])/(next[0]-row[0]||1),0,1):0;
  if(finite(row[1])&&finite(row[3])){
   x=w/2-k*(row[1]+(f?f*(next[1]-row[1]):0));y=h/2+k*(row[3]+(f?f*(next[3]-row[3]):0));
   r.x=x+k*b[0]-w/2;r.y=y-k*b[1]-h/2
  }
 }
 return {x:n=>x+n*k,y:n=>y-n*k,k}
}
function road({c,w,h},base,P){
 const {x,y,k}=P;
 c.lineJoin='round';c.strokeStyle='#98a3af';c.fillStyle='#414b56';c.lineWidth=1;
 if(base.sections){
  let prev;
  for(const s of base.sections){
   if(s&&prev){
    c.beginPath();c.moveTo(x(prev[0]),y(prev[1]));c.lineTo(x(s[0]),y(s[1]));c.lineTo(x(s[2]),y(s[3]));c.lineTo(x(prev[2]),y(prev[3]));c.fill();
    for(let i of [0,2])line(c,x(prev[i]),y(prev[i+1]),x(s[i]),y(s[i+1]),'#939eab',1)
   }
   prev=s
  }
 }else if(base.paths){
  c.beginPath();
  for(const path of base.paths){
   c.moveTo(x(path[0]),y(path[1]));for(let i=2;i<path.length;i+=2)c.lineTo(x(path[i]),y(path[i+1]));c.closePath()
  }
  if(base.paths.length>1){c.fill('evenodd');c.stroke()}
  else{c.lineWidth=6;c.stroke();c.lineWidth=4;c.strokeStyle='#454f5c';c.stroke()}
 }
}
function trace(ctx,rows,xy,ref,color,events,from=0,to=rows.length){
 let {c}=ctx,style='',prev=null,marks=[],accent=applicationColors()[1];
 function flush(){if(style)c.stroke()}
 for(let i=from;i<to;i++){
  let row=rows[i],pt=xy(row,i);
  if(!pt||!finite(pt[0])||!finite(pt[1])){flush();style='';prev=null;continue}
  if(prev&&!row[32]){
   let mode=color?'':pedal(row),ink=color||(mode==='制动'?(ref?'#ff91ab':red):ref?cyan:mode==='滑行'?'#e1e4ed':accent);
   let id=ink+mode;
   if(style!==id){
    flush();style=id;c.beginPath();c.strokeStyle=ink;c.lineWidth=ref?1.8:2.3;
    c.setLineDash(ref?mode==='滑行'?[2,5]:[7,4]:mode==='滑行'?[3,5]:[]);
    c.moveTo(...prev)
   }
   c.lineTo(...pt);
   if(events&&slipping(row))marks.push(pt)
  }else {flush();style=''}
  prev=pt
 }
 flush();c.setLineDash([]);
 for(const [x,y] of marks)arc(c,x,y,1,0,6.29,gold,1.7)
}
function drawMap(r){
 let ctx=context($('#map'));if(!ctx)return;
 let {w,h,c}=ctx;
 if(!r.bounds)r.bounds=mapBounds({},r.rows);
 const P=projection(ctx,r.bounds,r);r.P=P;
 let adj=r.edit||r.adjust;
 if(!r.rows.some(row=>finite(row[1])&&finite(row[3]))){text(c,'本圈缺少有效位置',w/2,h/2,14,muted,'center');return}
 if(!r.hide&&(r.base.world||adj)){
  c.save();
  if(adj){
   const midX=P.x(r.bounds[0]+adj.x),midY=P.y(r.bounds[1]-adj.y);
   c.translate(midX,midY);c.rotate(adj.a);c.scale(adj.k,adj.k);
   if(adj.photo){
    if(r.image&&r.image.naturalWidth){
     const k=P.k*Math.min(r.bounds[2]/r.image.naturalWidth,r.bounds[3]/r.image.naturalHeight);c.globalAlpha=.62;
     c.drawImage(r.image,-r.image.naturalWidth*k/2,-r.image.naturalHeight*k/2,r.image.naturalWidth*k,r.image.naturalHeight*k)
    }
   }else if(!r.base.world){
    const b=mapBounds(r.base,[]),factor=P.k*Math.min(r.bounds[2]/b[2],r.bounds[3]/b[3]);
    road(ctx,r.base,{x:x=>(x-b[0])*factor,y:y=>(b[1]-y)*factor,k:factor})
   }else{c.translate(-P.x(r.bounds[0]),-P.y(r.bounds[1]));road(ctx,r.base,P)}
  }else road(ctx,r.base,P);
  c.restore()
 }
 const xy=row=>finite(row[1])&&finite(row[3])?[P.x(row[1]),P.y(row[3])]:null;
 trace(ctx,r.rows,xy,false,null,true);if(r.ref)trace(ctx,r.ref,xy,true,null,false);
 let pt=r.follow?[w/2,h/2]:xy(r.rows[r.i]);
 if(pt){arc(c,...pt,5,0,6.29,'#05070b',5);arc(c,...pt,3,0,6.29,white,5)}
}
// One distance window (metres) for every chart, including the aligned reference.
function chartWindow(r,anchor,fraction,width){
 const limit=Math.min(r.span,Math.max(12,r.span/512,6*r.span/Math.max(1,r.axis.length-1)));
 const size=clamp(width,limit,r.span);
 return {start:clamp(anchor-fraction*size,0,r.span-size),size}
}
function revealSample(r,playing=false){
 const m=r.axis[r.i],{start,size}=r.range;
 if(m<start||m>start+size)r.range=chartWindow(r,m,playing?.18:.5,size)
}
function chartSlice(axis,range){
 // Include both neighbouring samples for segments crossing the edges.
 const a=nearest(axis,range.start),b=nearest(axis,range.start+range.size);
 return [Math.max(0,a-1),Math.min(axis.length,b+2)]
}
function plot(ctx,r,fields,mainSlice,otherSlice){
 const {c,w,h}=ctx,{start,size}=r.range;
 const val=(row,i,n)=>n===-1?r.deltas[i]:row[n];
 const key=fields.join(',');
 // Keep a stable vertical scale while panning. Compute it only once per record.
 if(!r.scales.has(key)){
  let lo=Infinity,hi=-Infinity;
  for(const n of fields)for(const set of (r.ref&&n!==-1?[r.rows,r.ref]:[r.rows])){
   set.forEach((q,i)=>{let v=val(q,i,n);if(finite(v)){lo=Math.min(lo,v);hi=Math.max(hi,v)}})
  }
  if(finite(lo)&&fields.includes(8)){lo=0;hi=100}
  if(hi===lo){hi++;lo--}
  r.scales.set(key,[lo,hi])
 }
 const [lo,hi]=r.scales.get(key);
 if(!finite(lo)){text(c,'无有效读数',12,h/2,12,muted);return}
 const edge=8,bottom=h-29,top=15,wide=w-2*edge;
 const x=m=>edge+wide*(m-start)/size,y=v=>bottom-(bottom-top)*(v-lo)/(hi-lo);
 const colors=[applicationColors()[1],red,cyan,gold],others=[cyan,'#ffa2ca','#cc91ff','#ffae70'];
 const accent=colors[0],cursor=r.axis[r.i];
 for(let i=0;i<=4;i++){
  const py=top+i*(bottom-top)/4;
  line(c,edge,py,w-edge,py,'#ffffff17');
  const px=edge+i*wide/4;
  line(c,px,top,px,bottom,'#ffffff12')
 }
 c.save();c.beginPath();c.rect(edge,top-3,wide,bottom-top+6);c.clip();
 fields.forEach((n,index)=>{
  function points(axis){return (row,i)=>{let v=val(row,i,n);return finite(v)?[x(axis[i]),y(v)]:null}}
  trace(ctx,r.rows,points(r.axis),false,n===5?null:colors[index],n===5,...mainSlice);
  if(r.ref&&n!==-1)trace(ctx,r.ref,points(r.aligned),true,n===5?null:others[index],false,...otherSlice)
 });
 c.restore();
 const digits=hi-lo<5?2:0;
 text(c,hi.toFixed(digits),edge,7,10,muted);
 const minLabel=lo.toFixed(digits);
 box(c,edge,bottom-14,5+minLabel.length*6,13,'#121c26d9');
 text(c,minLabel,edge+2,bottom-7,10,muted);
 if(cursor>=start&&cursor<=start+size){
  const px=x(cursor);
  line(c,px,top-1,px,bottom,white,1.35);
  fields.forEach((n,i)=>{
   const v=val(r.rows[r.i],r.i,n);
   if(!finite(v))return;
   arc(c,px,y(v),3,0,6.29,'#090e14',3);
   arc(c,px,y(v),2,0,6.29,colors[i],2.5)
  })
 }
 const metres=m=>(size<60?m.toFixed(1):Math.round(m))+' m';
 text(c,metres(start),edge,h-16,11,muted);
 text(c,metres(start+size),w-edge,h-16,11,muted,'right');
 text(c,metres(cursor),w/2,h-16,11,white,'center',wide*.32);
 // Overview ruler: the highlighted length is the portion of the lap on screen.
 const pos=m=>edge+wide*m/r.span;
 box(c,edge,h-6,wide,3,'#394656',1);
 const len=Math.max(3,wide*size/r.span);
 box(c,Math.min(w-edge-len,pos(start)),h-6,len,3,size<r.span?accent:'#697887',1);
 line(c,pos(cursor),h-8,pos(cursor),h-2,white,2)
}
function drawPlots(r){
 const mainSlice=chartSlice(r.axis,r.range),otherSlice=r.ref?chartSlice(r.aligned,r.range):null;
 const zoom=r.span/r.range.size,scaled=zoom>1.00001;
 for(const el of $$('.range-reset')){
  el.hidden=!scaled;
  const label=(zoom<10?zoom.toFixed(1):Math.round(zoom))+'× · 全圈';
  if(scaled&&el.textContent!==label)el.textContent=label
 }
 for(const el of $$('.charts canvas')){
  if(r.focus&&!el.closest('.focus'))continue;
  const bounds=el.getBoundingClientRect();if(bounds.bottom<0||bounds.top>innerHeight)continue;
  let ctx=context(el);if(ctx)plot(ctx,r,el.dataset.cols.split(',').map(Number),mainSlice,otherSlice)
 }
}
function drawReview(){
 let r=review;if(!r||!$('#map'))return;
 let row=r.rows[r.i];
 $('#scrub').value=r.i;
 let extra='';
 if(r.ref&&finite(r.deltas[r.i])){
  let other=r.ref[r.offset[r.i]],delta=r.deltas[r.i];
  extra='<br><span style="color:'+cyan+'">对比 '+Math.round(other[5])+' km/h · 油 '+Math.round(other[8])+'% · 制 '+Math.round(other[9])+'%　估算 '+(delta>0?'+':'')+delta.toFixed(3)+' s</span>'
 }
 $('#readout').innerHTML=Math.round(r.axis[r.i])+' m　'+clock(row[0])+'　'+(finite(row[5])?Math.round(row[5]):empty)+' km/h　'+(row[7]===0?'N':row[7]<0?'R':row[7])+' 挡<br>油门 '+Math.round(row[8])+'%　制动 '+Math.round(row[9])+'%　转向 '+Math.round(row[10])+'%'+extra;
 if(!r.focus||r.focus==='map')drawMap(r);
 $$('.channel').forEach(el=>{
  const fields=el.dataset.cols.split(',').map(Number);
  el.innerHTML=fields.map((n,i)=>{
   let v=n===-1?r.deltas[r.i]:row[n];
   return '<span style="color:'+ [applicationColors()[1],red,cyan,gold][i]+'">'+(n===-1?'主圈 − 对比':channelNames[n])+' '+(finite(v)?v.toFixed(n===-1?3:n>10&&n<14||n>=22?2:0):empty)+'</span>'
  }).join('　')
 });
 drawPlots(r)
}
function bindCharts(r){
 const charts=$('.charts'),page=$('.review'),points=new Map();
 let box,origin,mode='',frameId=0,dirty=false;
 const scrollBox=()=>land?charts:page;
 const fraction=x=>clamp((x-box.left-8)/Math.max(1,box.width-16),0,1);
 function paint(changed=false){
  dirty=dirty||changed;
  if(!frameId)frameId=requestAnimationFrame(()=>{
   frameId=0;
   if(review!==r||!charts.isConnected)return;
   if(dirty)drawReview();else drawPlots(r);
   dirty=false
  })
 }
 function stopPlayback(){
  if(!r.play)return;
  pause();
  const play=$('.play-lap');if(play)play.textContent='播放'
 }
 function sampleAt(m){
  const i=nearest(r.axis,m);
  if(i!==r.i){r.i=i;r.time=r.times[i];paint(true)}
 }
 function moveRange(anchor,f,size){
  stopPlayback();
  r.range=chartWindow(r,anchor,f,size);
  const {start,size:length}=r.range,m=r.axis[r.i];
  if(m<start||m>start+length)sampleAt(start+length/2);
  paint()
 }
 function pose(){
  const [a,b]=points.values();
  if(!b)return {x:a.x,y:a.y};
  return {x:(a.x+b.x)/2,y:(a.y+b.y)/2,d:Math.max(10,Math.hypot(a.x-b.x,a.y-b.y))}
 }
 function start(e){
  if(e.button!==0||points.size>=2)return;
  if(!points.size){
   box=e.currentTarget.getBoundingClientRect()
  }
  e.currentTarget.setPointerCapture(e.pointerId);
  points.set(e.pointerId,{x:e.clientX,y:e.clientY});
  const p=pose(),f=fraction(p.x);
  origin={...p,size:r.range.size,anchor:r.range.start+f*r.range.size,scroll:scrollBox().scrollTop};
  mode=points.size===2?'pinch':'pending'
 }
 function move(e){
  if(!points.has(e.pointerId)||mode==='ignore')return;
  points.set(e.pointerId,{x:e.clientX,y:e.clientY});
  const p=pose(),dx=p.x-origin.x,dy=p.y-origin.y;
  if(mode==='pinch'){
   moveRange(origin.anchor,fraction(p.x),origin.size*origin.d/p.d);
   return
  }
  if(mode==='pending'){
   if(Math.hypot(dx,dy)<6)return;
   if(Math.abs(dy)>Math.abs(dx)&&!r.focus)mode='scroll';
   else mode=origin.size<r.span?'pan':'scrub'
  }
  if(mode==='scroll')scrollBox().scrollTop=origin.scroll-dy;
  if(mode==='pan')moveRange(origin.anchor,fraction(p.x),origin.size);
  if(mode==='scrub'){stopPlayback();sampleAt(r.range.start+fraction(p.x)*r.range.size)}
 }
 function end(e){
  if(!points.delete(e.pointerId))return;
  if(mode==='pending'&&e.type==='pointerup'){
   stopPlayback();sampleAt(r.range.start+fraction(e.clientX)*r.range.size);paint(true)
  }
  // A finger left on the glass after pinching must never turn into a click.
  mode=points.size?'ignore':''
 }
 for(const chart of $$('.charts canvas')){
  chart.onpointerdown=start;chart.onpointermove=move;
  chart.onpointerup=chart.onpointercancel=chart.onlostpointercapture=end;
  chart.onwheel=e=>{
   if(!e.ctrlKey&&!e.metaKey)return;
   e.preventDefault();box=chart.getBoundingClientRect();
   const f=fraction(e.clientX);
   moveRange(r.range.start+f*r.range.size,f,r.range.size*Math.exp(clamp(e.deltaY,-240,240)*.004))
  }
 }
 if(!r.focus&&r.chartScroll[land?'wide':'tall']){
  drawReview();
  scrollBox().scrollTop=r.chartScroll[land?'wide':'tall']
 }
 charts.onscroll=page.onscroll=()=>{
  if(!charts.isConnected||review!==r)return;
  if(!r.focus)r.chartScroll[land?'wide':'tall']=scrollBox().scrollTop;
  paint()
 }
}
function bindReview(){
 const r=review,el=$('#map');
 $('#scrub').oninput=e=>seek(+e.target.value);
 bindCharts(r);
 let fingers=new Map(),moved=false,origin;
 function pose(){
  const [a,b]=fingers.values();
  return b?[(a[0]+b[0])/2,(a[1]+b[1])/2,Math.hypot(a[0]-b[0],a[1]-b[1]),Math.atan2(a[1]-b[1],a[0]-b[0])]:[a[0],a[1],0,0]
 }
 el.onpointerdown=e=>{
  el.setPointerCapture(e.pointerId);
  fingers.set(e.pointerId,[e.clientX,e.clientY]);moved=fingers.size>1;origin=pose()
 };
 el.onpointermove=e=>{
  if(!fingers.has(e.pointerId)||!r.P)return;
  fingers.set(e.pointerId,[e.clientX,e.clientY]);let p=pose(),dx=p[0]-origin[0],dy=p[1]-origin[1];
  if(!moved&&Math.hypot(dx,dy)<4)return;
  moved=true;let factor=p[2]&&origin[2]?p[2]/origin[2]:1;
  if(r.edit){
   r.edit.x+=dx/r.P.k;r.edit.y+=dy/r.P.k;r.edit.k=clamp(r.edit.k*factor,.02,40);r.edit.a+=p[3]-origin[3]
  }else{
   if(r.play){pause();$('.mapbox .equal button').textContent='播放'}
   r.follow=false;
   const rect=el.getBoundingClientRect(),mx=origin[0]-rect.left-rect.width/2,my=origin[1]-rect.top-rect.height/2;
   let z=clamp(r.z*factor,.5,100);
   r.x=mx+(r.x-mx)*z/r.z+dx;r.y=my+(r.y-my)*z/r.z+dy;r.z=z
  }
  origin=p;drawMap(r)
 };
 el.onpointercancel=()=>fingers.clear();
 el.onpointerup=e=>{
  fingers.delete(e.pointerId);
  if(fingers.size){origin=pose();return}
  if(!moved&&!r.edit&&r.P){
   let b=el.getBoundingClientRect(),best=Infinity,at=r.i;
   function test(rows,axis){
    rows.forEach((q,i)=>{
     if(!finite(q[1])||!finite(q[3]))return;
     let d=Math.hypot(r.P.x(q[1])-e.clientX+b.left,r.P.y(q[3])-e.clientY+b.top);
     if(d<best){best=d;at=axis?nearest(r.axis,axis[i]):i}
    })
   }
   test(r.rows);if(r.ref)test(r.ref,r.aligned);seek(at)
  }
 }
}
