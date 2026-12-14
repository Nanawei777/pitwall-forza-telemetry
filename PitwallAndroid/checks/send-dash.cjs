// Test only. Sends synthetic frames to a local emulator UDP redirect.
// adb -s emulator-5592 emu redir add udp:15300:5300
const dgram = require("node:dgram"), fs = require("node:fs");
const file = process.argv[4] ? fs.openSync(process.argv[4],'w') : null;
const sock = dgram.createSocket("udp4");
const sleep = ms => file ? Promise.resolve() : new Promise(resolve=>setTimeout(resolve,ms));
const cli = process.argv[2] || 'laps';
const layouts = JSON.parse(fs.readFileSync('Pitwall-73-layouts.json','utf8')).layouts;
const route = layouts.find(x=>x.id===0).base.sections.filter(Boolean).map(([a,b,c,d])=>[(a+c)/2,(b+d)/2]);
let arc = [0];
for(let i=1; i<=route.length; i++){
    const [x,z]=route[i%route.length], [a,b]=route[i-1];
    arc.push(arc[i-1]+Math.hypot(x-a,z-b));
}
function packet(lap, sec, duration, last, race, partial=false) {
    const u=sec/duration, v=u*2*Math.PI, dist=u*arc.at(-1);
    let k=1; while (arc[k] < dist && k < route.length) ++k;
    let f=(dist-arc[k-1])/(arc[k]-arc[k-1]||1);
    const pos=j=>route[k-1][j]*(1-f)+route[k%route.length][j]*f;
    const t=4*v+(lap%2)*.28;
    const speed=44+14*Math.sin(t), steer=Math.sin(t*2), turn=Math.cos(t);
    const data=Buffer.alloc(331);
    const F=(at,n)=>data.writeFloatLE(n,at), I=(at,n)=>data.writeInt32LE(n,at);
    I(0,1); I(4, Math.round(race*1000)); F(8,8900); F(16,6400+1700*turn);
    F(20,12*steer); F(28,9*turn); I(212,3781); I(327,0);
    F(232,pos(0)+Math.sin(v)*lap); F(240,pos(1)); F(244,speed);
    F(248,260000); F(252,425); F(276,.65); F(280,dist+lap*arc.at(-1));
    F(284,last); F(288,last); F(292,sec); F(296,race);
    data.writeUInt16LE(lap,300); data[302]=3;
    data[303]=turn>.1?Math.round(255*turn):0; data[304]=turn<-.4?Math.round(-210*turn):0;
    data[307]=speed>48?5:4; data.writeInt8(Math.round(steer*91),308);
    for(let i=0;i<4;i++){
        F(256+i*4,183+10*i); F(311+i*4,.02*i); F(68+i*4,.4+.28*steer);
        F(180+i*4,.62+.45*steer); I(116+i*4,i===1 && steer<-.92?1:0);
    }
    return partial?data.subarray(0,311):data;
}
async function emit(b){if(file){const n=Buffer.alloc(2);n.writeUInt16BE(b.length);fs.writeSync(file,n);fs.writeSync(file,b);return;}await new Promise((resolve,reject)=>sock.send(b,15300,'127.0.0.1',e=>e?reject(e):resolve()));}
(async()=>{
    const laps = [81.6,79.8,80.5];
    if(cli==='laps'){
        let base=0;
        for(let i=0;i<laps.length;i++){
            for(let tick=0;tick<Math.round(laps[i]*20);tick++){
                const s=tick/20;
                await emit(packet(i,s,laps[i],laps[i-1]||0,base+s));
                await sleep(3);
            }
            base+=laps[i];
        }
        const result=Buffer.alloc(331);
        result.writeFloatLE(laps.at(-1),288);
        for(let i=0;i<6;i++){await emit(result); await sleep(50);}
    } else if (cli==='pause') {
        for(let i=0;i<50;i++){await emit(Buffer.alloc(331)); await sleep(50);}
    } else {
        for(let i=0;i<Number(process.argv[3]||300);i++){
            const b=packet(0,(i/20)%80,80,0,i/20,cli==='legacy');
            if(cli==='slip') b.writeFloatLE(-1.3,192);
            await emit(b); await sleep(50);
        }
    }
    console.log('Sent synthetic '+cli);
})().finally(()=>{if(file) fs.closeSync(file);sock.close();});
