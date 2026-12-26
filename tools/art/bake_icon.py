"""Иконка приложения и ворон на заставке из того же рисунка, что и ворон внутри (src/voron.png).
python3 bake_icon.py <res/drawable-nodpi> <store>. Нужны уже собранные crow_black_stand.webp и crow_black_fly.webp."""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

RES, STORE = sys.argv[1], sys.argv[2]
S, Z = 432, 4   # холст значка и во сколько раз крупнее рисуем
TEAL, FAR, NEAR, CRUST, CHEESE, HOLE = (43, 90, 85), (33, 74, 69), (17, 38, 36), (224, 145, 43), (255, 210, 94), (222, 158, 52)

def flat(draw):
    im = Image.new('RGBA', (S * Z, S * Z))
    draw(ImageDraw.Draw(im), lambda *v: [round(x * Z) for x in v])
    return im.resize((S, S), Image.LANCZOS)

def fir(d, k, x, base, h, color):
    for i in range(3):
        top, w = base - h + i * h * .24, h * (.17 + .1 * i)
        d.polygon(k(x, top, x - w, top + h * .46, x + w, top + h * .46), color)
    d.rectangle(k(x - h * .03, base - h * .2, x + h * .03, base), color)

def back(d, k):
    d.rectangle(k(0, 0, S, S), TEAL)
    for x, h in ((40, 190), (105, 150), (165, 175), (262, 165), (322, 200), (392, 180)):
        fir(d, k, x, 345, h, FAR)
    d.ellipse(k(-140, 316, S + 140, 640), NEAR)

def moon(d, k):
    cx, cy, r = 222, 200, 106
    d.ellipse(k(cx - r, cy - r, cx + r, cy + r), CRUST)
    d.ellipse(k(cx - r + 11, cy - r + 11, cx + r - 11, cy + r - 11), CHEESE)
    for x, y, q in ((-52, -44, 17), (-14, -72, 9), (34, -62, 13), (66, 34, 12), (40, 66, 8), (-74, 6, 9)):
        d.ellipse(k(cx + x - q, cy + y - q, cx + x + q, cy + y + q), HOLE)

bg = flat(back)
bg.convert('RGB').save(f'{RES}/ic_launcher_bg.webp', quality=92)

fg = flat(moon)
crow = Image.open(f'{RES}/crow_black_stand.webp').convert('RGBA')
crow = crow.crop(crow.getbbox())
w = 248
crow = crow.resize((w, round(crow.height * w / crow.width)), Image.LANCZOS)
rgb = np.array(crow).astype(np.float32); rgb[..., :3] *= .82   # на сыре тёмный ворон читается лучше
crow = Image.fromarray(rgb.astype(np.uint8))
fg.alpha_composite(crow, (94, 318 - crow.height))
fg.save(f'{RES}/ic_launcher_fg.webp', quality=92)
only = Image.new('RGBA', (S, S)); only.alpha_composite(crow, (94, 318 - crow.height))
only.save(f'{RES}/ic_launcher_mono.webp', quality=80)

# магазинам нужен квадрат без полей: по 18 из 108 с каждой стороны срезаем
big = bg.copy(); big.alpha_composite(fg)
sq = big.crop((72, 72, S - 72, S - 72)).convert('RGB')
sq.resize((512, 512), Image.LANCZOS).save(f'{STORE}/rustore-icon-512.png')
sq.resize((200, 200), Image.LANCZOS).save(f'{STORE}/icon-200.png')

# заставка: силуэт в полёте, 8 кадров взмаха, 4 в ряд
fly = Image.open(f'{RES}/crow_black_fly.webp').convert('RGBA')
c, F = fly.width // 4, 200
sheet = Image.new('RGBA', (F * 4, F * 2))
for n, i in enumerate((0, 2, 4, 6, 8, 10, 6, 3)):
    f = fly.crop((i % 4 * c, i // 4 * c, i % 4 * c + c, i // 4 * c + c)).resize((F, F), Image.LANCZOS)
    a = np.array(f).astype(np.float32); a[..., :3] = a[..., :3] * .22 + np.array([8, 7, 9])
    sheet.paste(Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)), (n % 4 * F, n // 4 * F))
sheet.save(f'{RES}/raven_fly.webp', quality=86)
