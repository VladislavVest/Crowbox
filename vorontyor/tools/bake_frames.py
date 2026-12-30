# Кадры сценок с двух листов 4 на 2: python3 bake_frames.py каска_фонарик.png ремонт_телефон.png папка_res
# Все кадры одного масштаба и стоят лапами в одной точке, поэтому ворон не прыгает при смене.
import sys, re, os
import numpy as np
from PIL import Image
here = os.path.dirname(os.path.abspath(__file__))
code = open(here + "/bake.py").read()
exec("import numpy as np\nfrom scipy import ndimage\nfrom PIL import Image, ImageDraw, ImageFilter, ImageOps\n" + code[code.index("def cut("):code.index("def save(")])
LEFT, BOX, FOOT = 140, 440, 432  # левая лапа, сторона окна, низ лап
res = sys.argv[3]; K = 480 / BOX
NAMES = [["calm", "smile", "reach", "lift", "hat", "dig", "torch", "shine"], ["wrench", "wire", "spark", "whole", "down", "shrug", "phone", "ring"]]
for sheet, names in zip(sys.argv[1:3], NAMES):
    im = Image.open(sheet).convert("RGB"); W, H = im.size; a = np.asarray(im).astype(int)
    for i, n in enumerate(names):
        row, col = i // 4, i % 4; y0 = row * H // 2; x0 = col * W // 4
        part = a[y0 + (330 if row else 340):y0 + H // 2 - 5, x0:x0 + 330].max(2) < 110
        ys = np.where(part.sum(1) > 6)[0]; bottom = ys.max()
        xs = np.where(part[bottom - 18:bottom + 1].sum(0) > 1)[0]
        fx, fy = x0 + int(xs.min()), y0 + (330 if row else 340) + int(bottom)
        x, y = fx - LEFT, fy - FOOT
        big = Image.new("RGB", (BOX, BOX), (255, 255, 255))
        top = max(y, y0 if row else 0)  # выше чужой ряд
        c = im.crop((max(x, 0), top, min(x + BOX, W), min(fy + 8, H)))
        big.paste(c, (max(-x, 0), top - y))
        o = np.asarray(cut(big, n == "shine").resize((480, 480), Image.LANCZOS)).copy()
        if n == "shine": o[..., 3] = o[..., 3] * np.clip((478 - np.arange(480)) / 75, 0, 1)  # луч тает, а не обрублен краем листа
        Image.fromarray(o, "RGBA").save(f"{res}/drawable-nodpi/crow_{n}.webp", quality=88, method=6)
        print(n, "лапа", fx, fy)
# старый «привет» с крылом: тот же рост и та же точка лап
p = f"{res}/drawable-nodpi/crow_hello.webp"
h = Image.open(p).convert("RGBA").resize((432, 432), Image.LANCZOS)
o = Image.new("RGBA", (480, 480)); o.paste(h, (44, 471 - 429)); o.save(p, quality=90, method=6)
