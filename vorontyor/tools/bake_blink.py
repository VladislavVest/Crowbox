# Закрытые веки для моргания: python3 bake_blink.py папка_res. Пишет drawable-nodpi/blink_*.webp и печатает верх и низ глаз.
import sys
import numpy as np
from scipy import ndimage
from PIL import Image, ImageDraw, ImageFilter

# примерные середины глаз на кадрах 480 на 480; у joy глаза и так закрыты
EYES = dict(lamps=[(134,186),(217,160)], ask=[(168,177),(264,152)], bill=[(171,147),(268,122)], box=[(139,189),(223,165)], cable=[(172,232),(255,234)],
    light=[(170,232),(244,207)], plug=[(153,194),(235,172)],
    red=[(157,215),(250,211)], unplug=[(152,217),(228,205)], wait=[(182,260),(267,240)],
    body=[(178,164),(265,149)],wrench=[(193,179),(278,159)],wire=[(195,195),(285,179)],whole=[(187,177),(274,155)],down=[(220,216),(300,207)],shrug=[(191,196),(284,164)],phone=[(203,193),(285,169)],ring=[(201,175),(283,155)],hello=[(201,182),(294,157)])
SOFT = {"ask", "hello", "wait"}  # на первом листе у глаз мягкая светлая кайма
Y, X = np.mgrid[:480, :480]
for name, seeds in EYES.items():
    path = sys.argv[1] + "/drawable-nodpi/%s_" + name + ".webp"
    im = Image.open(path % ("part" if name == "body" else "crow")).convert("RGBA"); a = np.asarray(im).astype(int)
    white = (a[..., :3].min(2) > 135) & (np.ptp(a[..., :3], 2) < 75) & (a[..., 3] > 250)
    out = Image.new("RGBA", im.size); top, bottom = 480, 0
    for sx, sy in seeds:
        near = white & ((X - sx) ** 2 + (Y - sy) ** 2 < 46 ** 2)
        lab, n = ndimage.label(near)
        eye = np.isin(lab, [i for i in range(1, n + 1) if (((X - sx) ** 2 + (Y - sy) ** 2 < 24 ** 2) & (lab == i)).any() and (lab == i).sum() > 40])
        ys, xs = np.where(eye)
        t = np.linspace(0, 2 * np.pi, 72, endpoint=False)
        hull = np.ones(eye.shape, bool)  # зрачок у края белка тоже внутри
        for c, d in zip(np.cos(t), np.sin(t)): hull &= X * c + Y * d <= (xs * c + ys * d).max() + .5
        ring = ndimage.binary_dilation(hull, iterations=16) & ~ndimage.binary_dilation(hull, iterations=8)
        col = np.median(a[ring & (a[..., 3] > 250) & (a[..., :3].max(2) < 90)][:, :3], 0)
        big = ndimage.binary_dilation(hull, iterations=7 if name in SOFT else 4)
        lid = Image.new("RGBA", im.size, tuple(int(v) for v in col) + (255,))
        out.paste(lid, (0, 0), Image.fromarray((big * 255).astype("uint8")).filter(ImageFilter.GaussianBlur(1.2)))
        x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
        arc = Image.new("L", (1920, 1920)); d = ImageDraw.Draw(arc)
        r = (y1 - y0) * .3; cy = y0 + (y1 - y0) * .5
        d.arc([x0 * 4, (cy - r) * 4, x1 * 4, (cy + r) * 4], 12, 168, fill=255, width=18)
        out.paste((10, 8, 9, 255), (0, 0), arc.resize(im.size, Image.LANCZOS))
        top = min(top, y0 - 6); bottom = max(bottom, y1 + 6)
    out.save(path % "blink", quality=88, method=6)
    print(name, top, bottom)
