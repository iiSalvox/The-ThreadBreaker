#!/usr/bin/env python3
"""Arte y poses del CHAOS BREAKER: python3 tools/chaos_art.py"""
import json, sys
from math import sin, cos, pi, sqrt
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.dont_write_bytecode = True
import qte_anim as Q
from qte_anim import V, retarget, unit, smooth

ROOT = Path(__file__).resolve().parent.parent
A = ROOT / "src/main/resources/assets/threadbreaker"

def item(name, elements, texture=None):
    t = f"threadbreaker:item/{texture or name}"
    (A / f"models/item/{name}.json").write_text(json.dumps({"textures": {"t": t, "particle": t}, "elements": elements}))
    (A / f"items/{name}.json").write_text(json.dumps({"model": {"type": "minecraft:model", "model": f"threadbreaker:item/{name}"}}))

# ---------------- circulo magico: hexagramas, octogonos y anillos, purpura casi negro
S, M = 256, 128
def poly(n, r, turn=0, c=(M, M)):
    return [(c[0] + r*cos(2*pi*i/n + turn), c[1] + r*sin(2*pi*i/n + turn)) for i in range(n + 1)]

lines = Image.new("L", (S, S), 0)
d = ImageDraw.Draw(lines)
for r, w in ((124, 4), (112, 2), (82, 2)):
    d.ellipse((M-r, M-r, M+r, M+r), outline=255, width=w)
for turn in (-pi/2, pi/2):                       # estrella de seis puntas
    d.line(poly(3, 111, turn), fill=255, width=4)
    d.line(poly(3, 80, turn + pi/3), fill=255, width=2)
d.line(poly(6, 111, -pi/2), fill=255, width=2)
for r, w in ((36, 4), (25, 2), (10, 4)):
    d.line(poly(8, r, pi/8), fill=255, width=w)
for k in range(6):                               # sellos pequenos
    c = (M + 62*cos(2*pi*k/6 - pi/2 + pi/6), M + 62*sin(2*pi*k/6 - pi/2 + pi/6))
    d.line(poly(8, 13, pi/8, c), fill=255, width=3)
    d.line(poly(8, 5, pi/8, c), fill=255, width=2)
for k in range(48):                              # runas del borde
    a = 2*pi*k/48
    d.line([(M + 114*cos(a), M + 114*sin(a)), (M + 121*cos(a + .05*(k % 3)), M + 121*sin(a + .05*(k % 3)))], fill=255, width=2)

core = np.array(lines, float)/255
glow = np.array(lines.filter(ImageFilter.GaussianBlur(5)), float)/255
disc = np.zeros((S, S))
yy, xx = np.mgrid[0:S, 0:S]
disc[(xx-M)**2 + (yy-M)**2 < 124**2] = 1
rgb = np.zeros((S, S, 4))
# fondo de sombra, halo violeta y trazo claro en el centro
rgb[..., :3] = V(14, 0, 26)
rgb[..., 3] = disc*120
for colour, mask in ((V(105, 0, 190), np.clip(glow*2.6, 0, 1)), (V(196, 92, 255), core)):
    rgb[..., :3] = rgb[..., :3]*(1 - mask[..., None]) + colour*mask[..., None]
    rgb[..., 3] = np.maximum(rgb[..., 3], mask*255)
Image.fromarray(rgb.astype(np.uint8), "RGBA").save(A / "textures/item/magic_circle_chaos.png")
face = {"uv": [0, 0, 16, 16], "texture": "#t"}
item("magic_circle_chaos", [{"from": [-8, 8, -8], "to": [24, 8, 24], "light_emission": 15,
                             "faces": {"up": face, "down": face}}])

# ---------------- la bola: esfera de cubos, casi negra con vetas violetas
rng = np.random.default_rng(3)
tex = np.zeros((16, 16, 4), np.uint8)
for y in range(16):
    for x in range(16):
        v = .5 + .5*sin(x*.9 + 2*sin(y*.7)) * cos(y*.8 - x*.35)
        col = V(10, 2, 18) + V(60, 6, 95)*max(0, v - .55)*2.2
        if rng.random() < .03:
            col = V(190, 90, 255)
        tex[y, x] = (*np.clip(col, 0, 255), 255)
Image.fromarray(tex, "RGBA").save(A / "textures/item/chaos_orb.png")
els = []
for y in range(-7, 8, 2):                        # rodajas de 2 px
    r = sqrt(max(0, 64 - y*y))
    for hx, hz in ((r, r*.55), (r*.55, r), (r*.82, r*.82)):
        els.append({"from": [round(8-hx, 2), 8+y-1, round(8-hz, 2)], "to": [round(8+hx, 2), 8+y+1, round(8+hz, 2)],
                    "light_emission": 6, "faces": {n: face for n in ("up", "down", "north", "south", "east", "west")}})
item("chaos_orb", els)

# ---------------- poses del jefe en el aire
anim = json.loads(Q.ANIM.read_text())
rig = {}
src = (ROOT / "tools/boss_anim.py").read_text()
exec(src[:src.index("# ------------------------------------------------- combo")], rig)
IDLE = anim["clips"]["idle"][0]

def pose(c):
    fr = retarget(IDLE, dict(torso=c["tor"], hips=c["hip"], head=c["head"], foot_l=c["fl"], foot_r=c["fr"]))
    blade = unit(V(*c["blade"]))
    fr = rig["arms"](fr, V(*c["hand"]), V(*c["off"]))
    return rig["place_sword"](fr, V(*c["hand"]) + blade*.25, blade)

CROUCH = dict(hand=(-.9, .9, -.4), blade=(-.4, -.3, -.9), off=(.9, 1.0, .5), tor=(.6, 0, 0), head=(-.3, 0, 0),
              hip=(0, -.55, -.1), fl=(.1, 0, .2), fr=(-.1, 0, -.3))
# la postura de la imagen: arqueado, un brazo atras hacia el circulo y la mirada abajo
HOLD = dict(hand=(-1.35, 1.25, .55), blade=(-.45, -.75, .5), off=(.85, 3.05, -.65), tor=(.22, .55, .18),
            head=(.45, -.35, -.15), hip=(0, -.05, -.1), fl=(.2, .55, -.35), fr=(-.25, .95, -.7))
THROW = dict(hand=(-1.2, 1.3, -.6), blade=(-.3, -.4, -.85), off=(.3, 1.05, 1.45), tor=(.72, -.45, -.1),
             head=(-.1, .2, 0), hip=(0, -.1, .15), fl=(.2, .75, -.55), fr=(-.2, .55, -.3))

def mix(a, b, u):
    return {k: tuple(np.array(a[k])*(1-u) + np.array(b[k])*u) for k in a}

def breathe(f):
    w = sin(2*pi*f/40)
    c = dict(HOLD)
    c["off"] = (HOLD["off"][0], HOLD["off"][1] + .07*w, HOLD["off"][2])
    c["tor"] = (HOLD["tor"][0] - .05*w, HOLD["tor"][1], HOLD["tor"][2])
    c["fl"] = (HOLD["fl"][0], HOLD["fl"][1] + .08*w, HOLD["fl"][2])
    return c

anim["clips"].update(
    chaos_rise=[pose(mix(CROUCH, HOLD, smooth(8, 22, f))) for f in range(24)],
    chaos_hold=[pose(breathe(f)) for f in range(40)],
    chaos_throw=[pose(mix(HOLD, THROW, smooth(0, 7, f))) for f in range(16)])
Q.ANIM.write_text(json.dumps(anim, separators=(",", ":")))
print("arte y poses listos")
