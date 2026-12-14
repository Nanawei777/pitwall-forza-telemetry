// Optional local integration check. Requires Playwright WebKit and a JDK 17+.
const {webkit}=require('playwright'),{spawn}=require('node:child_process'),path=require('node:path'),udp=require('node:dgram'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url');
const dir=path.resolve(process.env.PIT_HOME||path.join(__dirname,'..')), port=15317,http=18762;
function packet(n){
 const b=Buffer.alloc(324);
 b.writeInt32LE(1,0);b.writeInt32LE(3781,212);b.writeInt32LE(5,216);b.writeInt32LE(884,220);b.writeInt32LE(n*50,4);
 for(const [k,v] of [[8,8500],[16,5900],[256,50],[244,n*2.5],[292,n*2.5],[268,212],[304,n%200/20],[300,n>=200?10:0],[308,n/20]])b.writeFloatLE(v,k);
 b.writeUInt16LE(Math.floor(n/200),312);b.writeInt8(-128,320);b[319]=n===0?11:4;
 return b
}
(async()=>{
 let browser,socket;
 const run=process.env.PIT_JAVA?['-cp','classes','Relay']:['--add-modules','jdk.httpserver','Relay.java'];
 const server=spawn(process.env.PIT_JAVA||'java',[...run,String(port),String(http),'--local'],{cwd:dir,windowsHide:true});
 server.stderr.pipe(process.stderr);
 try{
 const address=await new Promise((resolve,reject)=>{
  const t=setTimeout(()=>reject(Error('relay timeout')),12000);let out='';
  server.stdout.on('data',buf=>{out+=buf;const m=out.match(/http:\/\/127\.0\.0\.1:\d+\/[a-f0-9]+\//);if(m){clearTimeout(t);resolve(m[0])}});
  server.on('error',reject)
 });
 browser=await webkit.launch();
 const p=await browser.newPage({hasTouch:true,isMobile:true,viewport:{width:393,height:852}});
 const errors=[];p.on('pageerror',e=>{errors.push(e.message);console.error(e.message.slice(0,180))});
 p.setDefaultTimeout(5500);
 const tap=name=>p.getByRole('button',{name,exact:true}).tap(),shot=async name=>{if(process.env.PIT_SHOTS)await p.screenshot({path:path.join(process.env.PIT_SHOTS,name+'.png')})};
 const open=async()=>{await p.goto(address,{waitUntil:'domcontentloaded'});await p.waitForFunction(()=>options.port===15317)};
 await open();await tap('试用演示');await p.waitForTimeout(500);await shot('ios-demo');
 // Use one test image for each of two different vehicle IDs. Restore only one of them.
 const upload=async id=>{
  const chosen=p.waitForEvent('filechooser');
  await p.evaluate(k=>Pit.media('car',k),id);
  await (await chosen).setFiles(path.join(dir,'Web/cars/default.png'));
  await p.waitForFunction(k=>Pit.photo(k).startsWith('自定义'),id)
 };
 await upload(2255);await upload(3781);
 await p.waitForFunction(()=>carSource.startsWith('自定义'));
 const tires=p.locator('[data-p="TIRES"]');const bounds=await tires.boundingBox();
 await p.touchscreen.tap(bounds.x+bounds.width*.76,bounds.y+bounds.height*.085);
 await tap('恢复默认车图');await tap('取消');assert.equal(await p.evaluate(()=>Pit.photo(3781)),'自定义');
 await tap('设置');await tap('恢复默认车图');await tap('确认恢复');
 assert.deepEqual(await p.evaluate(()=>[Pit.photo(2255),Pit.photo(3781),Pit.image('car',3781)]),['自定义','车型图','cars/3781.png']);
 await open();await tap('试用演示');await p.waitForTimeout(300);
 assert.deepEqual(await p.evaluate(()=>[Pit.photo(2255),Pit.photo(3781)]),['自定义','车型图']);
 console.log('PASS car image restore, cancel, per-vehicle isolation and reload');
 await tap('圈速记录');await p.locator('.entry').first().tap();await p.waitForSelector('#map');await p.evaluate(()=>{goBack();demo(false)});
 await tap('设置');await p.locator('button').filter({hasText:'更换游戏'}).first().tap();await tap('地平线 6');
 await open();assert.equal(await p.evaluate(()=>options.game),6);
 socket=udp.createSocket('udp4');const send=n=>socket.send(packet(n),port,'127.0.0.1');
 send(0);await p.waitForFunction(()=>frame[9]?.[18]===-6);
 assert.deepEqual(await p.evaluate(()=>[frame[9][0],fmt(1,frame[9][1]),frame[9][8],frame[10][1]]),[180,'N',-1,null]);
 for(let n=1;n<=202;n++){send(n);await p.waitForTimeout(9)}
 await p.waitForFunction(()=>JSON.parse(Pit.list()).length===1);
 await p.setViewportSize({width:852,height:393});await p.waitForTimeout(300);await shot('ios-fh6');
 await open();await tap('圈速记录');await p.locator('.entry').first().tap();await p.waitForSelector('#map');
 assert.deepEqual(await p.evaluate(()=>[review.lap[11],review.lap[12],performanceLabel(review.lap)]),[5,884,'S2 884']);
 assert.deepEqual(await p.evaluate(()=>[review.lap[1],review.lap[4],review.rows.length,review.rows[0][7]]),[-6,10000,200,0]);
 await shot('ios-review');
 await tap('‹ 返回');
 assert.equal(await p.locator('.lap-games .on').innerText(),'地平线 6');
 await tap('地平线 5');assert.equal(await p.locator('.entry').count(),0);
 assert.equal(await p.evaluate(()=>options.game),6);
 await tap('全部游戏');assert.equal(await p.locator('.entry').count(),1);
 await tap('Motorsport');assert.equal(await p.locator('.entry').count(),0);
 await tap('地平线 6');await shot('ios-game-filter');
 await tap('管理圈速');await tap('仅清理日志缓存');
 assert((await p.locator('#modal').innerText()).includes('地平线 6'));await tap('取消');
 assert.equal(await p.evaluate(()=>JSON.parse(Pit.list())[0][6]),200);
 console.log('PASS game filters, saved game default, empty scope and cancel cleanup');
 await p.evaluate(()=>{goBack();go(2)});await p.locator('button').filter({hasText:'更换游戏'}).first().tap();await tap('地平线 5');send(0);
 await p.waitForFunction(()=>frame[9]?.[18]===-5);
 assert.equal(await p.evaluate(()=>JSON.parse(Pit.list())[0][1]),-6);
 // Check the same local pages with a stub of WKUIDelegate. This does not emulate iOS networking.
 const files=new Map([['options','{"game":5}']]);
 p.on('dialog',async d=>{const [op,key,value]=JSON.parse(d.defaultValue());if(op==='put')files.set(key,value);await d.accept(op==='get'?files.get(key)||'':op==='ip'?'127.0.0.1':'1')});
 await p.goto(pathToFileURL(path.join(dir,'Web/index.html')).href,{waitUntil:'domcontentloaded'});
 await p.evaluate(b=>Pit.packets([b]),packet(1).toString('base64'));
 await p.waitForFunction(()=>frame[9]?.[18]===-5);
 assert.deepEqual(errors,[]);
 console.log('PASS WebKit touch, demo, FH6 324 UDP/SSE, N, steering, IndexedDB replay after reload, FH5 selection, local bridge stub')
 }finally{if(socket)socket.close();server.kill();if(browser)await browser.close()}
})().catch(e=>{console.error(String(e).slice(0,420));process.exitCode=1});
