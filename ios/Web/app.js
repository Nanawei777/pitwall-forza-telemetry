'use strict';
const $=s=>document.querySelector(s), $$=s=>Array.from(document.querySelectorAll(s));
const app=$('#app'),modal=$('#modal');
let lastDraw=null,options=JSON.parse(Pit.config()),book=loadBook(options),draft=null,tab=0,full=false,zoom=null,frame=JSON.parse(Pit.frame()),undo=[],land=innerWidth>innerHeight,orient=land?'wide':'tall',toastTimer,exitTimer,lastRevision=-1,dialogBack=null,ip=Pit.address(),actions={},seq=0;
const active=()=>draft||book, design=()=>active().items[active().active];
function esc(x){return String(x).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;')}
function btn(label,fn,cls=''){
 const id=++seq;actions[id]=fn;
 return '<button class="'+cls+'" data-id="'+id+'">'+esc(label)+'</button>'
}
// A compatibility click after pointerup may hit a newly opened sheet in Android WebView.
// A physical click can activate only the same control on which the gesture started.
let pressedControl=null;
document.addEventListener('pointerdown',e=>{
 if(e.isPrimary)pressedControl=e.target.closest('button')||e.target;
},true);
document.addEventListener('pointercancel',()=>{pressedControl=null},true);
document.addEventListener('click',e=>{
 const target=e.target.closest('button')||e.target;
 const allowed=e.detail===0||pressedControl===target||target.closest('.board');
 pressedControl=null;
 if(!allowed){e.preventDefault();e.stopImmediatePropagation()}
},true);
document.addEventListener('click',e=>{
 const b=e.target.closest('[data-id]');
 if(b&&actions[b.dataset.id]){actions[b.dataset.id]();return}
 if(e.target===modal)closeDialog();
 else if(full&&modal.hidden)reveal();
});
function note(t){const n=$('#toast');n.textContent=t;n.hidden=false;clearTimeout(toastTimer);toastTimer=setTimeout(()=>n.hidden=true,2350)}
function closeDialog(){pendingImage=null;modal.hidden=true;modal.innerHTML='';dialogBack=null}
function dialog(title,body,foot='',onBack=null){
 dialogBack=onBack;modal.hidden=false;
 modal.innerHTML='<div class="sheet"><div class="row"><h3 class="grow">'+esc(title)+'</h3>'+btn('关闭',closeDialog,'quiet')+'</div><div class="scroll stack">'+body+'</div>'+(foot?'<div class="row equal">'+foot+'</div>':'')+'</div>'
}
function confirmBox(title,desc,fn){dialog(title,'<p style="white-space:pre-line">'+esc(desc)+'</p>',btn('取消',closeDialog)+btn('确认',()=>{closeDialog();fn()},'danger'))}
function insets(l,t,r,b){for(const el of [app,modal])Object.assign(el.style,{left:l+'px',top:t+'px',right:r+'px',bottom:b+'px'});requestAnimationFrame(fitWindow)}
function save(data=book){if(!Pit.save(JSON.stringify(data))){note('保存失败，请检查存储空间');return false}return true}
function goBack(){
 if(!modal.hidden){if(dialogBack)dialogBack();else closeDialog();return true}
 if(draft){endEdit(false);return true}
 if(zoom!=null){zoom=null;render();return true}
 if(review&&review.edit){delete review.edit;review.focus="";render();return true}
 if(review&&review.focus){review.focus='';render();return true}
 if(full){full=false;render();return true}
 if(review){stopReview();render();return true}
 if(tab){go(0);return true}return false
}
function go(index){if(review)stopReview();zoom=null;full=false;tab=index;render()}
function reveal(){let b=$('#leave');if(!b)return;b.hidden=false;clearTimeout(exitTimer);exitTimer=setTimeout(()=>b.hidden=true,3000)}
function demo(on){Pit.source(on);historyData=[];frame=JSON.parse(Pit.frame());resetFilters();go(0)}
function render(keepSheet=false){
 rememberList();
 if(!keepSheet){closeDialog();actions={}}
 const d=design(),immersive=!!draft||full||zoom!=null;
 Pit.full(immersive);
 paintUI();
 document.body.classList.toggle('horizontal',land);
 app.className=tab===0&&d.skin==='GLASS'?'glass':'';
 app.style.background=tab===0?surface(d.background):'';
 const nav='<nav>'+['实时仪表','圈速记录','设置'].map((s,i)=>btn(s,()=>go(i),i===tab?'on':'')).join('')+'</nav>';
 const header='<header><div class="brand">PITWALL<small>赛道遥测</small></div>'+(land?nav:'')+'<button id="status" class="status grow"></button>'+(tab!==2?btn('全屏',()=>{full=true;render();reveal()}):'')+'</header>';
 let html=immersive||review?'':header;
 if(!tab)html+=dashboard();else if(tab===1)html+=review?reviewPage():historyPage();else html+=settings();
 if(!immersive&&!land&&!review)html+=nav;
 if(full&&zoom==null)html+='<button id="leave" class="primary" hidden>退出全屏</button>';
 app.innerHTML=html;
 if($('#status'))$('#status').onclick=()=>frame[2]?demo(false):go(2);
 if($('#leave'))$('#leave').onclick=e=>{e.stopPropagation();full=false;render()};
 if(!tab)bindBoard();
 if(review)bindReview();else if(tab===1)refreshList();
 update();requestAnimationFrame(redraw)
}
let drawPending=false;
function requestPaint(){if(!drawPending){drawPending=true;requestAnimationFrame(()=>{drawPending=false;paintBoard()})}}
function redraw(){paintBoard();if(review)drawReview()}
function update(sync=false){
 let status=$('#status');
 if(status){status.classList.toggle('hold',frame[1]);let html='● '+esc(frame[0])+'<small>'+(frame[2]?'轻点退出演示':esc(ip.split(' ')[0])+':'+(options.port||5300))+'</small>';if(status.innerHTML!==html)status.innerHTML=html}
 const wasFresh=signalFresh,wasOn=flashOn;
 syncSignal(performance.now());
 $('#warning').classList.toggle('flash',!!(tab===0&&!draft&&frame[3]&&!frame[1]&&options.slip_glow!==false));
 if($('#connect'))$('#connect').hidden=!!frame[9]||frame[2];
 const feed=$('#feed');
 if(feed){
  const label=(frame[1]||frame[2]||!frame[9]?frame[0]+'  ·  ':'')+(frame[5]||'')+(frame[6]?'   /   '+frame[6]:'');
  if(feed.textContent!==label)feed.textContent=label
 }
 if(!tab){
  changeCar(frame[7]||-1);
  const key=[frame[8],frame[7],frame[1],frame[2],frame[9]&&frame[9][8],frame[9]&&frame[9][2],frame[9]&&frame[9][15],frame[9]&&frame[9][19]].join('/');
  if(lastDraw!==key||wasFresh!==signalFresh||wasOn!==flashOn){if(sync)paintBoard();else requestPaint();lastDraw=key}
 }
 if(tab===1&&!review&&modal.hidden&&frame[4]!==lastRevision){lastRevision=frame[4];refreshList()}
}
function dashboard(){
 const d=design();
 let top='';
 if(draft){
  top='<div class="tools">'+btn('方案',profiles)+btn('＋ 模块',()=>library(),'primary')+btn('布局',presetDialog)+btn('配色背景',appearance)+btn('清空',()=>confirmBox('清空当前方案？','将移除横屏和竖屏的全部模块，保存前可以撤销。',()=>{remember();d.wide={};d.tall={};render()}))+btn('撤销',()=>{if(undo.length){draft=undo.pop();render()}else note('暂无修改')})+btn('取消',()=>endEdit(false))+btn('保存',()=>endEdit(true),'primary')+'</div><div class="mini">'+esc(d.name)+'　/　点按编辑 · 拖动互换 · 右下角缩放</div>'
 }else if(zoom!=null)top='<div class="row">'+btn('‹ 返回',goBack)+'<h3 class="grow zoom-title">'+esc(typeof zoom==='number'?wheels[zoom]:modules[zoom].name)+'</h3>'+(engineTiles.includes(zoom)?btn('红线',chooseLine,'quick-line').replace('<button','<button id="quickLine"'):'')+'</div>';
 else if(!full)top='<div class="row" id="connect"><p class="grow">等待游戏数据 · '+games[options.game||0]+'</p>'+btn('连接设置',()=>go(2))+btn('试用演示',()=>demo(true),'primary')+'</div>';
 const ids=zoom==null?Object.keys(d[orient]):[zoom];
 if(!ids.length&&!draft)return top+'<div class="grow stack"><p>当前方案为空，在设置中添加模块。</p>'+btn('前往设置',()=>go(2))+'</div>';
 return top+'<div class="board '+(draft?'edit':'')+'">'+ids.map(p=>{
  let id=typeof p==='number'?'TIRES':p;
  const look=d.looks[id]||[],skin=look[1]||d.skin;
  const style=textureSkin(skin)?'--veil:'+textureVeil(finite(look[3])?look[3]:d.grain):'';
  return '<div class="tile '+id+' '+skin+'" style="'+style+'" data-p="'+p+'" role="button" aria-label="'+modules[id].name+'"><canvas></canvas></div>'
 }).join('')+'</div>'+(!draft&&(full||!ids.includes('VEHICLE'))?'<div id="feed" class="mini" style="white-space:nowrap;text-overflow:ellipsis;overflow:hidden"></div>':'')
}
function paintBoard(){
 if(tab!==0)return;
 const d=design();
 for(const el of $$('.tile')){
  const canvas=el.firstChild;
  if(typeof zoom==='number'){let ctx=context(canvas);if(ctx){const colors=paintColors(d,(d.looks.TIRES||[])[2]);ctx.c.ink=colors[0];wheelCard(ctx.c,0,0,ctx.w,ctx.h,zoom,colors[1],d.flags,true)}}
  else renderTile(canvas,el.dataset.p,d,zoom!=null)
 }
}
function position(grid){
 const [w,h]=size(orient);
 for(const el of $$('.tile')){
  let [x,y,a,b]=zoom==null?grid[el.dataset.p]:[0,0,w,h];
  const gap=el.dataset.p==='SHIFT'?1:3;
  Object.assign(el.style,{left:'calc('+100*x/w+'% + 3px)',top:'calc('+100*y/h+'% + '+gap+'px)',width:'calc('+100*a/w+'% - 6px)',height:'calc('+100*b/h+'% - '+2*gap+'px)'})
 }
}
function bindBoard(){
 const board=$('.board');if(!board)return;
 const d=design(),grid=d[orient],[w,h]=size(orient);
 position(grid);board.style.backgroundSize=(100/w)+'% '+(100/h)+'%';
 let start,tap;
 const coord=e=>{let r=board.getBoundingClientRect();return [(e.clientX-r.left)*w/r.width,(e.clientY-r.top)*h/r.height]};
 board.onpointerdown=e=>{
  if(!e.isPrimary||e.button!==0)return;
  tap=null;
  let el=e.target.closest('.tile'),p=el&&el.dataset.p,r=el&&el.getBoundingClientRect();
  start={p,el,pointer:e.pointerId,x:e.clientX,y:e.clientY,pt:coord(e),resize:r&&e.clientX>r.right-Math.min(30,r.width*.33)&&e.clientY>r.bottom-Math.min(30,r.height*.44)};
  board.setPointerCapture(e.pointerId)
 };
 board.onpointermove=e=>{
  if(!start||e.pointerId!==start.pointer||Math.hypot(e.clientX-start.x,e.clientY-start.y)<7)return;
  start.moved=true;
  if(!draft||!start.p)return;
  const [x,y]=coord(e),target=Object.keys(grid).find(p=>overlaps([x,y,.001,.001],grid[p]));
  start.next=drag(orient,grid,start.p,Math.round(x-start.pt[0]),Math.round(y-start.pt[1]),start.resize,target);
  start.el.classList.add('moving');position(start.next);if(start.resize)renderTile(start.el.firstChild,start.p,d,false)
 };
 board.onpointercancel=()=>{start=tap=null;position(grid);$$('.moving').forEach(el=>el.classList.remove('moving'))};
 board.onpointerup=e=>{
  if(!start||start.pointer!==e.pointerId)return;
  const {p,next,pt,el,moved}=start;start=null;
  if(next){
   if(JSON.stringify(next)!==JSON.stringify(grid)){remember();d[orient]=next;d.manual[orient]=true}
   else note('此处空间不足或已达最小尺寸');
   render();return
  }
  // Do not replace the DOM under the finger. Consume this tap on click, once.
  if(!moved)tap={p,pt,el}
 };
 board.onclick=e=>{
  e.stopPropagation();
  if(!tap)return;
  const {p,pt,el}=tap;tap=null;
  if(draft){if(p)edit(p);else library(pt);return}
  if(zoom==='TIRES'&&p==='TIRES'){
   const b=el.getBoundingClientRect();
   if(e.clientX>b.left+b.width*.5&&e.clientY<b.top+b.height*.19)return carPhotoMenu()
  }
  if(zoom!=null){goBack();return}
  if(full&&$('#leave')&&$('#leave').hidden){reveal();return}
  if(!p)return;
  let r=el.getBoundingClientRect(),x=(e.clientX-r.left)/r.width,y=(e.clientY-r.top)/r.height;
  if(p==='TIRES'){
   if(y<.19&&x>.5){carPhotoMenu();return}
   let style=(d.looks[p]||[])[0]||0;
   if(y>.2&&(style||x<.36||x>.64))zoom=style===2?Math.floor(x*4):(y>.56?2:0)+(x>=.5?1:0)
  }
  if(zoom==null)zoom=p;render()
 }
}
function remember(){if(undo.length>=40)undo.shift();undo.push(clone(draft))}
function endEdit(commit){
 if(commit){if(!save(draft))return;book=draft}
 draft=null;undo=[];go(commit?0:2)
}
function profiles(){
 const d=design();
 let body=draft.items.map((item,i)=>btn((item===d?'✓  ':'')+item.name+'  ·  '+Object.keys(item.wide).length+' 项',()=>{remember();draft.active=i;render()},item===d?'on':'')).join('');
 body+='<p>横竖屏布局独立保存。所有修改点「保存」后生效。</p>';
 for(const op of ['复制当前方案','新建空白方案','重命名'])body+=btn(op,()=>{
  let text=op==='重命名'?d.name:op==='新建空白方案'?'新仪表':d.name+' 副本';
  dialog(op,'<input id="name" maxlength="20" value="'+esc(text)+'">',btn('确定',()=>{
   const name=$('#name').value.trim();
   if(!name||draft.items.some(q=>q.name===name))return note('请输入未使用的名称');
   remember();
   if(op==='重命名')d.name=name;
   else{let copy=clone(d);if(op==='新建空白方案')copy={wide:{},tall:{},skin:'FLAT',looks:{},flags:{},manual:{}};
    copy.name=name;draft.active=draft.items.push(copy)-1}
   render()
  },'primary'),profiles)
 });
 if(draft.items.length>1)body+=btn('删除当前方案',()=>confirmBox('删除「'+d.name+'」？','只影响此方案的布局和外观，保存前可撤销。',()=>{remember();draft.items.splice(draft.active,1);draft.active=0;render()}),'danger');
 dialog('我的仪表方案',body)
}

function presetDialog(){
 const d=design();
 dialog('套用预设 · 更换模块组合',presetNames.map((name,i)=>btn(name,()=>{
  remember();let n=preset(i,d.name),other=land?'tall':'wide';
  if(d.manual[other]){
   let g={};for(const id of Object.keys(n[other]))if(d[other][id])g[id]=d[other][id];
   for(const id of Object.keys(n[other]))if(!g[id]){g=insert(other,g,id);if(!g)break}
   if(g)n[other]=g
  }
  d.manual[orient]=false;d.wide=n.wide;d.tall=n.tall;render()
 })).join(''))
}
function library(at){
 const d=design();let body='';
 for(let group of [true,false]){
  body+='<h3>'+(group?'组合模块':'独立读数')+'</h3><div class="choices">';
  for(const id of Object.keys(modules).filter(id=>(modules[id].channel===undefined)===group)){
   const shown=d.wide[id];
   body+=btn((shown?'✓ ':'＋ ')+modules[id].name,()=>{
    if(shown)return edit(id);
    let w=insert('wide',d.wide,id,land?at:null),t=insert('tall',d.tall,id,land?null:at);
    if(!w||!t)return note('剩余空间不足');
    remember();d.wide=w;d.tall=t;render();note('已添加'+modules[id].name)
   },shown?'accent':'')
  }
  body+='</div>'
 }
 dialog('模块库 · 已添加 '+Object.keys(d.wide).length+' 项',body)
}
function edit(id){
 let d=design(),m=modules[id],val=clone(d.looks[id]||[0,'','']),flags=clone(d.flags);
 const draw=(restore=null)=>{
  const scroll=$('#modal .scroll'),offset=restore===null?(scroll?scroll.scrollTop:0):restore;
  const colors=paintColors(d,val[2]);
  let body=id==='WHEEL'?wheelPreview(colors,val[1]||d.skin,val[0]):pairPreview(colors,val[1]||d.skin);
  const pick=(name,labels,k)=>{
   body+='<h3>'+name+'</h3><div class="choices">'+Object.keys(labels).map(key=>btn(labels[key],()=>{val[k]=k===0?+key:key;draw()},String(val[k])===key?'on':'')).join('')+'</div>'
  };
  pick('显示样式',m.styles,0);
  body+='<h3>模块皮肤</h3>'+materialChoices(val[1]||'',k=>{val[1]=k;draw()},true);
  const strength=finite(val[3])?val[3]:d.grain;
  body+=textureSlider(val[1]||d.skin,strength,true);
  body+='<h3>独立配色</h3>'+pairControls(colors,(i,label)=>{
   const pos=$('#modal .scroll').scrollTop;
   colorPicker(m.name+' · '+label,colors[i],v=>{
    const custom=typeof val[2]==='string'?(val[2]?pairChoice(colors):{}):val[2]||{};
    custom[i?'accent':'primary']=v;val[2]=custom;draw(pos)
   },()=>draw(pos))
  });
  body+=presetsPanel(val[2],k=>{val[2]=k;draw()},'跟随方案');
  const fields=id==='VEHICLE'?{speed:'车速与挡位',engine:'转速和动力'}:id==='TIRES'?{temperature:'胎温',wear:'剩余胎况',work:'工作状态'}:{};
  if(Object.keys(fields).length)body+='<div class="wrap">'+Object.keys(fields).map(key=>btn(fields[key],()=>{flags[key]=flags[key]===false;draw()},flags[key]===false?'':'accent')).join('')+'</div>';
  dialog(m.name,body,btn('移除模块',()=>dialog('移除「'+m.name+'」？','<p>从当前方案的横屏和竖屏移除，保存前可撤销。</p>',btn('取消',draw)+btn('确认移除',()=>{remember();delete d.wide[id];delete d.tall[id];render()},'danger'),draw),'danger')+btn('应用',()=>{
   if(Object.keys(fields).length&&Object.keys(fields).every(k=>flags[k]===false))return note('请保留至少一个读数');
   remember();d.looks[id]=val;d.flags=flags;if(val[2]&&typeof val[2]==='object')recentPair(draft,colors);render()
  },'primary'))
  tintPreview(strength,n=>val[3]=n,()=>{val[3]=null;return d.grain});
  $('#modal .scroll').scrollTop=offset;
 };draw()
}
const games={0:'极限竞速 Motorsport',5:'地平线 5',6:'地平线 6',7:'BeamNG.drive',8:'Assetto Corsa EVO'};
function chooseGame(){
 const current=options.game||0;
 dialog('更换游戏','<p>切换后将停止当前未完成圈，已存记录和仪表方案保留。地平线两代包长相同，请手动选择对应游戏。</p>'+
 Object.keys(games).map(k=>btn((current===+k?'✓  ':'')+games[k],()=>{
  if(current===+k)return closeDialog();
  options.game=+k;Pit.option('game',+k);frame=JSON.parse(Pit.frame());historyData=[];lastKey='';resetFilters();render();
  note('已切换至'+games[k])
 },current===+k?'on':'')).join(''))
}
function settings(){
 const game=options.game||0;
 const mode=btn('更换游戏　·　'+games[game],chooseGame,'primary')+
 (game===7?'<p>使用 Pit House 转发至本机 4451，N4 收到游戏上限后转发给手机。</p>':game===8?'<p>上赛道后 N4 自动读取共享内存。支持换挡提示、四轮胎温和游戏圈时。无胎耗数据。</p>':game?'<p>324 字节 · 自由漫游可用实时仪表。有效计时圈保存时间和可用轨迹。无计时或越线信息时不生成圈速。赛道编号、胎耗、自动底图和跨圈排名不支持。车辆按编号显示。</p>'+(game===6?'<p>地平线 6 建议避开 5200–5300，收发两端可改用 5301。</p>':''):'<p>支持 331 和 311 字节 Dash</p>');
 let s='<div class="scroll settings"><div><div class="box stack"><div class="row"><h3 class="grow">仪表外观</h3><small>'+esc(design().name)+'</small></div>'+btn('编辑仪表',()=>{draft=clone(book);tab=0;render()},'primary')+btn('应用配色　·　'+(book.colors?'自定义':palettes[book.theme][0]),appPalette,'app-colors')+'<div class="row equal">'+btn('导入当前车型顶视图',()=>frame[7]>0?Pit.media('car',frame[7]):note('接入车辆后再导入'))+btn('恢复默认车图',chooseCarReset)+'</div></div><div class="box stack"><h3>提醒与记录</h3>';
 s+=btn('换挡红线',chooseLine,'line-setting').replace('>换挡红线<','>换挡红线 <span id="shiftSetting"></span> ›<')+
 '<div class="row line"><span class="grow">红线闪红光</span>'+btn('',()=>{options.shift_glow=!options.shift_glow;Pit.option('shift_glow',+options.shift_glow);render()},'switch '+(options.shift_glow?'on':'')).replace('<button','<button id="shiftToggle" aria-label="红线闪红光" role="switch" aria-checked="'+!!options.shift_glow+'"')+'</div>';
 const labels={slip_glow:'滑移边缘黄光',record:'自动保存完成圈',record_details:'详细驾驶日志'};
 for(const k in labels)s+='<div class="row line"><span class="grow">'+labels[k]+'</span>'+btn('',()=>{options[k]=options[k]===false;Pit.option(k,+options[k]);render()},'switch '+(options[k]===false?'':'on'))+'</div>';
 s+='<p>黄光表示综合滑移超过 1，不能据此判断 ABS。</p></div></div><div><div class="box stack"><div class="row"><h3 class="grow">游戏连接</h3><small>UDP  /  DASH</small></div>'+mode+'<strong class="big accent" id="ip">'+esc(ip)+'</strong>'+(Pit.native?btn('接收端口　'+(options.port||5300)+'　·　更改',()=>{
  dialog('UDP 接收端口','<input type="number" id="port" value="'+(options.port||5300)+'">',btn('保存',()=>{
   let n=Number($('#port').value);if(!Number.isInteger(n)||n<1||n>65535)return note('端口应为 1–65535');
   options.port=n;Pit.option('port',n);render();note('端口已更新')
  },'primary'))
 }) : '<p>Safari 转发模式 · 端口 '+options.port+'，在转发器启动时修改。</p>')+(game>=7?'<p>手机和电脑接入同一局域网。'+(Pit.native?'在 N4 插件填写上方手机 IP 和端口。':'在 N4 插件填 127.0.0.1，使用 Safari 转发器的 UDP 端口。')+'<br>转动 N4 旋钮调整红线，按下恢复游戏提示。</p>':'<p>1　手机与 PC 或 Xbox 接入同一局域网。<br>2　在游戏的「游戏玩法与 HUD」打开 Data Out，把目标 IP 和端口填成上面的值。Safari 模式请填转发器电脑的地址。<br>3　'+(game?'保持应用在前台，开始驾驶。':'选择 Dash / Car Dash，保持应用在前台，进入赛道。')+'</p>')+btn(frame[2]?'退出演示，接收游戏数据':'试用演示数据',()=>demo(!frame[2]))+'</div>'+(game?'<div class="box stack"><h3>赛道标定</h3><p>不支持 · 游戏未提供布局编号</p></div>':'<div class="box stack"><h3>赛道标定</h3><p>在驾驶日志内选同方向的左右沿边圈。导出包含本机与随包个人标定。</p>'+btn('导出赛道标定包',()=>Pit.media('export',0))+'</div>')+'<p class="mini">PITWALL　 /　iOS　2.10.1　·　41</p></div></div>';
 return s
}
function carPhotoMenu(){
 const id=frame[7],name=frame[6]||'当前车型';
 if(!(id>0))return chooseCarReset();
 const custom=Pit.photo(id).startsWith('自定义');
 dialog('轮胎状态 · 车图','<h3>'+esc(name)+'</h3><p>当前使用'+esc(Pit.photo(id))+'</p>'+
  btn('从相册导入车图',()=>{closeDialog();Pit.media('car',id)},'primary')+
  btn('恢复默认车图',()=>custom?confirmCarReset(id,name):note('此车型已使用内置车图')))
}
function chooseCarReset(){
 const id=frame[7];
 if(id>0&&Pit.photo(id).startsWith('自定义'))return confirmCarReset(id,frame[6]||'当前车型');
 const photos=JSON.parse(Pit.customCars());
 if(!photos.length)return note(id>0?'当前车型已使用内置车图':'请接入需要恢复的车型');
 dialog('恢复默认车图','<p>选择要恢复的车型。未列出的车型可在接入该车辆后恢复。</p>'+
  photos.map(([key,name])=>btn(name,()=>confirmCarReset(key,name))).join(''))
}
function confirmCarReset(id,name){
 const message=id===-1?'此图是旧版通用车图。恢复后，使用这张通用图的车辆将改用应用默认图。':'只移除这辆车在应用内的自定义图片，恢复内置顶视图。';
 dialog('恢复默认车图','<h3>'+esc(name)+'</h3><p>'+message+'相册原图会保留。</p>',
  btn('取消',closeDialog)+btn('确认恢复',()=>{
   if(!Pit.resetCar(id))return note('未能恢复车图，请重试');
   closeDialog();changeCar(frame[7]||-1,true);note('已恢复默认车图')
  },'primary'))
}
function mediaReady(car,id){
 if(car){changeCar(frame[7]||-1,true);note('已保存此车型的顶视图')}
 else if(review){review.base.photo=true;beginAdjust(true)}
}
// Bind the viewport to a stable lap ID, so new laps do not push it down on return.
let bookmark=null;
function listKey(){return JSON.stringify([frame[2],historyGame,fast,filters])}
function rememberList(){
 const list=$('#list');
 if(!list||list.dataset.scope!==listKey()||!list.children.length)return;
 const y=list.getBoundingClientRect().top;
 let lo=0,hi=list.children.length;
 while(lo<hi){let mid=(lo+hi)>>1;if(list.children[mid].getBoundingClientRect().bottom<=y)lo=mid+1;else hi=mid}
 const first=list.children[lo];
 bookmark={key:list.dataset.scope,top:list.scrollTop,id:first&&first.dataset.lap,dy:first?first.getBoundingClientRect().top-y:0}
}
function restoreList(list){
 list.dataset.scope=listKey();
 if(!bookmark||bookmark.key!==list.dataset.scope)return;
 if(bookmark.top<=1){list.scrollTop=0;return}
 const el=bookmark.id&&list.querySelector('[data-lap="'+bookmark.id+'"]');
 list.scrollTop=el?list.scrollTop+el.getBoundingClientRect().top-list.getBoundingClientRect().top-bookmark.dy:bookmark.top
}
const lapGames=[[-1,'全部游戏'],[0,'Motorsport'],[5,'地平线 5'],[6,'地平线 6'],[7,'BeamNG'],[8,'AC EVO']];
const activeGame=()=>[5,6,7,8].includes(options.game)?options.game:0;
// Old Motorsport logs can have unknown layout -1. Only -5 and -6 identify Horizon.
const lapGame=l=>l[1]===-5?5:l[1]===-6?6:l[1]===-7?7:Math.trunc(l[1]/10000000)===-8?8:0;
let historyGame=activeGame(),records=[],filters=[[],[]],fast=false,selecting=false,selected=new Set();
function performanceLabel(l){
 const pi=l[12],grade=l[11],game=lapGame(l);
 const classes=game===5?['D','C','B','A','S1','S2','X']:game===6?['D','C','B','A','S1','S2','R','X']:['E','D','C','B','A','S','R','P','X'];
 if(Number.isInteger(pi)&&pi>0&&pi<=999){
  // The class enum is different across titles. Use the title's PI bands to label a recorded score.
  const limits=game===5?[500,600,700,800,900,998,999]:game===6?[400,500,600,700,800,900,998,999]:[300,400,500,600,700,800,900,998,999];
  return classes[limits.findIndex(n=>pi<=n)]+' '+pi
 }
 return Number.isInteger(grade)&&grade>=0&&classes[grade]?classes[grade]+' · PI —':'等级 —'
}
function inHistoryGame(l){return frame[2]||historyGame===-1||lapGame(l)===historyGame}
function inHistoryScope(l){return inHistoryGame(l)&&filters.every((arr,i)=>!arr.length||arr.includes(l[i+1]))}
function resetFilters(game=activeGame()){
 historyGame=game;bookmark=null;filters=[[],[]];selecting=fast=false;selected.clear()
}
function gameTitle(){return lapGames.find(pair=>pair[0]===historyGame)[1]}
function dateOf(l){return l[5]?new Date(l[5]).toLocaleString():'演示数据'}
function filterDialog(n){
 const map=new Map(records.filter(inHistoryGame).map(l=>[l[n+1],l[n+9]])),choice=new Set(filters[n]);
 function draw(){
  const buttons=Array.from(map).map(([id,name])=>btn((choice.has(id)?'✓ ':'')+name,()=>{
   choice.has(id)?choice.delete(id):choice.add(id);draw()
  },choice.has(id)?'on':'')).join('');
  dialog(n?'选择车型':'选择赛道布局',buttons||'<p>当前游戏还没有记录</p>',
   btn('全部',()=>{choice.clear();draw()})+btn('应用',()=>{
    filters[n]=Array.from(choice);selected.clear();render()
   },'primary'))
 }draw()
}
function cleanup(type){
 const scoped=records.filter(inHistoryScope);
 if(!scoped.length)return note('范围内无可清理记录');
 const list=type==='selected'?scoped.filter(l=>selected.has(l[0])):scoped;
 if(!list.length)return note('请先选择记录');
 // Both storage backends interpret [] as unrestricted. Always send actual layout IDs.
 const layouts=Array.from(new Set(scoped.map(l=>l[1])));
 const n=Pit.prepare(type,JSON.stringify(type==='selected'?list.map(l=>l[0]):[layouts,filters[1]]));
 if(n<=0)return note(n===0?'范围内无可清理记录':'无法读取清理范围');
 const scope=[gameTitle(),...filters.map((ids,i)=>ids.length?ids.map(x=>scoped.find(l=>l[i+1]===x)?.[i+9]||'#'+x).join('、'):i?'全部车型':historyGame>0?'':'全部赛道')].filter(Boolean).join(' / ');
 const desc=type==='selected'?list.map(l=>l[9]+' · '+l[10]+'\n第 '+l[3]+' 圈　'+clock(l[4]/1000)+'　'+dateOf(l)).join('\n\n'):
  type==='LOGS'?'清除详细采样，保留圈速。':'每个赛道布局和车型组合保留最快正式圈，删除其余正式圈及日志。保留估算及编号缺失的记录。';
 confirmBox((type==='LOGS'?'清理日志':'删除记录')+' · '+n+' 圈',scope+'\n'+desc+'\n\n不可撤销，个人标定不受影响。',()=>{
  let count=Pit.apply();selected.clear();selecting=false;render();note(count<0?'清理失败':'已处理 '+count+' 圈')
 })
}
function historyPage(){
 lastRevision=frame[4];
 const demo=frame[2],horizon=!demo&&historyGame>0;
 const manage=()=>dialog('管理圈速 · '+gameTitle(),
  btn('逐圈勾选删除',()=>{selecting=true;render()})+
  (fast?'<p>批量清理请先切换到「全部圈速」。</p>':btn('仅清理日志缓存',()=>cleanup('LOGS'))+
   (horizon?'':btn('每组只留最快圈',()=>cleanup('KEEP_FASTEST')))));
 let s='<div class="row"><h2 class="grow">'+(demo?'演示圈速':'圈速记录')+'</h2>'+(horizon?'':btn('赛道图',gallery))+
   (!demo&&!selecting?btn('管理圈速',manage):'')+'</div>';
 if(!demo)s+='<div class="lap-games" role="group" aria-label="按游戏筛选">'+lapGames.map(([id,label])=>
  btn(label,()=>{if(id!==historyGame){resetFilters(id);render()}},id===historyGame?'on':'')
 ).join('')+'</div>';
 const filterBtn=(label,i)=>btn((filters[i].length?label+' · '+filters[i].length:'全部'+label)+' ▾',()=>filterDialog(i));
 if(horizon)s+='<div class="row"><small class="grow">不支持按赛道排名</small>'+filterBtn('车型',1)+'</div>';
 else s+='<div class="lap-controls"><div class="row equal">'+['全部圈速','最快圈速'].map((t,i)=>
  btn(t,()=>{if(fast!==!!i){selected.clear();fast=!!i;render()}},i===+fast?'on':'')
 ).join('')+'</div><div class="row equal">'+filterBtn('赛道',0)+filterBtn('车型',1)+'</div></div>';
 if(selecting)s+='<div class="row equal">'+btn('取消',()=>{selecting=false;selected.clear();render()})+btn('删除所选 · '+selected.size,()=>cleanup('selected'),'danger')+'</div>';
 return s+'<div class="scroll" id="list"></div>'
}
function refreshList(){
 const list=$('#list');if(!list)return;
 rememberList();
 records=JSON.parse(Pit.list());
 let shown=records.filter(inHistoryScope);
 if(fast){
  const winners=new Map();for(const l of shown)if(!l[8]&&l[1]>=0&&l[2]>=0){let k=l[1]+'/'+l[2];if(!winners.has(k)||l[4]<=winners.get(k)[4])winners.set(k,l)}
  shown=Array.from(winners.values())
 }
 list.innerHTML=shown.length?'':'<p class="box">'+(frame[2]?'演示':gameTitle())+' · 暂无符合条件的记录。</p>';
 for(const l of shown){
  let el=document.createElement('button');el.className='entry';el.dataset.lap=String(l[0]);
  el.innerHTML='<div class="row"><strong class="grow">'+(selecting?(selected.has(l[0])?'☑  ':'☐  '):'')+(l[8]?'估算 ':'')+clock(l[4]/1000)+'</strong><small>第 '+l[3]+' 圈　'+(l[6]?l[7]?'驾驶日志 ›':'部分采样 ›':'无日志')+'</small></div>'+esc(l[9])+'<br><small>'+'<b class="grade">'+performanceLabel(l)+'</b> '+esc(l[10])+'　·　'+dateOf(l)+'</small>';
  el.onclick=()=>{if(selecting){let pos=list.scrollTop;selected.has(l[0])?selected.delete(l[0]):selected.add(l[0]);render();$('#list').scrollTop=pos}
   else if(l[6])openReview(l);else note('本圈没有详细驾驶日志')};
  list.appendChild(el)
 }
 restoreList(list)
}
function fitWindow(){
 const w=app.clientWidth,h=app.clientHeight,next=w>h;
 document.body.classList.toggle('narrow',w<570);
 document.body.classList.toggle('low',h<370);
 if(land!==next&&!document.querySelector('input:not([type=range]):focus')){
  land=next;orient=land?'wide':'tall';render(!modal.hidden&&(!!draft||!!$("#lineInput")))
 }
 else redraw()
}
window.onresize=fitWindow;
render();fitWindow();Pit.start();
// Keep dashboard latency down without changing the driving log or history sampling cadence.
let lastPoll=-Infinity,lastSample=-Infinity;
function pollFrame(now){
 requestAnimationFrame(pollFrame);
 if(document.hidden||now-lastPoll<(tab===0&&!draft?14:48))return;
 lastPoll=now;
 const f=JSON.parse(Pit.frame());
 if(now-lastSample>=48){sample(f);lastSample=now}
 frame=f;update(true)
}
document.addEventListener('visibilitychange',()=>{
 if(document.hidden){signalFresh=false;$('#warning').classList.remove('shift-flash')}
});
requestAnimationFrame(pollFrame);
setInterval(()=>{ip=Pit.address();if($('#ip'))$('#ip').textContent=ip},3000);
