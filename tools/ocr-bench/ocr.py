"""Повторяет чтение картинки в Crowbox (Ocr.read) через tesseract CLI, с вариантами."""
import subprocess, sys, json, os, io, time
from PIL import Image, ImageOps, ImageFilter
import numpy as np

def tsv(img, tessdir, psm):
    buf = io.BytesIO(); img.save(buf, 'PNG')
    out = subprocess.run(['tesseract', 'stdin', 'stdout', '--tessdata-dir', tessdir, '-l', 'rus+eng', '--psm', str(psm), 'tsv'],
                         input=buf.getvalue(), capture_output=True, timeout=60, env={**__import__('os').environ, 'OMP_THREAD_LIMIT': '1'}).stdout.decode('utf-8', 'replace')
    rows = [r.split('\t') for r in out.splitlines()[1:]]
    return [r for r in rows if len(r) >= 12]

def lines_of(rows, scale=1.0, yoff=0):
    """Строки как в приложении: слова с низкой уверенностью выкидываем, высота строки по рамке строки."""
    heights, words, order = {}, {}, []
    for r in rows:
        lvl = int(r[0]); key = (r[2], r[3], r[4])
        if lvl == 4:
            heights[key] = int(int(r[9]) / scale); order.append(key); words[key] = []
        elif lvl == 5:
            w = r[11].strip(); conf = float(r[10])
            need = 45 if any(c.isdigit() for c in w) else 60
            if w and conf >= need: words.setdefault(key, []).append(w)
    lines, hs = [], []
    for k in order:
        l = ' '.join(words.get(k, [])).strip()
        if l: lines.append(l); hs.append(heights[k])
    return lines, hs

def lum(a): return (a[..., 0] * 3 + a[..., 1] * 6 + a[..., 2]) / 10

def bright_words(img, tessdir, median):
    a = np.asarray(img.convert('RGB')).astype(np.int32)
    bw = Image.fromarray(np.where(lum(a) > 170, 0, 255).astype('uint8'))
    rows = tsv(bw, tessdir, 11)
    out = []
    for r in rows:
        if int(r[0]) != 5: continue
        w = r[11].strip().strip('.,!?:;«»"\'()—-'); conf = float(r[10]); h = int(r[9])
        if len(w) >= 4 and all(c.isalpha() or c == '-' for c in w) and conf >= 70 and h >= median * 2.5:
            out.append((w, h, int(r[7]), int(r[6])))
    return out

def light_mask(img):
    """Светлые буквы на тёмном или цветном (кнопки, пузыри переписки, надписи на картинке): чёрным по белому."""
    a = np.asarray(img.convert('RGB')).astype(np.int32)
    L = lum(a)
    small = Image.fromarray(L.astype('uint8')).resize((img.size[0] // 8, img.size[1] // 8), Image.BILINEAR)
    small = small.filter(ImageFilter.BoxBlur(3)).resize(img.size, Image.BILINEAR)
    local = np.asarray(small).astype(np.int32)
    m = (L > 165) & (local < 150)
    return Image.fromarray(np.where(m, 0, 255).astype('uint8'))

def light_pass(img, tessdir, known, psm=11):
    rows = tsv(light_mask(img), tessdir, psm)
    L = lines_full(rows)
    out = []
    for l, h, rect, _ in L:
        ws = [w.strip('.,!?:;«»"()').lower() for w in l.split() if sum(c.isalpha() for c in w) >= 2]
        new = [w for w in ws if len(w) >= 3 and not any(k.startswith(w) or w.startswith(k) for k in known if len(k) >= 3)]
        if len(ws) and len(new) >= max(1, len(ws) // 2): out.append((l, h, rect[1]))
    return out

def read(path, tessdir='/tmp/td/fast', psm=3, scale=1.0, invert=False, bright=False, light=False, lpsm=11):
    img = Image.open(path).convert('RGB')
    if img.size[0] > 1080: img = img.resize((1080, int(img.size[1] * 1080 / img.size[0])))
    top = int(img.size[1] * 0.045)
    crop = img.crop((0, top, img.size[0], img.size[1]))
    dark = lum(np.asarray(crop.resize((36, 80))).astype(np.int32)).mean() < 90
    work = crop
    if invert and dark: work = ImageOps.invert(work)
    if scale != 1.0: work = work.resize((int(work.size[0] * scale), int(work.size[1] * scale)), Image.LANCZOS)
    t = time.time()
    lines, hs = lines_of(tsv(work, tessdir, psm), scale)
    extra = []
    if bright and dark and len(L) < 30:
        med = sorted(hs)[len(hs) // 2] if hs else 20
        bw = bright_words(crop, tessdir, med)
        bw.sort(key=lambda x: (x[2], x[3]))
        # слова одной высоты подряд — один заголовок
        groups = []
        for w, h, y, x in bw:
            if groups and abs(groups[-1][1] - h) <= h * 0.35 and y - groups[-1][2] < h * 2.2:
                groups[-1][0].append(w); groups[-1][2] = y
            else: groups.append([[w], h, y])
        extra = [(' '.join(g[0]), g[1]) for g in groups]
    if light:
        known = set(' '.join(lines).lower().split())
        extra += light_pass(crop, tessdir, known, lpsm)
    return {'lines': lines, 'heights': hs, 'extra': extra, 'sec': round(time.time() - t, 2), 'dark': bool(dark)}

if __name__ == '__main__':
    print(json.dumps(read(sys.argv[1]), ensure_ascii=False, indent=1))

def lines_full(rows):
    """Строки с рамками: (текст, высота, (x,y,w,h), слова с уверенностью)."""
    info, order = {}, []
    for r in rows:
        lvl = int(r[0]); key = (r[2], r[3], r[4])
        if lvl == 4: info[key] = [tuple(map(int, r[6:10])), []]; order.append(key)
        elif lvl == 5 and key in info:
            w = r[11].strip(); conf = float(r[10])
            if w: info[key][1].append((w, conf))
    out = []
    for k in order:
        rect, ws = info[k]
        keep = [w for w, c in ws if c >= (45 if any(ch.isdigit() for ch in w) else 60)]
        while keep and not any(ch.isalnum() for ch in keep[-1]): keep.pop()
        while keep and not any(ch.isalnum() for ch in keep[0]): keep.pop(0)
        l = ' '.join(keep).strip()
        if l: out.append([l, rect[3], rect, ws])
    return out

def reread_line(crop, rect, tessdir):
    x, y, w, h = rect; pad = int(h * 0.15)
    box = crop.crop((max(0, x - pad), max(0, y - pad), min(crop.size[0], x + w + pad), min(crop.size[1], y + h + pad)))
    s = 64 / box.size[1]
    small = box.resize((max(1, int(box.size[0] * s)), 64), Image.LANCZOS)
    ws = [(q[11].strip(), float(q[10])) for q in tsv(small, tessdir, 7) if int(q[0]) == 5 and q[11].strip()]
    ws = [(w, c) for w, c in ws if any(ch.isalnum() for ch in w)]
    if not ws: return None
    if min(c for _, c in ws) < 60 or sum(c for _, c in ws) / len(ws) < 75: return None
    return ' '.join(w for w, _ in ws)

def read_new(path, tessdir='/tmp/td/fast', reread=True, light=True, bright=True):
    img = Image.open(path).convert('RGB')
    if img.size[0] > 1080: img = img.resize((1080, int(img.size[1] * 1080 / img.size[0])))
    top = int(img.size[1] * 0.045)
    crop = img.crop((0, top, img.size[0], img.size[1]))
    dark = lum(np.asarray(crop.resize((36, 80))).astype(np.int32)).mean() < 90
    t = time.time()
    L = lines_full(tsv(crop, tessdir, 3))
    texty = sorted(h for l, h, _, _ in L if sum(c.isalpha() for c in l) >= 3) or [20]
    med = texty[len(texty) // 2]
    if reread:
        clean = lambda l: sum(c.isalpha() for c in l) >= 2 and not any(c in '{}[]<>|_=©®@#' for c in l)
        big = sorted([x for x in L if x[1] >= med * 1.5 and clean(x[0])], key=lambda x: -x[1])[:4]
        for x in big:
            alt = reread_line(crop, x[2], tessdir)
            if alt and sum(c.isalpha() for c in alt) >= 2: x[0] = alt
    items = [(x[2][1], x[0], x[1]) for x in L]
    extra = []
    known = set(w.strip('.,!?:;«»"()') for w in ' '.join(x[1] for x in items).lower().split())
    if light:
        for l, h, y in light_pass(crop, tessdir, known, 11):
            items.append((y, l, h)); known |= set(l.lower().split())
    if bright and dark and len(L) < 30:
        bw = bright_words(crop, tessdir, med); bw.sort(key=lambda x: (x[2], x[3]))
        groups = []
        for w, h, y, x in bw:
            if groups and abs(groups[-1][1] - h) <= h * 0.35 and y - groups[-1][2] < h * 2.2:
                groups[-1][0].append(w); groups[-1][2] = y
            else: groups.append([[w], h, y])
        for g in groups:
            l = ' '.join(g[0])
            if any(w.lower() not in known for w in g[0]): items.append((g[2], l, g[1]))
    # заголовки ищем в порядке проходов (иначе дубли склеятся), а текст отдаём сверху вниз
    heads_order = [(x[1], x[2]) for x in items]
    items.sort(key=lambda x: x[0])
    lines = [x[1] for x in items]; hs = [x[2] for x in items]
    return {'lines': lines, 'heights': hs, 'extra': extra, 'heads_order': heads_order, 'sec': round(time.time() - t, 2), 'dark': bool(dark)}
