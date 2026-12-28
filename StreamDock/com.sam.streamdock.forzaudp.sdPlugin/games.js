'use strict';
const {spawn}=require('child_process'),path=require('path'),udp=require('dgram'),net=require('net');
const FRAME=4132, host='127.0.0.1';
const moza=require('./moza');
const range=(v,a,b,otherwise=NaN)=>Number.isFinite(v)&&v>=a&&v<=b?v:otherwise;
const clamp=(v,min,max)=>Math.min(max,Math.max(min,Number.isFinite(v)?v:0));
const pedal=v=>Math.round(clamp(v,0,1)*255);
const id=s=>{let h=2166136261;for(const c of s)h=Math.imul(h^c.charCodeAt(0),16777619);return (h>>>0)%9999999+1};
const label=(b,o)=>b.toString('ascii',o,o+33).split('\0')[0].replace(/[^a-zA-Z0-9_. -]/g,'').trim();
function privateIP(ip){
 if(!net.isIPv4(ip))return false;
 const [a,b]=ip.split('.').map(Number);
 return ip===host||a===10||a===192&&b===168||a===172&&b>=16&&b<=31;
}
function options(x={}){
 x=x||{};
 const integer=(k,d,min=1,max=65535)=>Number.isInteger(+x[k])&&+x[k]>=min&&+x[k]<=max?+x[k]:d;
 return {source:['auto','forza','beam','evo'].includes(x.source)?x.source:'auto',
  beamPort:integer('beamPort',4451),beamMax:integer('beamMax',8000,1000,30000),
  routingVersion:3,beamPct:integer('beamPct',95,50,99),
  beamLine:integer('beamLine',0,1000,22000),evoLine:integer('evoLine',0,1000,22000),
  phoneIP:privateIP(x.phoneIP)?x.phoneIP:'',phonePort:integer('phonePort',5300),syncLine:x.syncLine!==false};
}
const key=game=>game==='beam'?'beamLine':game==='evo'?'evoLine':'redline';
// The redline is always the full RPM. An earlier upshift request is not a rev limit.
function target(s,d){return s[key(d.game)]||(d.gameLimit??d.engineMax)||0}
function lastPercent(s,d){return d.game==='beam'?s.beamPct:d.game==='evo'?95:s.pithouse}
function base(game,rpm,max,gear,speed,gas,brake,clutch,fuel) {
 if(![rpm,speed,gear].every(Number.isFinite)||rpm<0||rpm>30000||Math.abs(speed)>277.77||gear<0||gear>11)return null;
 const b=Buffer.alloc(331);
 b.writeInt32LE(1);b.writeUInt32LE(Date.now()>>>0,4);
 b.writeFloatLE(max,8);b.writeFloatLE(rpm,16);b.writeFloatLE(Math.abs(speed),244);
 b[303]=pedal(gas);b[304]=pedal(brake);b[305]=pedal(clutch);b[307]=gear===0?0:gear===1?11:gear-1;
 b.writeFloatLE(range(fuel,0,1),276);
 // Tagged private Dash extension, only sent to Pitwall. Unavailable measurements remain missing.
 b.write('PN4',224,'ascii');b[227]=game;
 for(const o of [20,28,68,72,76,80,180,184,188,192,248,252,256,260,264,268,311,315,319,323])b.writeFloatLE(NaN,o);
 b.writeInt32LE(-1,216);b.writeInt32LE(-1,220);b.writeFloatLE(process.uptime(),296);
 return b;
}
function beam(buf,s){
 if(moza.isExtra(buf))return moza.fromExtra(buf,base);
 if(![92,96].includes(buf.length)||buf.toString('latin1',4,8)!=='beam')return null;
 const f=o=>buf.readFloatLE(o);
 const b=base(7,f(16),s.beamMax,buf[10],f(12),f(48),f(52),f(56),f(28));
 if(!b)return null;
 if(buf.readUInt32LE(40)&1)b[309]=(buf.readUInt32LE(44)&1)?2:1;
 b.writeInt32LE(70000001,212);b.writeInt32LE(-7,327);b[306]=(buf.readUInt32LE(44)&4)?255:0;
 return b;
}
function evo(raw){
 if(raw.length!==FRAME)return null;
 const p=o=>raw.readFloatLE(o),g=o=>raw.readFloatLE(800+o),i=o=>raw.readInt32LE(800+o);
 if(i(4)!==2)return null; // live only
 const rpm=raw.readInt32LE(20),ratio=g(72);
 let max=range(raw.readInt32LE(588),1000,30000,0);
 if(!max&&ratio>.05&&ratio<=1.1)max=range(Math.round(rpm/ratio),1000,30000,0);
 const b=base(8,rpm,max,raw.readInt32LE(16),p(28)/3.6,p(4),p(8),p(364),g(200));
 if(!b)return null;
 // EVO exports a shift request and a rev-limiter flag, not a static shift RPM.
 b[309]=raw[843]===1||raw[842]===1||(max>0&&rpm>=max)?2:1;
 const model=label(raw,800+3086),name=label(raw,3924+136),layout=label(raw,3924+169);
 const track=[name,layout].filter(Boolean).join(' / ');
 b.writeInt32LE(80000000+id(model||'unknown'),212);b.writeInt32LE(-80000000-id(track||'unknown'),327);
 b.write(model,32,33,'ascii');b.write(track,132,48,'ascii');
 b.writeFloatLE(range(p(44),-25,25)*9.80665,20);b.writeFloatLE(range(p(52),-25,25)*9.80665,28);
 b.writeInt8(Math.round(clamp(g(92),-1,1)*127),308);
 b.writeFloatLE(range(i(216),-500,10000)*745.699872,248);b.writeFloatLE(range(g(212),-10000,20000),252);
 for(let j=0;j<4;j++)b.writeFloatLE(range(p(152+j*4),-50,270)*1.8+32,256+j*4);
 // Mean contact patch centre gives a player-only trajectory even in multiplayer.
 for(let axis=0;axis<3;axis++){
  let sum=0;for(let j=0;j<4;j++)sum+=range(p(420+j*12+axis*4),-1e6,1e6,0);
  b.writeFloatLE(sum/4,232+axis*4);
 }
 b.writeFloatLE(range(g(160),0,100000,0)*1000,280);
 for(const [src,dst] of [[188,292],[2396,288],[2400,284]])b.writeFloatLE(range(i(src),1,35999999,0)/1000,dst);
 b.writeUInt16LE(range(i(2384),0,65534,0),300);b[302]=range(i(2388),1,255,0);
 return b;
}
function create(receive){
 let cfg={},input=null,child=null,output=null,next=0,beamRetry=0,running=false;
 const state={beam:'',evo:'',phone:''};
 let lastExtra=0,ogSource=0,ogTime=0,extraSource=0;
 function sync(s,enabled){
  if(input&&(!enabled||s.beamPort!==cfg.beamPort||!['auto','beam'].includes(s.source))){
   input.close();input=null;state.beam='';extraSource=lastExtra=0;ogSource=ogTime=0;
  }
  if(child&&(!enabled||!['auto','evo'].includes(s.source))){
   const old=child;child=null;old.kill();state.evo='';
  }
  if(output&&(!enabled||!s.phoneIP)){output.close();output=null;state.phone=''}
  if(cfg.beamPort!==s.beamPort)beamRetry=0;
  cfg=s;running=enabled;
  if(!enabled)return;
  if(!input&&['auto','beam'].includes(s.source)&&Date.now()>=beamRetry){
   const socket=input=udp.createSocket('udp4');
   socket.on('error',e=>{if(input!==socket)return;state.beam='BeamNG '+s.beamPort+' '+e.code;beamRetry=Date.now()+5000;input=null;socket.close()});
   socket.on('message',(buf,origin)=>{
    if(socket!==input)return;
    const extra=moza.isExtra(buf);
    // Keep a single sender per format. Reloading a car can change its UDP source port.
    const now=Date.now();
    if(extra){
     if(extraSource&&extraSource!==origin.port&&now-lastExtra<350)return;
    }else if(now-lastExtra<900||ogSource&&origin.port!==ogSource&&now-ogTime<900)return;
    if(!extra&&cfg.beamPort===4451){state.beam='4451 收到 '+buf.length+' B，等待 1228 B 扩展包';return}
    const packet=beam(buf,cfg);
    if(packet){
     if(extra){extraSource=origin.port;lastExtra=now}
     else {ogSource=origin.port;ogTime=now}
     state.beam='BeamNG 接收 '+cfg.beamPort;
     receive(packet,'beam',buf);
    }
   });
   socket.bind(s.beamPort,host,()=>{state.beam='BeamNG 接收 '+s.beamPort});
  }
  if(!child&&['auto','evo'].includes(s.source)&&Date.now()>=next){
   let rest=Buffer.alloc(0);
   const proc=child=spawn(path.join(__dirname,'EvoReader.exe'),[],{windowsHide:true,stdio:['pipe','pipe','pipe']});
   state.evo='等待 EVO';
   proc.on('error',e=>{state.evo='EVO '+e.code});
   proc.stdin.on('error',()=>{});
   proc.on('close',()=>{if(child===proc){child=null;next=Date.now()+5000;state.evo='EVO 读取器已停止，稍后重试'}});
   proc.stderr.on('data',e=>{state.evo='EVO '+String(e).trim()});
   proc.stdout.on('data',data=>{
    if(proc!==child)return;
    rest=Buffer.concat([rest,data]);
    while(rest.length>=FRAME){
     const packet=evo(rest.subarray(0,FRAME));
     state.evo=packet?'EVO 已连接':'EVO 状态 '+rest.readInt32LE(804);
     rest=rest.subarray(FRAME);
     if(packet)receive(packet,'evo');
    }
   });
  }
 }
 function send(b,d){
  if(!cfg.phoneIP||!running||cfg.phoneIP===host&&[4450,cfg.beamPort].includes(cfg.phonePort))return;
  if(!output){
   output=udp.createSocket('udp4');
   output.on('error',e=>{state.phone='手机 '+e.code});
  }
  if(!d.gameLimit)b.writeFloatLE(0,8);
  b.writeInt32LE(cfg.syncLine?Math.ceil(target(cfg,d)):0,228);
  b[309]=0;
  output.send(b,cfg.phonePort,cfg.phoneIP,e=>{state.phone=e?'手机 '+e.code:'已发往 '+cfg.phoneIP+':'+cfg.phonePort});
 }
 const timer=setInterval(()=>{if(running)sync(cfg,true)},2000);
 return {sync,send,state,stop(){clearInterval(timer);sync(cfg,false)}};
}
module.exports={beam,evo,options,key,target,lastPercent,privateIP,create};
