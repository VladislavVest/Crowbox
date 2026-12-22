import json, sys, os, re
from multiprocessing import Pool
sys.path.insert(0, '/tmp/bench/tools')
import ocr

VLAD = [('v1', 'Джестер 2', ['Джестер 2', 'The Jester 2', '2025, ужасы']),
        ('v2', 'Волшебный лес', ['Волшебный лес', 'Мальчик живёт с суровым отцом вдали от людей']),
        ('v3', 'Апостол', ['Апостол', 'Кукольный хоррор о беглом преступнике']),
        ('v4', 'Поступь хаоса', ['Поступь хаоса', 'Chaos Walking', '2021, фантастика, фэнтези, боевик']),
        ('v5', 'Любовь и монстры', ['Любовь и монстры', 'Love and Monsters', '2020, комедия, фантастика, боевик']),
        ('v6', 'На крючке', ['На крючке', 'Eagle Eye', '2008, фантастика, боевик, триллер'])]
CONFIGS = {
    'A_app':      dict(tessdir='/tmp/td/fast', psm=3),
    'B_bright':   dict(tessdir='/tmp/td/fast', psm=3, bright=True),
    'C_best':     dict(tessdir='/tmp/td/best', psm=3, bright=True),
    'D_std':      dict(tessdir='/tmp/td/std', psm=3, bright=True),
    'E_x1.5':     dict(tessdir='/tmp/td/fast', psm=3, scale=1.5, bright=True),
    'G_light':    dict(tessdir='/tmp/td/fast', psm=3, light=True),
    'H_light3':   dict(tessdir='/tmp/td/fast', psm=3, light=True, lpsm=3),
    'I_lightbest': dict(tessdir='/tmp/td/best', psm=3, light=True),
    'J_new':      dict(new=True),
    'K_newbest':  dict(new=True, tessdir='/tmp/td/best'),
    'F_invert':   dict(tessdir='/tmp/td/fast', psm=3, invert=True, bright=True),
}

def cases():
    out = [dict(file=f'/tmp/bench/vlad/{n}.jpg', kind='vlad', title=t, text=w, name=n) for n, t, w in VLAD]
    for c in json.load(open('/tmp/bench/syn/cases.json')):
        c['name'] = os.path.basename(c['file'])[:-4]; out.append(c)
    return out

def norm(s): return re.findall(r'[0-9a-zа-я]+', s.lower().replace('ё', 'е'))

def job(arg):
    cfg, c = arg
    kw = dict(CONFIGS[cfg])
    r = ocr.read_new(c['file'], **{k: v for k, v in kw.items() if k != 'new'}) if kw.get('new') else ocr.read(c['file'], **kw)
    got = set(norm(' '.join(r['lines'] + [e[0] for e in r['extra']])))
    want = [w for t in c['text'] for w in norm(t) if len(w) >= 2]
    r['recall'] = sum(w in got for w in want) / max(1, len(want))
    r.update(name=c['name'], kind=c['kind'], want_title=c['title'])
    return cfg, r

if __name__ == '__main__':
    cfgs = sys.argv[1:] or list(CONFIGS)
    cs = cases()
    with Pool(4) as p:
        res = p.map(job, [(g, c) for g in cfgs for c in cs])
    for g in cfgs:
        os.makedirs(f'/tmp/bench/out/{g}', exist_ok=True)
        rows = [r for k, r in res if k == g]
        json.dump(rows, open(f'/tmp/bench/out/{g}/ocr.json', 'w'), ensure_ascii=False)
        print(g, 'recall %.3f' % (sum(r['recall'] for r in rows) / len(rows)), 'sec %.2f' % (sum(r['sec'] for r in rows) / len(rows)))
