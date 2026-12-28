'use strict';
const palettes={GREEN:['荧光绿','#bcff52'],BLUE:['冰川蓝','#68d6ff'],AMBER:['琥珀金','#ffc055'],PURPLE:['暮光紫','#ce9aff'],GRAPHITE:['石墨白','#ff892e']};
const skins={FLAT:'经典平面',GLASS:'液态玻璃',METAL:'3D 金属',CLEAR:'无边框',CARBON:'碳纤维',CERAMIC:'缎面陶瓷',SMOKE:'烟晶'};
const wheels=['左前','右前','左后','右后'], red='#ff626d',white='#f5f8fc',muted='#a1b3c6',cyan='#50dffa',gold='#ffce50';
const finite=Number.isFinite, empty='—', pct=x=>finite(x)?Math.round(x*100)+'%':empty;
function clock(s){
 if(!finite(s)||s<=0)return '—:—.———';
 let ms=Math.round(s*1000);
 return Math.floor(ms/60000)+':'+('0'+Math.floor(ms/1000)%60).slice(-2)+'.'+('00'+ms%1000).slice(-3)
}
function fmt(i,v){
 if(!finite(v))return empty;
 if(i===1)return v===0?'R':v===255||v===11?'N':String(v);
 if(i>=5&&i<=7)return pct(v);
 if(i===8)return v===0?'居中':(v<0?'左 ':'右 ')+pct(Math.abs(v));
 if(i>=9&&i<=11)return (v>0&&i<11?'+':'')+v.toFixed(2);
 return i>=12?clock(v):String(Math.round(v))
}
let historyData=[],lastKey='',carImg=new Image(),carId=null,carSource='',lastPhoto=0;
function changeCar(id,force){
 if(carId===id&&!force)return;
 carId=id;carSource=Pit.photo(id);carImg.src='car-top-'+id+'?v='+ ++lastPhoto;carImg.onload=paintBoard;
}
function sample(f){
 if(!f[9]){historyData=[];lastKey='';return}
 let key=[f[7],f[9][18],f[2]].join('/');
 let prev=historyData[historyData.length-1];
 if(key!==lastKey||prev&&prev.t>f[8])historyData=[];
 else if(prev&&prev.t===f[8])return;
 historyData.push({t:f[8],now:Date.now(),v:f[9]});if(historyData.length>100)historyData.shift();lastKey=key;
}
function context(canvas){
 const w=canvas.clientWidth,h=canvas.clientHeight,d=Math.min(2,devicePixelRatio);
 if(!w||!h)return;
 if(canvas.width!==Math.round(w*d)||canvas.height!==Math.round(h*d)){canvas.width=Math.round(w*d);canvas.height=Math.round(h*d)}
 const c=canvas.getContext('2d');c.setTransform(d,0,0,d,0,0);c.clearRect(0,0,w,h);
 c.textBaseline='middle';c.lineCap='round';
 return {c,w,h}
}
function box(c,x,y,w,h,color,r=3){
 if(w<=0||h<=0)return;
 c.fillStyle=color;c.beginPath();
 if(c.roundRect)c.roundRect(x,y,w,h,Math.min(r,w/2,h/2));else c.rect(x,y,w,h);c.fill()
}
function text(c,value,x,y,size,color=white,align='left',limit=999,bold=700){
 if(!value&&value!==0)return;
 c.fillStyle=color===white&&c.ink?c.ink:color;c.textAlign=align;
 c.font=bold+' '+Math.max(5,size)+'px sans-serif';
 c.fillText(String(value),x,y,Math.max(1,limit))
}
function line(c,x,y,a,b,color,width=1){
 c.strokeStyle=color;c.lineWidth=width;c.beginPath();c.moveTo(x,y);c.lineTo(a,b);c.stroke()
}
function arc(c,x,y,r,a,b,color,t=1){
 c.strokeStyle=color;c.lineWidth=t;c.beginPath();c.arc(x,y,Math.max(.01,r),a,b);c.stroke()
}
function meter(c,x,y,w,h,f,color,count=1){
 let gap=count===1?0:Math.min(2,w/count*.17),u=w/count;
 for(let i=0;i<count;i++){
  box(c,x+u*i,y,u-gap,h,'#ffffff1c');
  if(finite(f))box(c,x+u*i,y,(u-gap)*clamp(f*count-i,0,1),h,color)
 }
}
function rpmRatio(v){return finite(v[2])?v[2]/tachScale(v):NaN}
function renderTile(el,id,d,large){
 const ctx=context(el);if(!ctx)return;
 const {c,w,h}=ctx,m=modules[id],opt=d.looks[id]||[],[primary,accent]=paintColors(d,opt[2]),variant=opt[0]||0;
 const v=frame[9]||[],s=Math.min(w,h),pad=Math.min(12,Math.max(5,s*.06)),font=Math.min(15,Math.max(9,w*.056),Math.max(9,h*.12));
 const caption=(label,extra)=>{text(c,label,pad,pad+font*.55,font,muted,'left',w*.57);text(c,extra,w-pad,pad+font*.55,font*.89,accent,'right',w*.4)};
 c.ink=primary;
 m.draw({c,w,h,pad,font,primary,accent,v,variant,caption,m,d,large,clear:(opt[1]||d.skin)==='CLEAR'});
}
function vehicle({c,w,h,pad:p,font:f,accent:a,v,variant:t,d}){
 const engine=d.flags.engine!==false,fast=d.flags.speed!==false,load=rpmRatio(v),rpmColor=atLine(v)?red:a;
 const top=h*.18,bottom=h*.8,mid=h*.5;
 text(c,frame[5]||'等待赛道数据',p,h*.066,Math.min(f,h*.09),muted,'left',w-2*p);
 text(c,frame[6]||'等待车辆数据',p,h*.15,Math.min(f,h*.09),white,'left',w-2*p);
 if(engine&&t===1){
  const r=Math.min(w*.44,h*.49),cx=w/2,cy=h*.73;
  arc(c,cx,cy,r,Math.PI,Math.PI*2,'#ffffff28',r*.088);
  const start=redStart(v);
  if(finite(start))arc(c,cx,cy,r,Math.PI*(1+start),Math.PI*2,red,r*.088);
  if(finite(load))arc(c,cx,cy,r,Math.PI,Math.PI*(1+clamp(load,0,1)),rpmColor,r*.088);
  for(let i=0;i<=32;i++){let b=Math.PI*(1+i/32);line(c,cx+Math.cos(b)*r*.91,cy+Math.sin(b)*r*.91,cx+Math.cos(b)*r*(i%4?.87:.8),cy+Math.sin(b)*r*(i%4?.87:.8),i/32>=start?red:muted)}
 }else if(engine)tachBar(c,p,h*.235,w-2*p,Math.max(3,h*.055),v,a,t===2?30:1);
 if(fast){
  let k=t===1?Math.min(w*.13,h*.19):Math.min(w*.23,h*.34),y=t===1?h*.564:mid;
  const x=t===1?w*.43:w*.33,g=t===1?w*.645:w*.79;
  text(c,fmt(0,v[0]),x,y,k,white,'center',t===1?w*.27:w*.56,900);
  text(c,'km/h',x,y+k*.55,f*.82,muted,'center');
  text(c,fmt(1,v[1]),g,y,k*.97,a,'center',w*.24,900);
  text(c,'挡位',g,y+k*.55,f*.82,muted,'center');
 }
 if(engine){
  text(c,fmt(2,v[2])+' RPM',w/2,fast?bottom:mid,fast?Math.min(f*1.07,h*.105):Math.min(h*.24,w*.14),rpmColor,'center',w*.78);
  [fmt(3,v[3])+' kW',fmt(4,v[4])+' N·m','油量 '+pct(v[5])].forEach((s,i)=>text(c,s,w*(i+.5)/3,h*.925,Math.min(f,h*.093),muted,'center',w*.29))
 }
}
function wheelCard(c,x,y,w,h,i,a,flags,clear){
 const r=frame[i+10]||[],t=r[0],tc=!finite(t)?muted:t<75?'#66c6ff':t>=100?red:'#ffb65c',slip=Math.abs(r[2])>1;
 const f=Math.min(w*.145,h*.127,23);
 if(!clear)box(c,x,y,w,h,'#04091263',7);
 text(c,wheels[i],x+w*.06,y+h*.14,f*.95,white,'left',w*.26);
 if(flags.temperature!==false)text(c,finite(t)?Math.round(t)+'°C':'— °C',x+w*.92,y+h*.145,f*1.34,tc,'right',w*.56);
 if(flags.wear!==false){
  text(c,(frame[9]?.[18]<=-5?'胎耗不支持':'剩余 '+pct(r[1])),x+w*.075,y+h*.36,f,muted,'left',w*.86);
  meter(c,x+w*.075,y+h*.47,w*.85,Math.max(2,h*.035),r[1],a)
 }
 if(flags.work!==false){
  text(c,(slip||!finite(r[2])?'滑移 ':'抓地 ')+(finite(r[2])?Math.abs(r[2]).toFixed(2):empty),x+w*.075,y+h*.64,f,slip?gold:a,'left',w*.86);
  text(c,'悬架 '+pct(r[3])+(r[4]?' · 路肩':''),x+w*.075,y+h*.855,f,r[4]?white:muted,'left',w*.86)
 }
}
function tires({c,w,h,pad:p,font:f,accent:a,variant:t,caption,d,clear}){
 const top=Math.min(h*.16,2*p+f),body=h-top-p,margin=4;
 caption('轮胎状态', (t?'四轮':'')+(t?'':carSource)+'  ·  车图 ›');
 const width=t===2?(w-2*p-12)/4:t===1?(w-2*p-4)/2:(w-2*p)*.355;
 const height=t===2?body:(body-margin)/2;
 if(!t&&carImg.complete&&carImg.naturalWidth){
  let k=Math.min((w-2*p-width*2-3)/carImg.naturalWidth,body/carImg.naturalHeight);
  c.drawImage(carImg,(w-carImg.naturalWidth*k)/2,top+(body-carImg.naturalHeight*k)/2,k*carImg.naturalWidth,k*carImg.naturalHeight)
 }
 for(let i=0;i<4;i++)wheelCard(c,t===2?p+i*(width+4):i%2?w-p-width:p,top+(t===2?0:Math.floor(i/2)*(height+4)),width,height,i,a,d.flags,clear)
}
function force({c,w,h,accent:a,v,variant:t,caption,font:f}){
 caption('G 力','惯性方向');
 let x=w/2,y=h*.45,r=Math.min(w*.36,h*.265);
 if(t!==2){
  for(let i=1;i<=3;i++){
   const b=r*i/3;
   if(t===1){c.strokeStyle='#ffffff33';c.strokeRect(x-b,y-b,2*b,2*b)}
   else arc(c,x,y,b,0,6.284,'#ffffff30')
  }
  line(c,x-r,y,x+r,y,'#ffffff50');line(c,x,y-r,x,y+r,'#ffffff50');
  text(c,'制动',x,y-r-f*.7,f*.82,muted,'center');text(c,'加速',x,y+r+f*.7,f*.82,muted,'center');
  const now=historyData.length?historyData[historyData.length-1].now:0;
  for(const item of historyData){
   if(now-item.now>2050||!finite(item.v[9])||!finite(item.v[10]))continue;
   let den=Math.max(t?Math.max(Math.abs(item.v[9]),Math.abs(item.v[10])):item.v[11],2);
   c.globalAlpha=1-(now-item.now)/2100;
   arc(c,x+r*item.v[9]/den,y-r*item.v[10]/den,item.now===now?3:1,0,6.284,a,item.now===now?5:2)
  }c.globalAlpha=1
 }else text(c,fmt(11,v[11])+' G',x,y,Math.min(h*.34,w*.247),a,'center',w*.9);
 ['横向','纵向','总 G'].forEach((s,i)=>{
  text(c,s,w*(i+.5)/3,h*.847,f*.88,muted,'center');
  text(c,fmt(i+9,v[i+9]),w*(i+.5)/3,h*.935,f*1.18,i===2?a:white,'center',w*.29)
 })
}
function controls({c,w,h,pad:p,accent:a,v,variant:t,font:f}){
 const stacked=t===2||w<h*1.5;
 for(let i=0;i<2;i++){
  let b=stacked?w-2*p:(w-3*p)/2,x=stacked?p:p+(b+p)*i,y=stacked?h*(.13+i*.36):h*.235,color=i?red:a;
  text(c,i?'制动':'油门',x,y,f,muted,'left',b*.45);
  text(c,pct(v[6+i]),x+b,y,f*1.29,color,'right',b*.5);
  meter(c,x,y+h*(stacked?.105:.19),b,h*(stacked?.074:.14),v[6+i],color,t===1?16:1)
 }
 text(c,(frame[1]?'转向已冻结  ':'转向输入  ')+fmt(8,v[8]),w/2,h*.845,f,white,'center',w*.85)
}
function timing({c,w,h,pad:p,accent:a,v,variant:t}){
 const names=['当前','上一圈','最佳'];
 names.forEach((s,i)=>{
  const color=i===2?a:white;
  if(t===2||!t&&w<h*1.55){
   let y=h*(i+.5)/3,f=Math.min(h*.145,w*.09);
   text(c,s,p,y,f*.8,muted);text(c,clock(v[i+12]),w-p,y,f,color,'right',w*.62);
  } else if(t===1){
   let x=i?w*(i-.5)/2:w/2;
   text(c,s,x,i?h*.66:h*.13,Math.min(h*.15,13),muted,'center');
   text(c,clock(v[i+12]),x,i?h*.85:h*.39,Math.min(w*(i?.085:.16),h*(i?.2:.32)),i?color:a,'center',w*(i?.45:.9))
  } else {
   const x=w*(i+.5)/3;
   text(c,s,x,h*.26,Math.min(h*.26,14),muted,'center');
   text(c,clock(v[i+12]),x,h*.67,Math.min(w*.058,h*.38),color,'center',w*.3)
  }
 })
}
function lights({c,w,h,v,variant:t,accent:a}){
 const r=signalFresh&&finite(v[2])?v[2]/shiftTarget(v):NaN,n=16;
 const full=lastLightPercent/100;
 for(let i=0;i<n;i++){
  let u=t===2?Math.min(i,n-1-i)/7:i/15,col=r>=1?(flashOn?red:'#ffffff18'):r>=.57+(full-.57)*u?(u>=.68?gold:a):'#ffffff18';
  if(t===1){let s=Math.min(h*.82,w/n*.84);box(c,(i+.5)*w/n-s/2,(h-s)/2,s,s,col,s)}
  else box(c,i*w/n,h*.13,w/n-2,h*.74,col,2)
 }
}
function metric({c,w,h,accent:a,v,variant:t,m,pad:p}){
 let i=m.channel,gauge=[2,5,6,7].includes(i),color=i===7||i===2&&atLine(v)?red:a,value=fmt(i,v[i]),label=(i===8&&frame[1]?'转向已冻结':m.name)+([' · km/h','',' · RPM',' · kW',' · N·m'][i]||'');
 let f=Math.min(h*.2,w*.115,20),big=Math.min(h*.56,w*(i>=12?.18:.36)),ratio=i===2?rpmRatio(v):v[i];
 if(!gauge&&t===1){
  text(c,label,p,h*.5,f,white,'left',w*.37);text(c,value,w-p,h*.5,big,color,'right',w*.52);return
 }
 text(c,label,w/2,h*.18,f,white,'center',w*.91);
 if(t===2&&gauge){
  let r=Math.min(h*.53,w*.41);
  arc(c,w/2,h*.88,r,Math.PI,Math.PI*2,'#ffffff22',r*.12);
  if(i===2&&finite(redStart(v)))arc(c,w/2,h*.88,r,Math.PI*(1+redStart(v)),Math.PI*2,red,r*.12);
  if(finite(ratio))arc(c,w/2,h*.88,r,Math.PI,Math.PI*(1+clamp(ratio,0,1)),color,r*.12);
  text(c,value,w/2,h*.72,r*.44,white,'center',r*1.52);return
 }
 text(c,value,w/2,t?h*.49:h*.61,big*(t?.73:1),color,'center',w*.9);
 if(t===1&&i===2)tachBar(c,p,h*.8,w-2*p,h*.115,v,a,20);
 else if(t===1)meter(c,p,h*.8,w-2*p,h*.115,ratio,color,20);
 if(t===2){
  let points=historyData.map(q=>q.v[i]),vs=points.filter(finite),lo=Math.min(...vs),hi=Math.max(...vs);
  const y=n=>h*(.94-.21*(n-lo)/(hi-lo||1)),x=n=>p+n*(w-2*p)/Math.max(1,points.length-1);
  for(let j=1;j<points.length;j++)if(finite(points[j])&&finite(points[j-1])&&historyData[j].t-historyData[j-1].t<300)
   line(c,x(j-1),y(points[j-1]),x(j),y(points[j]),color,1.7)
 }
}
register('VEHICLE','车辆仪表',[6,6],'经典数字/弧形转速表/GT 赛车',vehicle);
register('TIRES','轮胎',[6,8],'车身俯视/四轮矩阵/四轮横排',tires);
register('FORCE','G 力图',[5,6],'圆形轨迹/方格轨迹/大字读数',force);
register('INPUTS','踏板与转向',[5,4],'自适应/分段灯条/上下排列',controls);
register('TIMES','圈速',[6,3],'自适应/突出当前/纵向列表',timing);
register('SHIFT','换挡灯',[5,1],'横条灯/圆形灯/对向点亮',lights);
'车速 挡位 转速 功率 扭矩 油量 油门 制动 转向输入 横向G 纵向G 总G 当前圈速 上一圈圈速 最佳圈速'.split(' ').forEach((name,i)=>register(singles[i],name,[4,3],[2,5,6,7].includes(i)?'大字/分段灯条/弧形仪表':'大字/左右分栏/实时趋势',metric,i));
