"""Read-only validation of the textures and the three rotation envelopes. Pillow and numpy."""
from pathlib import Path
import re
from PIL import Image
import numpy as np

ui=Path(__file__).resolve().parents[1]/"app/src/main/assets/ui"
code=(ui/"motorsport.js").read_text(encoding="utf-8-sig")
models=re.findall(r"url:'(wheel-\w+\.png)',x:(\d+),y:(\d+),r:(\d+)",code)
assert len(models)==3
for name,x,y,r in models:
    x,y,r=map(int,(x,y,r))
    with Image.open(ui/name) as im:
        assert im.mode=="RGBA"
        alpha=np.asarray(im)[:,:,3]
        assert alpha[y,x]>240 and np.mean(alpha<15)>.2
        rows,cols=np.where(alpha>115)
        radius=np.hypot(cols-x,rows-y).max()
        assert radius<=r,(name,radius,r)
        print(name,"center",x,y,"visible radius",round(radius,2),"limit",r)
for material in ("carbon","ceramic","smoke"):
    with Image.open(ui/("finish-"+material+".png")) as im:
        assert min(im.size)>=1024
        assert np.asarray(im)[:,:,:3].std()>10
        print(material,im.size)
