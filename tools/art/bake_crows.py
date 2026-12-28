"""Вороны из двух рисунков (src/voron.png: шесть фаз взмаха и сидящий на белом; src/pozy.png: шаг, чистит перья, чешется и так далее).
Вырезает птиц, перекрашивает в четыре вида, дорисовывает промежуточные кадры взмаха.
python3 tools/art/bake_crows.py app/src/main/res/drawable-nodpi   (нужны numpy, scipy, pillow)"""
import os, sys
from multiprocessing import Pool
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage as nd
from scipy.interpolate import RBFInterpolator

SRC, OUT = os.path.join(os.path.dirname(__file__), 'src'), sys.argv[1]
S, K = 512, 1.024          # холст кадра; точки ниже размечены в 500×500
EYE = {'st': (407, 219)}   # куда на холсте попадает глаз; в полёте всегда в одну точку
FLY_EYE = (400, 240)
CELL, BOX = 400, (30, 15, 486, 471)  # клетка листа полёта и какая часть холста в неё попадает
# рамка птицы на рисунке и её глаз
BIRDS = {'f1': ((20, 0, 520, 370), (396, 235)), 'f2': ((540, 0, 1020, 370), (905, 231)), 'f3': ((1030, 120, 1536, 370), (1417, 220)),
         'f4': ((0, 400, 520, 660), (400, 471)), 'f5': ((530, 400, 1020, 712), (905, 468)), 'f6': ((1030, 400, 1536, 712), (1418, 463)),
         'st': ((500, 700, 1010, 1024), (905, 740))}

def cut(key):
    (x0, y0, x1, y1), (ex, ey) = BIRDS[key]
    a = np.array(Image.open(f'{SRC}/voron.png').convert('RGB')).astype(np.float32)[y0:y1, x0:x1]
    l = a.mean(-1)
    lab, n = nd.label((l < 215) | (nd.uniform_filter(l, 3) < 215))
    bird = lab == 1 + np.argmax(nd.sum(lab > 0, lab, range(1, n + 1)))
    wl, wn = nd.label(l > 228)  # белое снаружи и в просветах между перьями, но не блик в глазу
    out = np.isin(wl, 1 + np.flatnonzero(nd.sum(wl > 0, wl, range(1, wn + 1)) >= 9))
    out[ey - y0 - 16:ey - y0 + 16, ex - x0 - 16:ex - x0 + 16] = False
    edge = nd.binary_dilation(out, iterations=2)
    al = np.where(out, 0, np.where(edge, np.clip((236 - l) / 166, 0, 1), 1.)) * nd.binary_dilation(bird)
    # цвет края берём изнутри, иначе остаётся светлая кайма
    idx = nd.distance_transform_edt(al <= .97, return_distances=False, return_indices=True)
    col = np.where((al < .97)[..., None], a[tuple(idx)], a)
    # белые крошки у самого края (между перьями, у когтей) гасим до цвета соседей, а сам край смягчаем
    l = col.mean(-1)
    near = nd.gaussian_filter(l * al, 3) / np.maximum(nd.gaussian_filter(al, 3), .05)
    rim = np.clip((4 - nd.distance_transform_edt(al > .02)) / 2, 0, 1)
    col = col * (1 - rim * (1 - np.minimum(1, near / np.maximum(l, 1))))[..., None]
    al = np.minimum(al, nd.gaussian_filter(al, .7) * 1.15)
    cx, cy = EYE.get(key, FLY_EYE)
    im = Image.new('RGBA', (S, S))
    im.paste(Image.fromarray(np.dstack([col, al * 255]).astype(np.uint8)), (cx - (ex - x0), cy - (ey - y0)))
    return np.array(im).astype(np.float32)

def poly(pts, blur=0):
    m = Image.new('L', (S, S))
    ImageDraw.Draw(m).polygon([(x * K, y * K) for x, y in pts], fill=255)
    return np.array(m.filter(ImageFilter.GaussianBlur(blur)) if blur else m).astype(np.float32) / 255

# серая «жилетка» у серого ворона: спина, грудь, живот; голова, крылья и хвост чёрные
VEST = {
    'st': [(288, 250), (325, 232), (346, 238), (364, 256), (380, 272), (393, 294), (416, 296), (398, 332), (370, 362), (332, 385), (325, 402), (240, 406), (190, 396), (200, 383), (250, 372), (310, 350), (355, 325), (374, 295), (369, 268), (340, 255)],
    'f1': [(325, 238), (352, 215), (362, 245), (357, 280), (310, 312), (250, 322), (190, 314), (180, 292), (200, 274), (260, 262), (315, 245)],
    'f3': [(320, 246), (352, 215), (362, 245), (357, 280), (310, 312), (250, 322), (195, 314), (188, 294), (240, 276), (290, 264)],
    'f4': [(135, 235), (200, 212), (290, 204), (347, 210), (358, 235), (354, 266), (330, 288), (324, 262), (310, 248), (250, 240), (180, 245), (128, 256)],
    'f5': [(170, 222), (290, 204), (347, 210), (358, 235), (354, 266), (338, 280), (326, 256), (290, 240), (230, 242), (180, 255), (145, 259)],
    'f6': [(322, 222), (347, 215), (360, 240), (357, 274), (330, 290), (290, 308), (245, 312), (240, 300), (275, 270), (300, 235)],
}
VEST['f2'] = VEST['f1']

def paint(key, skin):
    a = cut(key)
    rgb, al = a[..., :3], a[..., 3] / 255
    l = rgb.mean(-1) / 255
    ex, ey = EYE.get(key, FLY_EYE)
    y, x = np.mgrid[:S, :S]
    dark = 255 * np.clip((rgb / 255) ** .86 * 1.22, 0, 1)      # чуть светлее, чтобы перья читались на тёмном лесу
    if key == 'st':
        legs = np.clip((y - 408) / 12, 0, 1)[..., None]
        dark = dark * (1 - legs) + np.clip(dark * 1.08 + 6, 0, 205) * legs
    around = nd.gaussian_filter(l * al, 10) / np.maximum(nd.gaussian_filter(al, 10), .05)
    grain = np.clip(l / np.maximum(around, .04), 0, 2)[..., None]  # рисунок пера без общей темноты
    out = dark
    if skin == 'grey':
        vest = np.array([172, 167, 154], np.float32) * np.clip(.42 + .56 * grain, 0, 1.35)
        m = poly(VEST[key], 3)[..., None]
        out = dark * (1 - m) + vest * m
    if skin == 'white':
        form = np.clip(around / .22, .55, 1.15)[..., None]
        out = np.array([238, 230, 211], np.float32) * np.clip(.38 + .56 * grain, 0, 1.08) * (.72 + .28 * form)
        horn = np.array([224, 160, 112], np.float32) * np.clip(.35 + 1.5 * l[..., None], 0, 1.15)
        d = np.array([(6, -7), (22, -13), (50, -10), (84, 14), (86, 24), (55, 22), (4, 13)]) if key == 'st' else np.array([(6, 0), (20, -10), (45, -8), (84, 12), (86, 22), (50, 20), (4, 14)])
        m = poly((d + (ex, ey)) / K, 1)[..., None]
        if key == 'st': m = np.maximum(m, (np.clip((y - 408) / 10, 0, 1) * (x > 212))[..., None])
        out = out * (1 - m) + horn * m
        r = np.hypot(x - ex, y - ey)
        ring = np.clip(8.5 - r, 0, 1)[..., None]
        eye = np.where((r < 3.6)[..., None], 18., np.array([196, 48, 40], np.float32))
        eye = np.where((l > .75)[..., None], 245., eye)
        out = out * (1 - ring) + eye * ring
    # тонкий лунный свет по верхнему краю со стороны луны
    lit = np.clip(al - nd.shift(al, (2.2, -1.6), order=1), 0, 1)[..., None] * (.0 if skin == 'white' else .5)
    out = out * (1 - lit) + np.array([214, 214, 190], np.float32) * lit
    return np.dstack([np.clip(out, 0, 255), al * 255])

# --- промежуточные кадры: одни и те же места двух рисунков (кончики перьев, плечо, хвост) сводятся вместе ---
PTS = {
    'f1': [(238, 53), (207, 22), (178, 22), (152, 37), (135, 60), (127, 87), (125, 115), (128, 150), (133, 188), (145, 225), (180, 268), (290, 160), (322, 235),
           (355, 37), (345, 22), (318, 20), (295, 28), (270, 42), (255, 68), (350, 130), (335, 215), (75, 335), (230, 320), (300, 300), (180, 290)],
    'f2': [(203, 85), (160, 72), (128, 80), (105, 97), (90, 122), (87, 146), (88, 165), (95, 190), (108, 212), (130, 240), (182, 270), (270, 145), (322, 235),
           (370, 102), (352, 97), (338, 95), (312, 100), (285, 117), (268, 145), (383, 160), (345, 215), (75, 335), (230, 318), (300, 300), (180, 290)],
    'f3': [(160, 192), (115, 192), (80, 198), (50, 208), (35, 222), (33, 235), (35, 247), (60, 257), (75, 268), (110, 272), (190, 280), (200, 196), (315, 243),
           (312, 198), (300, 194), (290, 192), (275, 192), (262, 193), (255, 196), (312, 205), (322, 215), (88, 335), (230, 318), (300, 300), (188, 300)],
    'f4': [(272, 347), (228, 370), (190, 390), (150, 395), (120, 385), (107, 365), (118, 340), (125, 320), (128, 270), (322, 265), (250, 250), (33, 297), (330, 285), (180, 225), (100, 265)],
    'f5': [(385, 392), (365, 438), (305, 455), (245, 440), (220, 420), (205, 400), (185, 370), (170, 340), (162, 295), (350, 280), (290, 250), (65, 300), (370, 280), (190, 235), (110, 270)],
}
STILL = [(0, 0), (500, 0), (0, 500), (500, 500), (390, 234), (465, 252), (415, 250), (385, 217)]
# крыло меняет сторону, общих точек почти нет: сводим только тело
BODY = {'f3': [(88, 335), (290, 303), (188, 300), (300, 212)], 'f4': [(33, 297), (330, 285), (110, 265), (290, 211)]}

def between(a, b, t, pa, pb):
    pa, pb = (np.array(p + STILL, float) * K for p in (pa, pb))
    to = pa * (1 - t) + pb * t
    g = np.stack(np.meshgrid(np.arange(0, S, 4), np.arange(0, S, 4)), -1).reshape(-1, 2).astype(float)
    def warp(im, p):
        f = RBFInterpolator(to, p, kernel='thin_plate_spline', smoothing=5)(g).reshape(S // 4, S // 4, 2)
        mx, my = (nd.zoom(f[..., c], 4, order=1, grid_mode=True, mode='nearest') for c in (0, 1))
        im = np.dstack([im[..., :3] * im[..., 3:] / 255, im[..., 3]])
        return np.stack([nd.map_coordinates(im[..., c], [my, mx], order=1) for c in range(4)], -1)
    o = warp(a, pa) * (1 - t) + warp(b, pb) * t
    o[..., :3] = np.where(o[..., 3:] > 1, o[..., :3] * 255 / np.maximum(o[..., 3:], 1), 0)
    return o

# --- новогодний наряд: шапка и шарф с прежнего рисунка ворона ---
def dress(name, pts, red):
    a = np.array(Image.open(f'{SRC}/{name}.webp').convert('RGBA').resize((1000, 1000), Image.LANCZOS)).astype(np.float32)
    m = Image.new('L', (1000, 1000)); ImageDraw.Draw(m).polygon(pts, fill=255)
    m = np.array(m) > 0
    if red:
        hot = (a[..., 0] > 95) & (a[..., 0] > a[..., 2] * 1.7) & (a[..., 1] < a[..., 0] * .62)
        m &= nd.binary_closing(hot, iterations=5)
        lab, n = nd.label(m); m = lab == 1 + np.argmax(nd.sum(m, lab, range(1, n + 1)))
        m = nd.binary_fill_holes(m)
    a[..., 3] *= nd.gaussian_filter(m.astype(np.float32), 1.2)
    return Image.fromarray(a.astype(np.uint8))

HAT = [(240, 250), (290, 180), (380, 60), (520, 40), (700, 80), (785, 120), (790, 192), (768, 184), (740, 172), (690, 170), (640, 190), (590, 225), (540, 268), (512, 310), (490, 347), (465, 362), (430, 352), (410, 290), (420, 235), (400, 235), (395, 330), (340, 395), (250, 360)]
SCARF = [(430, 350), (600, 350), (850, 420), (850, 560), (920, 820), (720, 820), (590, 720), (650, 560), (430, 430)]
SCARF_FLY = [(360, 560), (540, 570), (600, 545), (700, 590), (830, 610), (830, 650), (800, 720), (750, 720), (750, 850), (590, 800), (650, 700), (560, 640), (440, 710), (360, 650)]

def put(base, piece, src, dst, scale, turn):
    """Точка src наряда ложится в точку dst холста; turn — поворот по часовой."""
    c, s = np.cos(np.radians(turn)) / scale, np.sin(np.radians(turn)) / scale
    small = piece.filter(ImageFilter.GaussianBlur(.35 / scale))
    layer = small.transform((S, S), Image.AFFINE, (c, s, src[0] - c * dst[0] - s * dst[1], -s, c, src[1] + s * dst[0] - c * dst[1]), Image.BICUBIC)
    return Image.alpha_composite(base, layer)

def clothe(im, stand):
    if stand:
        im = put(im, dress('shapka_sidit', SCARF, True), (640, 430), (383, 256), .30, 8)
        return put(im, dress('shapka_sidit', HAT, False), (693, 238), (405, 222), .30, 8)
    im = put(im, dress('shapka_letit', SCARF_FLY, True), (690, 630), (352, 250), .26, 42)
    return put(im, dress('shapka_sidit', HAT, False), (693, 238), (398, 243), .27, 24)

def finish(a, skin, stand):
    im = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
    return clothe(im, stand) if skin == 'newyear' else im

def snow(st, thick, spans, seed):
    """Снег, который лёг на птицу сверху: сугробик по верхнему краю, где не слишком круто."""
    al = np.array(st)[..., 3] > 128
    top = np.where(al.any(0), al.argmax(0), S).astype(float)
    rnd = np.random.default_rng(seed)
    up, down = np.zeros(S), np.zeros(S)
    line = nd.gaussian_filter1d(top, 2.5)
    for a, b in spans:
        x = np.arange(a, b)
        t = (x - a) / (b - a - 1)
        steep = np.clip(1.6 - np.abs(np.gradient(nd.gaussian_filter1d(top[a:b], 4))), .15, 1)
        lump = 1 + .55 * nd.gaussian_filter1d(rnd.normal(size=b - a), 10) * 5
        body = np.clip(4 * np.minimum(t, 1 - t), 0, 1) ** .6 * nd.gaussian_filter1d(steep, 5) * np.clip(lump, .55, 1.6)
        up[a:b] = thick * body
        # нижний край рваный: снег затекает между перьями
        down[a:b] = thick * body * (.55 + .5 * np.clip(nd.gaussian_filter1d(rnd.normal(size=b - a), 2.2) * 2.6, -.8, 1.6))
        line[a:b] = nd.gaussian_filter1d(top[a:b], 2)
    y = np.arange(S)[:, None]
    k = np.clip(np.minimum(y - (line - up), line + down - y) + .5, 0, 1) * (up > .4)
    k = nd.gaussian_filter(k, .8)
    depth = np.clip((y - (line - up)) / np.maximum(up + down, 1), 0, 1)[..., None]
    col = np.array([247, 248, 246], np.float32) * (1 - depth) + np.array([176, 194, 206], np.float32) * depth
    col = col + (nd.gaussian_filter(rnd.normal(size=(S, S)), 1.1) * 26)[..., None]
    return Image.fromarray(np.dstack([np.clip(col, 0, 255), k * 255]).astype(np.uint8))

# где лежит снег: у обычного голова и спина, у новогоднего шапка, помпон и спина
DRIFT = {'plain': [(362, 430), (178, 338)], 'newyear': [(318, 424), (276, 304), (170, 264)]}

def bake(skin):
    st = finish(paint('st', skin), skin, True)
    if skin in ('black', 'newyear'):
        kind = 'newyear' if skin == 'newyear' else 'plain'
        for i, thick in enumerate((5, 11)):
            snow(st, thick, DRIFT[kind], 5).save(f'{OUT}/snow_{kind}_{i + 1}.webp', quality=88, method=6)
    st.save(f'{OUT}/crow_{skin}_stand.webp', quality=90, method=6)
    if skin == 'newyear':  # позы и полёт у него от чёрного ворона, а наряд лежит отдельно и колышется
        return
    f = {k: paint(k, skin) for k in ('f1', 'f2', 'f3', 'f4', 'f5', 'f6')}
    mid = lambda a, b, t, p=PTS: between(f[a], f[b], t, p[a], p[b])
    # крылья вверх → вниз, последний кадр — подъём крыла (порядок взмаха в ui/CrowArt.kt)
    frames = [f['f1'], mid('f1', 'f2', 1 / 3), mid('f1', 'f2', 2 / 3), f['f2'], mid('f2', 'f3', 1 / 3), mid('f2', 'f3', 2 / 3),
              f['f3'], mid('f3', 'f4', .5, BODY), f['f4'], mid('f4', 'f5', .5), f['f5'], f['f6']]
    sheet = Image.new('RGBA', (CELL * 4, CELL * 3))
    for i, a in enumerate(frames):
        sheet.paste(finish(a, skin, False).crop(BOX).resize((CELL, CELL), Image.LANCZOS), (i % 4 * CELL, i // 4 * CELL))
    sheet.save(f'{OUT}/crow_{skin}_fly.webp', quality=86, method=6)

# --- позы: ходит, чистит перья, чешется, присел, прыгнул, клюёт, каркает (src/pozy.png) ---
GROW = 1.1   # птица на этом листе чуть мельче сидящей
# рамка на рисунке, глаз на рисунке, куда попадает глаз на холсте по x, на сколько голова наклонена, смотрит ли назад
POSES = {'walk': ((10, 60, 445, 400), (355, 118), 407, 0, False), 'preen': ((900, 50, 1275, 400), (1160, 121), 318, 46, True),
         'scratch': ((1315, 90, 1760, 400), (1692, 166), 430, 30, False), 'crouch': ((10, 600, 455, 850), (371, 642), 420, 0, False),
         'jump': ((440, 460, 875, 800), (792, 580), 404, 0, False), 'peck': ((875, 590, 1290, 830), (1231, 737), 430, 72, False),
         'caw': ((1330, 495, 1762, 840), (1666, 543), 410, -20, False)}
GROUND = 491  # где на холсте лапы

def cut_pose(key):
    (x0, y0, x1, y1), (ex, ey), tx, _, _ = POSES[key]
    im = Image.open(f'{SRC}/pozy.png').convert('RGB').crop((x0, y0, x1, y1))
    im = im.resize((round(im.width * GROW), round(im.height * GROW)), Image.LANCZOS)
    a = np.array(im).astype(np.float32); l = a.mean(-1)
    lab, n = nd.label(l < 215)
    bird = lab == 1 + np.argmax(nd.sum(lab > 0, lab, range(1, n + 1)))   # крошки под клювом сюда не попадают
    wl, wn = nd.label(l > 228)
    out = np.isin(wl, 1 + np.flatnonzero(nd.sum(wl > 0, wl, range(1, wn + 1)) >= 12))
    gx, gy = round((ex - x0) * GROW), round((ey - y0) * GROW)
    out[gy - 9:gy + 9, gx - 9:gx + 9] = False
    edge = nd.binary_dilation(out, iterations=2)
    al = np.where(out, 0, np.where(edge, np.clip((236 - l) / 166, 0, 1), 1.)) * nd.binary_dilation(bird)
    idx = nd.distance_transform_edt(al <= .97, return_distances=False, return_indices=True)
    col = np.where((al < .97)[..., None], a[tuple(idx)], a)
    l = col.mean(-1)
    near = nd.gaussian_filter(l * al, 3) / np.maximum(nd.gaussian_filter(al, 3), .05)
    rim = np.clip((4 - nd.distance_transform_edt(al > .02)) / 2, 0, 1)
    col = col * (1 - rim * (1 - np.minimum(1, near / np.maximum(l, 1))))[..., None]
    al = np.minimum(al, nd.gaussian_filter(al, .7) * 1.15)
    feet = np.flatnonzero((al > .5).any(1)).max()
    top = GROUND - feet - (22 if key == 'jump' else 0)
    big = Image.new('RGBA', (S, S))
    big.paste(Image.fromarray(np.dstack([col, al * 255]).astype(np.uint8)), (tx - gx, top))
    return np.array(big).astype(np.float32), (tx, top + gy)

def legs(a, back, front):
    """Другой шаг: задняя и передняя лапы поворачиваются в бедре, тело остаётся на месте."""
    im = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
    y, x = np.mgrid[:S, :S]
    under = (a[..., 3] > 0) & (x > np.where(y > 432, 140, 185))
    r = under & (y > 398)                          # лапа заходит под перья, чтобы в бедре не было щели
    body = ~(under & (y > 412 + 5 * np.sin(x * 1.1)))
    hip = {'b': (207, 405), 'f': (334, 411)}
    part = lambda m: Image.fromarray(np.dstack([a[..., :3], a[..., 3] * m]).astype(np.uint8))
    out = Image.new('RGBA', (S, S))
    for m, h, turn in ((r & (x >= 268), hip['f'], front), (r & (x < 268), hip['b'], back)):
        out.alpha_composite(part(m).rotate(turn, Image.BICUBIC, center=h))
    out.alpha_composite(part(body))
    a = np.array(out).astype(np.float32)
    return a, GROUND - np.flatnonzero((a[..., 3] > 128).any(1)).max()

def pose(key, skin, turn=None):
    a, (ex, ey) = cut_pose(key)
    if turn:
        a, dy = legs(a, *turn)
        a = np.roll(a, dy, 0); ey += dy
    rgb, al = a[..., :3], a[..., 3] / 255
    l = rgb.mean(-1) / 255
    y, x = np.mgrid[:S, :S]
    dark = 255 * np.clip((rgb / 255) ** .92 * 1.08, 0, 1)
    around = nd.gaussian_filter(l * al, 10) / np.maximum(nd.gaussian_filter(al, 10), .05)
    grain = np.clip(l / np.maximum(around, .04), 0, 2)[..., None]
    out = dark
    _, (sx, sy), _, tilt, back = POSES[key]
    here = lambda pts: [(((px - sx) * GROW + ex) / K, ((py - sy) * GROW + ey) / K) for px, py in pts]  # с рисунка на холст
    if skin == 'grey':
        vest = np.array([172, 167, 154], np.float32) * np.clip(.42 + .56 * grain, 0, 1.35)
        m = poly(here(VEST2[key]), 3)[..., None]
        out = dark * (1 - m) + vest * m
    if skin == 'white':
        form = np.clip(around / .22, .55, 1.15)[..., None]
        out = np.array([238, 230, 211], np.float32) * np.clip(.38 + .56 * grain, 0, 1.08) * (.72 + .28 * form)
        horn = np.array([224, 160, 112], np.float32) * np.clip(.35 + 1.5 * l[..., None], 0, 1.15)
        m = poly(here(BEAK2[key]), 1)[..., None]
        shin = np.clip((y - (430 if key != 'jump' else 418)) / 10, 0, 1) * (x > (225 if key in ('preen', 'scratch', 'caw') else 130))
        m = np.maximum(m, shin[..., None])
        out = out * (1 - m) + horn * m
        r = np.hypot(x - ex, y - ey)
        if key != 'scratch':  # когда чешется, жмурится
            ring = np.clip(8.5 - r, 0, 1)[..., None]
            eye = np.where((r < 3.6)[..., None], 18., np.array([196, 48, 40], np.float32))
            out = out * (1 - ring) + np.where((l > .75)[..., None], 245., eye) * ring
    lit = np.clip(al - nd.shift(al, (2.2, -1.6), order=1), 0, 1)[..., None] * (.0 if skin == 'white' else .5)
    out = out * (1 - lit) + np.array([214, 214, 190], np.float32) * lit
    im = Image.fromarray(np.dstack([np.clip(out, 0, 255), al * 255]).astype(np.uint8))
    if skin != 'newyear':
        return im
    bare = im
    im = Image.new('RGBA', (S, S))  # только наряд
    c, s = np.cos(np.radians(tilt)), np.sin(np.radians(tilt))
    at = lambda dx, dy: (ex + c * dx - s * dy, ey + s * dx + c * dy)
    if back:  # голова повёрнута назад: наряжаем зеркально
        im = im.transpose(Image.FLIP_LEFT_RIGHT); ex = S - 1 - ex
        im = put(im, dress('shapka_sidit', HAT, False), (693, 238), at(-2, 3), .28, 8 + tilt)
        return im.transpose(Image.FLIP_LEFT_RIGHT)
    dx, dy, more = {'peck': (-66, 12, -46), 'scratch': (-84, 6, -26), 'caw': (-26, 36, 14)}.get(key, (-24, 37, 0))
    im = put(im, dress('shapka_sidit', SCARF, True), (640, 430), at(dx, dy), .29, 8 + tilt + more)
    if key in ('scratch', 'peck'):  # здесь шарф лежит на шее и за край птицы не торчит
        im.putalpha(Image.fromarray(np.where((y < ey + (40 if key == 'scratch' else 99)) & (al < .3), np.minimum(np.array(bare)[..., 3], np.array(im)[..., 3]), np.array(im)[..., 3]).astype(np.uint8)))
    return put(im, dress('shapka_sidit', HAT, False), (693, 238), at(-2, 3), .29, 8 + tilt)

# серая «жилетка» и клюв на рисунке поз
VEST2 = {
    'walk': [(300, 140), (328, 150), (345, 158), (372, 160), (378, 175), (365, 205), (340, 240), (300, 270), (285, 298), (250, 302), (215, 298), (180, 292), (165, 280), (230, 262), (290, 235), (325, 215), (338, 195), (332, 175), (310, 165), (270, 158)],
    'preen': [(1250, 130), (1262, 160), (1262, 200), (1235, 255), (1195, 285), (1165, 310), (1110, 315), (1060, 305), (1040, 290), (1120, 275), (1190, 250), (1235, 215), (1240, 180), (1225, 160)],
    'scratch': [(1560, 150), (1600, 140), (1625, 165), (1630, 195), (1615, 225), (1590, 250), (1570, 290), (1520, 305), (1470, 295), (1450, 280), (1530, 250), (1585, 215), (1605, 185), (1590, 165)],
    'crouch': [(280, 638), (318, 632), (340, 655), (350, 680), (335, 710), (295, 735), (240, 760), (180, 765), (150, 745), (240, 725), (300, 712), (318, 690), (305, 660)],
    'jump': [(735, 580), (758, 575), (770, 600), (775, 625), (750, 660), (700, 695), (640, 715), (590, 705), (570, 690), (620, 655), (680, 640), (725, 610)],
    'peck': [(1120, 612), (1165, 615), (1215, 650), (1235, 690), (1205, 705), (1180, 725), (1140, 735), (1080, 738), (1040, 722), (1100, 712), (1160, 695), (1180, 665), (1160, 635)],
    'caw': [(1590, 570), (1620, 585), (1650, 590), (1690, 600), (1690, 630), (1660, 680), (1625, 720), (1590, 745), (1530, 745), (1490, 735), (1475, 722), (1560, 700), (1620, 660), (1638, 630), (1625, 605), (1585, 597)],
}
BEAK2 = {
    'walk': [(366, 116), (395, 108), (425, 118), (436, 133), (400, 137), (364, 133)], 'preen': [(1158, 133), (1135, 140), (1118, 170), (1122, 185), (1135, 180), (1160, 152)],
    'scratch': [(1688, 178), (1712, 172), (1740, 195), (1750, 218), (1720, 208), (1684, 196)], 'crouch': [(382, 643), (405, 636), (438, 652), (447, 670), (410, 666), (380, 662)],
    'jump': [(803, 582), (825, 573), (858, 588), (867, 605), (830, 602), (801, 598)], 'peck': [(1224, 748), (1252, 748), (1250, 790), (1243, 815), (1232, 790)],
    'caw': [(1680, 540), (1700, 518), (1748, 512), (1752, 520), (1710, 535), (1700, 550), (1725, 562), (1753, 575), (1745, 582), (1705, 575), (1680, 558)],
}
# порядок клеток листа поз, такой же в ui/CrowArt.kt
CELLS = [('walk', None), ('walk', (13, -22)), ('walk', (24, -40)), ('preen', None), ('scratch', None), ('crouch', None), ('jump', None), ('peck', None), ('caw', None)]

def poses(skin):
    sheet = Image.new('RGBA', (CELL * 3, CELL * 3))
    for i, (k, t) in enumerate(CELLS):
        sheet.paste(pose(k, skin, t).resize((CELL, CELL), Image.LANCZOS), (i % 3 * CELL, i // 3 * CELL))
    sheet.save(f'{OUT}/crow_{skin}_pose.webp', quality=86, method=6)

PIECE = 256

def wear():
    """Шапка и шарф без ворона: стоит, летит, потом девять поз. Напечатанные углы клеток вписаны в ui/CrowWear.kt."""
    empty = Image.new('RGBA', (S, S))
    layers = [clothe(empty, True), clothe(empty, False)] + [pose(k, 'newyear', t) for k, t in CELLS]
    sheet = Image.new('RGBA', (PIECE * 4, PIECE * 3))
    for i, im in enumerate(layers):
        x0, y0, x1, y1 = Image.fromarray(np.where(np.array(im)[..., 3] > 3, 255, 0).astype(np.uint8)).getbbox()
        assert x1 - x0 <= PIECE and y1 - y0 <= PIECE
        x, y = min(max((x0 + x1 - PIECE) // 2, 0), S - PIECE), min(max((y0 + y1 - PIECE) // 2, 0), S - PIECE)
        print(i, x, y)
        sheet.paste(im.crop((x, y, x + PIECE, y + PIECE)), (i % 4 * PIECE, i // 4 * PIECE))
    sheet.save(f'{OUT}/crow_newyear_wear.webp', quality=90, method=6)

if __name__ == '__main__':
    with Pool() as p:
        p.map(bake, ['black', 'grey', 'white', 'newyear'])
        p.map(poses, ['black', 'grey', 'white'])
    wear()
