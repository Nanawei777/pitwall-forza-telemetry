// Runs the packaged UI with a mock Android bridge. Supply Playwright and Edge.
const {chromium}=require('playwright'), path=require('path'), assert=require('node:assert/strict');
const ui=path.resolve(__dirname,'../app/src/main/assets/ui');
(async()=>{
 const browser=await chromium.launch({headless:true,channel:'msedge'});
 try{
 const p=await browser.newPage({viewport:{width:427,height:949},hasTouch:true,isMobile:true});
 p.setDefaultTimeout(3200);
 const errors=[];p.on('pageerror',err=>errors.push(err.stack));
 await p.route('https://pitwall.invalid/**',route=>{
  const name=new URL(route.request().url()).pathname.slice(1);
  if(name==='car-top-3781')return route.fulfill({path:path.resolve(ui,'../car-top/3781.png')});
  if(!/^[\w.-]+\.(js|css|html|png)$/.test(name))return route.fulfill({contentType:'image/svg+xml',body:'<svg xmlns="http://www.w3.org/2000/svg" width="300" height="200"><rect width="300" height="200" fill="#1a4b77"/></svg>'});
  return route.fulfill({path:path.join(ui,name)})
 });
 await p.addInitScript(()=>{
  window.feed=['实时接收',false,false,false,1,'拉古纳塞卡 · 测试','测试车辆',3781,100,[183,4,6154,421,551,.56,.81,0,-.5,.8,.4,.9,60.12,100.42,99.34,8000,4,1,123],...Array(4).fill([92,.89,.42,.34,1])];
  window.laps=Array.from({length:160},(_,i)=>[500-i,123,22,160-i,70900+i,1700000000000,true,true,false,'斯帕','旧版测试日志']);
  const rows=Array.from({length:250},(_,i)=>[i*.05,i,0,Math.sin(i/40)*40,...Array(23).fill(0),15,35,35,35,35,0]);
  window.Pit={frame:()=>JSON.stringify(feed),config:()=>JSON.stringify({'pitwall.ui.1':localStorage.plate}),
   save:x=>{localStorage.plate=x;return true},address:()=>'10.0.0.1',photo:()=>'测试',full:()=>{},list:()=>JSON.stringify(laps),
   map:()=>'{"label":"仅有路线"}',data:()=>JSON.stringify([rows,rows.map((_,i)=>i),null,null]),
   media:(kind,id)=>{if(kind==='background')setTimeout(()=>backgroundReady(id),0)}};
 });
 await p.goto('https://pitwall.invalid/index.html');
 const ev=(f,x)=>p.evaluate(f,x),click=s=>p.getByRole('button',{name:s,exact:true}).click(),tap=s=>p.getByRole('button',{name:s,exact:true}).tap();
 const pos=async s=>{const r=await p.locator(s).boundingBox();return [r.x+r.width/2,r.y+r.height/2]};
 const cd=await p.context().newCDPSession(p);
 const dragTo=async(a,b,touch)=>{
  const event=(type,x,y)=>cd.send('Input.dispatchTouchEvent',{type,touchPoints:type==='touchEnd'?[]:[{x,y}]});
  if(touch){await event('touchStart',...a);for(let i=1;i<=7;i++){await event('touchMove',...a.map((x,j)=>x+(b[j]-x)*i/7));await p.waitForTimeout(30)}await p.waitForTimeout(140);await event('touchEnd')}
  else{await p.mouse.move(...a);await p.mouse.down();await p.mouse.move(...b,{steps:7});await p.mouse.up()}
 };
 await tap('设置');await tap('编辑仪表');
 for(const touch of [false,true]){
  const point=await pos('.TIRES');
  if(touch)await p.touchscreen.tap(...point);else await p.mouse.click(...point);
  assert.equal(await p.locator('.sheet h3').first().innerText(),'轮胎');
  assert.equal(await p.locator('.tile').count(),6);
  await (touch?tap:click)('移除模块');assert.equal(await p.locator('.tile').count(),6);
  await (touch?tap:click)('确认移除');assert.equal(await p.locator('.tile').count(),5);await click('撤销');
  const original=await ev(()=>design().tall);
  await dragTo(await pos('.FORCE'),await pos('.INPUTS'),touch);
  assert.deepEqual(await ev(()=>design().tall.FORCE),original.INPUTS);
  await click('撤销');
  const r=await p.locator('.VEHICLE').boundingBox();
  await dragTo([r.x+r.width-6,r.y+r.height-6],[r.x+r.width-50,r.y+r.height-40],touch);
  assert.ok(await ev(()=>design().tall.VEHICLE[2]<12));await click('撤销')
 }
 console.log('PASS mouse and touch, tap, remove only on confirmation, undo, swap, resize');
 await tap('布局');await tap('双表驾驶舱');await tap('配色背景');
 for(const [index,color] of [[0,'#D0FFD8'],[1,'#FF925C']]){
  await p.locator('.color-btn').nth(index).tap();await p.fill('#hex',color);await tap('使用颜色')
 }
 await tap('碳纤维');await ev(()=>{const el=$('#texture');el.value=73;el.dispatchEvent(new Event('input'))});await tap('渐变');await tap('应用');await tap('保存');await p.reload();
 assert.deepEqual(await ev(()=>[design().skin,design().background.mode]),['CARBON','gradient']);
 await tap('设置');await tap('编辑仪表');await tap('配色背景');
 await tap('液态玻璃');await tap('图片');await tap('从相册选择图片');await p.getByText('更换图片').waitFor();
 await tap('应用');await tap('保存');await p.reload();
 assert.deepEqual(await ev(()=>[design().primary,design().accent,design().skin,design().background.mode,!!design().wide.TACH_DIAL]),['#D0FFD8','#FF925C','GLASS','image',true]);
 assert(await ev(()=>app.style.background.includes('background-')));
 console.log('PASS two independent colors, whole background, saved glass and preset on reload');
  const choose=async(index,color)=>{
  await p.locator('.color-btn').nth(index).tap();
  if(process.env.PIT_SHOTS)await p.screenshot({path:'.qa/picker34.png'});
  await p.locator('#sv').tap();assert(/^#[0-9A-F]{6}$/.test(await p.inputValue('#hex')));
  await p.fill('#hex',color);await tap('使用颜色')
 };
 await tap('设置');await p.locator('.app-colors').tap();
 await choose(0,'#B9E8FF');await choose(1,'#FF786C');
 if(process.env.PIT_SHOTS)await p.screenshot({path:'.qa/pair34.png'});
 await tap('保存配色');await p.reload();
 assert.deepEqual(await ev(()=>applicationColors()),['#B9E8FF','#FF786C']);
 assert.deepEqual(await ev(()=>paintColors(design())),['#D0FFD8','#FF925C']);
 await tap('设置');await tap('编辑仪表');
 await p.locator('.WHEEL').tap();await tap('方程式');await tap('烟晶');
 await ev(()=>{const el=$('#texture');el.value=92;el.dispatchEvent(new Event('input'))});
 if(process.env.PIT_SHOTS)await p.screenshot({path:'.qa/module34.png'});
 await choose(0,'#EDD4BD');await choose(1,'#47FFCC');await tap('应用');
 await p.locator('.MAX_GEAR').tap();await tap('缎面陶瓷');await tap('冰川蓝');await tap('应用');
 await p.locator('.SPEED_DIAL').tap();await tap('碳纤维');await choose(1,'#EF31C9');await tap('应用');
 await tap('保存');await p.reload();
 assert.deepEqual(await ev(()=>[design().grain,design().looks.WHEEL[3]]),[73,92]);
 assert(await ev(()=>getComputedStyle($('.WHEEL')).backgroundImage.includes('finish-smoke.png')));
 assert(await ev(()=>getComputedStyle($('.SPEED_DIAL')).backgroundImage.includes('finish-carbon.png')));
 assert(await ev(()=>getComputedStyle($('.MAX_GEAR')).backgroundImage.includes('finish-ceramic.png')));
 const check=()=>ev(()=>['WHEEL','MAX_GEAR','SPEED_DIAL'].map(k=>[design().looks[k][1],...paintColors(design(),design().looks[k][2])]));
 assert.deepEqual(await check(),[['SMOKE','#EDD4BD','#47FFCC'],['CERAMIC','#f5f8fc','#68d6ff'],['CARBON','#D0FFD8','#EF31C9']]);
 await tap('设置');await tap('编辑仪表');await tap('配色背景');await tap('恢复跟随应用配色');await tap('应用');await tap('保存');await p.reload();
 assert.deepEqual(await check(),[['SMOKE','#EDD4BD','#47FFCC'],['CERAMIC','#f5f8fc','#68d6ff'],['CARBON','#B9E8FF','#EF31C9']]);
 await ev(()=>Promise.all(wheelModels.map(model=>wheelImage(model).decode())));
 assert(await ev(()=>wheelModels.every(m=>m.image.naturalWidth===1254)));
 console.log('PASS app, dashboard, preset, partial and custom module pairs, recent pairs and wheel PNG decode');
 if(process.env.PIT_SHOTS){
  await p.screenshot({path:'.qa/mixed34.png'});
  for(const [i,material] of ['CARBON','CERAMIC','SMOKE'].entries()){
   await ev(([i,material])=>{book.items[0]=preset(5,'材质');design().skin=material;design().looks.WHEEL=[i,'',''];render()},[i,material]);
   await p.waitForTimeout(220);await p.screenshot({path:'.qa/'+material+'34.png'})
  }
  await p.reload()
 }
 await tap('圈速记录');await ev(()=>$('#list').scrollTop=5124);
 const anchor=()=>{let l=document.querySelector('#list'),top=l.getBoundingClientRect().top,e=[...l.children].find(n=>n.getBoundingClientRect().bottom>top);return [e.dataset.lap,e.getBoundingClientRect().top-top]};
 for(const incoming of [false,true]){
  const before=await ev(anchor),at=await ev(()=>$('#list').scrollTop);
  await p.locator('[data-lap="'+(Number(before[0])-1)+'"]').tap();
  await p.locator('#map').waitFor();assert(!/路肩/.test(await p.locator('body').innerText()));
  if(incoming){await ev(()=>{laps.unshift([501,...laps[0].slice(1)]);feed[4]++;goBack()})}
  else await tap('‹ 返回');
  const after=await ev(anchor);assert.equal(after[0],before[0]);assert(Math.abs(after[1]-before[1])<=.51);if(!incoming)assert.equal(await ev(()=>$('#list').scrollTop),at);
 }
 console.log('PASS list position and entry anchor after new lap, old rows including curb field, no review curb controls');
 await ev(()=>{
  window.plans=[];
  Pit.prepare=(type,arg)=>{plans.push([type,JSON.parse(arg)]);return 1};
  laps.unshift([504,-1,11,2,90000,100,true,true,false,'布局未知','老车'],[503,-5,50000001,3,75000,90,true,true,false,'地平线 5 · 布局不支持','FH5 测试车']);
  refreshList()
 });
 const ids=()=>ev(()=>$$('.entry').map(e=>+e.dataset.lap));
 assert.equal((await ids()).length,162);assert(!(await ids()).includes(503));
 await tap('地平线 6');assert.equal((await ids()).length,0);
 await tap('管理圈速');await tap('仅清理日志缓存');assert.equal(await ev(()=>plans.length),0);await tap('关闭');
 await click('地平线 5');assert.deepEqual(await ids(),[503]);
 await tap('全部车型 ▾');assert(!/旧版测试日志/.test(await p.locator('#modal').innerText()));await tap('关闭');
 await tap('管理圈速');await tap('仅清理日志缓存');
 assert.deepEqual(await ev(()=>plans.at(-1)),['LOGS',[[-5],[]]]);
 assert((await p.locator('#modal').innerText()).includes('地平线 5'));await tap('取消');
 await tap('管理圈速');await tap('逐圈勾选删除');await p.locator('.entry').first().tap();
 assert.equal(await ev(()=>selected.size),1);await tap('Motorsport');
 assert.equal(await ev(()=>selected.size),0);
 await tap('管理圈速');await tap('仅清理日志缓存');assert.deepEqual(await ev(()=>plans.at(-1)),['LOGS',[[-1,123],[]]]);await tap('取消');
 await tap('全部游戏');assert.equal((await ids()).length,163);await tap('地平线 5');
 await p.locator('.entry').first().tap();await p.locator('#map').waitFor();await tap('‹ 返回');
 assert.deepEqual(await ids(),[503]);assert.equal(await ev(()=>options.game||0),0);
 console.log('PASS four game filters, empty title, old unknown layout, cleanup scopes, selection reset and return')
 await click('实时仪表');
 const sizes=[[320,568,0,24,0,20],[427,949,0,32,0,32],[949,427,44,12,24,22],[1024,360,60,0,30,20],[1280,800,16,24,16,30],[800,1280,0,28,0,44],[540,480,20,8,20,24],[640,360,32,0,24,20]];
 for(const [width,height,...pad] of sizes){
  await p.setViewportSize({width,height});await ev(pad=>insets(...pad),pad);await p.waitForTimeout(90);
  const issues=await ev(()=>{
   let issues=[];
   go(1);
   for(const game of [-1,0,5,6]){
    resetFilters(game);render();
    if($('#list').clientHeight<70)issues.push(['list',game,$('#list').clientHeight]);
    for(const b of $$('.lap-games button,.lap-controls button')){
     if(b.scrollWidth>b.clientWidth+1)issues.push([b.textContent,b.scrollWidth,b.clientWidth])
    }
   }
   go(0);
   for(let i=0;i<presetNames.length;i++)for(let edit of [true,false]){
    book.items[0]=preset(i,'测试');draft=edit?clone(book):null;render();
    const root=app.getBoundingClientRect();
    for(let el of $$('.tile,header,nav,.tools button,.board')){
     const r=el.getBoundingClientRect();
     if(r.width<1||r.height<1||r.x<root.x-.1||r.y<root.y-.1||r.right>root.right+.1||r.bottom>root.bottom+.1||el.scrollWidth>el.clientWidth+2)issues.push([i,el.className||el.tagName,el.innerText.slice(0,8),r.width,r.height])
    }
   }
   return issues
  });
  assert.deepEqual(issues,[],width+'x'+height+' '+JSON.stringify(issues.slice(0,4)));
  console.log('PASS',width,height,pad.join('/'));
  if(process.env.PIT_SHOTS&&width===949)for(let i=4;i<=7;i++){
   await ev(i=>{book.items[0]=preset(i,'test');render()},i);await p.screenshot({path:'.qa/web'+i+'.png'})
  }
 }
 await ev(()=>Promise.all(wheelModels.map(model=>wheelImage(model).decode())));
 const [labels,rotations]=await ev(()=>{
  const c=$('.WHEEL canvas').getContext('2d'),record=[],native=c.fillText,angles=[],rotate=c.rotate;
  c.rotate=function(a){angles.push(a);rotate.call(this,a)};
  c.fillText=function(s,...args){record.push(s);native.call(this,s,...args)};
  for(const [v,frozen] of [[-1,false],[0,false],[1,false],[.5,true],[null,false]]){
   frame[9][8]=v;frame[1]=frozen;design().looks.WHEEL=[1,'',''];paintBoard()
  }
  c.fillText=native;c.rotate=rotate;return [record,angles]
 });
 assert.deepEqual(rotations,[-Math.PI*.82,0,Math.PI*.82,.5*Math.PI*.82]);
 for(const text of ['转向输入  左 100%','转向输入  居中','转向输入  右 100%','冻结 · 右 50%','等待数据'])assert(labels.includes(text),text);
 await ev(()=>{
  const canvas=$('.WHEEL canvas'),d=design();
  for(const id in modules)for(let i=0;i<3;i++){
   d.looks[id]=[i,'',''];renderTile(canvas,id,d,false)
  }
 });
 assert.deepEqual(errors,[]);
 console.log('PASS steering labels, missing and frozen, rendered all variants, no JS errors')
 } finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
