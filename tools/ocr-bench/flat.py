import json, glob, os
for f in glob.glob('/tmp/bench/out/*/ocr.json'):
    rows = json.load(open(f))
    with open(os.path.join(os.path.dirname(f), 'ocr.txt'), 'w') as o:
        for r in rows:
            parts = [f"{h}|{l}" for l, h in zip(r['lines'], r['heights'])] + [f"{e[1]}|{e[0]}" for e in r['extra']]
            ho = r.get('heads_order') or [(l, h) for l, h in zip(r['lines'], r['heights'])] + [(e[0], e[1]) for e in r['extra']]
            parts += ['H' + f"{h}|{l}" for l, h in ho]
            o.write('\t'.join([r['name'], r['want_title'] or '-'] + [p.replace('\t', ' ') for p in parts]) + '\n')
