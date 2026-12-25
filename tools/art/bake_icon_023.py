import sys, numpy as np
from PIL import Image, ImageDraw, ImageFilter
src, out = sys.argv[1], sys.argv[2]
S=int(sys.argv[3]) if len(sys.argv)>3 else 432
# фон: ночное небо, звёзды, луна, тёплое сияние снизу
y,x=np.mgrid[0:S,0:S]/S
top=np.array([16,20,40.]); bot=np.array([9,10,18.])
g=(top*(1-y[...,None])+bot*y[...,None])
glow=np.exp(-(((x-0.5)/0.42)**2+((y-0.86)/0.22)**2))[...,None]
g=g+glow*np.array([150,70,10.])*0.55
moon=np.array([0.31,0.29]); d=np.hypot(x-moon[0],y-moon[1])
halo=np.exp(-(d/0.13)**2)[...,None]*np.array([90,80,60.])*0.6
g=g+halo
rng=np.random.default_rng(7)
img=Image.fromarray(np.clip(g,0,255).astype(np.uint8),'RGB')
dr=ImageDraw.Draw(img)
for _ in range(38):
    sx,sy=rng.random()*S,rng.random()*S*0.6; r=rng.random()*1.1+0.4; b=int(150+rng.random()*100)
    dr.ellipse([sx-r,sy-r,sx+r,sy+r],fill=(b,b,int(b*0.95)))
R=0.055*S; cx,cy=moon*S
m=Image.new('L',(S,S)); ImageDraw.Draw(m).ellipse([cx-R,cy-R,cx+R,cy+R],fill=255)
m=m.filter(ImageFilter.GaussianBlur(0.8))
mc=np.zeros((S,S,3)); dd=np.hypot(x*S-cx-R*0.25,y*S-cy-R*0.25)/R
shade=np.clip(1-0.25*dd,0.6,1)
mc[...]=np.array([255,236,190.])*shade[...,None]
img=Image.composite(Image.fromarray(mc.astype(np.uint8)),img,m)
img.save(out+'/ic_launcher_bg.webp',quality=92)
# передний план: ворон в безопасной зоне (66 из 108 dp)
c=Image.open(src).convert('RGBA'); a=np.array(c)[...,3]; ys,xs=np.where(a>20)
c=c.crop((xs.min(),ys.min(),xs.max()+1,ys.max()+1))
k=S*0.60/max(c.size); c=c.resize((round(c.size[0]*k),round(c.size[1]*k)),Image.LANCZOS)
fg=Image.new('RGBA',(S,S)); fg.alpha_composite(c,((S-c.size[0])//2,(S-c.size[1])//2+4))
fg.save(out+'/ic_launcher_fg.webp',lossless=True)
full=img.convert('RGBA'); full.alpha_composite(fg)
# для магазинов и предпросмотра: квадрат без полей (поле 18 dp с каждой стороны срезаем)
p=int(S*18/108); sq=full.crop((p,p,S-p,S-p))
sq.save(out+'/full_square.png')
mask=Image.new('L',sq.size); ImageDraw.Draw(mask).ellipse([0,0,sq.size[0]-1,sq.size[1]-1],fill=255)
circ=Image.new('RGBA',sq.size); circ.paste(sq,(0,0),mask); circ.save(out+'/preview_circle.png')
