#!/usr/bin/env python3
"""Finisher final (montaje de cine): python3 tools/finisher_anim.py

Escribe data/threadbreaker/unknown_finisher.json: el empujon (jefe), la espera de rodillas y el duelo
completo, pieza a pieza para el jefe y articulacion a articulacion para el doble del jugador.

Escena: el jefe empieza en (0,0) mirando a +z; el jugador, en +z mirando hacia el. Camara en -x.
Jugador en coordenadas propias: (derecha, arriba, delante).
"""
import json, sys
from math import sin, cos, pi, atan2, asin, degrees
from pathlib import Path
import numpy as np

sys.dont_write_bytecode = True
import qte_anim as Q
from qte_anim import V, retarget, unit, rx, ry, rz, smooth

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/data/threadbreaker/unknown_finisher.json"
anim = json.loads(Q.ANIM.read_text())
P = Q.PARTS
IDLE = anim["clips"]["idle"][0]
src = (ROOT / "tools/boss_anim.py").read_text()
rig = {}
exec(src[:src.index("# ------------------------------------------------- combo")], rig)
spline, arms, place_sword, root, inertia, rounded = (rig[n] for n in
        ("spline", "arms", "place_sword", "root", "inertia", "rounded"))

# ================================================================ JEFE
BREST = dict(hand=(-.85, 1.10, .25), blade=(-.25, -.35, .90), off=(.80, 1.05, .15), tor=(0, 0, 0),
             hip=(0, 0, 0), lift=0, spin=0, fl=(0, 0, 0), fr=(0, 0, 0), at=(0, 0, 0), bow=0)

def B(f, base=None, **kw):
    return {**BREST, **(base or {}), **kw, "f": f}

# de rodillas, apoyado en la espada clavada
KNEEL = dict(hand=(-.30, .82, 1.15), blade=(0, -1, .12), off=(-.08, .90, 1.14), tor=(.30, .0, .0),
             hip=(0, -.68, -.05), fl=(.14, 0, .48), fr=(-.18, 0, -.70), bow=.02)
# guardia de la imagen 2: las manos junto al pecho y la hoja hacia delante y abajo
READY = dict(hand=(-.45, 1.75, .55), blade=(-.15, -.42, .90), off=(.05, 1.68, .62), tor=(.20, -.35, 0),
             hip=(0, -.28, 0), fl=(.18, 0, .45), fr=(-.22, 0, -.50))
# trabados (imagen 3): la hoja casi vertical, inclinada contra la otra, y echado encima
LOCK = dict(hand=(-.22, 1.30, .82), blade=(.30, .80, .52), off=(.12, 1.20, .78), tor=(.48, -.10, 0),
            hip=(0, -.34, .14), fl=(.16, 0, .55), fr=(-.22, 0, -.62), bow=-.12)

def cut(f, kind, **kw):
    """Golpe de esgrima que contacta en f: carga, contacto y remate."""
    wind, hit, out = {
        "high": (dict(hand=(-.45, 2.75, .05), blade=(-.2, .75, -.65), tor=(-.25, -.35, 0)),
                 dict(hand=(-.25, 2.05, .90), blade=(.15, .45, .88), tor=(.28, .05, 0)),
                 dict(hand=(.05, 1.45, .85), blade=(.45, -.15, .80), tor=(.45, .40, .08))),
        "side": (dict(hand=(-1.25, 1.75, -.15), blade=(-.95, .2, -.25), tor=(.12, -.90, .05)),
                 dict(hand=(-.45, 1.65, .95), blade=(.10, .25, .96), tor=(.22, -.05, 0)),
                 dict(hand=(.45, 1.50, .70), blade=(.95, .1, .30), tor=(.18, .75, -.06))),
        "low":  (dict(hand=(-.85, .85, -.35), blade=(-.35, -.55, -.75), tor=(.42, -.65, .05)),
                 dict(hand=(-.35, 1.35, .95), blade=(.05, .35, .93), tor=(.22, 0, 0)),
                 dict(hand=(.20, 2.20, .50), blade=(.4, .85, .1), tor=(-.15, .50, -.08))),
        "thrust": (dict(hand=(-.75, 1.55, -.35), blade=(-.05, .1, 1), tor=(.05, -.70, 0)),
                 dict(hand=(-.30, 1.55, 1.35), blade=(.0, .05, 1), tor=(.35, .15, 0)),
                 dict(hand=(-.30, 1.55, 1.15), blade=(.2, .15, 1), tor=(.25, .10, 0))),
    }[kind]
    base = {**READY, **kw}
    return [B(f - 4, base, **wind), B(f, base, **hit, hold=True), B(f + 2, base, **out)]

Z = lambda z, x=0.0, y=0.0: (x, y, z)


Z = lambda z, x=0.0, y=0.0: (x, y, z)
def cut(f, kind, **kw):
    """Golpe de esgrima que contacta en f: carga, contacto y remate."""
    wind, hit, out = {
        "high": (dict(hand=(-.45, 2.75, .05), blade=(-.2, .75, -.65), tor=(-.25, -.35, 0)),
                 dict(hand=(-.25, 2.05, .90), blade=(.15, .45, .88), tor=(.28, .05, 0)),
                 dict(hand=(.05, 1.45, .85), blade=(.45, -.15, .80), tor=(.45, .40, .08))),
        "side": (dict(hand=(-1.25, 1.75, -.15), blade=(-.95, .2, -.25), tor=(.12, -.90, .05)),
                 dict(hand=(-.45, 1.65, .95), blade=(.10, .25, .96), tor=(.22, -.05, 0)),
                 dict(hand=(.45, 1.50, .70), blade=(.95, .1, .30), tor=(.18, .75, -.06))),
        "low":  (dict(hand=(-.85, .85, -.35), blade=(-.35, -.55, -.75), tor=(.42, -.65, .05)),
                 dict(hand=(-.35, 1.35, .95), blade=(.05, .35, .93), tor=(.22, 0, 0)),
                 dict(hand=(.20, 2.20, .50), blade=(.4, .85, .1), tor=(-.15, .50, -.08))),
        "thrust": (dict(hand=(-.75, 1.55, -.35), blade=(-.05, .1, 1), tor=(.05, -.70, 0)),
                 dict(hand=(-.30, 1.55, 1.35), blade=(.0, .05, 1), tor=(.35, .15, 0)),
                 dict(hand=(-.30, 1.55, 1.15), blade=(.2, .15, 1), tor=(.25, .10, 0))),
    }[kind]
    base = {**READY, **kw}
    return [B(f - 4, base, **wind), B(f, base, **hit, hold=True), B(f + 2, base, **out)]


P2 = 2 * pi
END = 420
GAP = 2.55

boss = [
    B(0, KNEEL, hold=True),
    B(40, KNEEL, hold=True),
    # se levanta despacio, arrancando la espada del suelo
    B(47, KNEEL, tor=(.45, 0, 0), bow=.2, hand=(-.30, .76, 1.15)),
    B(53, hand=(-.45, 1.40, 1.05), blade=(0, -1, .1), off=(-.05, 1.45, 1.05), tor=(.30, -.1, 0), hip=(0, -.35, 0),
      fl=(.16, 0, .5), fr=(-.2, 0, -.55), bow=.15),
    B(59, hand=(-1.25, 2.35, .1), blade=(-.75, .60, .25), off=(1.25, 2.2, .1), tor=(-.38, -.25, 0),
      hip=(0, .02, 0), fl=(.22, 0, .4), fr=(-.28, 0, -.4), bow=-.55, hold=True),
    B(66, hand=(-1.25, 2.35, .1), blade=(-.75, .60, .25), off=(1.25, 2.2, .1), tor=(-.40, -.25, 0),
      hip=(0, .0, 0), fl=(.22, 0, .4), fr=(-.28, 0, -.4), bow=-.55, hold=True),
    B(70, READY, at=Z(0)),
    # carga larga y tajo horizontal
    B(75, hand=(-1.40, 2.00, -.50), blade=(-.90, .05, -.45), off=(.55, 1.75, .75), tor=(.05, -1.20, .06),
      hip=(0, -.30, .10), fl=(.18, 0, .55), fr=(-.2, 0, -.55), at=Z(.15), hold=True),
    B(78, hand=(-1.10, 1.98, .75), blade=(-.75, .02, .65), off=(.9, 1.7, .1), tor=(.14, -.55, 0),
      hip=(0, -.30, .30), fl=(.18, 0, .7), fr=(-.2, 0, -.5), at=Z(.55)),
    B(80, hand=(-.30, 1.98, 1.25), blade=(.05, 0, 1), off=(1.0, 1.6, -.2), tor=(.18, .05, 0),
      hip=(0, -.32, .36), fl=(.18, 0, .7), fr=(-.2, 0, -.5), at=Z(.75)),
    B(83, hand=(.60, 1.98, .65), blade=(1, .02, .05), off=(1.0, 1.5, -.5), tor=(.18, 1.05, -.05),
      hip=(0, -.30, .25), fl=(.18, 0, .65), fr=(-.2, 0, -.5), at=Z(.85), hold=True),
    B(89, hand=(.65, 1.75, .40), blade=(.80, -.15, -.55), off=(.9, 1.4, -.5), tor=(.16, 1.20, -.05),
      hip=(0, -.26, .15), fl=(.18, 0, .55), fr=(-.2, 0, -.5), at=Z(.85), hold=True),
    # gira y lanza un tajo de lado, desde su derecha
    B(94, hand=(-1.20, 1.90, -.30), blade=(-.90, .20, -.40), off=(.50, 1.75, .70), tor=(.05, -1.00, .05),
      hip=(0, -.22, 0), fl=(.15, .25, .25), fr=(-.2, .1, -.35), spin=pi * .8, at=Z(.30, y=.1)),
    B(97, hand=(-1.35, 1.92, -.38), blade=(-.95, .15, -.28), off=(.55, 1.75, .75), tor=(.06, -1.20, .06),
      hip=(0, -.28, .05), fl=(.18, 0, .55), fr=(-.2, 0, -.5), spin=pi, at=Z(.00), hold=True),
    B(100, hand=(-.70, 1.75, .95), blade=(-.35, .12, .93), off=(.25, 1.65, .95), tor=(.20, -.35, 0),
      hip=(0, -.34, .28), fl=(.18, 0, .72), fr=(-.22, 0, -.5), spin=pi, at=Z(-.45), hold=True),
    B(106, hand=(-.68, 1.72, .98), blade=(-.33, .18, .93), off=(.22, 1.62, .96), tor=(.26, -.32, 0),
      hip=(0, -.38, .30), fl=(.18, 0, .72), fr=(-.22, 0, -.52), spin=pi, at=Z(-.55), hold=True),
    # duelo de fuerza
    B(116, LOCK, spin=pi, at=Z(-.65), hand=(-.45, 1.45, .90), blade=(.0, .55, .84), tor=(.40, -.22, 0)),
    B(126, LOCK, spin=pi, at=Z(-.75), tor=(.62, -.10, 0), hip=(0, -.42, .26), hold=True),
    B(134, LOCK, spin=pi, at=Z(-.20), tor=(.22, -.05, 0), hip=(0, -.30, -.08), bow=.15),
    B(148, LOCK, spin=pi, at=Z(-.80), tor=(.66, -.12, 0), hip=(0, -.46, .28)),
    B(157, LOCK, spin=pi, at=Z(-.50), hand=(-.3, 1.35, .60), tor=(.35, -.45, 0), hold=True),
    B(160, LOCK, spin=pi, at=Z(-.75), hand=(.35, 1.9, .85), blade=(.85, .5, .1), tor=(-.1, .6, 0)),
    B(166, READY, spin=pi, at=Z(1.0, y=.6), hand=(-1.0, 1.9, .1), blade=(-.8, .4, .2), tor=(-.35, -.4, 0),
      fl=(.15, .45, .2), fr=(-.2, .3, -.4)),
    B(172, READY, spin=pi, at=Z(2.0), hip=(0, -.60, 0), tor=(.52, -.3, 0), hold=True),
    B(178, READY, spin=pi, at=Z(2.15), hip=(0, -.45, 0), tor=(.40, -.3, 0)),
    # respiro: recupera la guardia y ruge
    B(186, READY, spin=pi, at=Z(2.15), hold=True),
    B(192, READY, spin=pi, at=Z(2.15), hand=(-.45, 1.85, .52), off=(.05, 1.78, .59), tor=(.10, -.35, 0),
      hip=(0, -.22, 0)),
    B(198, spin=pi, at=Z(2.15), hand=(-1.15, 2.10, .2), blade=(-.6, .5, .62), off=(1.15, 2.0, .2),
      tor=(-.30, -.2, 0), hip=(0, -.10, 0), fl=(.22, 0, .45), fr=(-.26, 0, -.45), bow=-.45, hold=True),
    B(206, READY, spin=pi, at=Z(2.15), hip=(0, -.55, 0), tor=(.50, -.45, 0), hold=True),
    # carrera y salto
    B(212, READY, spin=pi, at=Z(1.3), tor=(.62, -.45, 0), hand=(-1.0, 1.25, -.35), blade=(-.35, -.3, -.9),
      fl=(.15, .35, .55), fr=(-.2, .1, -.55)),
    B(218, spin=pi, at=Z(.75, y=.55), hand=(-.55, 2.80, -.15), blade=(-.2, .55, -.8), off=(.4, 2.6, .2),
      tor=(-.35, -.3, 0), hip=(0, 0, 0), fl=(.15, .6, .35), fr=(-.2, .35, -.45)),
    B(224, spin=pi, at=Z(.05, y=1.05), hand=(-.25, 2.10, .95), blade=(.45, .55, .70), off=(.25, 2.0, .9),
      tor=(.30, 0, 0), fl=(.15, .65, .30), fr=(-.2, .4, -.35), hold=True),
    B(228, spin=pi, at=Z(.05, y=1.0), hand=(-.25, 2.05, .95), blade=(.45, .55, .70), off=(.25, 1.95, .9),
      tor=(.34, 0, 0), fl=(.15, .65, .30), fr=(-.2, .4, -.35), hold=True),
    B(236, READY, spin=pi, at=Z(.55), hip=(0, -.55, 0), tor=(.45, -.2, 0), hold=True),
]
# ---- esgrima: (fotograma, quien ataca, tipo) y posicion del jefe en cada choque
EXCHANGE = [(244, "P", "high"), (251, "B", "side"), (258, "P", "spin"), (265, "B", "thrust"),
            (272, "B", "spin"), (279, "P", "low"), (286, "P", "side")]
METER = {244: .05, 251: -.55, 258: .0, 265: -.55, 272: -.85, 279: -.20, 286: .10}
def parry(f, kind, z, spin=pi):
    """El jefe para un golpe del jugador."""
    pose = {
        "high": dict(hand=(-.55, 2.30, .65), blade=(.92, .25, .28), off=(.35, 2.25, .75), tor=(-.12, -.15, 0)),
        "spin": dict(hand=(-.70, 1.45, .70), blade=(-.05, .98, .18), off=(-.15, 1.40, .80), tor=(.12, -.55, 0)),
        "low":  dict(hand=(-.45, 1.55, .80), blade=(.55, -.75, .36), off=(.15, 1.55, .70), tor=(.35, .10, 0)),
        "side": dict(hand=(.05, 1.50, .80), blade=(.10, .98, .2), off=(.45, 1.35, .6), tor=(.10, .45, 0)),
    }[kind]
    return [B(f - 2, READY, **pose, spin=spin, at=Z(z + .12)),
            B(f, READY, **pose, spin=spin, at=Z(z), hold=True),
            B(f + 1, READY, **pose, spin=spin, at=Z(z - .05))]


for f, who, kind in EXCHANGE:
    z = METER[f]
    turns = P2 if f > 272 else 0          # la vuelta entera de 272 ya esta dada
    if who == "P":
        boss += parry(f, kind, z, spin=pi + turns)
    elif kind == "spin":
        k = cut(f, "side")
        boss += [{**k[0], "f": f - 4, "spin": pi, "at": Z(z + .2)},
                 {**k[0], "f": f - 2, "spin": P2, "at": Z(z)},
                 {**k[1], "spin": 3 * pi, "at": Z(z)},
                 {**k[2], "spin": 3 * pi, "at": Z(z - .1)}]
    else:
        boss += [{**x, "spin": x["spin"] + pi, "at": Z(z)} for x in cut(f, kind)]
S3 = 3 * pi
boss += [
    # se echa atras del todo: el ultimo tajo
    B(296, READY, spin=S3, at=Z(.35), hip=(0, -.30, 0)),
    B(303, READY, spin=S3, at=Z(.25), hand=(-1.40, 2.20, -.45), blade=(-.85, .25, -.46), tor=(-.12, -1.20, 0),
      off=(.6, 1.9, .7), hip=(0, -.28, 0), hold=True),
    B(309, READY, spin=S3, at=Z(-.55), hand=(-.30, 1.95, 1.25), blade=(.05, -.02, 1), off=(1.0, 1.6, -.2),
      tor=(.32, .0, 0), hip=(0, -.40, .38), fl=(.18, 0, .75)),
    B(314, READY, spin=S3, at=Z(-.90), hand=(.65, 1.65, .65), blade=(.95, -.2, .1), off=(1.0, 1.5, -.5),
      tor=(.48, 1.10, -.06), hip=(0, -.45, .32), fl=(.18, 0, .75), hold=True),
    B(327, READY, spin=S3, at=Z(-.95), hand=(.70, 1.45, .55), blade=(.85, -.45, -.2), off=(.95, 1.4, -.4),
      tor=(.50, 1.00, -.06), hip=(0, -.48, .30), fl=(.18, 0, .72), hold=True),
    # le alcanza: arquea la espalda y se queda helado
    B(332, spin=S3, at=Z(-1.15), hand=(-1.25, 2.10, .45), blade=(-.7, .55, .45), off=(1.25, 2.05, .35),
      tor=(-.55, .35, .12), hip=(0, -.20, .15), fl=(.18, 0, .55), fr=(-.25, 0, -.4), bow=-.6, hold=True),
    B(END, spin=S3, at=Z(-1.15), hand=(-1.25, 2.10, .45), blade=(-.7, .55, .45), off=(1.25, 2.05, .35),
      tor=(-.55, .35, .12), hip=(0, -.20, .15), fl=(.18, 0, .55), fr=(-.25, 0, -.4), bow=-.6, hold=True),
]

def boss_frame(table, f, shake=0.0):
    g = {k: spline(table, f, k) for k in BREST}
    pitch, yaw, roll = g["tor"]
    fr = retarget(IDLE, dict(torso=(pitch + shake, yaw, roll + shake), hips=tuple(g["hip"]),
                             head=(-pitch * .45 + float(g["bow"]), -yaw * .6, -roll * .5),
                             foot_l=tuple(g["fl"]), foot_r=tuple(g["fr"])))
    blade = unit(g["blade"])
    fr = arms(fr, g["hand"], g["off"])
    fr = place_sword(fr, g["hand"] + blade * .25, blade)
    fr = root(fr, float(g["spin"]), float(g["lift"]))
    return [rounded([*(V(*v[:3]) + g["at"]), *v[3:]]) for v in fr]

def tremble(f):
    if 102 <= f <= 156:
        return .030 * sin(f * 2.7) + .018 * sin(f * 4.1)
    return .025 * sin(f * 5.1) if 224 <= f <= 228 else .0

boss.sort(key=lambda k: k["f"])

# ---- camara lenta: (desde, hasta, velocidad)
SLOW = [(79, 85, .35), (99, 103, .40), (106, 125, .55), (223, 227, .50), (308, 318, .45), (328, 333, .30)]
times, f = [], 0.0
while f < END - 1e-6:
    times.append(round(f, 3))
    f += next((v for a, b, v in SLOW if a <= f < b), 1.0)
# la imagen se congela un instante en cada golpe
HOLD = {100: 4, 126: 2, 160: 3, 224: 3, 330: 7}
HOLD.update({f: 1 for f, _, _ in EXCHANGE})
for key in sorted(HOLD, reverse=True):
    i = next(n for n, t in enumerate(times) if t >= key - 1e-6)
    times[i:i] = [times[i]] * HOLD[key]
N = len(times)

def tk(f):
    """Tick real en que se ve el fotograma f del montaje."""
    return next((i for i, t in enumerate(times) if t >= f - 1e-6), N - 1)

# ---- el empujon: sale despedido, clava la espada para frenar y acaba de rodillas
push = [
    B(0, tor=(-.2, 0, 0)),
    B(3, hand=(-1.1, 1.9, -.25), blade=(-.55, .35, -.75), off=(1.3, 1.9, .2), tor=(-.62, .25, .1),
      hip=(0, -.05, -.25), fl=(.15, .35, .45), fr=(-.2, .1, -.2), lift=.35, bow=-.45),
    B(6, hand=(-.55, 2.45, .35), blade=(0, -.75, .65), off=(.45, 2.2, .45), tor=(-.20, 0, 0),
      hip=(0, -.20, -.15), fl=(.15, 0, .55), fr=(-.2, .2, -.45)),
    B(9, KNEEL, hand=(-.30, .80, 1.15), blade=(0, -1, .05), off=(-.08, .90, 1.14), tor=(.40, 0, 0),
      hip=(0, -.52, -.22), fl=(.14, 0, .70), hold=True),
    B(30, KNEEL, hand=(-.30, .85, 1.22), blade=(0, -.96, .28), off=(-.08, .96, 1.2), tor=(.45, 0, 0),
      hip=(0, -.55, -.28), fl=(.14, 0, .75)),
    B(40, KNEEL, hold=True),
    B(46, KNEEL, hold=True),
]
stagger = inertia([boss_frame(push, f, .03 * sin(f * 3.9) if 9 <= f <= 30 else 0) for f in range(44)])
down = []
for f in range(48):
    a = sin(2 * pi * f / 48)
    t = [B(0, KNEEL, tor=(.30 + .06 * a, 0, .02 * a), hip=(0, -.68 + .025 * a, -.05), bow=.04 - .08 * a,
           hand=(-.30, .82 + .025 * a, 1.15), off=(-.08, .90 + .025 * a, 1.14))]
    down.append(boss_frame(t + [{**t[0], "f": 1}], 0))

PREST = dict(at=(0, 7.0), up=0, spin=0, flip=0, lean=0, twist=0, head=(0, 0), legs=(0, 0),
             sw=(.15, -.1, 1), hand=(.25, -.95, .15), off=(-.3, -.95, .05))

def K(f, base=None, **kw):
    return {**PREST, **(base or {}), **kw, "f": f}

# imagen 1: encogido, cabeza baja, la espada hacia un lado y abajo
CROUCH = dict(lean=.55, legs=(-1.0, .85), head=(.55, .15), twist=-.20, sw=(.85, -.35, .35),
              hand=(.35, -.65, .65), off=(-.25, -.60, .75))
GUARD = dict(lean=.18, legs=(-.55, .50), head=(-.05, 0), twist=.25, sw=(-.35, .75, .55),
             hand=(.20, -.45, .87), off=(-.55, -.60, .30))
# trabados: la hoja cruzada en vertical delante de la cara
PLOCK = dict(lean=.36, legs=(-.75, .70), head=(-.22, 0), twist=.30, sw=(-.48, .86, .15),
             hand=(-.05, -.28, .96), off=(-.10, -.35, .93))
RUN_A = dict(lean=.45, head=(-.35, 0), legs=(-1.15, 1.0), sw=(.35, -.45, -.82), hand=(.45, -.75, -.5),
             off=(-.3, -.6, .75))
RUN_B = {**RUN_A, "legs": (1.0, -1.15), "off": (-.3, -.75, -.6)}

def run(f0, f1, z0, z1, x=0.0, spin=0.0, step=3):
    out = []
    n = (f1 - f0) // step
    for i in range(n + 1):
        u = i / max(1, n)
        out.append(K(f0 + i * step, RUN_A if i % 2 == 0 else RUN_B, at=(x, z0 + (z1 - z0) * u), spin=spin,
                     up=1.6 if i % 2 else 0))
    return out


def leap(f, spin, at, up, **kw):
    base = dict(lean=.25, legs=(-.9, .35), head=(.05, 0), off=(-.85, -.3, -.3))
    return K(f, base, spin=spin, at=at, up=up, **kw)

player = [
    K(0, CROUCH, at=(0, 7.0), hold=True),
    K(26, CROUCH, at=(0, 7.0), lean=.50, head=(.55, .12), hold=True),
    # levanta la vista y voltea la espada antes de ponerse en guardia
    K(31, CROUCH, at=(0, 7.0), head=(-.15, 0), lean=.40, sw=(.7, -.2, .7)),
    K(35, at=(0, 7.0), lean=.20, legs=(-.55, .5), sw=(.5, .85, .1), hand=(.55, -.35, .75), head=(-.1, 0)),
    K(38, at=(0, 7.0), lean=.15, legs=(-.55, .5), sw=(.3, .1, -.95), hand=(.6, -.75, .25), head=(-.1, 0)),
    K(42, GUARD, at=(0, 7.0), lean=.32, legs=(-.85, .70), hold=True),
    K(58, GUARD, at=(0, 7.0), lean=.24, legs=(-.80, .66), head=(-.25, 0), sw=(-.25, .65, .72), hold=True),
    K(62, GUARD, at=(0, 7.0), lean=.12, off=(-.4, .2, .9), sw=(.3, .85, .4)),      # aguanta el rugido
    K(68, CROUCH, at=(0, 7.0), lean=.55, legs=(-1.2, .95), head=(-.3, 0), sw=(.4, -.35, -.85),
      hand=(.45, -.75, -.5), hold=True),
    *run(70, 76, 6.0, 2.7),
    # se tira al suelo y pasa bajo la hoja
    K(78, at=(-.55, 1.8), flip=-.85, up=-4.5, head=(.55, 0), legs=(-.55, .35), lean=0,
      sw=(.75, .05, -.65), hand=(.75, -.6, -.3), off=(-.8, -.55, -.2)),
    K(81, at=(-1.15, .75), flip=-1.30, up=-8.0, head=(.90, .25), legs=(-.20, .65),
      sw=(.70, .35, -.62), hand=(.8, -.35, -.45), off=(-.85, -.45, .2)),
    K(85, at=(-1.30, -.45), flip=-1.25, up=-7.6, head=(.85, .4), legs=(-.25, .55),
      sw=(.7, .3, -.65), hand=(.8, -.35, -.45), off=(-.85, -.45, .2)),
    K(89, at=(-.70, -1.75), flip=-.55, up=-4.0, head=(.35, .2), legs=(-.9, .9),
      sw=(.7, -.2, .68), hand=(.55, -.75, .2), off=(-.45, -.8, .35)),
    K(92, CROUCH, at=(-.10, -2.40), lean=.45, head=(.15, 0), twist=0, sw=(.6, -.15, .78), hold=True),
    # se incorpora sin haberlo visto
    K(95, at=(0, -2.45), lean=.10, legs=(-.35, .30), head=(-.05, 0), sw=(.35, -.55, .76),
      hand=(.30, -.94, .15), off=(-.30, -.94, .10)),
    K(97.5, at=(0, -2.46), lean=.06, legs=(-.30, .28), head=(-.08, .10), sw=(.35, -.55, .76),
      hand=(.30, -.94, .15), off=(-.30, -.94, .10), hold=True),
    # ultimo instante: la cabeza primero y la hoja de golpe a su costado
    K(100, at=(0, -2.50), lean=.0, legs=(-.30, .42), head=(.0, .70), twist=.22, sw=(.10, .98, -.15),
      hand=(.72, -.05, -.69), off=(-.60, -.75, .25), hold=True),
    K(106, at=(0, -2.62), lean=.0, legs=(-.38, .50), head=(.02, .70), twist=.26, sw=(.10, .98, -.12),
      hand=(.75, -.10, -.65), off=(-.60, -.75, .25), spin=pi * .06, hold=True),
    # sin soltar el choque, se va volviendo con todo el cuerpo
    K(116, at=(0, -2.85), lean=.05, legs=(-.50, .55), head=(.0, .42), twist=.15, sw=(-.10, .98, .15),
      hand=(.90, -.15, .40), off=(-.60, -.70, .35), spin=pi * .5),
    K(126, PLOCK, at=(0, -3.20), spin=pi, lean=.22, legs=(-1.0, .60), hold=True),
    K(134, PLOCK, at=(0, -2.72), spin=pi, lean=.55, legs=(-.55, 1.05), head=(-.35, -.05)),
    K(148, PLOCK, at=(0, -3.35), spin=pi, lean=.20, legs=(-1.10, .55), head=(.14, -.1)),
    K(157, PLOCK, at=(0, -3.05), spin=pi, lean=.50, twist=-.1, hold=True),
    # empujon, voltereta hacia atras y aterriza patinando
    K(160, at=(0, -2.95), spin=pi, lean=.40, legs=(-.6, .8), twist=-.3, sw=(.92, .35, .2),
      hand=(.75, .1, .65), off=(-.7, -.4, .6)),
    K(164, at=(0, -3.6), spin=pi, up=13, flip=-1.6, lean=0, legs=(-1.3, -1.0), head=(.3, 0),
      sw=(.9, .1, .4), hand=(.85, -.45, -.25), off=(-.85, -.45, -.25)),
    K(169, at=(0, -4.3), spin=pi, up=9, flip=-5.2, lean=0, legs=(-1.0, -.6), head=(.3, 0),
      sw=(.9, .1, .4), hand=(.85, -.45, -.25), off=(-.85, -.45, -.25)),
    K(173, CROUCH, at=(0, -4.5), spin=pi, flip=-P2, lean=.55, legs=(-1.25, .95), hold=True),
    # respiro
    K(180, CROUCH, at=(0, -4.5), spin=pi, flip=-P2, lean=.55, head=(.55, .1)),
    K(187, CROUCH, at=(0, -4.5), spin=pi, flip=-P2, lean=.45, head=(.35, .1), hand=(.38, -.62, .68)),
    K(194, CROUCH, at=(0, -4.5), spin=pi, flip=-P2, lean=.52, head=(.45, .1)),
    K(201, GUARD, at=(0, -4.5), spin=pi, flip=-P2, lean=.15, head=(-.2, 0), sw=(.15, .8, .58), hold=True),
    K(206, CROUCH, at=(0, -4.5), spin=pi, flip=-P2, lean=.55, legs=(-1.25, 1.0), head=(-.3, 0),
      sw=(.4, -.35, -.85), hand=(.45, -.75, -.5), hold=True),
]
player += [
    *[{**k, "f": k["f"]} for k in run(209, 214, -3.9, -3.0, spin=pi, step=2)],
    # salta y chocan en el aire
    K(218, at=(0, -2.85), spin=pi, up=13, lean=-.15, legs=(-.9, .5), head=(-.1, 0), twist=.3,
      sw=(.35, .55, -.76), hand=(.55, .80, -.25), off=(-.6, -.1, .8)),
    K(224, at=(0, -2.35), spin=pi, up=19, lean=.35, legs=(-.6, .8), head=(.1, 0), twist=-.15,
      sw=(-.45, .60, .66), hand=(.0, .1, 1), off=(-.7, -.5, .4), hold=True),
    K(228, at=(0, -2.37), spin=pi, up=18.5, lean=.38, legs=(-.6, .8), head=(.1, 0), twist=-.15,
      sw=(-.45, .60, .66), hand=(.0, .1, 1), off=(-.7, -.5, .4), hold=True),
    K(236, CROUCH, at=(0, -2.05), spin=pi, lean=.55, legs=(-1.2, .9), head=(-.2, 0), sw=(.7, -.3, .65),
      hold=True),
]
def mine(f, kind, z):
    """Golpe del jugador."""
    wind, hit, out = {
        "high": (dict(sw=(.15, .5, -.85), hand=(.25, .95, -.15), twist=.30, lean=-.12),
                 dict(sw=(-.20, .55, .80), hand=(.05, .15, .99), twist=-.10, lean=.42),
                 dict(sw=(-.45, -.45, .77), hand=(-.20, -.55, .80), twist=-.30, lean=.52)),
        "low":  (dict(sw=(.40, -.75, -.52), hand=(.55, -.70, -.45), twist=.35, lean=.45),
                 dict(sw=(-.15, .45, .88), hand=(.05, -.15, .98), twist=0, lean=.25),
                 dict(sw=(-.45, .89, -.05), hand=(-.20, .70, .68), twist=-.25, lean=-.05)),
        "side": (dict(sw=(.95, .2, -.25), hand=(.85, -.05, -.52), twist=.35, lean=.15),
                 dict(sw=(-.10, .80, .59), hand=(.12, .68, .72), twist=.05, lean=.12),
                 dict(sw=(-.95, .15, .25), hand=(-.55, -.10, .83), twist=-.35, lean=.30)),
    }[kind]
    base = dict(at=(0, z), legs=(-.85, .70), head=(-.10, 0), off=(-.75, -.60, -.2))
    return [K(f - 4, base, **wind, spin=pi), K(f, base, **hit, spin=pi, hold=True), K(f + 2, base, **out, spin=pi)]

def guard_from(f, kind, z):
    """El jugador para un golpe del jefe."""
    pose = {
        "side": dict(sw=(.10, .98, .15), hand=(.75, -.20, .62), twist=.25, lean=.10, legs=(-.45, .80)),
        "thrust": dict(sw=(-.88, .15, .45), hand=(.30, -.35, .88), twist=-.25, lean=-.05, legs=(-.35, .85)),
        "spin": dict(sw=(-.15, .98, .10), hand=(-.35, -.05, .93), twist=-.25, lean=.05, legs=(-.55, .95)),
    }[kind]
    base = dict(at=(0, z), head=(-.05, 0), off=(-.45, -.45, .75), spin=pi)
    return [K(f - 2, base, **pose), K(f, base, **pose, hold=True),
            K(f + 1, base, **{**pose, "lean": pose["lean"] - .18})]


for f, who, kind in EXCHANGE:
    z = METER[f] - GAP
    turns = P2 if f > 258 else 0          # despues de la vuelta entera de 258
    if who == "B":
        new = guard_from(f, kind, z)
    elif kind == "spin":
        k = mine(f, "side", z)
        new = [{**k[0], "f": f - 4, "spin": pi}, {**k[0], "f": f - 2, "spin": P2, "up": 3},
               {**k[1], "spin": 3 * pi}, {**k[2], "spin": 3 * pi}]
        turns = 0
    else:
        new = mine(f, kind, z)
    player += [{**k, "spin": k["spin"] + turns} for k in new]
player += [
    K(296, GUARD, at=(0, -2.45), spin=S3, lean=.22, hold=True),
    K(303, CROUCH, at=(0, -2.55), spin=S3, lean=.50, legs=(-1.2, .9), head=(-.25, 0), sw=(.6, -.3, -.74),
      hand=(.5, -.72, -.45), hold=True),
    # salta girando por encima del tajo y cae a su espalda
    leap(308, S3 + pi * .6, (-1.20, -1.90), 15, sw=(.9, .3, .3), hand=(.95, .1, .2)),
    leap(313, S3 + pi * 1.4, (-1.60, -.55), 24, sw=(.9, .35, -.25), hand=(.95, .15, -.2), flip=-.45),
    leap(318, S3 + pi * 2.4, (-1.00, 1.00), 13, sw=(.3, .8, -.5), hand=(.5, .85, -.15)),
    K(322, CROUCH, at=(-.35, 1.10), spin=S3 + pi * 3, lean=.50, legs=(-1.1, .9), head=(-.1, 0),
      sw=(.45, .55, -.70), hand=(.55, -.25, -.80), hold=True),
    # el corte en diagonal
    K(326, at=(-.30, .95), spin=S3 + pi * 3, lean=-.08, legs=(-.75, .70), head=(-.15, 0), twist=.35,
      sw=(.30, .75, -.59), hand=(.50, .85, -.15), off=(-.4, -.2, .9), hold=True),
    K(330, at=(-.30, .35), spin=S3 + pi * 3, lean=.50, legs=(-1.10, 1.0), head=(.05, 0), twist=-.25,
      sw=(-.55, .22, .81), hand=(-.15, -.10, .98), off=(-.6, -.6, -.5)),
    K(333, at=(-.75, .75), spin=S3 + pi * 3, lean=.55, legs=(-1.25, 1.05), head=(.40, 0), twist=-.35,
      sw=(-.85, -.50, -.15), hand=(-.45, -.85, .25), off=(-.6, -.6, -.5), hold=True),
    K(370, at=(-.75, .75), spin=S3 + pi * 3, lean=.53, legs=(-1.25, 1.05), head=(.45, 0), twist=-.35,
      sw=(-.85, -.50, -.15), hand=(-.45, -.85, .25), off=(-.6, -.6, -.5), hold=True),
    # se levanta, sacude la hoja y la baja sin mirar
    K(382, at=(-.75, .75), spin=S3 + pi * 3, lean=.15, legs=(-.35, .3), head=(.30, 0), twist=0,
      sw=(.3, .5, .8), hand=(.35, -.55, .75)),
    K(388, at=(-.75, .75), spin=S3 + pi * 3, lean=.08, legs=(-.2, .2), head=(.30, 0),
      sw=(.75, -.55, .35), hand=(.65, -.75, .1), hold=True),
    K(402, at=(-.75, .75), spin=S3 + pi * 3, lean=.05, legs=(-.15, .15), head=(.25, 0),
      sw=(.75, -.55, .35), hand=(.65, -.75, .1), hold=True),
    K(END, at=(-.75, .75), spin=S3 + pi * 3, lean=.0, legs=(0, 0), head=(-.20, 0),
      sw=(.20, -.15, 1), hand=(.25, -.96, .1), hold=True),
]
# tras la voltereta el angulo se queda en -2pi (igual que 0): si no, giraria hacia atras
player = [{**k, "flip": k["flip"] - P2} if k["f"] > 173 else k for k in player]
player.sort(key=lambda k: k["f"])
SWORD_LOCAL = unit(V(0, -.15, -1))          # la hoja respecto al brazo (pixeles del modelo)
HAND_LOCAL = V(0, 1, 0)

def model(c):
    """(derecha, arriba, delante) del personaje a ejes del modelo."""
    return V(-c[0], -c[1], -c[2])

def basis(a, b):
    a = unit(a)
    b = unit(b - a * (a @ b))
    return np.column_stack([a, b, np.cross(a, b)])

def euler(R):
    """Angulos x, y, z de una rotacion Z*Y*X (la de ModelPart)."""
    y = asin(max(-1, min(1, -R[2, 0])))
    return atan2(R[2, 1], R[2, 2]), y, atan2(R[1, 0], R[0, 0])

def near(a, ref):
    return a + 2 * pi * round((ref - a) / (2 * pi))


def clamp(v, a, b):
    return max(a, min(b, v))

def solve_arm(sw, h, prev):
    """
    Brazo derecho dentro de lo que puede un brazo (sin retorcerse): manda la direccion de la hoja,
    despues la de la mano y por ultimo parecerse al tick anterior.
    """
    want_s, want_h = model(sw), model(h)
    lo, hi = np.array((-3.3, -1.5, -.45)), np.array((1.3, 1.5, 1.2))
    centre, half = (lo + hi) / 2, (hi - lo) / 2
    for n in (15, 9, 9, 9):
        axes = [np.clip(np.linspace(c - d, c + d, n), a, b) for c, d, a, b in zip(centre, half, lo, hi)]
        x, y, z = (g.ravel() for g in np.meshgrid(*axes, indexing="ij"))
        def turn(v):                                            # Rz(z) Ry(y) Rx(x) v
            a0, a1, a2 = v
            b1 = np.cos(x) * a1 - np.sin(x) * a2
            b2 = np.sin(x) * a1 + np.cos(x) * a2
            c0 = np.cos(y) * a0 + np.sin(y) * b2
            c2 = -np.sin(y) * a0 + np.cos(y) * b2
            return np.stack([np.cos(z) * c0 - np.sin(z) * b1, np.sin(z) * c0 + np.cos(z) * b1, c2])
        cost = ((turn(SWORD_LOCAL) - want_s[:, None]) ** 2).sum(0) + .2 * ((turn(HAND_LOCAL) - want_h[:, None]) ** 2).sum(0)
        if prev is not None:
            cost += .03 * ((x - prev[0]) ** 2 + (y - prev[1]) ** 2 + (z - prev[2]) ** 2)
        i = int(np.argmin(cost))
        centre = np.array((x[i], y[i], z[i]))
        half = half * (2.2 / (n - 1))
    return tuple(float(v) for v in centre)

def row(f, prev=None, prevl=(0, 0)):
    g = {k: spline(player, f, k) for k in PREST}
    x, y, z = solve_arm(unit(g["sw"]), unit(g["hand"]), prev)
    o = model(unit(g["off"]))
    lx = asin(clamp(o[2], -1, 1))
    lz = atan2(-o[0], o[1])
    lz = clamp(atan2(sin(lz), cos(lz)), -1.2, .45)
    lx = near(lx, prevl[0])
    shake = tremble(f)
    twist = clamp(float(g["twist"]), -.35, .35)
    lean = clamp(float(g["lean"]), -.2, .55)
    return (dict(rax=x + shake, ray=y - twist, lax=lx + shake, lay=0.0,
                 rleg=float(g["legs"][0]), lleg=float(g["legs"][1]), headx=float(g["head"][0]),
                 twist=twist, lean=lean + shake * .5, heady=clamp(float(g["head"][1]), -.7, .7),
                 lie=0.0, flip=float(g["flip"]), spin=float(g["spin"]), up=float(g["up"]),
                 raz=z, laz=lz), (x, y, z), (lx, lz))

def player_rows():
    rows, last, lastl = [], None, (0, 0)
    for f in times:
        r, last, lastl = row(f, last, lastl)
        rows.append(r)
    return rows

COLS = Q.COLS + ["raz", "laz"]
# ---------------------------------------------- las hojas tienen que tocarse
S = .9375 / 16

def Ry(a): return np.array([[cos(a), 0, sin(a)], [0, 1, 0], [-sin(a), 0, cos(a)]])
def Rx(a): return np.array([[1, 0, 0], [0, cos(a), -sin(a)], [0, sin(a), cos(a)]])
def Rz(a): return np.array([[cos(a), -sin(a), 0], [sin(a), cos(a), 0], [0, 0, 1]])

def player_blade(r, f, d=12):
    """Punto de la hoja del jugador (coordenadas de escena) a 12 pixeles de la mano."""
    a, b = cos(r["rleg"]), cos(r["lleg"])
    hip = 12 + 12 * (1 - (.75 * max(a, b) + .25 * min(a, b)))
    torso = Ry(r["twist"]) @ Rx(r["lean"])
    arm = Rz(r["raz"]) @ Ry(r["ray"] + r["twist"]) @ Rx(r["rax"])
    p = V(0, 9.3, 0) + Rx(-.15) @ V(0, 0, -d)
    p = V(0, hip, 0) + torso @ V(-5, -10, 0) + arm @ p
    fl, sp = r["flip"], r["spin"]
    p = Rz(0) @ Ry(sp) @ Rx(fl) @ p + V(-12 * sin(fl) * sin(sp), 12 - 12 * cos(fl) - r["up"],
                                         -12 * sin(fl) * cos(sp))
    at = spline(player, f, "at")
    return V(at[0] - p[0] * S, (24.016 - p[1]) * S, at[1] + p[2] * S)

def boss_blade(f, along=.65):
    """Punto de la hoja del jefe."""
    v = boss_frame(boss, f, tremble(f))[P.index("sword")]
    x, y, z, w = v[3:]
    axis = V(2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w))
    return V(*v[:3]) + axis * along

def keys_near(table, f, reach):
    return [k for k in table if abs(k["f"] - f) <= reach]

CONTACT = [100, 106, 111, 116, 121, 126, 134, 148, 224, 228] + [f for f, _, _ in EXCHANGE]
for _ in range(14):
    now = player_rows()          # con la misma continuidad con la que se graba
    for f in CONTACT:
        gap = player_blade(now[tk(f)], f) - boss_blade(f)
        flat = V(gap[0], 0, gap[2])
        for k in keys_near(player, f, 1):          # el jugador se acerca...
            k["at"] = (k["at"][0] - flat[0] * .30, k["at"][1] - flat[2] * .30)
        for k in keys_near(boss, f, 2):            # ...y el jefe tambien, subiendo o bajando la hoja
            at, hand = V(*k["at"]), V(*k["hand"])
            k["at"] = tuple(at + flat * .20)
            k["hand"] = V(hand[0], clamp(hand[1] + gap[1] * .45, .75, 2.9), hand[2])

rows = player_rows()
touch = {f: (player_blade(rows[tk(f)], f) + boss_blade(f)) / 2 for f in CONTACT}
for f in CONTACT:
    g = np.linalg.norm(player_blade(rows[tk(f)], f) - boss_blade(f))
    d = np.hypot(*(np.array(spline(player, f, "at")) - V(*spline(boss, f, "at"))[[0, 2]]))
    print("choque %d: separacion de hojas %.2f, cuerpos a %.2f" % (f, g, d))
clip = inertia([boss_frame(boss, f, tremble(f)) for f in times])
pose = [[round(float(r[c]), 3) for c in COLS] for r in rows]
path = [[round(float(v), 3) for v in spline(player, f, "at")] for f in times]

# ---------------------------------------------- estelas: triangulos que siguen la hoja de verdad
def affine(a, b, c):
    """
    Display que lleva el cuadrado de la textura al paralelogramo: a en la esquina (0,0), b y c son sus lados.
    Devuelve traslacion, giro izquierdo, escala y giro derecho (la SVD de la matriz).
    """
    n = unit(np.cross(b, c)) * 1e-2
    A = np.column_stack([b, c, n]) @ Q.ry(-pi)           # el display gira el modelo media vuelta
    U, S_, Vt = np.linalg.svd(A)
    if np.linalg.det(U) < 0:
        U[:, 2] *= -1
        S_[2] *= -1
    if np.linalg.det(Vt) < 0:
        Vt[2, :] *= -1
        S_[2] *= -1
    centre = a + (b + c) / 2
    ql, qr = Q.matq(U), Q.matq(Vt)
    return [round(float(v), 4) for v in (*centre, *ql, *S_, *qr)]

def edge(t, who):
    """Raiz de la estela y punta de la hoja en el instante t (tick con decimales)."""
    i = min(int(t), N - 2)
    u = t - i
    f = times[i] + (times[i + 1] - times[i]) * u
    if who == 0:
        r = {k: rows[i][k] + (rows[i + 1][k] - rows[i][k]) * u for k in rows[i]}
        return player_blade(r, f, 8), player_blade(r, f, 22)
    j = P.index("sword")
    a, b = np.array(clip[i][j]), np.array(clip[i + 1][j])
    q = a[3:] * (1 - u) + (b[3:] if a[3:] @ b[3:] >= 0 else -b[3:]) * u
    axis = Q.qmat(q)[:, 1]
    pos = a[:3] * (1 - u) + b[:3] * u
    return pos + axis * .45, pos + axis * 1.55

SUB = 2
trails = []
for t in range(N):
    born = []
    for who in (0, 1):
        for s_ in range(SUB):
            if t == 0 or times[t] - times[t - 1] < 1e-6:
                break
            ta, tb = t - 1 + s_ / SUB, t - 1 + (s_ + 1) / SUB
            (a0, b0), (a1, b1) = edge(ta, who), edge(tb, who)
            step = np.linalg.norm(b1 - b0)
            speed = step * SUB / max(times[t] - times[t - 1], .3)      # bloques por fotograma del montaje
            if speed < .42 or step > 1.9:
                continue
            born.append([who, *affine(a0, a1 - a0, b1 - a1)])        # triangulo bajo la diagonal
            born.append([who + 2, *affine(a0, b1 - b0, b0 - a0)])    # triangulo sobre la diagonal
    trails.append(born)

# ================================================================ golpes, efectos, sonidos y camara
def R3(*v):
    return [round(float(x), 3) for x in v]

def bz(f):
    return float(spline(boss, f, "at")[2])

def pz(f):
    return float(spline(player, f, "at")[1])

def mid(f, y=1.55, x=0.0):
    if f in touch:                      # las chispas salen donde se cruzan las hojas
        return R3(*touch[f])
    return R3(x, y, (bz(f) + pz(f)) / 2)

# durante el forcejeo, el punto de contacto en cada tick
LOCKS = [100, 106, 111, 116, 121, 126, 134, 148]
spark = [R3(*[np.interp(t, LOCKS, [touch[f][i] for f in LOCKS]) for i in range(3)]) for t in times]

# [tick, fuerza, x, y, z]; fuerza: 1 choque, 2 fuerte, 3 el corte final
hits = [[tk(100), 2, *mid(100, 2.0)], [tk(126), 2, *mid(126, 1.6)], [tk(160), 2, *mid(160, 1.6)],
        [tk(224), 2, *mid(224, 2.6)]]
for f, who, kind in EXCHANGE:
    hits.append([tk(f), 1, *mid(f, {"high": 2.1, "low": 1.1}.get(kind, 1.55))])
hits.append([tk(330), 3, *R3(0, 1.5, bz(330))])
hits += [[tk(f), 1, *spark[tk(f)]] for f in (108, 115, 121, 139, 144, 153)]

# [tick, efecto, x, y, z, tamano, inclinacion]; efecto: 0 polvo, 1 estela, 2 onda, 3 corte, 4 aura
fx = [[tk(12), 4, *R3(0, 1.0, 0), 1, 0], [tk(59), 2, *R3(0, 1.4, 0), 3.2, 0],
      [tk(59), 4, *R3(0, 1.5, 0), 3, 0], [tk(70), 0, *R3(0, 0, 6.8), 1.2, 0]]
fx += [[tk(f), 0, *R3(x, 0, z), s, 0] for f, x, z, s in
       [(73, 0, 4.4, .5), (80, -.9, 1.0, .8), (83, -1.25, .1, .8), (86, -1.1, -.9, .7), (112, 0, -1.7, .6),
        (160, 0, -1.8, 1), (173, 0, -4.5, 1.5), (173, 0, 2.0, 1.5), (208, 0, -4.3, 1), (208, 0, 1.9, 1),
        (236, 0, -2.0, 1.2), (236, 0, .55, 1.6), (322, -.35, .9, 1.2)]]
# estelas de los tajos (inclinacion: 0 horizontal, 1.57 vertical)
fx += [[tk(79), 1, *R3(0, 1.95, bz(80) - .9), 4.6, .05],
       [tk(159), 1, *mid(160, 1.6), 3.2, 1.0], [tk(222), 1, *mid(224, 2.6), 4.0, 1.2],
       [tk(308), 1, *R3(0, 1.95, bz(309) - .9), 5.0, .08]]
for f, who, kind in EXCHANGE:
    tilt = {"high": 1.45, "side": .12, "low": -.9, "spin": .1, "thrust": 1.57}[kind]
    fx.append([tk(f - 1), 1, *mid(f, {"high": 2.0, "low": 1.2}.get(kind, 1.6)), 2.6 if kind != "thrust" else 1.6, tilt])
fx += [[tk(224), 2, *mid(224, 2.6), 4.5, 0], [tk(329), 1, *R3(0, 1.6, bz(330) + .4), 5.2, .75],
       [tk(349), 3, *R3(0, 1.7, bz(350)), 5.5, .75], [tk(353), 3, *R3(0, 1.4, bz(350)), 4.5, -.65]]

NAMES = ["rush.draw", "rush.dash", "rush.slash", "rush.heavy", "rush.unsheathe"]
sounds = [(34, "rush.draw", 1.0), (59, "rush.heavy", .6), (69, "rush.dash", 1.0), (77, "rush.dash", 1.25),
          (79, "rush.slash", .7), (93, "rush.dash", 1.3), (98, "rush.slash", .8), (158, "rush.dash", .8),
          (208, "rush.dash", 1.0), (219, "rush.slash", .8), (306, "rush.slash", .65), (309, "rush.dash", 1.35),
          (320, "rush.unsheathe", 1.0), (329, "rush.heavy", 1.0), (349, "rush.slash", 1.3),
          (353, "rush.slash", 1.45), (384, "rush.draw", .85)]
sounds += [(f - 4, "rush.slash", round(1.0 + .05 * i, 2)) for i, (f, _, _) in enumerate(EXCHANGE)]
sounds = [[tk(f), NAMES.index(n), p] for f, n, p in sounds]

def look(eye, target):
    d = V(*target) - V(*eye)
    return [*R3(*eye), round(degrees(atan2(-d[0], d[2])), 2), round(degrees(atan2(-d[1], np.hypot(d[0], d[2]))), 2)]

# (desde, ojo inicial, ojo final, mira inicial, mira final)  -- en fotogramas del montaje
SHOTS = [
    (0,   (-2.0, .35, 2.7), (-1.8, .55, 2.5), (0, .60, 1.1), (0, .9, .8)),            # la espada clavada
    (14,  (-1.5, 1.7, 3.0), (-.9, 1.65, 2.5), (0, 1.35, .4), (0, 1.55, .4)),             # su yelmo
    (26,  (-1.6, .7, 5.0), (-1.25, 1.25, 5.6), (0, 1.0, 6.85), (0, 1.4, 7.0)),        # ojos del jugador
    (36,  (-2.6, 1.4, 6.0), (-3.0, 1.6, 7.9), (0, 1.2, 7.0), (0, 1.2, 6.8)),          # giro de la espada
    (44,  (-3.6, .5, 4.2), (-2.6, .45, 3.0), (0, 1.0, 0), (0, 2.1, 0)),               # se levanta
    (59,  (-1.8, .6, 3.2), (-3.2, .9, 5.2), (0, 2.2, 0), (0, 2.0, 0)),                # ruge
    (66,  (2.0, 1.9, 9.6), (1.7, 1.7, 9.0), (0, 1.3, 3.0), (0, 1.3, 3.0)),            # sobre su hombro
    (70,  (-4.6, .9, 6.0), (-4.4, .8, 1.9), (0, 1.0, 5.2), (0, 1.1, 1.6)),            # carrera
    (77,  (-4.4, .30, 1.6), (-4.0, .30, -1.2), (0, 1.35, .7), (-.5, 1.1, -.5)),       # por debajo
    (91,  (-6.0, 1.8, -.8), (-5.2, 1.7, -1.9), (0, 1.7, -1.0), (0, 1.7, -1.6)),       # se vuelve
    (95,  (1.7, 1.55, -5.4), (2.3, 1.60, -4.9), (0, 1.45, -1.7), (0, 1.5, -1.7)),    # no lo ha visto
    (106, (2.5, 2.40, -6.2), (2.0, 2.20, -5.7), (.1, 1.35, -1.6), (.1, 1.40, -2.0)),     # de frente: se vuelve despacio
    (126, (-4.6, 1.6, -1.7), (-3.8, 1.6, -1.75), (0, 1.5, -1.8), (0, 1.55, -1.85)),   # choque (imagen 3)
    (135, (-3.2, .8, -.9), (-3.4, 1.1, -2.4), (0, 1.7, -1.8), (0, 1.7, -1.9)),        # desde abajo
    (142, (-4.4, 1.0, .1), (-4.4, 1.3, -3.4), (0, 1.6, -1.8), (0, 1.6, -1.8)),         # la camara gira
    (158, (-6.8, 1.4, -1.2), (-8.2, 2.0, -1.2), (0, 1.3, -1.2), (0, 1.3, -1.2)),     # se separan
    (176, (-2.1, .8, -3.0), (-1.7, 1.0, -3.3), (0, 1.1, -4.45), (0, 1.2, -4.45)),     # jadea
    (188, (-2.9, 1.0, -.9), (-2.0, 1.6, -.1), (0, 2.0, 2.1), (0, 2.2, 2.1)),          # imagen 2 y ruge
    (201, (-7.0, 1.0, -1.2), (-6.0, 1.0, -1.2), (0, 1.3, -1.2), (0, 1.3, -1.2)),      # frente a frente
    (209, (-7.0, .8, -2.4), (-5.6, .9, -1.6), (0, 1.3, -2.0), (0, 1.9, -1.2)),        # carrera
    (219, (-4.8, .5, -1.0), (-5.6, 1.0, -1.6), (0, 2.5, -1.2), (0, 2.5, -1.2)),       # choque en el aire
    (233, (-6.2, 2.0, -1.0), (-5.6, 1.8, -1.6), (0, 1.3, -1.1), (0, 1.4, -1.4)),      # caen
    (241, (-4.8, 1.7, -1.1), (-4.4, 1.6, -1.6), (0, 1.5, -1.2), (0, 1.5, -1.5)),      # esgrima
    (255, (-3.2, .7, -4.2), (-3.8, .8, -3.4), (0, 1.6, -1.0), (0, 1.6, -1.3)),
    (268, (-3.6, 2.9, 1.4), (-4.6, 2.5, .2), (0, 1.3, -1.9), (0, 1.3, -1.8)),
    (282, (-4.0, 1.3, -.6), (-4.6, 1.5, -1.3), (0, 1.5, -1.2), (0, 1.5, -1.2)),
    (297, (2.1, 2.2, -5.0), (1.8, 2.0, -4.6), (0, 1.9, -.4), (0, 1.9, -.4)),          # el ultimo tajo
    (306, (-6.6, 1.0, -.6), (-6.2, 2.4, .6), (0, 1.5, -1.0), (0, 1.7, -.2)),          # salta por encima
    (321, (-3.0, 1.0, 3.6), (-2.8, .9, 3.0), (0, 1.5, -.2), (0, 1.4, -.2)),           # a su espalda
    (327, (-6.6, 1.3, -.4), (-6.2, 1.2, -.4), (0, 1.5, -.5), (0, 1.5, -.5)),          # el corte
    (336, (-4.2, .7, -.1), (-3.5, .8, -.3), (-.3, 1.3, -.55), (-.3, 1.4, -.55)),        # sin mirar atras
    (347, (-6.0, 1.5, -.5), (-6.6, 1.7, -.5), (0, 1.5, -.7), (0, 1.5, -.7)),          # los cortes
    (361, (-3.4, 1.4, -3.6), (-4.4, 2.4, -4.2), (0, 1.6, -1.1), (0, 2.3, -1.1)),      # se deshace
    (383, (-1.8, 1.0, 2.2), (-3.4, 1.6, 3.4), (-.5, 1.2, .1), (-.4, 1.1, -.2)),
    (403, (-4.5, 2.0, 3.8), (-8.5, 4.2, 6.0), (-.4, 1.0, -.2), (-.2, .8, -.5)),       # se aleja
]
starts = [tk(s[0]) for s in SHOTS]
camera = []
for t in range(N):
    i = max(n for n, s in enumerate(starts) if s <= t)
    _, e0, e1, t0, t1 = SHOTS[i]
    stop = starts[i + 1] if i + 1 < len(starts) else N
    u = (t - starts[i]) / max(1, stop - starts[i] - 1)
    u = u * u * (3 - 2 * u)
    eye = V(*e0) + (V(*e1) - V(*e0)) * u
    aim = V(*t0) + (V(*t1) - V(*t0)) * u
    for h in hits:                               # sacudida
        k = t - h[0]
        if 0 <= k < 7:
            a = (.04 if h[1] == 1 else .10 if h[1] == 2 else .18) * (1 - k / 7) * (1 if k % 2 else -1)
            eye = eye + V(0, a, a * .6)
        if h[1] >= 2 and 0 <= k < 10:            # la camara se abalanza sobre el golpe y vuelve
            eye = eye + (aim - eye) * (.16 if h[1] == 2 else .10) * (1 - k / 10) ** 2
    camera.append([*look(eye, aim), 1 if t == starts[i] else 0])

OUT.write_text(json.dumps(dict(parts=P, frames=clip, stagger=stagger, down=down, pose=pose, path=path,
                               camera=camera, hits=hits, fx=fx, sounds=sounds, end=N,
                               grind=[tk(102), tk(148)], spark=spark, trails=trails, shatter=tk(362), gone=tk(394),
                               bossEnd=R3(0, 0, bz(END - 1)),
                               playerEnd=[path[-1][0], 0.0, path[-1][1]]), separators=(",", ":")))
print("ticks", N, "golpes", len(hits), "efectos", len(fx), "bytes", OUT.stat().st_size)
