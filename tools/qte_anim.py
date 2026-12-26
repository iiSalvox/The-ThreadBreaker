#!/usr/bin/env python3
"""Genera la actuacion del QTE: python3 tools/qte_anim.py

Parte de las poses originales (tools/qte_base.json) y les anade cuerpo: pelvis,
torso, cabeza y capa se mueven por separado, los pies quedan clavados (IK) y el
brazo libre sujeta el del taladro. Escribe unknown_anim.json y PlayerPose.java.
"""
import json
from math import sin, cos, pi, acos, atan2, asin, sqrt, exp
from pathlib import Path
import numpy as np
import player_anim

ROOT = Path(__file__).resolve().parent.parent
ANIM = ROOT / "src/main/resources/data/threadbreaker/unknown_anim.json"
JAVA = ROOT / "src/main/java/dev/threadbreaker/PlayerPose.java"
BASE = json.loads((ROOT / "tools/qte_base.json").read_text())
PARTS = BASE["parts"]
V = lambda *a: np.array(a, float)

# ---------------------------------------------------------------- matematicas
def qmat(q):
    x, y, z, w = np.array(q, float) / np.linalg.norm(q)
    return np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)],
                     [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)],
                     [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]])

def matq(m):
    k = np.array([[m[0,0]-m[1,1]-m[2,2], 0, 0, 0],
                  [m[0,1]+m[1,0], m[1,1]-m[0,0]-m[2,2], 0, 0],
                  [m[0,2]+m[2,0], m[1,2]+m[2,1], m[2,2]-m[0,0]-m[1,1], 0],
                  [m[2,1]-m[1,2], m[0,2]-m[2,0], m[1,0]-m[0,1], m.trace()]]) / 3
    w, v = np.linalg.eigh(k)
    return v[:, np.argmax(w)]

def rx(a): return np.array([[1,0,0],[0,cos(a),-sin(a)],[0,sin(a),cos(a)]])
def ry(a): return np.array([[cos(a),0,sin(a)],[0,1,0],[-sin(a),0,cos(a)]])
def rz(a): return np.array([[cos(a),-sin(a),0],[sin(a),cos(a),0],[0,0,1]])
def unit(v): return v / (np.linalg.norm(v) or 1)

def swing(a, b):
    """Rotacion minima que lleva la direccion a sobre b."""
    a, b = unit(a), unit(b)
    v, c = np.cross(a, b), float(a @ b)
    if c < -0.9999:
        return np.diag([1, -1, -1])
    k = np.array([[0,-v[2],v[1]],[v[2],0,-v[0]],[-v[1],v[0],0]])
    return np.eye(3) + k + k @ k / (1 + c)

def ik(root, target, l1, l2, pole):
    """Dos huesos: devuelve (codo o rodilla, extremo)."""
    d = target - root
    n = max(abs(l1 - l2) + 1e-3, min(np.linalg.norm(d), l1 + l2 - 1e-3))
    u = unit(d)
    a = (l1*l1 - l2*l2 + n*n) / (2*n)
    side = unit(pole - root - u * ((pole - root) @ u))
    return root + u*a + side*sqrt(max(0, l1*l1 - a*a)), root + u*n

def smooth(a, b, x):
    u = min(1, max(0, (x - a) / (b - a)))
    return u*u*(3 - 2*u)

def keys(t, *pts):
    """Curva suave por puntos (frame, valor)."""
    if t <= pts[0][0]: return pts[0][1]
    for (a, va), (b, vb) in zip(pts, pts[1:]):
        if t <= b: return va + (vb - va) * smooth(a, b, t)
    return pts[-1][1]

# ---------------------------------------------------------------- jefe
HALF = {"upperl": .50, "upperr": .50, "forel": .43, "forer": .43,
        "thighl": .28, "thighr": .28, "shinl": .25, "shinr": .25}
WAIST, NECK = V(0, .95, .03), V(0, 1.95, .05)

def retarget(frame, c):
    """Aplica los controles c sobre una pose original. Con c vacio no cambia nada."""
    pos = {n: V(*v[:3]) for n, v in zip(PARTS, frame)}
    rot = {n: qmat(v[3:]) for n, v in zip(PARTS, frame)}
    out_p, out_r = dict(pos), dict(rot)
    d = V(*c.get("hips", (0, 0, 0)))
    pitch, yaw, roll = c.get("torso", (0, 0, 0))
    R = ry(yaw) @ rx(pitch) @ rz(roll)
    # el marco del torso original: su posicion marca la cintura de cada pose
    waist = pos["torso"] + rot["torso"] @ V(0, -.48, 0)
    def carried(p): return waist + d + R @ (p - waist)

    out_p["torso"], out_r["torso"] = carried(pos["torso"]), R @ rot["torso"]
    H = ry(yaw*.5) @ rx(pitch*.3)
    out_p["hips"], out_r["hips"] = pos["hips"] + d, H @ rot["hips"]

    neck = pos["head"] + rot["head"] @ V(0, -.27, 0)
    hp, hy, hr = c.get("head", (0, 0, 0))
    HR = ry(hy) @ rx(hp) @ rz(hr)
    out_p["head"] = carried(neck) + HR @ R @ (pos["head"] - neck)
    out_r["head"] = HR @ R @ rot["head"]

    top = pos["cape"] + rot["cape"] @ V(0, .55, 0)
    C = rx(c.get("cape", 0)) @ rz(c.get("cape_side", 0))
    out_p["cape"] = carried(top) + C @ R @ (pos["cape"] - top)
    out_r["cape"] = C @ R @ rot["cape"]

    def bone(n, a, b):
        """Coloca la pieza entre las articulaciones a (arriba) y b (abajo)."""
        y = rot[n] @ V(0, 1, 0)
        S = swing(y, a - b)
        out_p[n], out_r[n] = (a + b) / 2, S @ rot[n]

    def ends(n):
        y = rot[n] @ V(0, HALF[n], 0)
        return pos[n] + y, pos[n] - y

    # piernas: la cadera sigue a la pelvis, los tobillos se quedan en el suelo
    for s in "lr":
        hip, k1 = ends("thigh" + s)
        k2, ankle = ends("shin" + s)
        knee = (k1 + k2) / 2
        hip2 = pos["hips"] + d + H @ (hip - pos["hips"])
        foot = ankle + V(*c.get("foot_" + s, (0, 0, 0)))
        l1, l2 = np.linalg.norm(knee - hip), np.linalg.norm(ankle - knee)
        knee2, foot2 = ik(hip2, foot, l1, l2, knee + d*.5 + V(0, 0, .6))
        bone("thigh" + s, hip2, knee2)
        bone("shin" + s, knee2, foot2)

    # brazo del taladro: antebrazo y taladro van juntos, el hombro los alcanza
    w = V(*c.get("drill", (0, 0, 0)))
    W = rx(c.get("drill_pitch", 0)) @ ry(c.get("drill_yaw", 0))
    grip = pos["sword"]
    for n in ("forer", "sword"):
        out_p[n] = grip + w + W @ (pos[n] - grip)
        out_r[n] = W @ rot[n]
    sh, e1 = ends("upperr")
    sh2 = carried(sh)
    elbow = out_p["forer"] + out_r["forer"] @ V(0, HALF["forer"], 0)
    mid = (sh2 + elbow) / 2
    axis = unit(sh2 - elbow)
    bone("upperr", mid + axis*HALF["upperr"], mid - axis*HALF["upperr"])

    # brazo libre: acompana al torso y, segun "grab", sujeta el otro antebrazo
    sl, el1 = ends("upperl")
    el2, hand = ends("forel")
    elbow0 = (el1 + el2) / 2
    sl2, hand2, elbow2 = carried(sl), carried(hand), carried(elbow0)
    hand2 = hand2 + V(*c.get("lhand", (0, 0, 0)))
    g = c.get("grab", 0)
    if g:
        clamp = out_p["forer"] + V(.16, -.10, -.12)
        hand2 = hand2*(1-g) + clamp*g
        elbow2 = elbow2*(1-g) + (sl2 + V(.7, -.5, .2))*g
    if g or "lhand" in c:
        l1, l2 = np.linalg.norm(elbow0 - sl), np.linalg.norm(hand - elbow0)
        elbow2, hand2 = ik(sl2, hand2, l1, l2, elbow2)
    bone("upperl", sl2, elbow2)
    bone("forel", elbow2, hand2)

    frame_out = []
    for n, old in zip(PARTS, frame):
        q = matq(out_r[n])
        if q @ np.array(old[3:]) < 0: q = -q
        frame_out.append([round(float(v), 4) for v in (*out_p[n], *q)])
    return frame_out

def contact(f):
    """Avance del choque (el mismo vaiven que UnknownQte.java)."""
    return .22 * sin(2*pi*f/40)

# cuanto ha entrado el empujon en cada tick (igual que HIT en UnknownQte.java)
HIT = [0, .6, 1, .92, .8, .62, .44, .27, .12, 0]

def tremor(f, k, n=40):
    """Temblor de esfuerzo; ciclos enteros para que el bucle cierre."""
    return .65*sin(2*pi*13*f/n + k*2.1) + .35*sin(2*pi*17*f/n + k*4.7)

def struggle(f):
    """Controles del jefe durante el forcejeo (bucle de 40)."""
    a = 2*pi*f/40
    push = sin(a)                              # >0 gana terreno, <0 le empujan
    lag = sin(a - .7)
    heave = max(0, sin(2*a + .6))
    shake = lambda k, s: s * tremor(f, k) * (1.0 + .5*max(0, -push))
    return dict(
        hips=(.07*sin(a + 1.3) + shake(1, .006), -.04 - .07*max(0, push) + .03*heave, .13*push),
        torso=(.08 + .28*push + shake(2, .04), .12 + .34*push, -.14*push + shake(3, .035)),
        head=(.05 + .16*lag - .12*max(0, push) + shake(4, .035), -.08*push + shake(5, .03),
              .16*sin(a + 2.2)),
        cape=.20 + .16*sin(a - 1.4) + .07*tremor(f, 6), cape_side=.08*sin(2*a),
        drill=(shake(7, .012), shake(8, .012), contact(f)), drill_pitch=shake(9, .008),
        grab=1.0, lhand=(0, 0, 0))

def mix(a, b, u):
    """Mezcla dos juegos de controles (lo que falta vale cero)."""
    out = {}
    for k in {*a, *b}:
        va, vb = a.get(k), b.get(k)
        va = np.zeros_like(vb, float) if va is None else np.array(va, float)
        vb = np.zeros_like(va) if vb is None else np.array(vb, float)
        out[k] = (va*(1-u) + vb*u).tolist()
    return out

def boss_clips():
    src = BASE["clips"]
    stance = src["lock"][0]
    out = {}
    out["lock"] = [retarget(stance, struggle(f)) for f in range(40)]

    # anticipacion (se encoge), explosion y frenazo en el impacto
    start = struggle(0)
    clip = []
    for f, base in enumerate(src["clash_in"]):
        coil = keys(f, (0, .35), (3, 1), (6, 0))
        lunge = keys(f, (3, 0), (7, 1), (11, 0))
        c = dict(
            hips=(0, -.11*coil + .03*lunge, -.20*coil + .12*lunge),
            torso=(.20*coil + .22*lunge, -.55*coil + .20*lunge, .08*coil),
            head=(.22*coil - .20*lunge, .30*coil, 0),
            cape=-.15*coil + .55*lunge,
            drill=(-.04*coil, .03*coil, -.22*coil), lhand=(.12*coil, .10*coil, .35*coil))
        clip.append(retarget(base, mix(c, start, smooth(7, 11, f))))
    out["clash_in"] = clip

    # golpe de tecla: el jefe encaja el empujon y vuelve a clavar los pies
    clip = []
    for f in range(10):
        k = HIT[f]
        base = struggle(0)
        hit = dict(hips=(0, -.06, -.22), torso=(-.34, -.30, .14), head=(-.45, .22, .2),
                   cape=-.3, drill=(.02*sin(f*2.5), .02*sin(f*3.3), -.22), drill_pitch=0,
                   grab=1.0, lhand=(0, 0, 0))
        clip.append(retarget(stance, mix(base, hit, k)))
    out["lock_hit"] = clip

    # parry: latigazo, traspies, se dobla sin aire y se rehace
    clip = []
    n = len(src["parried"])
    for f, base in enumerate(src["parried"]):
        whip = keys(f, (1, 0), (5, 1), (10, .7), (17, 0))
        bent = keys(f, (14, 0), (21, 1), (32, 1), (n-1, 0))
        pant = bent * sin(2*pi*(f-19)/9)
        step_l = keys(f, (8, 0), (11, 1), (14, 0))
        step_r = keys(f, (13, 0), (16, 1), (19, 0))
        c = dict(
            hips=(.08*sin(f*.45)*whip, -.13*bent, -.10*whip),
            torso=(-.42*whip + .20*bent + .07*pant, .25*whip, .22*sin(f*.55)*whip),
            head=(-.55*keys(f, (2, 0), (7, 1), (16, 0)) + .28*bent - .14*pant, .3*sin(f*.6)*whip,
                  .25*whip),
            cape=.6*keys(f, (6, 0), (13, 1), (22, -.25), (30, 0)) + .05*pant,
            foot_l=(.05*step_l, .26*step_l, -.12*step_l),
            foot_r=(-.05*step_r, .22*step_r, -.12*step_r),
            lhand=(.25*whip, .35*whip - .30*bent, .10*bent))
        # el primer frame enlaza con el forcejeo
        clip.append(retarget(base, mix(struggle(0), c, smooth(0, 3, f))))
    out["parried"] = clip

    # remate: arquea la espalda, cae con todo el peso y aprieta a tirones
    clip = []
    n = len(src["finish_down"])
    for f, base in enumerate(src["finish_down"]):
        wind = keys(f, (2, 0), (7, 1), (10, 0))
        slam = keys(f, (9, 0), (12, 1), (16, .35), (22, .2))
        grind = smooth(13, 17, f)
        pump = grind * max(0, sin(2*pi*(f-14)/11))**2
        s = lambda k, a: a * grind * tremor(f, k, 24)
        c = dict(
            hips=(s(1, .008), .05*wind - .10*slam - .07*pump, -.10*wind + .10*slam + .06*pump),
            torso=(-.38*wind + .28*slam + .20*pump + s(2, .03), -.25*wind + .15*pump, s(3, .035)),
            head=(-.25*wind + .10*slam - .18*pump + s(4, .05), s(5, .05), .18*grind*sin(f*.3)),
            cape=-.2*wind + .7*slam + .15*pump + s(6, .06),
            drill=(s(7, .015), .12*wind - .03*pump, -.06*wind),
            lhand=(0, .25*wind, -.15*wind))
        clip.append(retarget(base, mix(struggle(0), c, smooth(0, 4, f))))
    out["finish_down"] = clip
    return out

# ---------------------------------------------------------------- jugador
# Mismas cuentas que HumanoidModelMixin (pixeles del modelo, y hacia abajo)
COLS = ["rax", "ray", "lax", "lay", "rleg", "lleg", "headx", "twist", "lean", "heady", "lie", "flip", "spin", "up"]
SCALE = .9375 / 16

def body_offset(p):
    drop = 12 * (1 - (.75*max(cos(p["rleg"]), cos(p["lleg"])) + .25*min(cos(p["rleg"]), cos(p["lleg"]))))
    return drop + 12*(1 - cos(p["lean"])), -12*sin(p["lean"])

def shoulder(p, s):
    dy, dz = body_offset(p)
    return V(5*s*cos(p["twist"]), 2 + dy, -5*s*sin(p["twist"]) + dz)

def arm_dir(x, y): return ry(y) @ rx(x) @ V(0, 1, 0)

def world(v):
    """Pixeles del modelo a bloques (mirando hacia -z, pies en el origen)."""
    return V(-v[0], 24.016 - v[1], v[2]) * SCALE

def hand(p, s):
    """s = -1 derecha, +1 izquierda."""
    x, y = (p["rax"], p["ray"]) if s < 0 else (p["lax"], p["lay"])
    return world(shoulder(p, s) + arm_dir(x, y + (p["twist"] if s < 0 else 0))*9.5)

def spear(p, push):
    """La lanza pasa por la mano derecha y su punta queda en el choque."""
    tip = V(0, 1.3, -(2.1 - push))
    u = unit(tip - hand(p, -1))
    return tip - u*1.2, u

def grip_left(p, push, guess):
    """Busca el giro del brazo izquierdo para que la mano agarre el asta."""
    c, u = spear(p, push)
    def err(x, y):
        h = hand({**p, "lax": x, "lay": y}, 1)
        t = min(1.0, max(-1.15, (h - c) @ u))
        return np.linalg.norm(h - c - u*t) + .004*((x-guess[0])**2 + (y-guess[1])**2)
    x, y = guess
    step = .4
    while step > .004:
        best = min(((err(x+i*step, y+j*step), x+i*step, y+j*step)
                    for i in (-1, 0, 1) for j in (-1, 0, 1)))
        if best[1:] == (x, y): step /= 2
        x, y = best[1:]
    return x, y

def pose(**kw): return {**dict.fromkeys(COLS, 0.0), **kw}

def brace_loop(f):
    """Forcejeo del jugador: va a la contra del jefe (si el avanza, aguanta)."""
    a = 2*pi*f/40
    lose = sin(a)                       # >0 el taladro le gana terreno
    push = contact(f)
    sh = lambda k, s: s * tremor(f, k) * (1 + .8*max(0, lose))
    p = pose(
        rax=-.95 - .10*lose + sh(1, .035), ray=-.12 + sh(2, .025),
        rleg=.70 + .24*lose, lleg=-.82 - .14*lose,
        headx=.24 + .30*lose + sh(3, .08), heady=.10*sin(a + 2) + sh(4, .03),
        twist=.55 + .30*lose + sh(5, .045),
        lean=.30 - .40*lose + .07*max(0, sin(2*a)) + sh(6, .035))
    p["lax"], p["lay"] = grip_left(p, push, (-1.35, .55))
    return p, push

def blend(a, b, u): return {k: a[k]*(1-u) + b[k]*u for k in COLS}

def player_tables():
    rows_brace, pushes = [], []
    loop = [brace_loop(f) for f in range(40)]
    wind = pose(rax=.55, ray=-.25, lax=-1.5, lay=.4, rleg=.75, lleg=-.45, headx=.12, twist=.9, lean=-.18)
    for f in range(12):                      # carga atras y estocada
        if f <= 5:
            p = blend(pose(rax=-.9, lax=-.6, rleg=.3, lleg=-.3, twist=.2), wind, smooth(0, 4, f))
        else:
            p = blend(wind, loop[0][0], smooth(5, 9, f))
            p["lean"] += .28*keys(f, (6, 0), (9, 1), (11, 0))
        rows_brace.append(p)
    rows_brace += [p for p, _ in loop]

    shove = []
    start = loop[0][0]
    drive = pose(rax=-1.38, ray=-.05, rleg=.95, lleg=-.85, headx=.05, twist=.15, lean=.55)
    for f in range(10):
        k = HIT[f]
        p = blend(start, drive, k)
        p["lax"], p["lay"] = grip_left(p, -.22*k, (start["lax"], start["lay"]))
        shove.append(p)

    pierce = []
    old = BASE["player"]["PIERCE"]
    for f, r in enumerate(old):
        p = pose(**dict(zip(COLS[:8], r)))
        load = keys(f, (0, 0), (5, 1), (9, 0))
        thrust = keys(f, (7, 0), (10, 1), (18, .9), (30, .25), (44, 0))
        tired = keys(f, (16, 0), (24, 1), (36, 1), (44, .2))
        pant = tired*sin(2*pi*f/10)
        p["lean"] = -.28*load + .60*thrust + .22*tired + .06*pant
        p["headx"] += .20*tired - .10*pant - .25*thrust
        p["twist"] += .25*load
        # la lanza se arma abajo, junto a la cadera, y sale recta al pecho
        p["rax"] = keys(f, (0, -.95), (6, .45), (8, .5), (10, -1.5), (20, -1.45), (32, -.6), (44, -.5))
        p["ray"] = keys(f, (0, -.12), (6, -.25), (10, 0), (44, -.1))
        if f >= 9:
            p["lax"] = keys(f, (9, -1.3), (10, -1.25), (20, -1.15), (32, -.4), (44, -.2))
            p["lay"] = keys(f, (9, .5), (10, .55), (20, .5), (32, .1), (44, 0))
        pierce.append(blend(start, p, smooth(0, 4, f)))

    down = []
    for f, r in enumerate(BASE["player"]["DOWN"]):
        p = pose(**dict(zip(COLS[:8], r)))
        k = smooth(8, 13, f) * (1 - smooth(len(BASE["player"]["DOWN"])-6, len(BASE["player"]["DOWN"])-1, f)*.4)
        p["rax"] += k*(-.5 + .35*sin(f*1.7)); p["lax"] += k*(-.5 + .35*sin(f*2.1 + 2))
        p["ray"] += k*.2*sin(f*2.9); p["lay"] += k*.2*sin(f*2.5)
        p["rleg"] += k*.45*sin(f*.9); p["lleg"] += k*.45*sin(f*.9 + pi)
        p["heady"] = k*.5*sin(f*.7)
        down.append(p)
    # derrota: cae de espaldas, mirando al jefe, con los brazos abiertos
    supine = []
    for f in range(60):
        k = smooth(0, 9, f)
        hit = smooth(10, 13, f) * (1 - .6*smooth(40, 52, f))
        p = blend(start, pose(), smooth(0, 4, f))
        p["lie"] = k
        p["rax"] += hit*(-.25 + .2*sin(f*1.7)); p["lax"] += hit*(-.25 + .2*sin(f*2.1 + 2))
        p["rleg"] = p["rleg"]*(1-k) - hit*.55*max(0, sin(f*.9))
        p["lleg"] = p["lleg"]*(1-k) - hit*.55*max(0, sin(f*.9 + pi))
        p["headx"] = p["headx"]*(1-k) + hit*(.35 + .12*sin(f*1.3))
        p["heady"] = hit*.35*sin(f*.7)
        supine.append(p)
    return {**player_anim.build(COLS), "SUPINE": supine, "BRACE": rows_brace, "SHOVE": shove, "PIERCE": pierce, "DOWN": down}

def spear_clips(t):
    def entry(p, push):
        c, u = spear(p, push)
        q = matq(swing(V(0, 1, 0), u))
        return [[round(float(v), 4) for v in (*c, *q)]]
    brace = t["BRACE"]
    out = {}
    clip = []
    for f in range(12):
        c, u = spear(brace[f], 0)
        tip = keys(f, (0, -1.5), (5, -.55), (11, -2.1))
        h = hand(brace[f], -1)
        u = unit(V(0, 1.3, tip - .6) - h) if f < 9 else u
        c = h + u*(.45 if f < 9 else np.linalg.norm(c - h))
        clip.append([[round(float(v), 4) for v in (*c, *matq(swing(V(0, 1, 0), u)))]])
    out["spear_in"] = clip
    out["spear_lock"] = [entry(brace[12+f], contact(f)) for f in range(40)]
    out["spear_hit"] = [entry(t["SHOVE"][f], -.22*HIT[f])
                        for f in range(10)]
    old = BASE["clips"]["spear_parried"]
    clip = []
    for f, fr in enumerate(old):
        u = smooth(0, 4, f)
        a = out["spear_lock"][0][0]
        q = np.array(fr[0][3:]); qa = np.array(a[3:])
        qa = qa if qa @ q > 0 else -qa
        v = [a[i]*(1-u) + fr[0][i]*u for i in range(3)] + list(unit(qa*(1-u) + q*u))
        clip.append([[round(float(x), 4) for x in v]])
    out["spear_parried"] = clip
    # el lanzazo: la lanza sigue a la mano y se queda clavada (mismo avance que UnknownQte.drive)
    clip = []
    for f in range(len(t["PIERCE"])):
        p = t["PIERCE"][min(f+1, len(t["PIERCE"])-1)]   # el cliente va un tick por delante
        z = drive(f)
        h = hand(p, -1) + V(0, 0, z)
        boss = -4.8 - .25*min(8, max(0, f-10)) - .4*min(6, max(0, f-18))
        aim = unit(V(0, 1.35, boss + .5) - h)
        reach = keys(f, (0, .2), (7, -.15), (10, .75), (18, .75), (23, .1))
        q = swing(V(0, 1, 0), aim)
        a = out["spear_lock"][0][0]
        u = smooth(0, 5, f)
        c = V(*a[:3])*(1-u) + (h + aim*reach)*u
        qb = matq(q); qa = np.array(a[3:]); qa = qa if qa @ qb > 0 else -qa
        clip.append([[round(float(v), 4) for v in (*c, *unit(qa*(1-u) + qb*u))]])
    out["spear_pierce"] = clip
    return out

def drive(f):
    """Avance del jugador durante el lanzazo, en z desde donde aguantaba (negativo = hacia el jefe)."""
    if f <= 6: return .18*f
    if f <= 10: return 1.08 - (f-6)*(1.08 + 2.2)/4
    return -2.2 - .25*min(8, f-10)

# ---------------------------------------------------------------- salida
def write_java(t):
    def table(name):
        rows = "".join("        {" + ", ".join(f"{p[k]:.3f}f" for k in COLS) + "},\n" for p in t[name])
        return f"    static final float[][] {name} = {{\n{rows}    }};\n"
    JAVA.write_text(f'''package dev.threadbreaker;

/**
 * Poses del jugador, 20 por segundo. GENERADO por tools/qte_anim.py: no editar a mano.
 * Columnas: brazo D x/y, brazo I x/y, pierna D, pierna I, cabeza x, giro del torso,
 * inclinacion del torso, cabeza y, tumbado boca arriba (0 a 1), voltereta, giro, altura (px).
 */
public final class PlayerPose {{
    public static final int BRACE_ID = 2, PIERCE_ID = 3, SHOVE_ID = 4, SUPINE_ID = 5;
    public static final int HIT_ID = 6, LAUNCH_ID = 7, DIVE_ID = 8, GUARD_ID = 9, TACKLE_ID = 10, ATTACK_ID = 11;
    private static final int INTRO = 12, LOOP = 40;
{"".join(table(n) for n in ["BRACE", "SHOVE", "PIERCE", "DOWN", "SUPINE",
                                      "HIT", "LAUNCH", "DIVE", "GUARD", "TACKLE", "ATTACK"])}
    /** pose: 1 tumbado, 2 aguanta el choque, 3 lanzazo, 4 empujon, 5 derribado boca arriba. tick con decimales. */
    public static float[] sample(int pose, float tick) {{
        float[][] table = pose == 1 ? DOWN : pose == PIERCE_ID ? PIERCE
                : pose == SUPINE_ID ? SUPINE : BRACE;
        table = switch (pose) {{
            case HIT_ID -> HIT;
            case LAUNCH_ID -> LAUNCH;
            case DIVE_ID -> DIVE;
            case GUARD_ID -> GUARD;
            case TACKLE_ID -> TACKLE;
            case ATTACK_ID -> ATTACK;
            default -> table;
        }};
        if (pose == SHOVE_ID) {{
            if (tick < SHOVE.length) table = SHOVE;
            else tick = INTRO + (tick - SHOVE.length);   // vuelve al forcejeo
        }}
        boolean loops = table == BRACE;
        if (loops && tick >= INTRO) tick = INTRO + (tick - INTRO) % LOOP;
        int a = Math.min((int) tick, table.length - 1);
        int b = loops && a == table.length - 1 ? INTRO : Math.min(a + 1, table.length - 1);
        float u = tick - (int) tick;
        float[] out = new float[table[a].length];
        for (int i = 0; i < out.length; i++) out[i] = table[a][i] + (table[b][i] - table[a][i]) * u;
        return out;
    }}
}}
''')

def main():
    data = json.loads(ANIM.read_text())
    tables = player_tables()
    data["clips"].update(boss_clips())
    data["clips"].update(spear_clips(tables))
    ANIM.write_text(json.dumps(data, separators=(",", ":")))
    write_java(tables)

if __name__ == "__main__":
    main()
