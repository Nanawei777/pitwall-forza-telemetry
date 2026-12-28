'use strict';
const z=require('zlib'), font=require('./render').font;
const table=Array.from({length:256},(_,x)=>{for(let i=0;i<8;i++)x=(x>>>1)^((x&1)?0xedb88320:0);return x>>>0;});
function chunk(name,d){
  const b=Buffer.concat([Buffer.from(name),d]), n=Buffer.alloc(4), c=Buffer.alloc(4);
  let v=0xffffffff;for(const x of b)v=table[(v^x)&255]^(v>>>8);
  n.writeUInt32BE(d.length);c.writeUInt32BE((v^0xffffffff)>>>0);return Buffer.concat([n,b,c]);
}
function stateFor(rpm,limit,pct=95){
  if(!(limit>0))return {count:0,shift:false};
  const progress=(rpm/limit-.35)/(pct/100-.35);
  return {count:Math.max(0,Math.min(20,Math.floor(progress*20+1e-9))),shift:rpm>=limit};
}
// A stale frame holds the normal colour bar, never a flashing warning.
function phase(state,now,lastDrive){
  if(!state.shift||now-lastDrive>=300)return {count:state.count,shift:false};
  return Math.floor((now-state.since)/125)%2===0?{count:20,shift:true}:{count:0,shift:false};
}
function draw(w,h,zone,count,shift,state,brightness=100,overlay=null){
  const full=zone===-1,total=full?20:5,start=full?0:zone*5;
  const rows=Buffer.alloc(h*(1+w*3));
  function rect(x,y,ww,hh,c){
    for(let j=Math.max(0,y);j<Math.min(h,y+hh);j++)for(let i=Math.max(0,x);i<Math.min(w,x+ww);i++){
      let p=j*(1+w*3)+1+i*3;rows[p]=c>>16;rows[p+1]=c>>8;rows[p+2]=c;
    }
  }
  rect(0,0,w,h,0x06080d);
  const inset=Math.max(2,Math.round(w/(total*16))), top=Math.round(h*.20), bottom=Math.round(h*.80), thick=Math.max(1,Math.round(h*.038));
  rect(0,Math.round(h*.11),w,thick,state==='port'?0x9d5124:0x192334);
  rect(0,Math.round(h*.88),w,thick,shift&&state==='live'?0xff382c:0x192334);
  for(let i=0;i<total;i++){
    const idx=start+i,lo=Math.floor(i*w/total)+inset,hi=Math.floor((i+1)*w/total)-inset;
    let color=0x1e2737, core=0x283349;
    if(state==='live' && idx<count){
      color=shift?0xff2828:idx<10?0x159e64:idx<16?0xc98416:0xdb493b;
      core=shift?0xffae8e:idx<10?0x77ffc1:idx<16?0xffd377:0xff9d8e;
      if(brightness!==100){
        const scale=c=>[16,8,0].reduce((n,z)=>n|(Math.round(((c>>z)&255)*brightness/100)<<z),0);
        color=scale(color);core=scale(core);
      }
    }
    if(state==='port'&&idx%2===0){color=0x6f351e;core=0x8c502c;}
    const width=Math.max(1,hi-lo), row=Math.max(1,bottom-top);
    rect(lo,top,width,row,color);
    rect(lo+1,top+1,Math.max(1,width-2),Math.max(1,Math.round(h*.075)),core);
  }
  if(overlay!==null){
    rect(0,0,w,h,0x0c1422);
    const automatic=String(overlay).startsWith('AUTO ');
    const value=automatic?String(overlay).slice(5):String(overlay);
    function text(t,y,scale,c){
      const x=Math.max(0,Math.floor((w-(t.length*6-1)*scale)/2));
      for(let i=0;i<t.length;i++){
        const rows=font[t[i]]||font[' '];
        for(let j=0;j<7;j++){
          const bits=parseInt(rows.slice(j*2,j*2+2),16);
          for(let k=0;k<5;k++)if(bits&(16>>k))rect(x+(i*6+k)*scale,y+j*scale,scale,scale,c);
        }
      }
    }
    const accent=0xffb75f, line=Math.max(1,Math.round(h*.04));
    rect(0,0,w,line,accent);rect(0,h-line,w,line,accent);
    const big=Math.max(1,Math.min(Math.floor((w-4)/(value.length*6)),Math.floor(h*.64/7),11));
    const small=Math.max(1,Math.min(Math.floor((w-4)/18),Math.floor(h*.21/7),3));
    const stacked=7*(big+small)+3<=h-2*line;
    const y=Math.max(line,Math.floor((h-7*big-(stacked?7*small+3:0))/2));
    text(value,y,big,0xf6fbff);
    if(stacked)text(automatic?'AUTO':value==='AUTO'?'N4':'RPM',y+7*big+3,small,accent);
  }
  const head=Buffer.alloc(13);head.writeUInt32BE(w,0);head.writeUInt32BE(h,4);head[8]=8;head[9]=2;
  return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',head),chunk('IDAT',z.deflateSync(rows,{level:2})),chunk('IEND',Buffer.alloc(0))]);
}
module.exports={draw,stateFor,phase};
