// Small RFC 6455 client for a Stream Dock child process, localhost only.
'use strict';
const http = require('http');
const crypto = require('crypto');
const {EventEmitter} = require('events');

function connect(port) {
  const events = new EventEmitter();
  let socket, data = Buffer.alloc(0), parts = [], pendingSize = 0, kind = 0;
  const key = crypto.randomBytes(16).toString('base64');
  function sendFrame(op, b) {
    if (!socket || socket.destroyed) return;
    const header = Buffer.alloc(b.length < 126 ? 2 : 4);
    header[0] = 128 | op;
    if (b.length < 126) header[1] = 128 | b.length;
    else { header[1] = 254; header.writeUInt16BE(b.length, 2); }
    const mask = crypto.randomBytes(4), out = Buffer.alloc(b.length);
    for (let i=0;i<b.length;i++) out[i] = b[i]^mask[i%4];
    socket.write(Buffer.concat([header, mask, out]));
  }
  events.send = value => sendFrame(1, Buffer.from(JSON.stringify(value)));
  function feed(chunk) {
    data = Buffer.concat([data,chunk]);
    while (data.length >= 2) {
      const a=data[0], b=data[1], op=a&15;
      let n=b&127, h=2;
      if ((a&112) || (b&128)) return socket.destroy();
      if (n===126) { if(data.length<4)return; n=data.readUInt16BE(2); h=4; }
      if (n===127) { if(data.length<10)return; if(data.readUInt32BE(2))return socket.destroy(); n=data.readUInt32BE(6); h=10; }
      if(n>1048576 || (op>=8 && (!(a&128) || n>125))) return socket.destroy();
      if (data.length<h+n)return;
      const p=data.subarray(h,h+n); data=data.subarray(h+n);
      if(op===8){sendFrame(8,p);return socket.end();}
      if(op===9){sendFrame(10,p);continue;}
      if(op===10)continue;
      if(op===1 || op===2){if(kind)return socket.destroy();kind=op;parts=[];pendingSize=0;}
      else if(op!==0 || !kind)return socket.destroy();
      pendingSize += n;
      if(pendingSize>1048576)return socket.destroy();
      parts.push(p);
      if(a&128) {
        const text=kind===1?Buffer.concat(parts).toString('utf8'):null;
        parts=[];pendingSize=0;kind=0;
        if(text!==null)events.emit('message',text);
      }
    }
  }
  const req=http.request({host:'127.0.0.1',port,path:'/',headers:{
    Connection:'Upgrade',Upgrade:'websocket','Sec-WebSocket-Key':key,'Sec-WebSocket-Version':'13'
  }});
  req.on('upgrade',(res,s,head)=>{
    const expected=crypto.createHash('sha1').update(key+'258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64');
    if(res.statusCode!==101 || res.headers['sec-websocket-accept']!==expected){
      s.destroy();events.emit('failure','WebSocket handshake rejected');return;
    }
    socket=s; socket.setTimeout(0);
    socket.on('error',e=>events.emit('failure',e.message));
    socket.on('close',()=>events.emit('close'));
    socket.on('data',feed);
    events.emit('open');
    if(head.length)feed(head);
  });
  req.on('response',res=>{res.resume();events.emit('failure','Stream Dock did not accept WebSocket');});
  req.on('error',e=>events.emit('failure',e.message));
  req.setTimeout(5000,()=>req.destroy());
  req.end();
  return events;
}
module.exports=connect;
