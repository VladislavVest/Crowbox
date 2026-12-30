# Нарезка листа из 8 поз: python3 bake.py лист.png папка_res значок.png [лес зима шаги]
import sys
import numpy as np
from scipy import ndimage
from PIL import Image, ImageDraw, ImageFilter, ImageOps
src, res = sys.argv[1:3]
im = Image.open(src).convert("RGB")
print(im.size)
W, H = im.size; k = W / 1774
# остальные позы этого листа заменены кадрами из bake_frames.py (его запускать после, потом bake_blink.py)
boxes = {"hello": (0,0,430,415), "wait": (1325,0,1774,415), "joy": (0,440,430,887), "ask": (880,440,1310,887)}
def cut(c, beam=False):
    """Белый фон в прозрачность без каймы: у края и в луче фонаря белизна превращается в прозрачность."""
    a = np.asarray(c).astype(float)
    lo = a.min(2)
    glow = beam & (a[..., 0] > 200) & (a[..., 0] - a[..., 2] > 12) & (lo >= 90)
    near = Image.fromarray(np.where((lo >= 200) | glow, 255, 0).astype("uint8"))
    near = ImageOps.expand(near, 1, 255)
    ImageDraw.floodfill(near, (0, 0), 128)
    # замкнутые дырки фона, например между шнуром и вороном; блики в глазах маленькие и остаются
    lab, cnt = ndimage.label(lo >= 246)
    size = np.bincount(lab.ravel()); holes = np.isin(lab, [i for i in range(1, cnt + 1) if size[i] > 150])
    core = np.asarray(near)[1:-1, 1:-1].copy(); core[holes] = 128
    near = ImageOps.expand(Image.fromarray(core), 1, 128)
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
def save(n, c, tight):
    if tight: c = c.crop(c.getchannel("A").point(lambda p: 255 if p > 12 else 0).filter(ImageFilter.MedianFilter(3)).getbbox())
    s = 480; r = min(s/c.width, s/c.height)
    c = c.resize((round(c.width*r), round(c.height*r)), Image.LANCZOS)
    o = Image.new("RGBA", (s, s), (0,0,0,0)); o.paste(c, ((s-c.width)//2, s-c.height))
    o.save(f"{res}/drawable-nodpi/crow_{n}.webp", quality=88)
for n, b in boxes.items():
    save(n, cut(im.crop([min(int(v*k), m) for v, m in zip(b, (W,H,W,H))]), n == "search"), True)
# значок: рисунок уменьшен, чтобы вайфай не срезало кругом, фон продолжен тем же жёлтым
c = Image.open(sys.argv[3]).convert("RGB").resize((292, 292), Image.LANCZOS)
m = Image.new("L", c.size, 0); m.paste(255, (3, 3, 289, 289)); m = m.filter(ImageFilter.GaussianBlur(1.5))
o = Image.new("RGB", (432, 432), (253, 181, 1)); o.paste(c, (70, 70), m)
o.save(f"{res}/drawable-nodpi/icon_fg.webp", quality=92)
# картинки к шагам: второй лист, тоже 4 на 2
if len(sys.argv) > 6:
    im = Image.open(sys.argv[6]).convert("RGB")
    steps = {"box": (0,0,435,405), "lamps": (440,0,887,405), "red": (0,440,435,870), "cable": (440,440,885,870), "light": (900,425,1300,870), "bill": (1340,440,1774,870)}
    for n, b in steps.items(): save(n, cut(im.crop(b), n == "light"), True)
    # вилка: два кадра одного размера и на одном месте, чтобы ворон не прыгал
    save("unplug", cut(im.crop((897,21,1327,401))), False)
    save("plug", cut(im.crop((1344,10,1774,390))), False)
# фоны
for f, n in zip(sys.argv[4:6], ("bg_forest", "bg_winter")):
    Image.open(f).convert("RGB").save(f"{res}/drawable-nodpi/{n}.webp", quality=82)
