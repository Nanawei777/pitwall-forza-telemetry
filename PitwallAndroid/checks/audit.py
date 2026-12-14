"""Run with Python 3 + Pillow, supply the directory holding the user's zip, JSON and CSV."""
from pathlib import Path
from zipfile import ZipFile
from PIL import Image
import csv, sys, hashlib,json,collections
project=Path(__file__).resolve().parents[1]
source=Path(sys.argv[1]) if len(sys.argv)>1 else project.parent
src=project/'app/src/main'
apk=project/'Pitwall-Telemetry.apk'
def sha(b):return hashlib.sha256(b).digest()
with ZipFile(source/'Pitwall-2.8.0-73布局完整赛道数据.zip') as z:
    data=(source/'Pitwall-73-layouts.json').read_bytes()
    assert data==z.read('Pitwall-73-layouts.json')
    csvdata=(source/'Pitwall-赛道索引.csv').read_bytes()
    assert csvdata==z.read('赛道索引.csv')
    assets=[k for k in z.namelist() if k.startswith('app/') and not k.endswith('/')]
    for k in assets:assert z.read(k)==(project/k).read_bytes(),k
rows=list(csv.DictReader(csvdata.decode('utf-8-sig').splitlines()))
maps=json.loads(data)
ids={int(r['布局ID']) for r in rows}
assert ids=={item['id'] for item in maps['layouts']}=={int(x.stem) for x in (src/'assets/track-maps').glob('*.bin')}
counts=collections.Counter(r['主要资料'] for r in rows)
assert counts==maps['summary']
cars=dict(line.split('\t',1) for line in (src/'res/raw/fm8_cars.tsv').read_text(encoding='utf-8-sig').splitlines() if line)
images={}
for p in (src/'assets/car-top').glob('*.png'):
    assert p.stem in cars,p
    with Image.open(p) as im:
        im.load()
        low,high=im.convert('RGBA').getchannel('A').getextrema()
        assert low==0 and high>0,p
    images[p.stem]=sha(p.read_bytes())
assert len(set(images.values()))==len(images)
with ZipFile(apk) as z:
    files=[p for p in (src/'assets').rglob('*') if p.is_file()]
    for p in files:assert sha(z.read(p.relative_to(src).as_posix()))==sha(p.read_bytes()),p
    assert not any('signing' in a or a.endswith('.p12') for a in z.namelist())
print('Matched '+str(len(assets))+' map files, JSON and CSV, '+str(len(ids))+' layouts',counts)
print('Unique transparent PNGs:',len(images),'catalog:',len(cars),'without specific image:',len(cars)-len(images))
print('APK assets byte-for-byte:',len(files))
if len(sys.argv)>2:
    out=Path(sys.argv[2])
    for name,head,items in [
        ('缺少专图.csv',['CarOrdinal','车型'],[(k,v) for k,v in cars.items() if k not in images]),
        ('赛道覆盖.csv',['布局 ID','赛道及布局','主要资料','个人标定有效断面数','等宽来源说明'],[[r[k] for k in ('布局ID','赛道及布局','主要资料','个人标定有效断面数','等宽来源说明')] for r in rows])]:
        with (out/name).open('w',newline='',encoding='utf-8-sig') as f:
            w=csv.writer(f);w.writerow(head);w.writerows(items)
