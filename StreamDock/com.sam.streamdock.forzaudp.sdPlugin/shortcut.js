'use strict';
const {spawn}=require('child_process');
const keys={CTRL:17,ALT:18,SHIFT:16,WIN:91,ENTER:13,ESC:27,TAB:9,SPACE:32,UP:38,DOWN:40,
LEFT:37,RIGHT:39,PAGEUP:33,PAGEDOWN:34,HOME:36,END:35,INSERT:45,DELETE:46,BACKSPACE:8,
VOLUMEUP:175,VOLUMEDOWN:174,MUTE:173,PLAYPAUSE:179,NEXTTRACK:176,PREVTRACK:177,
PLUS:187,MINUS:189,COMMA:188,PERIOD:190};
function parse(s) {
  const pieces=String(s).toUpperCase().split('+').map(x=>x.trim());
  if(!pieces.length||pieces.length>5)return null;
  const nums=pieces.map(x=>Object.hasOwn(keys,x)?keys[x]:/^[A-Z0-9]$/.test(x)?x.charCodeAt(0):/^F([1-9]|1[0-9]|2[0-4])$/.test(x)?111+Number(x.slice(1)):0);
  if(nums.some(n=>!n)||new Set(nums).size!==nums.length)return null;
  const mods=[16,17,18,91];
  if(nums.filter(n=>!mods.includes(n)).length!==1 || mods.includes(nums.at(-1)))return null;
  return nums;
}
const helper=String.raw`
$ErrorActionPreference='Stop'
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class N4ForzaKeys {
 [DllImport("user32.dll")] public static extern void keybd_event(byte key, byte scan, uint flags, UIntPtr info);
}
'@
while($null -ne ($line=[Console]::ReadLine())){
 if($line -notmatch '^\d{1,3}(,\d{1,3}){0,4}$'){continue}
 $keys=@($line.Split(',') | ForEach-Object {[int]$_})
 if(@($keys | Where-Object {$_ -lt 1 -or $_ -gt 254}).Count){continue}
 $down=[System.Collections.Generic.List[int]]::new()
 try{
   foreach($k in $keys){
     $ext=if($k -in @(33,34,35,36,37,38,39,40,45,46,91,173,174,175,176,177,179)){1}else{0}
     [N4ForzaKeys]::keybd_event([byte]$k,0,[uint32]$ext,[UIntPtr]::Zero)
     $down.Add($k)
   }
 } finally{
   for($i=$down.Count-1;$i -ge 0;$i--){
     $k=$down[$i]
     $ext=if($k -in @(33,34,35,36,37,38,39,40,45,46,91,173,174,175,176,177,179)){1}else{0}
     [N4ForzaKeys]::keybd_event([byte]$k,0,[uint32]($ext -bor 2),[UIntPtr]::Zero)
   }
 }
}
`;
let child;
function emit(s) {
  const code=parse(s);if(!code||process.platform!=='win32')return false;
  if(!child){
    child=spawn('powershell.exe',['-NoProfile','-NonInteractive','-EncodedCommand',Buffer.from(helper,'utf16le').toString('base64')],
      {windowsHide:true,stdio:['pipe','ignore','ignore']});
    child.on('error',()=>{child=null;});
    child.on('exit',()=>{child=null;});
    child.stdin.on('error',()=>{});
  }
  if(child.stdin.writable)child.stdin.write(code.join(',')+'\n');
  return true;
}
function stop(){if(child?.stdin.writable)child.stdin.end();}
module.exports={parse,emit,stop};
