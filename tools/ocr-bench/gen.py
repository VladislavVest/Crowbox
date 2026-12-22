"""Свои картинки для проверки распознавания: экраны 1080x2400 разных видов с известным текстом."""
import json, random, os
import numpy as np
from PIL import Image, ImageFilter
from playwright.sync_api import sync_playwright

R = random.Random(7)
OUT = '/tmp/bench/syn'
BG = '/tmp/bench/gen'

def art(name, dark=True, seed=0):
    rng = np.random.default_rng(seed)
    h, w = 900, 1080
    y = np.linspace(0, 1, h)[:, None]; x = np.linspace(0, 1, w)[None, :]
    base = np.array(rng.integers(10, 70, 3) if dark else rng.integers(120, 220, 3), float)
    img = base[None, None, :] * (0.6 + 0.6 * y[..., None]) + 40 * np.sin(6 * x[..., None] + rng.random() * 6) + rng.normal(0, 18, (h, w, 3))
    for _ in range(25):  # пятна и «огни»
        cy, cx, r = rng.integers(0, h), rng.integers(0, w), rng.integers(20, 160)
        yy, xx = np.ogrid[:h, :w]; m = ((yy - cy) ** 2 + (xx - cx) ** 2) < r * r
        img[m] += rng.integers(-60, 90, 3)
    im = Image.fromarray(np.clip(img, 0, 255).astype('uint8')).filter(ImageFilter.GaussianBlur(3))
    p = f'{BG}/{name}.jpg'; im.save(p, quality=85); return p

TITLES = ['Тёмная гавань', 'Последний рейс', 'Ледяной край', 'Тени над рекой', 'Город ветров', 'Сто лет тишины',
          'Чёрный маяк', 'Волчья тропа', 'Ковчег', 'Пустошь', 'Дом у озера', 'Северное сияние', 'Седьмой этаж',
          'Хранители леса', 'Огни большой реки', 'Призрачный берег']
ORIG = ['Dark Harbor', 'Last Flight', 'Ice Edge', 'Shadows Over River', 'City of Winds', 'Hundred Years of Silence',
        'Black Lighthouse', 'Wolf Trail', 'The Ark', 'Wasteland', 'Lake House', 'Northern Lights', 'Seventh Floor',
        'Forest Keepers', 'Lights of the River', 'Ghost Shore']
GENRES = ['драма', 'ужасы', 'триллер', 'фантастика', 'комедия', 'боевик', 'мультфильм', 'фэнтези']
DECOR = ['"Lobster"', '"Ruslan Display"', '"Russo One"', '"Playfair Display"', '"Oswald"', '"Yeseva One"',
         '"Cormorant Garamond"', '"Kelly Slab"', '"Philosopher"', '"Underdog"', '"Marck Script"', '"Amatic SC"', '"Unbounded"']
DESCR = ['Мальчик уходит из дома и находит в лесу старую мельницу, где время идёт иначе.',
         'Бывший моряк возвращается в родной город и узнаёт, что маяк снова зажгли.',
         'Девушка получает письмо от сестры, пропавшей десять лет назад, и едет на север.',
         'Двое друзей пытаются спасти кинотеатр, который хотят снести ради парковки.']

def page(body, bg='#000', fg='#fff'):
    return f"""<html><head><meta charset='utf-8'><link rel='stylesheet' href='file:///tmp/bench/fonts/local.css'>
    <style>body{{margin:0;width:360px;height:800px;overflow:hidden;background:{bg};color:{fg};font-family:Roboto, 'Inter', sans-serif}}
    .bar{{height:24px;font-size:12px;padding:4px 12px;opacity:.9}} .c{{text-align:center}}</style></head><body>
    <div class='bar'>12:41 ▾ ▴ ✉ &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; ▲ 87%</div>{body}</body></html>"""

def kino_dark(i, t, o):
    f = DECOR[i % len(DECOR)]; caps = i % 3 == 0; size = 46 if len(t) < 14 else 38
    img = art(f'kd{i}', True, i)
    rating = f'{R.randint(50,85)/10} {R.randint(5,300)}K'
    body = f"""<div style='padding:8px 12px;font-size:15px;color:#ccc'>☰ &nbsp;<b style='color:#fff;font-size:18px'>КИНОТЕКА</b> <span style='float:right'>🔍 Войти</span></div>
    <div style='margin:6px 12px;font-size:12px'><span style='background:#e0475b;border-radius:14px;padding:6px 12px'>Смотреть бесплатно</span> &nbsp; ▶ Онлайн-кинотеатр</div>
    <div style='height:300px;background:url({img}) center/cover'></div>
    <div class='c' style='font-family:{f};font-size:{size}px;color:#e8d6a8;line-height:1.05;margin-top:14px;{"text-transform:uppercase;" if caps else ""}'>{t}</div>
    <div class='c' style='font-size:13px;color:#aaa;margin-top:10px'><b>{rating.split()[0]}</b> {rating.split()[1]} &nbsp;<span style='color:#fff'>{o}</span></div>
    <div class='c' style='font-size:13px;color:#aaa;margin-top:4px'>20{R.randint(10,25)}, {R.choice(GENRES)}, {R.choice(GENRES)}</div>
    <div class='c' style='font-size:13px;color:#aaa;margin-top:4px'>США, 1 ч {R.randint(30,59)} мин, 18+</div>
    <div class='c' style='margin-top:18px'><span style='background:#ff5c4d;border-radius:24px;padding:12px 40px;font-size:16px'>▶ Смотреть фильм</span></div>
    <div class='c' style='font-size:12px;color:#999;margin-top:22px'>Подписка Плюс<br>30 дней бесплатно, далее 399 ₽ в месяц</div>"""
    words = [t, o, 'Смотреть фильм', 'Подписка Плюс', '30 дней бесплатно, далее 399 ₽ в месяц']
    return page(body), t, words

def kino_light(i, t, o):
    img = art(f'kl{i}', False, 100 + i)
    body = f"""<div style='padding:8px 12px;font-size:15px'>←&nbsp; 1 из 1</div>
    <div class='c'><img src='{img}' style='width:200px;height:270px;object-fit:cover'></div>
    <div class='c' style='font-weight:700;font-size:27px;margin-top:14px'>{t}</div>
    <div class='c' style='font-size:13px;color:#666;margin-top:10px'><b>{R.randint(50,85)/10}</b> {R.randint(5,300)}K &nbsp;<span style='color:#222'>{o}</span></div>
    <div class='c' style='font-size:13px;color:#777;margin-top:4px'>20{R.randint(10,25)}, {R.choice(GENRES)}, {R.choice(GENRES)}</div>
    <div style='display:flex;justify-content:space-around;font-size:11px;color:#666;margin-top:24px'><span>☆<br>Оценить</span><span>⊕<br>Буду смотреть</span><span>＋<br>Добавить</span><span>…<br>Еще</span></div>
    <div style='font-size:15px;line-height:1.35;padding:18px 16px'>{R.choice(DESCR)} {R.choice(DESCR)}</div>"""
    return page(body, '#fff', '#111'), t, [t, o]

def reels(i, t, o):
    f = DECOR[(i * 5) % len(DECOR)]; img = art(f'rl{i}', True, 200 + i); d = R.choice(DESCR)
    body = f"""<div style='padding:6px 12px;font-size:17px;font-weight:600'>＋ &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; Reels ▾ &nbsp;<span style='color:#aaa'>Друзья</span></div>
    <div style='position:relative;height:620px;background:url({img}) center/cover'>
      <div style='position:absolute;top:10px;left:18px;font-size:7px;letter-spacing:2px;color:#ddd'>CINEMA CLUB / AUTUMN</div>
      <div style='position:absolute;top:360px;left:18px;right:60px'>
        <div style='font-family:{f};font-size:40px;color:#f3e3a0;line-height:1'>{t}</div>
        <div style='font-family:"PT Serif";font-size:11px;color:#eee;margin-top:6px'>{d}</div></div>
      <div style='position:absolute;right:10px;top:300px;font-size:11px;text-align:center;line-height:2.6'>♡<br>3 593<br>◯<br>36<br>⟳<br>137</div></div>
    <div style='padding:8px 12px;font-size:13px'><b>cinema_club</b> &nbsp;<span style='border:1px solid #888;border-radius:8px;padding:3px 8px'>Подписаться</span><br>
    <span style='font-size:12px'>🎃 7 атмосферных фильмов на осень, после которых хочется чаю…</span></div>"""
    return page(body), t, [t, d, '7 атмосферных фильмов на осень, после которых хочется чаю']

def article(i, t, o):
    d = ' '.join(R.sample(DESCR, 4))
    body = f"""<div style='padding:8px 14px;font-size:13px;color:#666'>‹ Назад &nbsp;&nbsp; news.example.ru</div>
    <div style='padding:4px 16px;font-weight:700;font-size:24px;line-height:1.2'>{t}: что известно о премьере</div>
    <div style='padding:4px 16px;font-size:11px;color:#888'>12 декабря, 14:05 · 3 мин чтения</div>
    <div style='padding:8px 16px;font-size:{12 + i % 3}px;line-height:1.45'>{d} {d}</div>"""
    return page(body, '#fafafa', '#151515'), f'{t}: что известно о премьере', [f'{t}: что известно о премьере', d]

def chat(i, t, o):
    msgs = [('in', 'Привет! Ты видел трейлер?'), ('out', f'Да, давай посмотрим «{t}» в субботу'), ('in', 'Договорились, я возьму попкорн'),
            ('out', 'Начало в 19:30, не опаздывай'), ('in', 'Ок 👍')]
    dark = i % 2 == 0; bg, fg, bi, bo = ('#0e1621', '#fff', '#182533', '#2b5278') if dark else ('#e6ebee', '#000', '#fff', '#effdde')
    b = ''.join(f"<div style='text-align:{'right' if s=='out' else 'left'};margin:6px 10px'><span style='display:inline-block;max-width:250px;text-align:left;background:{bo if s=='out' else bi};border-radius:12px;padding:7px 10px;font-size:14px'>{m}</span></div>" for s, m in msgs)
    body = f"<div style='padding:8px 12px;font-size:16px;font-weight:600'>← &nbsp; Лёша <span style='font-size:11px;font-weight:400;opacity:.6'>&nbsp;был(а) недавно</span></div><div style='margin-top:300px'>{b}</div>"
    return page(body, bg, fg), None, [m for _, m in msgs]

def shop(i, t, o):
    img = art(f'sh{i}', False, 300 + i); name = R.choice(['Чайник электрический Ветерок 1,7 л', 'Рюкзак городской Тропа 25 л', 'Наушники беспроводные Эхо Pro', 'Плед флисовый Уют 150×200'])
    body = f"""<div style='padding:8px 12px;font-size:14px'>← &nbsp;&nbsp; Поиск по магазину</div><img src='{img}' style='width:360px;height:330px;object-fit:cover'>
    <div style='padding:10px 14px;font-size:24px;font-weight:700;color:#d0021b'>{R.randint(9,79)}90 ₽ <span style='font-size:14px;color:#999;text-decoration:line-through'>{R.randint(80,99)}90 ₽</span></div>
    <div style='padding:0 14px;font-size:16px'>{name}</div><div style='padding:6px 14px;font-size:12px;color:#777'>★ 4,8 · 1 254 отзыва</div>
    <div style='margin:20px 14px;background:#7b2cf5;color:#fff;border-radius:12px;padding:14px;text-align:center'>В корзину</div>"""
    return page(body, '#fff', '#111'), name, [name, 'В корзину']

KINDS = [kino_dark, kino_light, reels, article, chat, shop]
cases = []
with sync_playwright() as p:
    b = p.chromium.launch(executable_path=__import__('glob').glob('/opt/pw-browsers/chromium*/chrome-linux*/chrome')[0]); pg = b.new_page(viewport={'width': 360, 'height': 800}, device_scale_factor=3)
    n = 0
    for k, fn in enumerate(KINDS):
        reps = 8 if fn in (kino_dark, reels) else 5
        for j in range(reps):
            i = (j * 3 + k) % len(TITLES)
            html, title, words = fn(j, TITLES[i], ORIG[i])
            path = f'{BG}/p.html'; open(path, 'w').write(html)
            pg.goto('file://' + path); pg.evaluate('document.fonts.ready'); pg.wait_for_timeout(300)
            name = f'{fn.__name__}_{j}'
            pg.screenshot(path=f'{OUT}/{name}.jpg', type='jpeg', quality=88)
            cases.append({'file': f'{OUT}/{name}.jpg', 'kind': fn.__name__, 'title': title, 'text': words})
    b.close()
json.dump(cases, open(f'{OUT}/cases.json', 'w'), ensure_ascii=False, indent=1)
print(len(cases))
