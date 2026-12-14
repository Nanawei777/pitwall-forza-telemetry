'use strict';
// Draw in local coordinates so gauges share a single geometry at every tile size.
function studio({c,w,h},width,height,draw){
 const scale=Math.min(w/width,h/height);
 c.save();c.translate(w/2,h/2);c.scale(scale,scale);draw(c);c.restore()
}
function alloy(c,y,r,stops=['#edf2f7','#687784','#151921','#a4afbd','#202836']){
 const g=c.createLinearGradient(-r,y-r,r,y+r);stops.forEach((v,i)=>g.addColorStop(i/(stops.length-1),v));return g
}
function plate(c,points,fill){
 c.beginPath();points.forEach(([x,y],i)=>i?c.lineTo(x,y):c.moveTo(x,y));c.closePath();c.fillStyle=fill;c.fill()
}
function disc(c,x,y,r,paint){
 c.beginPath();c.arc(x,y,r,0,Math.PI*2);c.fillStyle=paint;c.fill()
}
function radial(c,size,inner,outer){
 const g=c.createRadialGradient(0,0,0,0,0,size);g.addColorStop(0,inner);g.addColorStop(1,outer);return g
}
function dial(t,tach,italian=false){
 const {v,variant,accent,primary}=t,value=v[tach?2:0],limit=tachScale(v);
 const step=tach?(limit>=32000?5000:limit>12000?2000:1000):([30,20,40][variant]);
 const count=tach?(limit>0?clamp(Math.ceil(Math.max(limit,shiftTarget(v)+step*.2)/step),4,16):0):10;
 const angle=f=>Math.PI*(.75+1.5*f),needle=tach&&!(limit>0)?null:value;
 const tint=italian?[gold,red,'#e8edf3'][variant]:variant===1?'#ece6d8':null;
 const ink=tint?'#111621':primary;
 studio(t,210,210,c=>{
  // Reuse the dial face across frames. Only the needle, sweep and digits animate.
  const warn=tach&&limit>0?shiftTarget(v)/(step*count):2;
  const pixels=Math.min(1400,Math.max(160,Math.round(210*(c.getTransform?c.getTransform().a:2))));
  const key=[tach,italian,variant,primary,count,step,warn,pixels].join('|');
  if(c.faceKey!==key){
   const face=document.createElement('canvas');face.width=face.height=pixels;
   const pen=face.getContext('2d');pen.scale(pixels/210,pixels/210);pen.translate(105,105);pen.textBaseline='middle';
   paintFace(pen);c.faceKey=key;c.face=face
  }
  c.drawImage(c.face,-105,-105,210,210);
  function paintFace(c){
  disc(c,0,0,101,alloy(c,0,101));disc(c,0,0,98,'#03070e');
  disc(c,0,0,95,radial(c,95,tint||'#293441',tint||'#090d13'));
  if(warn<1)arc(c,0,0,89,angle(warn),angle(1),'#e52535',9);
  if(count){
   c.lineCap='butt';
   for(let i=0;i<=count*5;i++){
    const f=i/(count*5),a=angle(f),x=Math.cos(a),y=Math.sin(a),major=i%5===0;
    const r=major?75:84;
    line(c,x*r,y*r,x*92,y*92,f>=warn?'#fff':ink,major?2.7:1);
    if(major)text(c,i/5*step/(tach?1000:1),x*64,y*64,count>11||!tach?11:13,ink,'center',21,900)
   }
  }
  }
  if(count&&finite(needle)){
    const a=angle(clamp(needle/(step*count),0,1));
    if(!tint)arc(c,0,0,94,angle(0),a,accent,2);
    c.save();c.rotate(a);
    plate(c,[[-15,-4],[87,-.9],[87,1],[-15,4]],variant===2&&!italian?accent:'#ff3547');
    line(c,0,-1,78,-.6,'#fff8',1);c.restore()
  }
  disc(c,0,0,10,alloy(c,0,10));disc(c,0,0,7,'#0c1118');
  text(c,tach?'×1000 RPM':'KM/H',0,-28,9,ink,'center');
  box(c,-33,32,66,29,'#070d15',5);
  text(c,fmt(tach?2:0,value),0,47,22,tach&&atLine(v)?red:primary,'center',62,900);
  text(c,italian?'CORSA':tach?'TACH':'SPEED',0,76,9,ink,'center');
  arc(c,0,0,97,3.7,5.1,'#ffffff88',1.3)
 })
}
function jumbo({c,w,h,v,variant,accent,primary}){
 const color=variant===1?accent:primary;
 if(variant===2)box(c,w*.05,h*.06,w*.90,h*.88,accent,Math.min(w,h)*.12);
 text(c,fmt(1,v[1]),w/2,h*.54,Math.min(w*1.05,h*.99),variant===2?'#090e14':color,'center',w*.88,1000)
}
function mSport(t){
 const {v,accent,primary,variant}=t;
 studio(t,408,210,c=>{
  const color=['#3bb2ff','#ff4b39',accent][variant],load=rpmRatio(v);
  for(let side of [-1,1]){
   c.save();c.scale(side,1);
   for(let i=0;i<24;i++){
    const x=178-i*3.9,y=61-123*Math.sin(i/23*1.55);
    const f=side===1?load:v[0]/340;
    line(c,x,y,x+17-i*.28,y-4,finite(f)&&i<24*f?(side===1&&atLine(v)?red:color):side===1&&(i+1)/24>redStart(v)?'#ff334a88':'#839aba40',3.4)
   }
   c.restore()
  }
  ;['#5bcaff','#264be3','#f33242'].forEach((a,i)=>{let x=-68+i*9;plate(c,[[x,-76],[x+7,-76],[x+16,-93],[x+9,-93]],a)});
  text(c,'M POWER',-29,-84,17,primary);
  text(c,fmt(1,v[1]),0,-5,96,accent,'center',77,1000);
  text(c,fmt(0,v[0]),-98,13,42,primary,'center',80,900);
  text(c,fmt(2,v[2]),98,13,36,atLine(v)?red:primary,'center',85,900);
  for(const i of [-1,1])text(c,i<0?'KM/H':'RPM',i*98,45,12,muted,'center');
  line(c,-182,71,182,71,'#ffffff2c');
  text(c,'LAP   '+(finite(v[16])?v[16]:empty),-178,88,14,primary);
  text(c,clock(v[12]),0,88,20,primary,'center');
  text(c,'FUEL   '+pct(v[5]),178,88,14,color,'right')
 })
}
function corsa(t){
 const {v,primary,accent}=t;
 studio(t,400,210,c=>{
  c.save();c.translate(-105,-105);dial({...t,w:210,h:210},true,true);c.restore();
  for(let side of [-1,1]){
   const x=side*151;
   line(c,x-36,-39,x+36,-39,red,3);
   text(c,side<0?'GEAR':'KM/H',x,-54,12,muted,'center');
   text(c,side<0?fmt(1,v[1]):fmt(0,v[0]),x,4,side<0?68:43,side<0?accent:primary,'center',87,900);
   text(c,side<0?'LAP '+(finite(v[16])?v[16]:empty):'FUEL '+pct(v[5]),x,58,13,primary,'center')
  }
 })
}
function mission(t){
 const {v,variant,primary,accent}=t;
 studio(t,396,214,c=>{
  const a=[cyan,'#ff672f',accent][variant];
  plate(c,[[-195,-68],[-165,-102],[165,-102],[195,-68],[180,73],[133,104],[-133,104],[-180,73]],alloy(c,0,108,['#485461','#080d14','#242e38']));
  plate(c,[[-187,-65],[-162,-95],[162,-95],[187,-65],[173,70],[130,96],[-130,96],[-173,70]],'#080e16');
  tachBar(c,-152,-84,304,12,v,a,32);
  text(c,'M I S S I O N   R',0,-51,15,a,'center');
  text(c,fmt(0,v[0]),-40,9,88,primary,'center',158,900);
  text(c,'KM/H',-42,57,13,muted,'center');
  box(c,66,-28,72,76,a,5);text(c,fmt(1,v[1]),102,14,66,'#0c111a','center',60,900);
  text(c,fmt(3,v[3])+' kW',-117,78,16,accent);
  text(c,fmt(2,v[2])+' RPM',116,78,16,atLine(v)?red:primary,'right')
 })
}
// Source-pixel pivot at each physical hub, plus the swept radius of the opaque rim.
const wheelModels=[
 {url:'wheel-gt.png',x:625,y:640,r:630},
 {url:'wheel-formula.png',x:627,y:628,r:670},
 {url:'wheel-rally.png',x:625,y:620,r:630}
];
function wheelImage(model){
 if(!model.image){
  const image=new Image();
  image.onload=()=>requestPaint();
  image.onerror=()=>{model.failed=true;requestPaint()};
  model.image=image;image.src=model.url
 }
 return model.image
}
function steeringWheel({c,w,h,accent,primary,variant,v}){
 const s=v[8],valid=finite(s)&&Math.abs(s)<=1,frozen=valid&&frame[1];
 const label=!valid?'转向输入  —':(frozen?'冻结 · ':frame[2]?'演示 · ':'转向输入  ')+fmt(8,s);
 const f=Math.min(21,h*.14,w*.105),height=h-f*1.55;
 text(c,label,w/2,h-f*.82,f,frozen?gold:valid?accent:muted,'center',w*.94);
 const model=wheelModels[variant]||wheelModels[0],image=wheelImage(model);
 if(!valid||!image.complete||!image.naturalWidth){
  text(c,!valid?'等待数据':model.failed?'图片不可用':'加载中',w/2,height/2,f,primary,'center',w*.9);return
 }
 const scale=Math.min(w,height)/(2*model.r);
 c.save();c.translate(w/2,height/2);
 if(frozen)c.globalAlpha=.52;
 // Visual response only. Steer is a signed fraction, never a measured shaft angle.
 c.rotate(s*Math.PI*.82);c.scale(scale,scale);
 c.imageSmoothingEnabled=true;c.imageSmoothingQuality='medium';
 c.drawImage(image,-model.x,-model.y);c.restore()
}
register('TACH_DIAL','拟真转速表',[5,5],'黑曜/象牙/霓虹',t=>dial(t,true),2);
register('SPEED_DIAL','拟真时速表',[5,5],'300 km·h⁻¹/200 km·h⁻¹/400 km·h⁻¹',t=>dial(t,false),0);
register('MAX_GEAR','超大挡位',[4,3],'主色/强调色/反白',jumbo,1);
register('M_POWER','BMW M Power',[6,5],'竞速蓝/赤焰红/方案色',mSport);
register('FERRARI','法拉利',[6,5],'经典黄/赛道红/银白',corsa);
register('MISSION_R','保时捷 Mission R',[6,5],'电光蓝/熔岩橙/方案色',mission);
register('WHEEL','动态方向盘',[5,5],'GT 圆盘/方程式/复古拉力',steeringWheel,8);
