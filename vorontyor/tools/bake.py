# Нарезка листа из 8 поз: python3 bake.py лист.png папка_res значок.png [фоны...]
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageOps
src, res = sys.argv[1:3]
im = Image.open(src).convert("RGB")
print(im.size)
W, H = im.size; k = W / 1774
boxes = {"hello": (0,0,430,415), "search": (440,0,890,415), "fix": (920,0,1300,415), "call": (1350,440,1774,887),
         "wait": (1325,0,1774,415),
         "joy": (0,440,430,887), "sad": (440,440,870,887), "ask": (880,440,1310,887)}
def cut(c, beam=False):
    """Белый фон в прозрачность без каймы: у края и в луче фонаря белизна превращается в прозрачность."""
    a = np.asarray(c).astype(float)
    lo = a.min(2)
    glow = beam & (a[..., 0] > 200) & (a[..., 0] - a[..., 2] > 12) & (lo >= 90)
    near = Image.fromarray(np.where((lo >= 200) | glow, 255, 0).astype("uint8"))
    near = ImageOps.expand(near, 1, 255)
    ImageDraw.floodfill(near, (0, 0), 128)
    zone = near.crop((1, 1, near.width-1, near.height-1)).point(lambda p: 255 if p == 128 else 0)
    zone = np.asarray(zone.filter(ImageFilter.MaxFilter(7))) > 0
    al = np.where(zone, np.clip((250 - lo) / 250, 0, 1), 1.0)
    solid = np.where(glow & zone, np.clip((235 - lo) / 120, 0, 1), 0)
    al = np.where(al < 0.02, 0, al)
    k = np.maximum(al, 0.02)[..., None]
    rgb = np.clip((a - 255 * (1 - k)) / k, 0, 255)
    rgb = np.where(zone[..., None], rgb, a)
    out = solid + (1 - solid) * al  # у самой лампы луч плотный, к краю тает
    w = (solid / np.maximum(out, 0.02))[..., None]
    rgb, al = rgb * (1 - w) + a * w, out
    return Image.fromarray(np.dstack([rgb, al * 255]).round().astype("uint8"), "RGBA")
for n, b in boxes.items():
    c = cut(im.crop([min(int(v*k), m) for v, m in zip(b, (W,H,W,H))]), n == "search")
    c = c.crop(c.getchannel("A").point(lambda p: 255 if p > 12 else 0).filter(ImageFilter.MedianFilter(3)).getbbox())
    s = 480; r = min(s/c.width, s/c.height)
    c = c.resize((round(c.width*r), round(c.height*r)), Image.LANCZOS)
    o = Image.new("RGBA", (s, s), (0,0,0,0)); o.paste(c, ((s-c.width)//2, s-c.height))
    o.save(f"{res}/drawable-nodpi/crow_{n}.webp", quality=88)
# значок: рисунок vlad уменьшен, чтобы вайфай не срезало кругом, фон продолжен тем же жёлтым
c = Image.open(sys.argv[3]).convert("RGB").resize((292, 292), Image.LANCZOS)
m = Image.new("L", c.size, 0); m.paste(255, (3, 3, 289, 289)); m = m.filter(ImageFilter.GaussianBlur(1.5))
o = Image.new("RGB", (432, 432), (253, 181, 1)); o.paste(c, (70, 70), m)
o.save(f"{res}/drawable-nodpi/icon_fg.webp", quality=92)
# фоны
for f, n in zip(sys.argv[4:], ("bg_forest", "bg_winter")):
    Image.open(f).convert("RGB").save(f"{res}/drawable-nodpi/{n}.webp", quality=82)
