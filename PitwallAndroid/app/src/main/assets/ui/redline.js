'use strict';
// A setting is scoped to a game and a vehicle, independent of the dashboard preset.
// RPM readings and driving logs always retain the unmodified telemetry.
const engineTiles=['SHIFT','RPM','TACH_DIAL','VEHICLE','M_POWER','FERRARI','MISSION_R'];
function redlineKey(f){
 if(!(f[7]>0&&f[9]))return '';
 return (f[2]?'demo':f[9][18]===-5?'5':f[9][18]===-6?'6':f[9][18]===-7?'7':Math.trunc(f[9][18]/10000000)===-8?'8':'0')+'/'+f[7]
}
function savedLine(key){
 const n=key&&book.redlines&&book.redlines[key];
 return Number.isInteger(n)&&n>=500&&n<=50000?n:null
}
const lastLightPercent=95;
function defaultRedline(max){
 return finite(max)&&max>0?max:NaN
}
function shiftTarget(v){
 if(v[19]>0)return v[19];
 const rpm=savedLine(redlineKey(frame));
 return rpm||defaultRedline(v[15])
}
const atLine=v=>finite(v[2])&&v[2]>=shiftTarget(v);
let flashStart=null,flashOn=false;
function tachScale(v){
 const target=shiftTarget(v);
 return finite(v[15])&&v[15]>0?Math.max(v[15],target):target
}
function redStart(v){return shiftTarget(v)/tachScale(v)}
function tachBar(c,x,y,w,h,v,accent,n){
 const mark=redStart(v);
 meter(c,x,y,w,h,rpmRatio(v),atLine(v)?red:accent,n);
 if(!finite(mark))return;
 const start=x+Math.min(w-2,w*mark);
 box(c,start,y,x+w-start,h,'#ff334a65',1);
 line(c,start,y,start,y+h,red,1.5)
}
let stampKey='',changedAt=-Infinity,signalFresh=false;
function syncSignal(now){
 const v=frame[9]||[],key=[frame[7],frame[8],frame[2]].join('/');
 if(key!==stampKey){stampKey=key;changedAt=now}
 signalFresh=!!frame[9]&&!frame[1]&&now-changedAt<180&&!document.hidden;
 const warning=signalFresh&&atLine(v);
 if(!warning)flashStart=null;
 else if(flashStart===null)flashStart=now;
 flashOn=warning&&Math.floor((now-flashStart)/125)%2===0;
 const alert=warning&&options.shift_glow===true&&!tab&&!draft&&modal.hidden;
 $('#warning').classList.toggle('shift-flash',alert);
 const setting=$('#shiftSetting'),quick=$('#quickLine');
 if(setting||quick){
  const rpm=shiftTarget(v),text=v[19]>0?'N4 · '+rpm+' RPM':finite(rpm)?(savedLine(redlineKey(frame))?'':'默认 ')+rpm+' RPM':'选择车型';
  if(setting&&setting.textContent!==text)setting.textContent=text;
  if(quick&&quick.textContent!=='红线 · '+text)quick.textContent='红线 · '+text
 }
 const live=$('#liveRpm');
 if(live){
  const text=live.dataset.key!==redlineKey(frame)?'车辆已切换':!signalFresh?'已冻结':fmt(2,v[2])+' RPM';
  if(live.textContent!==text)live.textContent=text
 }
}
function chooseLine(){
 if(frame[9]?.[19]>0)return note('转动 N4 旋钮调整，按下恢复游戏上限。要在手机设置，请先在插件关闭红线同步。');
 const key=redlineKey(frame);
 if(key)return editLine(key,frame[6],frame[9][15]);
 const game=options.game||0,choices=new Map();
 for(const l of JSON.parse(Pit.list()))if(lapGame(l)===game&&l[2]>0)choices.set(game+'/'+l[2],l[10]);
 for(const id of Object.keys(book.redlines||{}))if(id.startsWith(game+'/')&&!choices.has(id))choices.set(id,(book.lineNames||{})[id]||'车辆 #'+(+id.split('/')[1]%10000000));
 const rows=Array.from(choices,([id,name])=>btn(name+(savedLine(id)?' · '+savedLine(id):''),()=>editLine(id,name),'line-car'));
 dialog('换挡红线','<p>'+esc(games[game])+' · 接入车辆后可直接设置当前车型。'+(rows.length?'也可以选择历史车型。':'暂无历史车型。')+'</p>'+rows.join(''))
}
function editLine(key,name,max){
 const current=savedLine(key),fallback=defaultRedline(max);
 const set=value=>{
  const next={...book,redlines:{...book.redlines},lineNames:{...book.lineNames}};
  if(value==null){delete next.redlines[key];delete next.lineNames[key]}
  else{next.redlines[key]=value;next.lineNames[key]=name}
  if(!save(next))return;
  book=next;closeDialog();lastDraw=null;update();requestPaint();
  note(value==null?'已恢复该车默认红线':'已保存 '+value+' RPM · '+name)
 };
 const adjust=n=>{const input=$('#lineInput');if(!input.value)return input.focus();input.value=clamp(Math.round(+input.value)+n,500,50000);preview()};
 const step=n=>btn((n>0?'+':'−')+Math.abs(n),()=>adjust(n));
 const preview=()=>{
  const rpm=+$('#lineInput').value;
  $('#lineSample').style.setProperty('--mark',clamp(100*rpm/Math.max(max||rpm*1.1,rpm,1),0,100)+'%')
 };
 const demo=key.startsWith('demo/');
 const status=key===redlineKey(frame)?'<div class="row"><span class="muted grow">当前转速</span><b id="liveRpm" data-key="'+key+'">—</b></div>':'';
 dialog('换挡红线','<small>'+esc(demo?'演示专用':games[+key.split('/')[0]])+' · '+esc(name)+'</small>'+status+
  '<div class="rpm-edit"><input type="number" id="lineInput" inputmode="numeric" aria-label="红线转速" min="500" max="50000" value="'+(current||fallback||'')+'" placeholder="输入转速"><b>RPM</b></div>'+
  '<div id="lineSample"></div><div class="row equal line-step">'+[-500,-100,100,500].map(step).join('')+'</div>'+
  '<p>到红线的 95% 时所有灯保持原色亮起，达到 100% 时整排红灯闪烁。'+(fallback?'游戏上限 '+Math.round(max)+' RPM。':'待游戏发送上限，或手动设置红线。')+'</p>',
  btn('恢复默认',()=>set(null))+btn('保存红线',()=>{
   const n=Number($('#lineInput').value);
   if(!Number.isInteger(n)||n<500||n>50000)return note('请输入 500 至 50000 的整数');
   set(n)
  },'primary'));
 const input=$('#lineInput');input.oninput=preview;input.onfocus=()=>input.select();
 preview()
}
