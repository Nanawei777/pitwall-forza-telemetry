'use strict';
const RAW_PORT=24010, PASS_PORT=24000, FORZA_PORT=8000, HORIZON_PORT=20066, STEP=100;
function num(v,lo,hi,d) {
  const n=Number(v);
  return Number.isFinite(n)?Math.min(hi,Math.max(lo,Math.round(n))):d;
}
function port(v,fallback) {
  const n=Number(v);
  return Number.isInteger(n)&&n>=1&&n<=65535?n:fallback;
}
function tireBands(input){
  const v=['tireCold','tireWarm','tireHot'].map(k=>Number(input?.[k]));
  const valid=v.every(x=>Number.isInteger(x)&&x>=0&&x<=220)&&v[0]<v[1]&&v[1]<v[2];
  const [tireCold,tireWarm,tireHot]=valid?v:[70,95,110];
  return {tireCold,tireWarm,tireHot};
}
function config(input) {
  if(+input?.pithouse===100)input={...input,pithouse:95};
  return {...require('./games').options(input),...tireBands(input),passPort:port(input?.passPort,PASS_PORT),rawPort:port(input?.rawPort,RAW_PORT),forwardPort:port(input?.forwardPort,FORZA_PORT),horizonPort:port(input?.horizonPort,HORIZON_PORT),bridge:input?.bridge===true, redline:Number(input?.redline)>0?num(input.redline,1000,22000,0):0,
    pithouse:num(input?.pithouse??95,50,99,95), brightness:num(input?.brightness??100,15,100,100)};
}
function receivePort(c){return c.bridge?c.rawPort:c.passPort;}
function loop(c){return c.bridge&&(c.rawPort===c.forwardPort||c.rawPort===c.horizonPort);}
// Horizon 6 adds 12 bytes before Position X. Its official 324-byte
// packet includes one trailing byte after the documented fields.
const MOTORSPORT=Object.freeze({id:'fm',dashShift:0});
const HORIZON6=Object.freeze({id:'fh6',dashShift:12});
function format(b){return b.length===324?HORIZON6:(b.length===331||b.length===311)?MOTORSPORT:null;}
function mozaPort(c,b){return format(b)?.id==='fh6'?c.horizonPort:c.forwardPort;}
function toMoza(b,c) {
  if(!format(b))return null;
  if(!c.redline||b.readInt32LE(0)!==1)return b;
  const n=Buffer.from(b);
  n.writeFloatLE(c.redline,8);
  return n;
}
function ticks(p){
  if(Number.isFinite(p?.ticks))return num(p.ticks,-20,20,0);
  const d=String(p?.direction??'').toLowerCase();
  return ['left','ccw','counterclockwise','-1'].includes(d)?-1:['right','cw','clockwise','1'].includes(d)?1:0;
}
function setting(s,metric){
  const turn=['off','redline','brightness','hotkey'].includes(s?.turn)?s.turn:
    (metric==='shift1'||metric==='redline'?'redline':'off');
  const press=['off','auto','hotkey'].includes(s?.press)?s.press:'off';
  return {turn,press,step:[50,100,200,500].includes(Number(s?.step))?Number(s.step):STEP,
    ccw:String(s?.ccw??'').slice(0,36),cw:String(s?.cw??'').slice(0,36),click:String(s?.click??'').slice(0,36)};
}
module.exports={RAW_PORT,PASS_PORT,FORZA_PORT,config,receivePort,loop,format,mozaPort,toMoza,ticks,setting,num};
