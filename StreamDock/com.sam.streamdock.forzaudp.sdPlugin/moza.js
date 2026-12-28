'use strict';
// Layout from Pit House 1.4.3.10 / GameConfigs/BeamNG_drive/pithouseextras.lua.
// The extended frame and OutGauge have different wire formats. Neither uses Pitwall Dash.
const size=1228,flag=880,max=784;
const isExtra=b=>b.length===size&&b.toString('latin1',0,6)==='magic\0'&&b.readInt32LE(1208)===128;
function gameLimit(raw){
 const n=isExtra(raw)?raw.readFloatLE(max):0;
 return n>=1000&&n<=30000?n:0;
}
function fromExtra(raw,base){
 if(!isExtra(raw))return null;
 const f=o=>raw.readFloatLE(o);
 const rpm=f(804),limit=gameLimit(raw);
 const b=base(7,rpm,limit,raw.readInt32LE(788),
              f(800),f(900),f(904),f(908),f(820));
 if(!b)return null;
 b.writeInt32LE(70000001,212);b.writeInt32LE(-7,327);
 b[306]=f(912)>.5?255:0;
 // Keep the raw hint separate. It cannot establish a numerical redline.
 if(!limit)b[309]=raw.readInt32LE(flag)===1?2:1;
 return b;
}
// KS Pro's 18 LED steps, mapped to the N4's 20 segments. Preserve the last light exactly.
const steps=[72,73,74,75,77,79,81,82,84,85,87,89,90,91,92,93,94,95];
function lights(rpm,limit,pct=95){
 const goal=limit*pct/100;
 if(!(goal>0))return {count:0,shift:false};
 let lit=0;
 while(lit<steps.length&&rpm*95>=goal*steps[lit])lit++;
 return {count:Math.round(lit*20/steps.length),shift:rpm>=limit};
}
module.exports={isExtra,gameLimit,fromExtra,lights};
