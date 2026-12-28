"""Sync the Android 2.10.1 dashboard. Use --private only for an isolated local build."""
from pathlib import Path
import shutil, math, json, gzip, struct, base64, sys
dest=Path(__file__).resolve().parent/'Web'
src=dest.parents[1]/'PitwallAndroid'/'app'/'src'/'main'
private='--private' in sys.argv
if private:
    dest=Path(sys.argv[sys.argv.index('--private')+1]).resolve()
    if dest.is_relative_to(Path(__file__).resolve().parents[1]):raise SystemExit('Use a folder outside the Git checkout.')
    src=Path.cwd()/'PitwallAndroid/app/src/main'
assets=src/'assets'
dest.mkdir(exist_ok=True,parents=True)
if private:
    for file in ('bridge.js','telemetry.js'):
        shutil.copyfile(Path(__file__).parent/'Web'/file,dest/file)
def copy(name,*pairs):
    text=(assets/'ui'/name).read_text(encoding='utf-8-sig')
    for a,b in pairs:
        if a not in text: raise ValueError((name,a))
        text=text.replace(a,b)
    (dest/name).write_text(text,encoding='utf-8')
copy('index.html',('initial-scale=1','viewport-fit=cover,initial-scale=1'),
    ("connect-src 'none'","connect-src 'self'"),("img-src 'self' data:","img-src 'self' data: blob:"),
    ('<title>','<meta name="apple-mobile-web-app-capable" content="yes"><meta name="theme-color" content="#090e14"><title>'),
    ('<script src="layout.js">','<script src="catalog.js"></script><script src="telemetry.js"></script><script src="bridge.js"></script><script src="layout.js">'))
copy('layout.js')
copy('redline.js')
copy('motorsport.js')
copy('instruments.js',("carImg.src='car-top-'+id+'?v='+ ++lastPhoto;carImg.onload=paintBoard;","carImg.onload=paintBoard;carImg.src=Pit.image('car',id);"))
copy('appearance.js',('url("background-\'+bg.id+\'")','url("\'+Pit.image("background",bg.id)+\'")'))
copy('review.js',("r.image.src='aerial-'+r.lap[1]+'?v='+Date.now()","r.image.src=Pit.image('aerial',r.lap[1])"),
     ('function openReview(l,ref=null){','async function openReview(l,ref=null){\n const before=review;await Pit.load(l[0],ref&&ref[0]);if(tab!==1||review!==before)return;'),
     ("()=>{\n   if(!Pit.calibrate","async()=>{\n   await Pit.load(left[0],l[0]);if(review!==r)return;\n   if(!Pit.calibrate"))
copy('app.js',('ANDROID　2.10.1','iOS　2.10.1'),
    ("btn('接收端口　'", "(Pit.native?btn('接收端口　'"),
    ("})+(game>=7?", "}) : '<p>Safari 转发模式 · 端口 '+options.port+'，在转发器启动时修改。</p>')+(game>=7?"),
    ("+'在 N4 插件填写上方手机 IP 和端口。'+", "+(Pit.native?'在 N4 插件填写上方手机 IP 和端口。':'在 N4 插件填 127.0.0.1，使用 Safari 转发器的 UDP 端口。')+"),
    ("把目标 IP 和端口填成上面的值。","把目标 IP 和端口填成上面的值。Safari 模式请填转发器电脑的地址。"),
    ('render();fitWindow();','render();fitWindow();Pit.start();'))
copy('pit.css')
with (dest/'pit.css').open('a',encoding='utf8') as out:
    out.write("""
*{-webkit-user-select:none}input{-webkit-user-select:text;font-size:16px}
html,body{width:100%;height:100%;position:fixed;inset:0}
#safe{position:fixed;pointer-events:none;visibility:hidden;padding:env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left)}
button{touch-action:manipulation;-webkit-appearance:none}
.scroll,.review,.charts{-webkit-overflow-scrolling:touch}
""")
for img in (assets/'ui').glob('*.png'):shutil.copyfile(img,dest/img.name)
shutil.copytree(assets/'car-top',dest/'cars',dirs_exist_ok=True)
shutil.copyfile(src/'res/drawable-nodpi/su7_ultra_photo.png',dest/'cars/default.png')
def table(name):
    lines=(src/('res/raw/fm8_'+name+'.tsv')).read_text(encoding='utf-8-sig').splitlines()
    return dict(x.split('\t',1) for x in lines if '\t' in x)
bases={}
for file in (assets/'real-track-widths').glob('*.csv'):
    rows=[[float(a) for a in line.split(',')] for line in file.read_text().splitlines()[1:] if line.strip()]
    sections=[]
    for i,row in enumerate(rows):
        if len(row)==6: x,y,_,a,b,_=row; section=[x,y,a,b]
        else:
            x,y,right,left=row
            a,b=rows[(i+1)%len(rows)][:2]
            dx,dy=a-x,b-y
            length=math.hypot(dx,dy)
            if length<.001:continue
            section=[x+right*dy/length,y-right*dx/length,x-left*dy/length,y+left*dx/length]
        sections.append([round(v,3) for v in section])
    bases[file.stem]=dict(label='现实逐段参考',world=False,sections=sections)
if private:
    for l in json.loads(Path('Pitwall-73-layouts.json').read_text(encoding='utf-8-sig'))['layouts']:
        k=str(l['id']);b=l['base']
        if b.get('world') and b.get('sections'):bases[k]=dict(label='游戏双侧轨迹',world=True,sections=b['sections'])
        elif k not in bases and b.get('guide'):
            line=[v for x,y in b['guide'] for v in (round(x*b['aspect'],6),round(-y,6))]
            bases[k]=dict(label='路线参考',world=False,paths=[line])
pack=(assets/'pitwall-track-layouts.pitmaps').read_bytes()
offset=12
for _ in range(struct.unpack('>I',pack[8:12])[0]):
    k,n=struct.unpack_from('>II',pack,offset);offset+=8
    data=gzip.decompress(pack[offset:offset+n]);offset+=n
    version,closed,size=struct.unpack_from('>I?I',data);assert version==1
    pos=9;sections=[]
    for j in range(size):
        valid=data[pos];pos+=1
        if not valid:sections.append(None);continue
        x,y,z,a,b,c=struct.unpack_from('>ffffff',data,pos);pos+=24
        sections.append([round(v,3) for v in [x,z,a,c]])
    bases[str(k)]=dict(label='随包游戏标定',world=True,sections=sections)
info=dict(cars=table('cars'),tracks=table('tracks'),bases=bases,photos=[int(p.stem) for p in (assets/'car-top').glob('*.png')],pack=base64.b64encode(pack).decode())
(dest/'catalog.js').write_text('window.Catalog='+json.dumps(info,ensure_ascii=False,separators=(',',':'))+';\n',encoding='utf-8')
print('Synced',len(info['photos']),'cars',len(info['tracks']),'tracks',len(bases),'maps')
