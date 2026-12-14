// A 21 km lap with synchronized distance axes. Chromium dispatches real multitouch input.
const { chromium }=require('playwright'),assert=require('node:assert/strict'),path=require('node:path');
const ui=path.resolve(__dirname,'../app/src/main/assets/ui');
(async()=>{
 const browser=await chromium.launch({headless:true,channel:'msedge'});
 try{
  const p=await browser.newPage({viewport:{width:412,height:915},hasTouch:true,isMobile:true,deviceScaleFactor:2});
  const errors=[];p.on('pageerror',e=>errors.push(e.message));
  p.setDefaultTimeout(5000);
  await p.route('https://pitwall.invalid/**',route=>{
   const name=new URL(route.request().url()).pathname.slice(1);
   return /^[\w.-]+\.(js|css|html|png)$/.test(name)?route.fulfill({path:path.join(ui,name)}):route.fulfill({status:404})
  });
  await p.addInitScript(()=>{
   const rows=Array.from({length:10501},(_,i)=>{
    const a=i*Math.PI/5250,s=Math.sin(i/29),v=155+60*Math.sin(i/32)+20*Math.sin(i/15);
    return [i/20,2800*Math.sin(a),0,1800*Math.cos(a)+550*Math.sin(4*a),i*2,
     v,5300+1500*s,Math.round(v/39),Math.max(0,100*s),Math.max(0,-80*s),Math.sin(i/45)*85,s,1.2*s,1.56*Math.abs(s),
     90,89,87,88,96,95,90,85,1.02*s,.2,.3,.4,0,0,34,45,67,67,+(i===5300)]
   }),axis=rows.map(q=>q[4]), laps=[1,2].map(n=>[n,32,3781,n,525000,1700000000000,rows.length,true,false,'21 km · 测试圈','模拟车辆']);
   const other=rows.map((q,i)=>[q[0]*1.01,...q.slice(1,5),q[5]+Math.sin(i/11)*8,...q.slice(6)]);
   window.Pit={config:()=>'{}',address:()=>'127.0.0.1',frame:()=>'["等待游戏数据",false,false,false,1]',full:()=>{},photo:()=>'默认图',
    list:()=>JSON.stringify(laps),map:()=>'{"label":"合成走线"}',
    data:(id,ref)=>JSON.stringify(ref===-1?[rows,axis]:[rows,axis,other,axis])}
  });
  await p.goto('https://pitwall.invalid/index.html');
  const cd=await p.context().newCDPSession(p);
  const tap=s=>p.getByRole('button',{name:s,exact:true}).tap();
  const ev=f=>p.evaluate(f);
  const shot=async n=>{if(process.env.PIT_SHOTS)await p.screenshot({path:path.join(process.env.PIT_SHOTS,n+'.png')})};
  const state=()=>ev(()=>({start:review.range.start,size:review.range.size,i:review.i,z:review.z,y:document.querySelector(land?'.charts':'.review').scrollTop}));
  const wait=()=>p.waitForTimeout(130);
  const chart=key=>p.locator('canvas[data-cols="'+key+'"]');
  async function gesture(key,from,to,dy=0){
   const box=await chart(key).boundingBox();
   const points=f=>from.map((x,i)=>({id:i+1,x:box.x+8+(box.width-16)*(x+(to[i]-x)*f),y:box.y+box.height/2+f*dy}));
   const touch=(type,touchPoints)=>cd.send('Input.dispatchTouchEvent',{type,touchPoints});
   await touch('touchStart',points(0));
   for(let i=1;i<=9;i++)await touch('touchMove',points(i/9));

   await touch('touchEnd',[]);await wait()
  }
  const center=async key=>{await chart(key).evaluate(el=>el.scrollIntoView({block:'center'}));await wait()};
  await tap('圈速记录');await p.locator('.entry').first().tap();
  await center('5');const before=await state();assert.equal(before.size,21000);
  for(let i=0;i<3;i++)await gesture('5',[.39,.61],[.08,.92]);
  const a=await state();
  assert(a.size>300&&a.size<450,JSON.stringify(a));
  assert(Math.abs(a.start+a.size/2-10500)<12);
  assert.equal(a.z,1);assert.equal(a.y,before.y);
  await shot('zoom37');
  await gesture('8,9',[.28,.72],[.13,.57]);
  const b=await state();assert(Math.abs(b.size-a.size)<2);assert(b.start>a.start+40);
  await gesture('5',[.7],[.36]);const c=await state();assert(c.start>b.start+100);
  const bounds=await chart('5').boundingBox();
  await p.touchscreen.tap(bounds.x+8+(bounds.width-16)*.27,bounds.y+55);await wait();
  const t=await state();assert(Math.abs(t.i*2-(c.start+c.size*.27))<3);assert.equal(t.size,c.size);
  await gesture('5',[.5],[.5],-50);assert((await state()).y>t.y+25);
  await center('10');const scrolled=await state();
  const card=chart('10').locator('../..');
  await p.waitForTimeout(300);await card.getByRole('button',{name:'放大',exact:true}).tap();await wait();
  await gesture('10',[.33,.67],[.14,.86]);
  const focus=await state();assert(focus.size<c.size*.55);await shot('turn37');
  await tap('收起');await wait();
  assert(Math.abs((await state()).y-scrolled.y)<2);
  await p.setViewportSize({width:915,height:412});await wait();
  assert.equal((await state()).size,focus.size);
  await center('5');await shot('wide37');
  await ev(()=>openReview(review.lap,records[1]));await wait();
  assert.equal((await state()).size,focus.size);
  await center('-1');await gesture('-1',[.4,.6],[.1,.9]);
  assert((await state()).size<=55);
  await ev(()=>seek(10499));await wait();const end=await state();assert(Math.abs(end.start+end.size-21000)<.01);
  await ev(()=>seek(0));await wait();assert.equal((await state()).start,0);
  await center('5');await gesture('5',[.12,.88],[.4,.6]);assert((await state()).size>end.size*2);
  await chart('5').locator('../..').locator('.range-reset').tap();await wait();
  assert.equal((await state()).size,21000);assert.equal((await state()).start,0);
  await gesture('5',[.32,.68],[.10,.90]);await tap('播放');await wait();const play=await state();
  assert(play.i*2>=play.start&&play.i*2<=play.start+play.size);
  await tap('暂停');await wait();
  assert.deepEqual(errors,[]);console.log('PASS pinch, two-finger slide, single drag, seek, vertical scroll, full chart, rotate, compare, follow, reset',a)
 }finally{await browser.close()}
})().catch(e=>{console.error(String(e.stack).slice(0,650));process.exitCode=1});
