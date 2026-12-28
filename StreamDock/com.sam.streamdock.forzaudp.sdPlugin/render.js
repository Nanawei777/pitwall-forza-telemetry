'use strict';
const zlib=require('zlib');
const F={
'°':'06090600000000','%':'191a0408040b13','0':'0e11131519110e','1':'040c040404040e','2':'0e11010204081f','3':'1e01010601011e',
'4':'02060a121f0202','5':'1f10101e01011e','6':'0610181e11110e','7':'1f010204080808',
'8':'0e11110e11110e','9':'0e11110f01020c','-':'0000001f000000','/':'01010204081010',
'A':'0e11111f111111','C':'0e11101010110e',':':'00040000040000','.':'00000000000004','B':'1e11111e11111e','D':'1e11111111111e','E':'1f10101e10101f',
'F':'1f10101e101010','G':'0e11101711110f','H':'1111111f111111','I':'0e04040404040e','K':'11121418141211',
'L':'1010101010101f','M':'111b1515111111','N':'11191915131311','O':'0e11111111110e',
'P':'1e11111e101010','R':'1e11111e141211','S':'0f10100e01011e','T':'1f040404040404',
'U':'1111111111110e','W':'11111115151b11','Y':'11110a04040404',' ':'00000000000000'};
const W=112,H=112;
const table=Array.from({length:256},(_,i)=>{for(let n=0;n<8;n++)i=(i>>>1)^((i&1)?0xedb88320:0);return i>>>0;});
function part(name, d) {
  const type=Buffer.from(name), body=Buffer.concat([type,d]);let v=0xffffffff;
  for(const x of body)v=table[(v^x)&255]^(v>>>8);
  const n=Buffer.alloc(4),c=Buffer.alloc(4);n.writeUInt32BE(d.length);c.writeUInt32BE((v^0xffffffff)>>>0);
  return Buffer.concat([n,body,c]);
}
const rgb=h=>[h>>16,(h>>8)&255,h&255];
function draw(metric,value,state,bars=0){
  const data=Buffer.alloc(H*(W*3+1));
  function rect(x,y,w,h,c){
    const [r,g,b]=rgb(c);
    for(let j=Math.max(0,y);j<Math.min(H,y+h);j++)for(let i=Math.max(0,x);i<Math.min(W,x+w);i++){
      const k=j*(W*3+1)+1+i*3;data[k]=r;data[k+1]=g;data[k+2]=b;
    }
  }
  function txt(s,y,scale,c,center=W/2){
    const width=s.length*6*scale-scale,x0=Math.floor(center-width/2);
    for(let n=0;n<s.length;n++){
      const rows=F[s[n]]||F['-'];
      for(let j=0;j<7;j++){
        const b=parseInt(rows.slice(j*2,j*2+2),16);
        for(let i=0;i<5;i++)if(b&(16>>i))rect(x0+(n*6+i)*scale,y+j*scale,scale,scale,c);
      }
    }
  }
  const tyreLabel={tirefl:'FL',tirefr:'FR',tirerl:'RL',tirerr:'RR'}[metric];
  if(tyreLabel){
    const t=state==='live'?value?.c:null,w=state==='live'?value?.wear:null;
    const {tireCold=70,tireWarm=95,tireHot=110}=bars;
    const color=t==null?0x8ca2b6:t<tireCold?0x69b4ff:t<tireWarm?0xffffff:t<tireHot?0xffd253:0xff483f;
    rect(0,0,W,H,0x070c14);rect(5,5,102,102,0x243245);rect(6,6,100,100,0x101925);
    rect(15,11,82,2,color);
    txt(tyreLabel,19,2,color);
    // Broad color rails, separated like tire tread, remain readable at N4 button scale.
    for(let y=38;y<70;y+=8){rect(8,y,3,5,color);rect(101,y,3,5,color);}
    const label=t!=null?String(t)+'°C':'--';
    txt(label,40,3,color);
    const haveWear=Number.isFinite(w), life=haveWear?100-w:null;
    if(state==='port')txt('UDP IN USE',76,1,0xff986c);
    else if(state==='live'){
      txt('LIFE',72,2,haveWear?0xecc178:0x8ca2b6,33);
      txt(haveWear?life+'%':'--',72,2,haveWear?0xecc178:0x8ca2b6,80);
    }
    else txt('NO DATA',76,1,0x8ca2b6);
    if(haveWear){
      rect(15,88,82,6,0x344050);
      rect(15,88,Math.round(82*life/100),6,w<65?0xffb950:w<85?0xff8d49:0xff5147);
    } else {
      for(let x=15;x<97;x+=6)rect(x,90,3,2,0x48556a);
    }
  } else {
  const lap=['currentlap','bestlap','lastlap'].includes(metric);
  const accent={redline:0xffbb65,currentlap:0x56d5ff,bestlap:0xc88aff,lastlap:0x6aefb9,gear:0x50e2ff,speed:0x51edb5,rpm:0xffba53}[metric];
  const label={redline:'REDLINE',currentlap:'CUR LAP',bestlap:'BEST LAP',lastlap:'LAST LAP',gear:'GEAR',speed:'SPEED',rpm:'RPM'}[metric];
  rect(0,0,W,H,0x070d16);rect(5,5,102,102,0x1d2a39);rect(6,6,100,100,0x101926);
  rect(14,12,84,2,state==='live'?accent:0x516477);
  txt(label,20,2,state==='live'?accent:0x99aec0);
  if(state==='port'){txt('UDP',44,4,0xff986c);txt('IN USE',85,2,0xff986c);}
  else if(state!=='live'){txt('--',43,6,0x8ca2b6);txt(state==='pause'?'PAUSED':'NO DATA',85,2,0x8ca2b6);}
  else if(lap){
    if(value===null || !Number.isFinite(value) || value<=0) {
      txt('--',43,6,0x8ca2b6);
      txt('NO LAP',85,2,0x8ca2b6);
    } else {
      const m=Math.floor(value/60000), sec=Math.floor(value/1000)%60;
      const left=String(m)+':'+String(sec).padStart(2,'0'), right='.'+String(value%1000).padStart(3,'0');
      txt(left,40,left.length<=4?4:left.length<=6?3:2,0xf3f8ff);
      txt(right,76,3,accent);
      rect(33,102,46,1,0x34465a);
    }
  }
  else {
    const s=String(value), scale=s.length===1?8:s.length===2?6:s.length===3?5:s.length===4?4:3;
    txt(s,Math.max(36,Math.floor(60-3.5*scale)),scale,0xf3f8ff);
    if(metric==='speed')txt('KM/H',85,2,0xa8bbc9);
    else if(metric==='redline')txt('RPM',85,2,0xa8bbc9);
    else if(metric==='gear')rect(39,94,34,3,accent);
    else for(let i=0;i<10;i++)rect(12+i*9,87,7,10,i<bars?(i>=8?0xff634d:i>=6?0xffba53:0x54e2aa):0x293b4d);
  }
  }
  const hdr=Buffer.alloc(13);hdr.writeUInt32BE(W,0);hdr.writeUInt32BE(H,4);hdr[8]=8;hdr[9]=2;
  return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),part('IHDR',hdr),part('IDAT',zlib.deflateSync(data,{level:3})),part('IEND',Buffer.alloc(0))]);
}
draw.font=F;
module.exports=draw;
