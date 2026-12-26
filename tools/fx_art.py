#!/usr/bin/env python3
"""Texturas y modelos de los efectos: python3 tools/fx_art.py"""
import json
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

A = Path(__file__).resolve().parent.parent / "src/main/resources/assets/threadbreaker"
rng = np.random.default_rng(7)

def save(name, rgba, model):
    Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), "RGBA").save(A / f"textures/item/{name}.png")
    tex = f"threadbreaker:item/{name}"
    if model == "flat":      # plano horizontal de 1 bloque
        els = [{"from": [0, 8, 0], "to": [16, 8, 16], "light_emission": 15,
                "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#t"} for f in ("up", "down")}}]
    else:                    # dos planos en cruz
        els = [{"from": [0, 0, 8], "to": [16, 16, 8], "light_emission": 15,
                "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#t"} for f in ("north", "south")}},
               {"from": [8, 0, 0], "to": [8, 16, 16], "light_emission": 15,
                "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#t"} for f in ("west", "east")}}]
    (A / f"models/item/{name}.json").write_text(json.dumps(
        {"textures": {"t": tex, "particle": tex}, "elements": els}))
    (A / f"items/{name}.json").write_text(json.dumps(
        {"model": {"type": "minecraft:model", "model": f"threadbreaker:item/{name}"}}))

def polar(n):
    y, x = (np.mgrid[0:n, 0:n] + .5) / n * 2 - 1
    return np.hypot(x, y), np.arctan2(y, x)

def paint(alpha, edge, core, heat=None):
    """Color que pasa de borde a nucleo segun la intensidad."""
    k = np.clip(alpha if heat is None else heat, 0, 1)[..., None]
    rgb = np.array(edge) * (1 - k) + np.array(core) * k
    return np.dstack([rgb, np.clip(alpha, 0, 1) * 255])

def band(r, at, width):
    return np.exp(-((r - at) / width) ** 2)

def slash(name, edge, core):
    r, th = polar(256)
    # media luna: gruesa en el centro del arco y afilada en las puntas
    u = np.clip(1 - np.abs(th - np.pi / 2) / 2.3, 0, 1)
    w = .03 + .17 * u ** 1.5
    body = np.clip((r - (.93 - 2 * w)) / (2 * w), 0, 1) * np.clip((.95 - r) / .025, 0, 1)
    streak = .75 + .25 * np.sin(r * 130 + th * 3)
    a = body ** 1.6 * u ** .7 * streak + band(r, .925, .012) * u
    save(name, paint(a, edge, core, a ** 1.5), "flat")

def shock(name, edge, core):
    r, th = polar(256)
    a = band(r, .9, .025) + .55 * np.clip((r - .45) / .45, 0, 1) ** 3 * (r < .9)
    a *= .8 + .2 * np.sin(th * 23) * np.sin(th * 7)
    save(name, paint(a, edge, core, band(r, .9, .03)), "flat")

def flare(name, edge, core):
    r, th = polar(128)
    a = np.exp(-(r / .25) ** 2) + .7 * np.exp(-r * 4) * np.abs(np.cos(th * 4)) ** 30 + .25 * np.exp(-r * 3.5)
    a *= np.clip((1 - r) * 4, 0, 1)
    save(name, paint(a, edge, core, np.exp(-(r / .3) ** 2)), "cross")

def beam(name, edge, core, dark=False):
    h, w = 256, 64
    y, x = (np.mgrid[0:h, 0:w] + .5)
    x = x / w * 2 - 1
    y = y / h                        # 0 arriba
    streak = np.zeros((h, w))
    for _ in range(26):              # llamas verticales
        cx, sx = rng.uniform(-.7, .7), rng.uniform(.02, .09)
        cy, sy = rng.uniform(0, 1), rng.uniform(.06, .25)
        d = np.minimum(np.abs(y - cy), 1 - np.abs(y - cy))
        streak += np.exp(-((x - cx - .08 * np.sin(y * 19 + cy * 9)) / sx) ** 2 - (d / sy) ** 2) * rng.uniform(.3, .8)
    body = np.exp(-(x / .48) ** 2) * .62
    heart = np.exp(-(x / .17) ** 2)
    a = (body + heart * .75 + streak * np.exp(-(x / .6) ** 2)) * np.clip(y / .3, 0, 1) * np.clip((1 - np.abs(x)) * 3, 0, 1)
    heat = np.clip(streak * .8 + heart * (0 if dark else .9), 0, 1)
    rgba = paint(a, edge, core, heat)
    if dark:                         # corazon negro
        rgba[..., :3] *= 1 - .92 * heart[..., None]
    save(name, rgba, "cross")

def circle(name, edge, core):
    n = 512
    im = Image.new("L", (n, n), 0)
    d = ImageDraw.Draw(im)
    c = n / 2
    pt = lambda r, a: (c + r * np.cos(a), c + r * np.sin(a))
    for r, wd in ((236, 6), (222, 2), (176, 3), (112, 2), (100, 4), (44, 2)):
        d.ellipse([c - r, c - r, c + r, c + r], outline=255, width=wd)
    for k in range(7):               # heptagrama
        d.line([pt(222, k * 2 * np.pi / 7), pt(222, (k + 3) * 2 * np.pi / 7)], fill=235, width=3)
        x, y = pt(222, k * 2 * np.pi / 7)
        d.ellipse([x - 17, y - 17, x + 17, y + 17], outline=255, width=3)
        d.ellipse([x - 6, y - 6, x + 6, y + 6], fill=255)
    for ring, count in ((199, 40), (139, 24)):      # runas
        for k in range(count):
            x, y = pt(ring, k * 2 * np.pi / count)
            pts = [(x + rng.uniform(-9, 9), y + rng.uniform(-9, 9)) for _ in range(4)]
            d.line(pts, fill=220, width=2)
    for k in range(32):              # puas exteriores
        a = k * np.pi / 16
        d.line([pt(240, a), pt(254 if k % 4 == 0 else 247, a)], fill=255, width=3)
    line = np.array(im, float) / 255
    glow = np.array(im.filter(ImageFilter.GaussianBlur(7)), float) / 255
    a = line + glow * 1.3 + .10 * (polar(n)[0] < .92)
    save(name, paint(a, edge, core, line), "flat")

slash("fx_slash", (60, 190, 255), (245, 255, 255))
slash("fx_slash_red", (255, 40, 90), (255, 225, 230))
shock("fx_ring", (90, 200, 255), (250, 255, 255))
shock("fx_ring_red", (190, 30, 120), (255, 210, 225))
shock("fx_ring_gold", (255, 180, 60), (255, 250, 225))
flare("fx_flare", (255, 190, 80), (255, 255, 240))
flare("fx_flare_red", (220, 30, 110), (255, 225, 235))
beam("fx_beam", (255, 176, 55), (255, 252, 235))
beam("fx_beam_dark", (125, 35, 175), (235, 90, 190), dark=True)
circle("fx_circle_red", (215, 25, 85), (255, 190, 200))
shock("fx_ring_violet", (135, 40, 205), (240, 215, 255))
flare("fx_flare_violet", (150, 60, 225), (248, 232, 255))
