import sys, os, numpy as np
from PIL import Image
from scipy import ndimage as nd
ART='/mnt/project-files/crowbox-art/icons-0.2.2/'
OUT=sys.argv[1]
def load(p):
    a=np.array(Image.open(p).convert('RGBA')).astype(np.float32)
    a[...,3][a[...,3]<12]=0
    return a
def cells(a, cols, rows, minsz=200):
    H,W=a.shape[:2]
    solid=a[...,3]>40
    lab,n=nd.label(solid)
    idx=np.arange(1,n+1)
    sizes=nd.sum(solid,lab,idx); cm=nd.center_of_mass(solid,lab,idx)
    keep=[[] for _ in range(cols*rows)]
    for i,(sz,c) in enumerate(zip(sizes,cm)):
        if sz>minsz: keep[min(rows-1,int(c[0]/H*rows))*cols+min(cols-1,int(c[1]/W*cols))].append(i+1)
    out=[]
    for k in keep:
        m=nd.binary_dilation(np.isin(lab,k),iterations=3)
        r=a.copy(); r[...,3]*=m
        ys,xs=np.where(r[...,3]>8)
        out.append(r[ys.min():ys.max()+1,xs.min():xs.max()+1])
    return out
def resize(c,s):
    p=c.copy(); p[...,:3]*=p[...,3:]/255
    q=np.stack([np.array(Image.fromarray(p[...,i]).resize(s,Image.LANCZOS)) for i in range(4)],-1).clip(0,255)
    q[...,:3]=np.where(q[...,3:]>0,q[...,:3]*255/np.maximum(q[...,3:],1),0).clip(0,255)
    return q
def fit(c,C,pad=4):
    h,w=c.shape[:2]; k=(C-2*pad)/max(h,w); s=(max(1,round(w*k)),max(1,round(h*k)))
    q=resize(c,s); r=np.zeros((C,C,4),np.float32); y=(C-s[1])//2; x=(C-s[0])//2; r[y:y+s[1],x:x+s[0]]=q; return r
folders=cells(load(ART+'1-papki.png'),4,3)
menu=cells(load(ART+'2-menu.png'),5,3)
nest=cells(load(ART+'3-gnezdo.png'),3,2)
tre=cells(load('/mnt/project-files/pumpky-android/art/treasures15.png'),5,3)
icons=folders+menu+[nest[0],nest[1],nest[2],nest[3],nest[4],nest[5],tre[0],tre[2],tre[3],tre[12],tre[14]]
C=112; COLS=8; rows=(len(icons)+COLS-1)//COLS
sheet=np.zeros((rows*C,COLS*C,4),np.float32)
for i,c in enumerate(icons):
    sheet[i//COLS*C:(i//COLS+1)*C, i%COLS*C:(i%COLS+1)*C]=fit(c,C)
Image.fromarray(sheet.astype(np.uint8)).save(OUT+'/icons.webp',lossless=True)
print('icons',len(icons))
# вороны
a=load(ART+'4-vorony.png'); H,W=a.shape[:2]
skins=['black','grey','white','newyear']; frames=['stand','blink','up','down']
solid=a[...,3]>40; lab,n=nd.label(solid); idx=np.arange(1,n+1)
sizes=nd.sum(solid,lab,idx); cm=nd.center_of_mass(solid,lab,idx)
cellmask={}
for r in range(4):
    for c in range(4):
        ks=[i+1 for i,(sz,cc) in enumerate(zip(sizes,cm)) if sz>150 and min(3,int(cc[0]/H*4))==r and min(3,int(cc[1]/W*4))==c]
        cellmask[(r,c)]=nd.binary_dilation(np.isin(lab,ks),iterations=3)
S=256
snow={}
for c,sk in enumerate(skins):
    for pair in ((0,1),(2,3)):
        ch,cw=H/4,W/4
        boxes=[]
        for r in pair:
            ys,xs=np.where(cellmask[(r,c)]); boxes.append((ys.min()-r*ch,ys.max()-r*ch,xs.min()-c*cw,xs.max()-c*cw))
        y0=min(b[0] for b in boxes); y1=max(b[1] for b in boxes); x0=min(b[2] for b in boxes); x1=max(b[3] for b in boxes)
        side=int(max(y1-y0,x1-x0)*1.04)+1
        cy=(y0+y1)/2 if pair[0]==2 else y1-side/2+side*0.02  # стоящего ставим на низ
        cx=(x0+x1)/2
        for r in pair:
            m=a.copy(); m[...,3]*=cellmask[(r,c)]
            canvas=np.zeros((side,side,4),np.float32)
            sy=int(round(r*ch+cy-side/2)); sx=int(round(c*cw+cx-side/2))
            ya,yb=max(0,sy),min(H,sy+side); xa,xb=max(0,sx),min(W,sx+side)
            canvas[ya-sy:yb-sy, xa-sx:xb-sx]=m[ya:yb,xa:xb]
            q=resize(canvas,(S,S))
            Image.fromarray(q.astype(np.uint8)).save(f'{OUT}/crow_{sk}_{frames[r]}.webp',lossless=False,quality=90,alpha_quality=100)
            if r==0:
                al=q[...,3]>128
                pts=[]
                for fx in np.arange(0.30,0.90,0.04):
                    x=int(fx*S); col=np.where(al[:,x])[0]
                    if len(col): pts.append((round(fx*200), round(col[0]/S*200)))
                snow[sk]=pts
for k,v in snow.items(): print(k, v)
