#!/usr/bin/env python3
"""La grieta del finisher: python3 tools/finisher_art.py"""
import json
from pathlib import Path
import numpy as np
from PIL import Image

A = Path(__file__).resolve().parent.parent / "src/main/resources/assets/threadbreaker"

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


n = 128
y, x = (np.mgrid[0:n, 0:n] + .5) / n
rng = np.random.default_rng(11)

def jag(amp):
    pts = np.linspace(0, 1, 11)
    off = rng.uniform(-amp, amp, len(pts))
    off[0] = off[-1] = 0
    return np.interp(y, pts, off)

d = np.abs(x - .5 - jag(.14))
width = .05 + .02 * np.sin(y * 19)
core = np.clip((width - d) / .012, 0, 1)
glow = np.exp(-((d - width) / .035) ** 2)
# ramas cortas hacia los lados
for at, side in ((.18, 1), (.37, -1), (.58, 1), (.79, -1)):
    u = (x - .5) * side
    line = np.abs(y - at - u * .45)
    branch = np.exp(-(line / .012) ** 2) * ((u > .02) & (u < .30)) * np.clip((.30 - u) / .15, 0, 1)
    glow = np.maximum(glow, branch)
alpha = np.maximum(core * .97, glow * .9)
edge, hot, dark = np.array((120, 40, 210)), np.array((235, 200, 255)), np.array((12, 4, 20))
rgb = edge + (hot - edge) * np.clip(glow ** 3, 0, 1)[..., None]
rgb = rgb * (1 - core[..., None]) + dark * core[..., None]
save("rift", np.dstack([rgb, alpha * 255]), "flat")


# ------------------------------------------ estelas de las hojas (agua para el jugador, oscuridad para el jefe)
def tri(name, rgba):
    """Triangulo sobre un cuadrado de 1 bloque; las dos caras ven la textura igual en X."""
    Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), "RGBA").save(A / f"textures/item/{name}.png")
    tex = f"threadbreaker:item/{name}"
    els = [{"from": [0, 0, 8], "to": [16, 16, 8], "light_emission": 15,
            "faces": {"north": {"uv": [16, 0, 0, 16], "texture": "#t"}, "south": {"uv": [0, 0, 16, 16], "texture": "#t"}}}]
    (A / f"models/item/{name}.json").write_text(json.dumps(
        {"textures": {"t": tex, "particle": tex}, "elements": els}))
    (A / f"items/{name}.json").write_text(json.dumps(
        {"model": {"type": "minecraft:model", "model": f"threadbreaker:item/{name}"}}))

m = 64
v, u = (np.mgrid[0:m, 0:m] + .5) / m
v = 1 - v                                   # 0 = dentro de la hoja, 1 = la punta
noise = np.random.default_rng(5).random((m, m))
STYLES = {
    "p": [(1.00, (255, 255, 255)), (.88, (255, 255, 255)), (.80, (130, 235, 255)), (.62, (40, 150, 255)),
          (.50, (14, 34, 130)), (.42, (60, 190, 255)), (.25, (30, 90, 220)), (.0, (20, 40, 150))],
    "b": [(1.00, (255, 225, 255)), (.88, (255, 110, 250)), (.78, (170, 40, 230)), (.62, (30, 4, 48)),
          (.50, (125, 20, 190)), (.40, (14, 2, 24)), (.22, (80, 10, 130)), (.0, (10, 0, 20))],
}
for who, ramp in STYLES.items():
    for stage in range(3):
        # ondas de trazo de pincel: periodicas en u para que los tramos encajen
        w = v + .055 * np.sin(2 * np.pi * (u * 2 + v * 1.5)) * (1 - v) + .025 * np.sin(2 * np.pi * (u * 4 - v * 3))
        stops = sorted(ramp)
        rgb = np.dstack([np.interp(w, [s for s, _ in stops], [c[i] for _, c in stops]) for i in range(3)])
        low = (.10, .42, .66)[stage]                   # al envejecer se queda solo el filo
        alpha = np.clip((w - low) / .22, 0, 1) * (1.0, .85, .62)[stage]
        foam = (np.abs(w - (low + .12)) < .10) & (noise > (.93, .88, .84)[stage])
        rgb[foam] = ramp[1][1]
        alpha[foam] = 1
        if stage == 2:
            alpha = alpha * (noise > .18)
        for half, mask in (("a", u >= v - 1 / m), ("c", u <= v + 1 / m)):
            tri(f"trail_{who}{half}{stage}", np.dstack([rgb, alpha * mask * 255]))

# destello de choque en cruz (como el de Kingdom Hearts)
x2, y2 = (x - .5) * 2, (y - .5) * 2
def ray(a, b, long, thin):
    return np.clip(1 - np.abs(a) / long, 0, 1) ** 1.6 * np.exp(-(b / (thin * (1 - np.clip(np.abs(a) / long, 0, .9)))) ** 2)
d1, d2 = (x2 + y2) / np.sqrt(2), (x2 - y2) / np.sqrt(2)
star = np.maximum.reduce([ray(x2, y2, 1.0, .07), ray(y2, x2, .85, .06), ray(d1, d2, .5, .04), ray(d2, d1, .5, .04),
                          np.exp(-(x2 ** 2 + y2 ** 2) / .025)])
rgb = np.array((150, 200, 255)) + np.array((105, 55, 0)) * np.clip(star * 1.6 - .3, 0, 1)[..., None]
save("fx_star", np.dstack([rgb, np.clip(star * 1.5, 0, 1) * 255]), "flat")
# de cara a la camara (billboard): plano vertical
p = A / "models/item/fx_star.json"
d = json.loads(p.read_text())
d["elements"] = [{"from": [0, 0, 8], "to": [16, 16, 8], "light_emission": 15,
                  "faces": {f: {"uv": [0, 0, 16, 16], "texture": "#t"} for f in ("north", "south")}}]
p.write_text(json.dumps(d))
