// Runs the packaged UI with a mock Android bridge. Supply Playwright and Edge.
const {chromium}=require('playwright'), path=require('path'), assert=require('node:assert/strict');
const ui=path.resolve(__dirname,'../app/src/main/assets/ui');
(async()=>{
 const browser=process.env.PITWALL_WEBKIT?await require('playwright').webkit.launch({headless:true}):await chromium.launch({headless:true,channel:'msedge'});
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
  window.Pit={option:(k,v)=>localStorage.setItem(k,String(v)),frame:()=>JSON.stringify(feed),config:()=>JSON.stringify({shift_glow:localStorage.shift_glow==='1','pitwall.ui.1':localStorage.plate}),
   save:x=>{localStorage.plate=x;return true},address:()=>'10.0.0.1',photo:()=>'测试',full:()=>{},list:()=>JSON.stringify(laps),
   map:()=>'{"label":"仅有路线"}',data:()=>JSON.stringify([rows,rows.map((_,i)=>i),null,null]),
   media:(kind,id)=>{if(kind==='background')setTimeout(()=>backgroundReady(id),0)}};
 });
 await p.goto('https://pitwall.invalid/index.html');
 const ev=(f,x)=>p.evaluate(f,x),click=s=>p.getByRole('button',{name:s,exact:true}).click(),tap=s=>p.getByRole('button',{name:s,exact:true}).tap();
 const shot=async n=>{if(process.env.PIT_SHOTS)await p.screenshot({path:path.join(process.env.PIT_SHOTS,n+'.png')})};
 await ev(()=>window.firstTick=setInterval(()=>feed[8]+=16,16));
 await p.locator('.SHIFT').tap();
 await p.locator('#quickLine').tap();
 assert.equal(await p.locator('#lineInput').inputValue(),'8000');
 assert((await p.locator('.sheet').innerText()).includes('95%'));
 assert.deepEqual(await ev(()=>[6500,8000,9000,10010].map(defaultRedline)),[6500,8000,9000,10010]);
 assert(await ev(()=>[null,0,-1,NaN].every(x=>Number.isNaN(defaultRedline(x)))));
 await shot('default39');
 await p.fill('#lineInput','7100');await tap('+100');await shot('edit38');await tap('保存红线');
 assert.equal(await ev(()=>shiftTarget(frame[9])),7200);
 await p.reload();await tap('设置');await p.locator('#shiftToggle').tap();
 assert.equal(await ev(()=>options.shift_glow),true);await p.reload();
 await ev(()=>{feed[9][2]=7199;window.tick=setInterval(()=>feed[8]+=16,16)});
 await p.waitForTimeout(130);
 assert.equal(await ev(()=>atLine(frame[9])),false);
 assert.equal(await ev(()=>shiftTarget(frame[9])),7200);
 assert.equal(await ev(()=>redStart(frame[9])),.9);
 const flash=()=>ev(()=>document.querySelector('#warning').classList.contains('shift-flash'));
 assert(!await flash());
 await ev(()=>feed[9][2]=7200);await p.waitForSelector('.shift-flash',{state:'attached'});
 await shot('signal38');
 const lamps=async()=>ev(()=>[0,1,2].map(variant=>{
  const colors=[],old=box;box=(...args)=>colors.push(args[5]);
  try{lights({c:{},w:500,h:60,v:frame[9],variant,accent:'#abc'})}finally{box=old}
  return colors.filter(x=>x===red).length
 }));
 assert.deepEqual(await lamps(),[16,16,16]);
 await ev(()=>feed[9][2]=7199);await p.waitForTimeout(100);assert(!await flash());
 assert.deepEqual(await lamps(),[0,0,0]);
 await ev(()=>feed[9][2]=7300);await p.waitForTimeout(100);assert(await flash());
 await ev(()=>feed[1]=true);await p.waitForTimeout(100);assert(!await flash());
 await ev(()=>{feed[1]=false;clearInterval(tick)});await p.waitForTimeout(320);assert(!await flash());
 await ev(()=>{feed[8]++;feed[7]=2255});await p.waitForTimeout(80);assert(!await flash());
 assert.equal(await ev(()=>shiftTarget(frame[9])),8000);
 await ev(()=>{feed[9][2]=7999;window.defaultTick=setInterval(()=>feed[8]+=16,16)});
 await p.waitForTimeout(100);assert(!await flash());assert.deepEqual(await lamps(),[0,0,0]);
 assert.equal(await ev(()=>redStart(frame[9])),1);
 await ev(()=>feed[9][2]=8000);await p.waitForSelector('.shift-flash',{state:'attached'});
 assert.deepEqual(await lamps(),[16,16,16]);await shot('threshold39');
 await ev(()=>{clearInterval(defaultTick);feed[7]=3781;feed[9][18]=-5});await p.waitForTimeout(90);
 assert.equal(await ev(()=>shiftTarget(frame[9])),8000);
 await ev(()=>{feed[9][18]=1;feed[2]=true});await p.waitForTimeout(90);
 assert.equal(await ev(()=>shiftTarget(frame[9])),8000);
 await ev(()=>{feed[2]=false;feed[9][2]=null;feed[8]++});await p.waitForTimeout(90);assert(!await flash());
 await tap('设置');await p.locator('#shiftToggle').tap();await tap('实时仪表');
 await ev(()=>{feed[9][2]=8000;feed[8]++});await p.waitForTimeout(70);assert(!await flash());
 await ev(()=>{laps[0].push(5,795);laps[1].push(6,867);go(1)});await shot('grade38');
 assert.deepEqual(await p.locator('#list .grade').evaluateAll(nodes=>nodes.slice(0,3).map(n=>n.innerText)),['S 795','R 867','等级 —']);
 await ev(()=>{laps.unshift([601,...laps[0].slice(1)]);refreshList()});
 assert.equal(await ev(()=>$('#list').scrollTop),0);
 await p.locator('.entry').first().tap();assert.equal(await p.locator('.charts .grade').first().innerText(),'S 795');
 await ev(()=>{goBack();go(2);chooseLine()});await p.fill('#lineInput','0');await tap('保存红线');
 assert.equal(await ev(()=>shiftTarget(frame[9])),7200);await tap('恢复默认');assert.equal(await ev(()=>shiftTarget(frame[9])),8000);
 await ev(()=>chooseLine());await p.fill('#lineInput','6543');await p.setViewportSize({width:640,height:320});
 await p.waitForTimeout(220);assert.equal(await p.locator('#lineInput').inputValue(),'6543');await shot('lineWide38');
 assert(await ev(()=>document.querySelector('.sheet').scrollWidth<=document.querySelector('.sheet').clientWidth));
 assert.deepEqual(errors,[]);
 console.log('PASS default 100%, 7999/8000, redline save/reload, 7199/7200/7300, all 3 lights, toggle, pause, stale, switch car/game/demo, missing RPM, old/new grades, reset and landscape')
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
