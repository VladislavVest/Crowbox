"""Плоские вороны для нового вида: рисунок сводится к нескольким ровным цветам, как печать на этикетке.
python3 bake_flat_crows.py <папка с crow_{вид}_{кадр}.webp или .png> <drawable-nodpi>"""
import os, sys
from multiprocessing import Pool
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage as nd

SRC, OUT = sys.argv[1:3]
WORK, SIZE = 1024, 576
INK, GREEN, OCHRE, CREAM, BRICK, SAND = (16, 20, 22), (86, 112, 110), (226, 154, 46), (240, 230, 203), (181, 67, 46), (190, 184, 160)
# какой цвет рисунка в какой цвет печати
PAL = {
    'black': [((40, 38, 44), INK), ((105, 100, 112), GREEN), ((190, 115, 50), OCHRE)],
    'grey': [((40, 38, 44), INK), ((95, 92, 104), GREEN), ((200, 125, 55), OCHRE), ((165, 158, 150), SAND)],
    'white': [((215, 208, 200), CREAM), ((150, 142, 136), SAND), ((70, 60, 60), INK), ((225, 160, 95), OCHRE), ((200, 30, 30), BRICK)],
    'newyear': [((40, 38, 44), INK), ((105, 100, 112), GREEN), ((190, 115, 50), OCHRE), ((160, 45, 32), BRICK), ((225, 215, 205), CREAM)],
}

def flat(im, skin):
    big = im.convert('RGBA').resize((WORK, WORK), Image.LANCZOS)
    alpha = np.array(big.split()[3].filter(ImageFilter.GaussianBlur(3))) > 120
    rgb = np.array(big.convert('RGB').filter(ImageFilter.MedianFilter(9)).filter(ImageFilter.GaussianBlur(4))).astype(np.float32)
    keys = np.array([k for k, _ in PAL[skin]], np.float32)
    near = ((rgb[:, :, None] - keys) ** 2).sum(-1).argmin(-1)
    # мелкие крошки цвета отдаём соседям, чтобы пятна были крупными
    for i in range(len(keys)):
        lab, n = nd.label(near == i)
        small = np.isin(lab, 1 + np.flatnonzero(nd.sum(near == i, lab, range(1, n + 1)) < 260))
        if small.any():
            where = nd.distance_transform_edt(small, return_distances=False, return_indices=True)
            near = np.where(small, near[tuple(where)], near)
    out = np.zeros((WORK, WORK, 4), np.uint8)
    out[..., :3] = np.array([c for _, c in PAL[skin]], np.uint8)[near]
    out[..., 3] = alpha * 255
    return Image.fromarray(out)

# Полёт: крылья отрезаются от кадра «крылья вверх» и в приложении машут сами (ui/CrowArt.kt).
# Контуры в долях 300×300: ближнее крыло и дальнее крыло; всё остальное — тело.
NEAR = [(0, 0), (120, 0), (140, 60), (147, 80), (152, 108), (153, 134), (169, 163), (152, 188), (132, 206), (114, 210), (0, 212)]
FAR = [(142, 60), (190, 0), (300, 0), (300, 112), (222, 122), (200, 129), (172, 151), (166, 153), (152, 134), (148, 110)]
NEAR_HAT = [(0, 0), (120, 0), (142, 60), (144, 80), (143, 102), (137, 120), (134, 130), (125, 138), (123, 156), (128, 166), (112, 172), (108, 200), (108, 210), (0, 212)]
FAR_HAT = [(136, 60), (190, 0), (300, 0), (300, 100), (232, 109), (205, 107), (180, 101), (150, 106), (137, 108)]

def mask(poly):
    m = Image.new('L', (WORK, WORK))
    ImageDraw.Draw(m).polygon([(x * WORK / 300, y * WORK / 300) for x, y in poly], fill=255)
    return np.array(m) > 0

def part(a, keep):
    a = a.copy()
    a[..., 3] = np.where(keep, a[..., 3], 0)
    return Image.fromarray(a).resize((SIZE, SIZE), Image.LANCZOS)

def save(im, name):
    im.save(f'{OUT}/{name}.webp', quality=88, method=6)

def crow(skin):
    for frame in ('stand', 'blink', 'up'):
        name = f'crow_{skin}_{frame}'
        src = next(p for p in (f'{SRC}/{name}.png', f'{SRC}/{name}.webp') if os.path.exists(p))
        im = flat(Image.open(src), skin)
        if frame != 'up':
            save(im.resize((SIZE, SIZE), Image.LANCZOS), name)
            continue
        a = np.array(im)
        near, far = (mask(NEAR_HAT), mask(FAR_HAT)) if skin == 'newyear' else (mask(NEAR), mask(FAR))
        save(part(a, near), f'crow_{skin}_near')
        save(part(a, far & ~near), f'crow_{skin}_far')
        lab, n = nd.label(~near & ~far & (a[..., 3] > 0))
        whole = lab == 1 + np.argmax(nd.sum(lab > 0, lab, range(1, n + 1)))  # без обрезков крыльев
        save(part(a, whole), f'crow_{skin}_body')

if __name__ == '__main__':
    with Pool() as p:
        p.map(crow, PAL)
