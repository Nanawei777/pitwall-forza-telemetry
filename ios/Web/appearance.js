'use strict';
// The legacy preset key is kept for older layouts. Overrides are optional per channel.
const validHex=s=>typeof s==='string'&&/^#[0-9a-f]{6}$/i.test(s);
function resolvePair(choice,parent){
 if(typeof choice==='string')return palettes[choice]?[white,palettes[choice][1]]:parent;
 return ['primary','accent'].map((k,i)=>choice&&validHex(choice[k])?choice[k]:parent[i])
}
function applicationColors(config=book){
 return resolvePair(config.colors,resolvePair(config.theme,[white,palettes.GREEN[1]]))
}
function paintColors(d,override){
 return resolvePair(override,resolvePair(d,applicationColors()))
}
function brightness(hex){
 const rgb=hex.slice(1).match(/../g).map(x=>parseInt(x,16)/255).map(v=>v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));
 return .2126*rgb[0]+.7152*rgb[1]+.0722*rgb[2]
}
function readable(hex){
 return brightness(hex)>.32?hex:'#'+hex.slice(1).match(/../g).map(x=>Math.round(158+parseInt(x,16)*.38).toString(16)).join('')
}
function paintUI(){
 const [main,accent]=applicationColors(),style=document.documentElement.style;
 style.setProperty('--ink',readable(main));
 style.setProperty('--lime',accent);
 style.setProperty('--signal',readable(accent));
 style.setProperty('--on-color',brightness(accent)>.185?'#080d14':'#fff')
}
function pairChoice(colors){return {primary:colors[0],accent:colors[1]}}
function recentPair(config,colors){
 const list=config.recentPairs||[];
 config.recentPairs=[colors,...list.filter(c=>c.join()!==colors.join())].slice(0,6)
}
function colorButton(title,color,callback){
 return btn(title+'  '+color.toUpperCase(),callback,'color-btn').replace('<button ','<button style="--paint:'+color+'" ')
}
function pairControls(colors,pick){
 return '<div class="row equal">'+['主色','强调色'].map((label,i)=>colorButton(label,colors[i],()=>pick(i,label))).join('')+'</div>'
}
function presetsPanel(current,change,follow=''){
 const presets=Object.keys(palettes);
 let s='<div class="palette-grid">';
 if(follow)s+=btn(follow,()=>change(''),!current?'on':'');
 for(const k of presets)s+=btn(palettes[k][0],()=>change(k),current===k?'on':'').replace('<button ','<button style="--dot:'+palettes[k][1]+'" ');
 s+='</div>';
 return s+recentPanel(change)
}
function recentPanel(change){
 let s='';
 const recent=active().recentPairs||[];
 if(recent.length){
  s+='<small>最近使用的组合</small><div class="recent">'+recent.map((pair,i)=>btn('组合 '+(i+1),()=>change(pairChoice(pair))).replace('<button ','<button style="--first:'+pair[0]+';--second:'+pair[1]+'" ')).join('')+'</div>'
 }
 return s
}
function textureSkin(skin){return ['CARBON','SMOKE','CERAMIC'].includes(skin)}
function textureVeil(amount){
 const level=finite(amount)?clamp(amount,0,100):80;
 return 'rgba(4,8,14,'+((100-level)/100)+')'
}
function textureSlider(skin,amount,inherit=false){
 if(!textureSkin(skin))return '';
 return '<label class="row texture">纹理强度<input id="texture" class="grow slider" type="range" min="0" max="100" value="'+(finite(amount)?amount:80)+'"><output></output></label>'+
 (inherit?'<button class="quiet" id="inheritTexture">跟随方案强度</button>':'')
}
function tintPreview(value,change,reset){
 const range=$('#texture'),sample=$('.sheet .preview,.sheet .wheel-sample');
 if(!range)return;
 function update(n){
  n=finite(n)?n:80;
  sample.style.setProperty('--veil',textureVeil(n));
  range.value=n;range.nextSibling.value=n+'%'
 }
 range.oninput=()=>{change(+range.value);update(+range.value)};
 if(reset)$('#inheritTexture').onclick=()=>update(reset());
 update(value)
}
function materialChoices(current,choose,follow=false){
 const items=follow?{'':'跟随默认',...skins}:skins;
 return '<div class="finish-grid">'+Object.keys(items).map(k=>btn(items[k],()=>choose(k),'finish'+(k===current?' selected':'')).replace('</button>','<i aria-hidden="true" class="sample '+(k||design().skin)+'"></i></button>')).join('')+'</div>'
}
function pairPreview(colors,skin){
 return '<div class="swatch-stage"><div class="sample preview '+skin+'"><strong style="color:'+colors[0]+'">248</strong><b style="color:'+colors[1]+'">5</b><span>KM/H　•　示例</span></div></div>'
}
function appPalette(){
 let selected=book.colors?clone(book.colors):book.theme;
 function draw(){
  const colors=resolvePair(selected,applicationColors());
  const pick=(i,label)=>colorPicker('应用'+label,colors[i],value=>{
   colors[i]=value;selected=pairChoice(colors);draw()
  },draw);
  let s=pairPreview(colors,'FLAT')+pairControls(colors,pick);
  s+='<p>主色用于标题和主要读数，强调色用于选中项和重点读数。单独设置过的方案和模块保留原配色。</p>';
  s+='<h3>快速搭配</h3>'+presetsPanel(selected,k=>{selected=k;draw()});
  dialog('应用配色',s,btn('取消',closeDialog)+btn('保存配色',()=>{
   const next=clone(book);
   if(typeof selected==='string'){next.theme=selected;delete next.colors}
   else{next.colors=selected;recentPair(next,colors)}
   if(save(next)){book=next;render()}
  },'primary'))
 }
 draw()
}
function surface(bg){
 if(!bg)return '';
 if(bg.mode==='solid')return bg.a;
 if(bg.mode==='gradient')return 'linear-gradient(135deg,'+bg.a+','+bg.b+')';
 if(bg.mode==='image'&&bg.id){
  const shade='rgba(0,0,0,'+bg.shade/100+')';
  return 'linear-gradient('+shade+','+shade+'),url("'+Pit.image("background",bg.id)+'") center / cover no-repeat #101823'
 }
 return ''
}
function colorPicker(title,start,done,back){
 let rgb=[1,3,5].map(n=>parseInt(start.slice(n,n+2),16));
 const code=()=>'#'+rgb.map(x=>x.toString(16).padStart(2,'0')).join('').toUpperCase();
 let body='<div class="row"><div id="swatch" class="grow"></div><input id="hex" aria-label="十六进制颜色" maxlength="7" spellcheck="false"></div>';
 body+='<div id="sv" aria-label="饱和度与明度"><i></i></div><label class="row">色相<input class="grow" type="range" min="0" max="359" id="hue"></label>';
 body+=['红','绿','蓝'].map((s,i)=>'<label class="row">'+s+'<input class="rgb grow" type="range" min="0" max="255"><output></output></label>').join('');
 const palette=['#FFFFFF','#101322','#C5FF42','#FF9E26','#FF324D','#00DAFA','#9770FF','#FF74BB'];
 body+='<div class="swatches">'+palette.map(hex=>btn(hex,()=>set(hex))).join('')+'</div>';
 dialog(title,body,btn('返回',back)+btn('使用颜色',()=>{
  if(!set($('#hex').value))return note('请输入六位十六进制颜色，如 #1AFFC2');
  done(code())
 },'primary'),back);
 const hex=$('#hex'),sliders=$$('.rgb');
 const sv=$('#sv'),hue=$('#hue');
 let h=0,s=0,v=0;
 function sync(input,fromPlane=false){
  if(!fromPlane){
   const [r,g,b]=rgb,hi=Math.max(...rgb),lo=Math.min(...rgb),diff=hi-lo;
   v=hi/255;s=hi?diff/hi:0;
   if(diff)h=(360+60*(r===hi?(g-b)/diff:g===hi?2+(b-r)/diff:4+(r-g)/diff))%360
  }
  hue.value=Math.round(h);sv.style.backgroundColor='hsl('+h+',100%,50%)';
  sv.firstChild.style.left=s*100+'%';sv.firstChild.style.top=(1-v)*100+'%';
  $('#swatch').style.background=code();
  sliders.forEach((s,i)=>{s.value=rgb[i];s.nextSibling.value=rgb[i]});
  if(!input)hex.value=code()
 }
 function applyHSV(){
  rgb=[5,3,1].map(n=>{let k=(n+h/60)%6;return Math.round(255*v*(1-s*Math.max(0,Math.min(k,4-k,1))))});
  sync(false,true)
 }
 hue.oninput=()=>{h=+hue.value;applyHSV()};
 function point(e){
  const r=sv.getBoundingClientRect();
  s=clamp((e.clientX-r.left)/r.width,0,1);v=clamp(1-(e.clientY-r.top)/r.height,0,1);applyHSV()
 }
 sv.onpointerdown=e=>{if(e.isPrimary){sv.setPointerCapture(e.pointerId);point(e)}};
 sv.onpointermove=e=>{if(sv.hasPointerCapture(e.pointerId))point(e)};
 function set(s,input=false){
  if(!/^#?[a-f0-9]{6}$/i.test(s))return false;
  rgb=s.replace('#','').match(/../g).map(x=>parseInt(x,16));sync(input);return true
 }
 $$('.swatches button').forEach((el,i)=>{el.style.background=palette[i];el.setAttribute('aria-label',palette[i])});
 sliders.forEach((s,i)=>s.oninput=()=>{rgb[i]=+s.value;sync()});
 hex.oninput=()=>set(hex.value,true);sync()
}
let pendingImage=null;
function backgroundReady(id){
 if(pendingImage&&pendingImage.id===id&&draft===pendingImage.draft&&!modal.hidden)pendingImage.accept(id);
 pendingImage=null
}
function appearance(){
 const d=design(),temp=clone(d),bg=temp.background||{mode:'auto',a:'#08101C',b:'#274565',shade:40};
 temp.background=bg;
 function draw(offset=0){
  const colors=paintColors(temp);
  function pick(title,obj,key,hex){
   return colorButton(title,hex,()=>{
    const pos=$('#modal .scroll').scrollTop;
    colorPicker(title,hex,val=>{obj[key]=val;draw(pos)},()=>draw(pos))
   })
  }
  let body=pairPreview(colors,temp.skin);
  body+='<div class="row equal">'+pick('主色',temp,'primary',colors[0])+pick('强调色',temp,'accent',colors[1])+'</div>';
  body+=btn('恢复跟随应用配色',()=>{delete temp.primary;delete temp.accent;draw()},'quiet');
  body+=recentPanel(pair=>{Object.assign(temp,pair);draw()});
  body+='<h3>整盘背景</h3><div class="choices">'+Object.entries({auto:'默认',solid:'纯色',gradient:'渐变',image:'图片'}).map(([k,label])=>btn(label,()=>{bg.mode=k;draw()},bg.mode===k?'on':'')).join('')+'</div>';
  if(bg.mode==='image'){
   body+=btn(bg.id?'更换图片':'从相册选择图片',()=>{
    const used=draft.items.concat(book.items).map(q=>q.background&&q.background.id);
    let id;do{id=1+Math.floor(Math.random()*2147483645)}while(used.includes(id));
    pendingImage={id,draft,accept:id=>{bg.id=id;draw()}};Pit.media('background',id)
   })+'<label class="row">暗化<input class="grow slider" type="range" id="shade" min="0" max="100" value="'+bg.shade+'"><output>'+bg.shade+'%</output></label>'
  }else if(bg.mode!=='auto')body+='<div class="row equal">'+pick('底色',bg,'a',bg.a)+(bg.mode==='gradient'?pick('末色',bg,'b',bg.b):'')+'</div>';
  body+='<h3>默认材质 · 仅影响跟随项</h3>'+materialChoices(temp.skin,k=>{temp.skin=k;draw($('#modal .scroll').scrollTop)});
  body+=textureSlider(temp.skin,temp.grain);
  dialog('方案外观',body,btn('取消',closeDialog)+btn('应用',()=>{
   if(bg.mode==='image'&&!bg.id)return note('请先选择背景图片');
   remember();draft.items[draft.active]=temp;if(temp.primary||temp.accent)recentPair(draft,colors);render()
  },'primary'));
  tintPreview(temp.grain,n=>temp.grain=n);
  const prev=$('.swatch-stage');
  function preview(){prev.style.background=surface(bg)||'#0c1520'}
  preview();
  if($('#shade'))$('#shade').oninput=e=>{bg.shade=+e.target.value;e.target.nextSibling.value=bg.shade+'%';preview()};
  $('#modal .scroll').scrollTop=offset
 }
 draw()
}
function wheelPreview(colors,skin,index){
 const i=index||0;
 return '<div class="wheel-sample sample '+skin+'"><img alt="方向盘外观预览" src="'+wheelModels[i].url+'"><span style="color:'+colors[0]+'">外观预览</span><b style="color:'+colors[1]+'">'+modules.WHEEL.styles[i]+'</b></div>'
}
