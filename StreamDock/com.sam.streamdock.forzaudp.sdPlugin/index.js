'use strict';
const udp=require('dgram'), connect=require('./transport'), draw=require('./render');
const strip=require('./strip'), relay=require('./relay'), shortcut=require('./shortcut');
const ID='com.sam.streamdock.forzaudp';
const games=require('./games');
const moza=require('./moza');
const HOST='127.0.0.1';
const tires=['tirefl','tirefr','tirerl','tirerr'];
const metrics=new Set([...tires,'gear','speed','rpm','shiftbar','shift1','shift2','shift3','shift4','currentlap','bestlap','lastlap','redline']);
function decode(b) {
  const fmt=relay.format(b);
  if(!fmt)return null;
  const field=fmt.dashShift;
  const active=b.readInt32LE(0);
  if(active===0)return {active:false,game:fmt.id};
  const speed=b.readFloatLE(244+field)*3.6,rpm=b.readFloatLE(16),max=b.readFloatLE(8);
  if(active!==1 || !Number.isFinite(speed) || speed<0 || speed>1000 || !Number.isFinite(rpm) || rpm<0 || rpm>30000)return null;
  const gear=b[307+field];
  const lapAt=offset=>{
    const seconds=b.readFloatLE(offset);
    return Number.isFinite(seconds)&&seconds>0&&seconds<36000?Math.round(seconds*1000):null;
  };
  const thermal=Object.fromEntries(tires.map((name,i)=>{
    const f=b.readFloatLE(256+field+4*i);
    // Forza transmits Fahrenheit. In a non-driving or unavailable state it can be 0.
    const c=Number.isFinite(f)&&f!==0&&f>=-60&&f<=550?Math.round((f-32)*5/9):null;
    const ratio=b.length===331?b.readFloatLE(311+4*i):NaN;
    const wear=Number.isFinite(ratio)&&ratio>=0&&ratio<=1?Math.round(100*ratio):null;
    return [name,{c,wear}];
  }));
  return {...thermal,active:true,game:fmt.id,engineMax:Number.isFinite(max)&&max>0?max:0,rawRpm:rpm,gear:gear===0?'R':gear===11||gear===255?'N':gear<=10?String(gear):'--',
    currentlap:lapAt(292+field),bestlap:lapAt(284+field),lastlap:lapAt(288+field),
    speed:Math.round(speed),rpm:Math.round(rpm/10)*10,
    bars:Number.isFinite(max)&&max>0?Math.min(10,Math.max(0,Math.ceil(10*rpm/max))):0};
}
function main(){
  const args=process.argv.slice(2);
  const arg=(name,i)=>{const p=args.indexOf(name);return p>=0?args[p+1]:args[i];};
  const wsPort=Number(arg('-port',0)),uuid=arg('-pluginUUID',2),register=arg('-registerEvent',4);
  if(!Number.isInteger(wsPort)||wsPort<1||wsPort>65535||!uuid||!register)return;
  const ws=connect(wsPort),keys=new Map(),images=new Map();
  let socket=null, boundPort=0, last=null, busy=false, tick, status='idle';
  let settings=relay.config(null), overlay=null, overlayTimer=null, statsAt=0, lastRx=0, lastValid=0, rxBytes=0, packets=0, rxGame=null;
  let lastDrive=0;
  const activeGame=()=>['auto','forza'].includes(settings.source)?(last?.game||'fm'):settings.source;
  function setBars(d){
    const target=games.target(settings,d);
    const lights=d.game==='beam'?moza.lights:strip.stateFor;
    const next=lights(d.rawRpm,target||d.engineMax,games.lastPercent(settings,d));
    next.shift=target>0&&d.rawRpm>=target;
    const prior=last?.game===d.game?last.displayShift:null;
    next.since=next.shift&&prior?.shift&&lastDrive-prior.stamp<300?prior.since:Date.now();
    next.stamp=lastDrive;
    d.displayShift=next;
    d.displayBars=target>0?Math.max(0,Math.min(10,Math.ceil(10*d.rawRpm/target))):0;
  }
  const inputs=games.create((b,game,raw)=>{
    const now=Date.now();
    if(settings.source==='auto'&&last&&last.game!==game&&now-lastDrive<1200)return;
    const d=decode(b);if(!d?.active)return;
    lastDrive=lastRx=lastValid=now;rxGame=d.game=game;rxBytes=raw?.length||4132;packets++;
    d.gameLimit=game==='beam'?moza.gameLimit(raw):d.engineMax;
    const previous=last?.game===game?last.displayShift:null;
    setBars(d);last=d;
    inputs.send(b,d);
    // Send the shift transition immediately, without waiting for the next 100 ms dashboard tick.
    if(previous?.count!==d.displayShift.count||previous?.shift!==d.displayShift.shift){
      for(const [c,k] of keys)if(k.metric.startsWith('shift')||k.dialRedline)update(k,c,now);
    }
  });
  function sync(){inputs.sync(settings,!!(keys.size||settings.phoneIP||['auto','beam'].includes(settings.source)))}
  const pendingInspectors=new Set();
  const notify=(p,sample=false,error='')=>ws.send({event:'sendToPropertyInspector',context:p.context,action:p.action,payload:{
    config:settings,inputs:inputs.state,activeGame:activeGame(),status,engineMax:last?.engineMax||0,sample,error,
    gameLimit:last?.gameLimit??last?.engineMax??0,shiftRpm:last?games.target(settings,last):0,
    fullRpm:last?Math.ceil(games.target(settings,last)*games.lastPercent(settings,last)/100):0,
    warning:relay.loop(settings)?'某个转发端口与接收端口相同；该游戏不会转发，请改端口。':'',
    rxAgo:lastRx?Date.now()-lastRx:null,validAgo:lastValid?Date.now()-lastValid:null,rxBytes,packets,rxGame,
  }});
  const refresh=()=>{for(const [c,k] of keys)update(k,c);};
  function showRpm(c,rpm){
    overlay={context:c,rpm};
    clearTimeout(overlayTimer);refresh();
    overlayTimer=setTimeout(()=>{overlay=null;refresh();},450);
  }
  function configure(next,save=false,source=null){
    const fresh=relay.config(next);
    if(save&&source&&(fresh.beamPort===4450||fresh.phoneIP===HOST&&fresh.phonePort===4450)){
      notify(source,false,'4450 仅供 Pit House 接收。请将 N4 设为 4451，手机另选端口。');return false;
    }
    if(save&&source&&((next.phoneIP&&!games.privateIP(next.phoneIP))||fresh.beamPort===relay.receivePort(fresh)||(fresh.phoneIP===HOST&&[fresh.beamPort,relay.receivePort(fresh)].includes(fresh.phonePort)))){
      notify(source,false,'请使用局域网 IPv4，并为各接收端设置不同端口。');return false;
    }
    if(save&&relay.loop(fresh)&&source){
      if(source)notify(source,false,'接收端口与转发端口不能相同，未保存。');
      return false;
    }
    if(fresh.source!==settings.source||fresh.beamPort!==settings.beamPort&&last?.game==='beam'){last=null;lastDrive=0;rxGame=null;lastRx=0;overlay=null;}
    const changedPort=relay.receivePort(fresh)!==relay.receivePort(settings);
    const changedMode=fresh.bridge!==settings.bridge;
    settings=fresh;sync();if(last)setBars(last);
    if(save)ws.send({event:'setGlobalSettings',context:uuid,payload:settings});
    if((!settings.bridge&&!keys.size)||changedPort||busy){stop();start();}
    else if(!socket&&(keys.size||settings.bridge))start();
    else if(changedMode&&(['relay','pass'].includes(status)))status=settings.bridge?'relay':'pass';
    if(source)notify(source);
    for(const p of pendingInspectors)notify(p);
    return true;
  }
  function dims(key,payload){
    const w=Number(payload?.width),h=Number(payload?.height);
    if(Number.isInteger(w)&&Number.isInteger(h)&&w>=24&&w<=1600&&h>=16&&h<=400&&w*h<=250000){
      key.w=w;key.h=h;
    }
  }
  function update(key,c,now=Date.now()){
    const s=key.metric==='redline'&&!key.dialRedline?'live':busy&&!last?'port':!last?'idle':'live';
    const isStrip=key.metric.startsWith('shift')||key.dialRedline, full=key.metric==='shiftbar';
    const zone=full?-1:key.dialRedline?key.zone:Number(key.metric.slice(-1))-1;
    const popup=overlay&&(overlay.context===c||full)?overlay.rpm:null;
    const w=key.w||(full?800:176), h=key.h||112;
    const v=key.metric==='redline'?(settings[games.key(activeGame())]||'AUTO'):s==='live'?last[key.metric]:'', bars=s==='live'&&key.metric==='rpm'?last.displayBars:0;
    const {count,shift}=s==='live'&&isStrip?strip.phase(last.displayShift,now,lastDrive):{count:0,shift:false};
    const tire=tires.includes(key.metric);
    const k=tire?[key.metric,s,v?.c,v?.wear,settings.tireCold,settings.tireWarm,settings.tireHot].join(':'):popup!==null?['popup',popup,w,h].join(':'):isStrip?[key.metric,s,count,shift,w,h,settings.brightness].join(':'):[key.metric,s,v,bars].join(':');
    if(key.last===k)return;
    key.last=k;
    let image=images.get(k);
    if(!image){
      image='data:image/png;base64,'+(isStrip||popup!==null?strip.draw(w,h,zone,count,shift,s,settings.brightness,popup):draw(key.metric,v,s,tire?settings:bars)).toString('base64');
      if(images.size>=150)images.delete(images.keys().next().value);
      images.set(k,image);
    }
    ws.send({event:'setImage',context:c,payload:{image,target:0}});
  }
  function start(){
    sync();
    if(socket||(!settings.bridge&&!keys.size))return;
    busy=false;status='starting';lastRx=0;lastValid=0;rxBytes=0;packets=0;rxGame=null;
    const listening=udp.createSocket('udp4');socket=listening;
    boundPort=relay.receivePort(settings);
    listening.on('error',e=>{
      if(socket!==listening)return;
      busy=e.code==='EADDRINUSE';status=busy?'port':'error';
      console.error('Forza UDP: '+e.message);
      try{listening.close();}catch{}
      for(const p of pendingInspectors)notify(p);
    });
    listening.on('message',bytes=>{
      if(socket!==listening)return;
      if(!['forza','auto'].includes(settings.source))return;
      if(settings.source==='auto'&&last&&['beam','evo'].includes(last.game)&&Date.now()-lastDrive<1200)return;
      lastRx=Date.now();rxBytes=bytes.length;
      if(bytes.length===331&&bytes.toString('latin1',224,227)==='PN4')return;
      const d=decode(bytes);
      rxGame=d?.game||null;
      if(!d)return;
      lastValid=lastRx;packets++;
      const destination=relay.mozaPort(settings,bytes);
      if(settings.bridge && boundPort===settings.rawPort && destination!==boundPort){
        const out=relay.toMoza(bytes,settings);
        listening.send(out,destination,HOST,e=>{if(e) console.error('Forza send: '+e.message);});
      }
      if(d.active){lastDrive=lastRx;setBars(d);last=d;}
    });
    listening.bind({port:boundPort,address:HOST,exclusive:true},()=>{
      if(socket!==listening)return;
      status=settings.bridge?'relay':'pass';
      for(const p of pendingInspectors)notify(p);
    });
  }
  function stop(){const prev=socket;socket=null;boundPort=0;status='idle';if(prev){try{prev.close();}catch{}}}
  function rotate(k,delta,context){
    if(!delta)return;
    const s=k.setting;
    if(s.turn==='redline'){
      const game=activeGame(), field=games.key(game);
      const base=settings[field]||(last?.game===game&&games.target(settings,last))||(game==='beam'?settings.beamMax:7000);
      const rpm=relay.num(base+delta*s.step,1000,22000,7000);
      configure({...settings,[field]:rpm},true);
      showRpm(context,rpm);
    } else if(s.turn==='brightness'){
      configure({...settings,brightness:relay.num(settings.brightness+delta*5,15,100,100)},true);
    } else if(s.turn==='hotkey'){
      const key=delta>0?s.cw:s.ccw;
      for(let i=0;i<Math.min(8,Math.abs(delta));i++)shortcut.emit(key);
    }
  }
  function press(k){
    if(k.setting.turn==='redline'||k.setting.press==='auto'){
      clearTimeout(overlayTimer);overlay=null;
      configure({...settings,[games.key(activeGame())]:0},true);
      const limit=last?.gameLimit??last?.engineMax;
      showRpm(k.context,limit?'AUTO '+Math.round(limit):'AUTO');
    }else if(k.setting.press==='hotkey')shortcut.emit(k.setting.click);
  }
  ws.on('open',()=>{
    ws.send({uuid,event:register});
    ws.send({event:'getGlobalSettings',context:uuid});
    let paintedAt=0;
    tick=setInterval(()=>{
      const now=Date.now();
      const dashboard=now-paintedAt>=100;
      if(dashboard)paintedAt=now;
      for(const [c,k] of keys)if(dashboard||k.metric.startsWith('shift')||k.dialRedline)update(k,c,now);
      if(pendingInspectors.size&&now-statsAt>=1000){statsAt=now;for(const p of pendingInspectors)notify(p,true);}
    },25);
  });
  ws.on('message',raw=>{
    let p;try{p=JSON.parse(raw);}catch{return;}
    const m=typeof p.action==='string'&&p.action.startsWith(ID+'.')?p.action.slice(ID.length+1):null;
    if(p.event==='didReceiveGlobalSettings'){
      const saved=p.payload?.settings||{};
      if(saved.routingVersion!==3){
        configure({...saved,beamPort:4451,beamLine:0,beamPct:95,source:['forza','evo'].includes(saved.source)?'auto':saved.source},true);
      }else configure(saved);
      return;
    }
    if(p.event==='propertyInspectorDidAppear'&&m){
      const entry={action:p.action,context:p.context};for(const old of pendingInspectors)if(old.context===p.context)pendingInspectors.delete(old);pendingInspectors.add(entry);notify(entry);return;
    }
    if(p.event==='propertyInspectorDidDisappear'){
      for(const entry of pendingInspectors)if(entry.context===p.context)pendingInspectors.delete(entry);return;
    }
    if(p.event==='sendToPlugin'&&m&&p.payload?.type==='global'){
      const draft=p.payload.config;
      if(draft&&typeof draft==='object'){
        const ctx=typeof p.payload.targetContext==='string'?p.payload.targetContext:p.context;
        configure({...settings,...draft},true,{...p,context:ctx});
      }
      return;
    }
    if(p.event==='sendToPlugin'&&m&&p.payload?.type==='status'){notify({...p,context:typeof p.payload.targetContext==='string'?p.payload.targetContext:p.context});return;}
    if(p.event==='willAppear'&&metrics.has(m)&&typeof p.context==='string'){
      const c=String(p.payload?.controller??p.controller??'').toLowerCase();
      const dialRedline=m==='redline'&&['knob','encoder','secondaryscreen'].includes(c);
      const zone=relay.num(p.payload?.coordinates?.column??0,0,3,0);
      const key={metric:m,context:p.context,last:'',setting:relay.setting(p.payload?.settings,m),dialRedline,zone}; dims(key,p.payload);
      keys.set(p.context,key);start();update(key,p.context);
    } else if(p.event==='didReceiveSettings'||p.event==='titleParametersDidChange'){
      const key=keys.get(p.context);if(key){dims(key,p.payload);if(p.payload?.settings)key.setting=relay.setting(p.payload.settings,key.metric);update(key,p.context);}
    } else if(p.event==='dialRotate'){
      const key=keys.get(p.context);if(key){if(key.metric==='redline')key.dialRedline=true;rotate(key,relay.ticks(p.payload),p.context);}
    } else if(p.event==='dialDown'||p.event==='keyDown'){
      const key=keys.get(p.context);if(key)press(key);
    } else if(p.event==='willDisappear'){
      keys.delete(p.context);sync();if(!keys.size&&!settings.bridge)stop();
    }
  });
  const done=()=>{inputs.stop();shortcut.stop();stop();clearInterval(tick);clearTimeout(overlayTimer);process.exit(0);};
  ws.on('close',done);ws.on('failure',e=>{console.error(e);done();});
}
if(require.main===module)main();
module.exports={decode};
