# Нарезка листа из 8 поз: python3 bake.py лист.png папка_res значок.png
import sys
from PIL import Image, ImageFilter
src, res = sys.argv[1:3]
im = Image.open(src).convert("RGB")
print(im.size)
W, H = im.size; k = W / 1774
boxes = {"hello": (0,0,430,415), "search": (440,0,890,415), "wait": (1325,0,1774,415),
         "joy": (0,440,430,887), "sad": (440,440,870,887), "ask": (880,440,1310,887)}
def white(p): return 255 if p >= 246 else p
for n, b in boxes.items():
    c = im.crop([min(int(v*k), m) for v, m in zip(b, (W,H,W,H))])
    mask = c.convert("L").point(lambda p: 0 if p >= 246 else 255)
    c = c.crop(mask.filter(ImageFilter.MedianFilter(3)).getbbox())
    s = 480; r = min(s/c.width, s/c.height)
    c = c.resize((round(c.width*r), round(c.height*r)), Image.LANCZOS)
    o = Image.new("RGB", (s, s), "white"); o.paste(c, ((s-c.width)//2, s-c.height))
    o = Image.merge("RGB", [ch.point(white) for ch in o.split()])
    o.save(f"{res}/drawable-nodpi/crow_{n}.webp", quality=88)
# значок: рисунок vlad уменьшен, чтобы вайфай не срезало кругом, фон продолжен тем же жёлтым
c = Image.open(sys.argv[3]).convert("RGB").resize((292, 292), Image.LANCZOS)
m = Image.new("L", c.size, 0); m.paste(255, (3, 3, 289, 289)); m = m.filter(ImageFilter.GaussianBlur(1.5))
o = Image.new("RGB", (432, 432), (253, 181, 1)); o.paste(c, (70, 70), m)
o.save(f"{res}/drawable-nodpi/icon_fg.webp", quality=92)
