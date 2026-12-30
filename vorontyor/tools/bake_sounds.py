# Все звуки «Воронтёра». Синтез свой, кроме карканья (caw.wav из Crowbox, CC0). python3 bake_sounds.py caw.wav папка_raw
import sys, subprocess, tempfile, os
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, sosfiltfilt, resample
SR = 44100
rng = np.random.default_rng(5)
def T(d): return np.arange(int(SR*d))/SR
def lp(x, f, o=4): return sosfiltfilt(butter(o, f, fs=SR, output="sos"), x)
def bp(x, a, b): return sosfiltfilt(butter(2, (a, b), "band", fs=SR, output="sos"), x)
def soft(x, a=.006, r=.03):  # без щелчков в начале и конце
    x = x.copy(); n = int(a*SR); m = int(r*SR)
    x[:n] *= np.sin(np.linspace(0, np.pi/2, n))**2; x[-m:] *= np.linspace(1, 0, m)**2
    return x
def mix(*parts, tail=.05):  # (когда, звук, сила)
    n = max(int(t*SR)+len(x) for t, x, g in parts) + int(tail*SR)
    o = np.zeros(n)
    for t, x, g in parts: i = int(t*SR); o[i:i+len(x)] += x*g
    return o
N = dict(C4=261.6, D4=293.7, E4=329.6, G4=392., A4=440., C5=523.3, D5=587.3, E5=659.3, G5=784., C6=1046.5)
def kal(n, d=.7):  # калимба
    f, t = N[n], T(d)
    return soft(np.sin(2*np.pi*f*t)*np.exp(-t*6.5) + .22*np.sin(2*np.pi*2*f*t)*np.exp(-t*11) + .06*np.sin(2*np.pi*5.4*f*t)*np.exp(-t*38), .004)
def bell(n, d=1.1):  # мягкий колокольчик
    f, t = N[n], T(d)
    return soft(np.sin(2*np.pi*f*t)*np.exp(-t*4.2) + .3*np.sin(2*np.pi*f*2.01*t)*np.exp(-t*6), .02)
def pad(n, d=1.):  # тёплый гул с плавным началом
    f, t = N[n], T(d)
    return lp((np.sin(2*np.pi*f*t) + .5*np.sin(2*np.pi*f*1.004*t) + .2*np.sin(4*np.pi*f*t))*np.sin(np.pi*t/d)**1.5, 1500)
def wood(f=420, d=.09):
    t = T(d); return soft(np.sin(2*np.pi*f*t)*np.exp(-t*55) + .3*np.sin(2*np.pi*f*2.6*t)*np.exp(-t*95), .002, .02)
def drop(a=480, b=900, d=.1):
    t = T(d); f = a + (b-a)*(t/d)**1.6
    return soft(np.sin(2*np.pi*np.cumsum(f)/SR)*np.exp(-t*24), .006, .03)
def slide(a, b, d=.34):
    t = T(d); f = a*(b/a)**(np.sin(np.pi*t/d/2)**2)
    return lp((np.sin(2*np.pi*np.cumsum(f)/SR) + .25*np.sin(4*np.pi*np.cumsum(f)/SR))*np.sin(np.pi*t/d), 1800)
def breath(d=.42):
    t = T(d); return bp(rng.normal(size=len(t)), 300, 1100)*np.sin(np.pi*t/d)**2
sr, c = wavfile.read(sys.argv[1]); c = c.astype(float); c = c.mean(1) if c.ndim > 1 else c
c = resample(c, int(len(c)*SR/sr)); c /= abs(c).max()
def caw(rate, top, cut=1.): x = resample(c, int(len(c)/rate)); return soft(lp(x[:int(len(x)*cut)], top), .015, .08)
def bent(a, b, top):  # высота плавно едет от a к b
    r = np.linspace(a, b, len(c)); at = np.cumsum(r); at = at[at < len(c) - 1]
    return soft(lp(np.interp(at, np.arange(len(c)), c), top), .015, .08)
S = {
 "tap":    [wood(), drop(420, 700, .07), lp(wood(260, .08), 900)],
 "start":  [mix((0, kal("C5"), 1), (.13, kal("E5"), .9)), breath(), pad("G4", .55)],
 "step":   [kal("E5", .5), mix((0, drop(), 1), (.11, drop(560, 1000), .8)), mix((0, wood(380), 1), (.1, wood(520), .9))],
 "fixed":  [mix((0, kal("C5"), 1), (.12, kal("E5"), .95), (.24, kal("G5"), .9), (.38, kal("C6", .9), .75)),
            mix((0, pad("C4"), .8), (.12, pad("E4"), .7), (.24, pad("G4", 1.2), .8)),
            mix((0, bell("G4"), 1), (.2, bell("C5", 1.3), .9))],
 "fail":   [mix((0, kal("E4"), 1), (.2, kal("C4", .8), 1)), lp(wood(200, .16), 700), slide(330, 247)],
 "ask":    [mix((0, kal("G4", .5), 1), (.14, kal("C5"), .95)), mix((0, bell("E5", .5), .8), (.13, bell("G5", .7), .7)), slide(330, 440, .28)],
 # каждый раз каркает по-разному: обычно, басом, дважды, вопросом, коротко, трижды, сонно, вверх-вниз
 "crow":   [caw(.92, 2200), caw(.78, 1500), mix((0, caw(1.12, 1800, .55), 1), (.24, caw(1.02, 1700, .6), .85)),
            bent(.88, 1.2, 1900), caw(1.2, 1700, .4), mix((0, caw(1.05, 1700, .4), .8), (.17, caw(1.1, 1700, .4), .9), (.34, caw(.95, 1800, .8), 1)),
            bent(.86, .66, 1300), bent(1.15, .85, 1900)],
}
# громкость: самые громкие 50 мс каждого звука ровно на своём уровне, пик не выше -14 дБ, у карканья -8
LEVEL = dict(tap=-36, start=-31, step=-31, fixed=-29, fail=-31, ask=-31, crow=-24)
for name, xs in S.items():
    for i, x in enumerate(xs, 1):
        w = int(.05*SR); y = np.pad(x, (0, max(0, w-len(x))))
        rms = np.sqrt(np.convolve(y**2, np.ones(w)/w, "valid").max())
        x = x/rms*10**(LEVEL[name]/20)
        x *= min(1, 10**((-8 if name == "crow" else -14)/20)/abs(x).max())
        f = tempfile.mktemp(".wav"); wavfile.write(f, SR, (x*32767).astype(np.int16))
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", f, "-c:a", "libvorbis", "-q:a", "4", f"{sys.argv[2]}/s_{name}_{i}.ogg"], check=True); os.remove(f)
        print(f"{name}{i} {len(x)/SR:.2f}с пик {20*np.log10(abs(x).max()):.0f} дБ")
