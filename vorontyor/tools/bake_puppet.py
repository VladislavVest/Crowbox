# Ворон из частей (тело без каски и правого крыла, каска, крылья), чтобы сценки были плавными, а не из кадров.
# python3 bake_puppet.py папка_res   (после bake_frames.py). Печатает размер и место каждой части на поле 480 на 480.
import os, sys
import numpy as np
from scipy import ndimage
from PIL import Image, ImageDraw, ImageFilter
D = sys.argv[1] + "/drawable-nodpi/"
load = lambda n: np.asarray(Image.open(D + f"crow_{n}.webp").convert("RGBA")).astype(float)
def poly(points, soft=1.0):
    m = Image.new("L", (1920, 1920)); ImageDraw.Draw(m).polygon([(x * 4, y * 4) for x, y in points], fill=255)
    return np.asarray(m.resize((480, 480), Image.LANCZOS).filter(ImageFilter.GaussianBlur(soft))).astype(float) / 255
def big(a, least=400):  # только крупные куски, без крошек от соседних деталей
    lab, n = ndimage.label(a[..., 3] > 40); size = np.bincount(lab.ravel()); ok = np.isin(lab, [i for i in range(1, n + 1) if size[i] >= least])
    a = a.copy(); a[..., 3] *= ndimage.binary_dilation(ok, iterations=2); return a
def part(n, points, soft=1.0): a = load(n); a[..., 3] *= poly(points, soft); return big(a)
def move(a, dx, dy): return ndimage.shift(a, (dy, dx, 0), order=0)
def over(a, b):
    x, y = a[..., 3:] / 255, b[..., 3:] / 255; o = y + x * (1 - y)
    return np.dstack([(b[..., :3] * y + a[..., :3] * x * (1 - y)) / np.maximum(o, 1e-3), o[..., 0] * 255])
def save(n, a):
    im = Image.fromarray(a.clip(0, 255).round().astype("uint8"), "RGBA"); box = im.getchannel("A").point(lambda v: 255 if v > 6 else 0).getbbox()
    box = (max(box[0] - 2, 0), max(box[1] - 2, 0), min(box[2] + 2, 480), min(box[3] + 2, 480))
    im.crop(box).save(D + f"part_{n}.webp", quality=90, method=6); print(n, box)

# тело: «фонарик» без крыла, правый бок взят из «приподнял каску»
t = load("torch"); t[..., 3] *= 1 - poly([(284, 238), (300, 243), (321, 222), (321, 90), (480, 60), (480, 400), (318, 372), (300, 300), (290, 262)], .6)
flank = move(part("lift", [(286, 238), (308, 246), (318, 268), (328, 290), (345, 300), (345, 420), (270, 420), (285, 340)], 1.5), -14, -3)
neck = np.zeros((480, 480, 4)); neck[..., :3] = (44, 36, 36); neck[..., 3] = 255 * poly([(272, 226), (296, 230), (302, 244), (308, 262), (286, 262), (272, 246)], .8)  # щель под подбородком
b = big(over(over(neck, flank), t)).clip(0, 255).round().astype("uint8")
Image.fromarray(b, "RGBA").save(D + "part_body.webp", quality=90, method=6)  # без обрезки: его гнёт сетка
# каска: всё оранжевое сверху
c = load("calm"); r, g, b = c[..., 0], c[..., 1], c[..., 2]
hat = (r > 85) & (r - b > 38) & (np.mgrid[:480, :480][0] < 245); hat = ndimage.binary_closing(hat, iterations=5)
lab, n = ndimage.label(hat); hat = ndimage.binary_fill_holes(lab == np.bincount(lab.ravel())[1:].argmax() + 1)
m = np.asarray(Image.fromarray((ndimage.binary_dilation(hat, iterations=1) * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(.7))) / 255.
c[..., 3] *= m; save("hat", move(c, -25, -15))
save("rest", part("calm", [(318, 262), (330, 262), (372, 300), (372, 400), (312, 400), (330, 370), (338, 330), (330, 290)]))
u = load("lift"); orange = ndimage.binary_dilation((u[..., 0] - u[..., 2] > 50), iterations=2)
w = part("lift", [(255, 72), (268, 62), (300, 55), (350, 80), (392, 140), (392, 230), (365, 290), (328, 296), (317, 268), (322, 230), (318, 200), (302, 165), (288, 122), (262, 88)]); w[..., 3] *= ~orange
save("up", big(w))
save("torch", part("torch", [(298, 246), (322, 232), (322, 160), (412, 160), (412, 240), (400, 330), (350, 362), (316, 360), (318, 320), (306, 290), (292, 262)]))
save("wrench", part("wrench", [(296, 262), (330, 225), (328, 150), (420, 150), (420, 330), (380, 350), (328, 352), (312, 310), (300, 290)]))
for n in ("calm", "smile", "reach", "lift", "hat", "dig", "torch", "shine"): os.remove(D + f"crow_{n}.webp")  # только заготовки
