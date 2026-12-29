#!/usr/bin/env python3
"""Sonidos del rush (tajo y desenvainado grabados; el resto sintetizado): python3 tools/sfx.py

Escribe assets/threadbreaker/sounds/rush/*.ogg (mono, para que suenen en 3D) y sounds.json.
"""
import json, subprocess
from pathlib import Path
import numpy as np

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/threadbreaker"
SR = 44100

def t_(seconds):
    return np.arange(int(SR*seconds)) / SR

def band(x, lo, hi):
    """Filtro de banda cuyo centro puede moverse: lo y hi son Hz (numero o curva)."""
    out = np.zeros_like(x)
    n, hop = 512, 128
    win = np.hanning(n)
    lo, hi = np.broadcast_to(lo, x.shape), np.broadcast_to(hi, x.shape)
    pad = np.concatenate([np.zeros(n), x, np.zeros(n)])
    acc = np.zeros_like(pad)
    for i in range(0, len(pad) - n, hop):
        j = min(len(x) - 1, max(0, i - n//2))
        spec = np.fft.rfft(pad[i:i+n]*win)
        f = np.fft.rfftfreq(n, 1/SR)
        gain = 1 / (1 + (lo[j]/(f + 1))**8) / (1 + (f/hi[j])**8)
        acc[i:i+n] += np.fft.irfft(spec*gain) * win
    return acc[n:n+len(x)] / 1.5

def put(dst, src, at, gain=1.0):
    i = int(at*SR)
    n = min(len(src), len(dst) - i)
    dst[i:i+n] += src[:n]*gain

def whoosh(rng, length, f0, f1, peak=.7):
    """Aire que corta la hoja: ruido que sube de tono y revienta al final."""
    t = t_(length)
    u = t/length
    env = np.where(u < peak, (u/peak)**2.2, np.clip(1 - (u - peak)/(1 - peak), 0, 1)**1.5)
    center = f0*(f1/f0)**u
    return band(rng.standard_normal(len(t)), center*.6, center*1.7) * env

def shing(rng, length, base, decay):
    """El silbido metalico: parciales agudos que no son armonicos y brillan al apagarse."""
    t = t_(length)
    out = np.zeros_like(t)
    for ratio, amp, d in ((1, 1, 1), (1.414, .8, .85), (1.93, .65, .7), (2.57, .45, .55), (3.31, .3, .4)):
        f = base*ratio*(1 + .004*rng.standard_normal())
        for detune in (-7, 7):                       # dos casi iguales: baten y centellean
            out += amp*.5*np.sin(2*np.pi*(f + detune)*t + rng.uniform(0, 6.3)) * np.exp(-t/(decay*d))
    return out * np.minimum(1, t/.002) / 2.5

def cut(rng, length=.09):
    """El tajo en si: chasquido seco y brillante."""
    t = t_(length)
    return band(rng.standard_normal(len(t)), 2500, 13000) * np.exp(-t/.018) * np.minimum(1, t/.001)

def thud(length=.35):
    t = t_(length)
    f = 130*np.exp(-t/.08) + 42
    return np.sin(2*np.pi*np.cumsum(f)/SR) * np.exp(-t/.11)

def echo(x, delay, gain, times=3):
    out = x.copy()
    for k in range(1, times + 1):
        put(out, x, delay*k, gain**k)
    return out

def sample(name, start, length, pitch=1.0):
    """Sonido grabado (tools/sfx_src), sin el silencio del principio. pitch<1 = mas grave."""
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", str(ROOT / f"tools/sfx_src/{name}.mp3"),
                          "-f", "f32le", "-ac", "1", "-ar", str(SR), "-"], capture_output=True, check=True).stdout
    x = np.frombuffer(raw, "<f4")[int(SR*start):int(SR*(start + length))].astype(float)
    return np.interp(np.arange(0, len(x) - 1, pitch), np.arange(len(x)), x)

def heavy():
    """El tajo grabado, mas grave y con un golpe seco debajo."""
    x = sample("slice", .055, .95, .84)
    out = np.zeros(len(x) + int(SR*.1))
    put(out, x, 0, 1.0)
    put(out, thud(), .23, .55)
    return out

def draw():
    """Desenvainar: roce que sube y campanada fina."""
    rng = np.random.default_rng(7)
    out = np.zeros(int(SR*1.3))
    put(out, whoosh(rng, .38, 1800, 9000, .92), 0, .45)
    put(out, cut(rng, .05), .35, .7)
    put(out, shing(rng, .9, 3150, .32), .35, .7)
    return echo(out, .14, .25, 2)

def dash():
    rng = np.random.default_rng(11)
    out = np.zeros(int(SR*.45))
    put(out, whoosh(rng, .40, 300, 2600, .45), 0, 1.0)
    put(out, thud(.2), .02, .35)
    return out

def save(name, x):
    x = x / np.max(np.abs(x)) * .95
    if name in ("draw", "dash"):
        x = np.tanh(1.6*x) / np.tanh(1.6) * .95
    fade = int(SR*.02)
    x[-fade:] *= np.linspace(1, 0, fade)
    path = ASSETS / f"sounds/rush/{name}.ogg"
    path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "5", str(path)], input=x.astype("<f4").tobytes(), check=True)

SOUNDS = {
    "rush.slash": {"slice": sample("slice", .055, .95)},
    "rush.heavy": {"slice_heavy": heavy()},
    "rush.unsheathe": {"unsheathe": sample("unsheathe", .12, .75)},
    "rush.draw": {"draw": draw()},
    "rush.dash": {"dash": dash()},
}

index = {}
for event, variants in SOUNDS.items():
    for name, x in variants.items():
        save(name, x)
    index[event] = {"sounds": [f"threadbreaker:rush/{n}" for n in variants]}
(ASSETS / "sounds.json").write_text(json.dumps(index, indent=2) + "\n")
print({e: list(v) for e, v in SOUNDS.items()})
