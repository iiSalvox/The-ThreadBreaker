#!/usr/bin/env python3
"""Combo basico y golpe recibido: python3 tools/boss_anim.py"""
import json
from math import sin, pi
import numpy as np
import qte_anim as Q
from qte_anim import V, keys, smooth, retarget, qmat, matq, ry, unit

data = json.loads(Q.ANIM.read_text())
P = Q.PARTS
IDLE = data["clips"]["idle"][0]
SWORD = P.index("sword")

def rounded(a):
    return [round(float(x), 4) for x in a]

def blend(a, b, u):
    out = []
    for x, y in zip(a, b):
        x, y = np.array(x), np.array(y)
        qa, qb = x[3:], y[3:] if x[3:] @ y[3:] >= 0 else -y[3:]
        out.append(rounded([*(x[:3]*(1-u) + y[:3]*u), *unit(qa*(1-u) + qb*u)]))
    return out

def shoulder(frame, s):
    v = frame[P.index("upper" + s)]
    return V(*v[:3]) + qmat(v[3:]) @ V(0, Q.HALF["upper" + s], 0)

def arms(frame, right=None, left=None):
    """Lleva las manos a un punto (IK de dos huesos)."""
    out = [list(v) for v in frame]
    for s, goal in (("r", right), ("l", left)):
        if goal is None:
            continue
        up, fo = "upper" + s, "fore" + s
        hu, hf = Q.HALF[up], Q.HALF[fo]
        sh = shoulder(frame, s)
        side = -1 if s == "r" else 1
        e, h = Q.ik(sh, goal, 2*hu, 2*hf, sh + V(side*.8, -.6, -.6))
        for n, a, b in ((up, sh, e), (fo, e, h)):
            i = P.index(n)
            R = qmat(frame[i][3:])
            out[i] = rounded([*(a+b)/2, *matq(Q.swing(R @ V(0, 1, 0), a - b) @ R)])
    return out

def place_sword(frame, center, direction):
    out = [list(v) for v in frame]
    out[SWORD] = rounded([*center, *matq(Q.swing(V(0, 1, 0), unit(direction)))])
    return out

def root(frame, spin=0.0, lift=0.0, keep_sword=False):
    """Gira todo el cuerpo sobre si mismo y lo levanta."""
    R = ry(spin)
    out = []
    for n, v in zip(P, frame):
        if n == "sword" and keep_sword:
            out.append(list(v))
            continue
        out.append(rounded([*(R @ V(*v[:3]) + V(0, lift, 0)), *matq(R @ qmat(v[3:]))]))
    return out

def spline(table, f, field):
    """Catmull-Rom: el movimiento no se para en cada clave."""
    fr = [k["f"] for k in table]
    i = max(0, min(len(table) - 2, int(np.searchsorted(fr, f, "right")) - 1))
    p0, p1, p2, p3 = (np.array(table[max(0, min(len(table)-1, i+d))][field], float) for d in (-1, 0, 1, 2))
    u = (f - fr[i]) / (fr[i+1] - fr[i])
    m1, m2 = (p2 - p0) * .35, (p3 - p1) * .35
    if table[i].get("hold") or table[i+1].get("hold"):
        m1, m2 = m1 * 0, m2 * 0
    u2, u3 = u*u, u*u*u
    return (2*u3-3*u2+1)*p1 + (u3-2*u2+u)*m1 + (-2*u3+3*u2)*p2 + (u3-u2)*m2

REST = dict(hand=(-.85, 1.10, .25), blade=(-.25, -.35, .90), off=(.80, 1.05, .15),
            tor=(0, 0, 0), hip=(0, 0, 0), lift=0, spin=0, fl=(0, 0, 0), fr=(0, 0, 0))

def K(f, **kw):
    return {**REST, **kw, "f": f}

def choreo(table, length, tremble=()):
    clip = []
    for f in range(length):
        g = {k: spline(table, f, k) for k in REST}
        shake = sum(.045 * sin(f*4.4) * max(0, 1 - abs(f - at) / w) for at, w in tremble)
        pitch, yaw, roll = g["tor"]
        fr = retarget(IDLE, dict(torso=(pitch + shake, yaw, roll + shake), hips=tuple(g["hip"]),
                                 head=(-pitch*.45, -yaw*.6, -roll*.5),
                                 foot_l=tuple(g["fl"]), foot_r=tuple(g["fr"])))
        hand, blade = g["hand"], unit(g["blade"])
        fr = arms(fr, hand, g["off"])
        fr = place_sword(fr, hand + blade*.25, blade)
        clip.append(root(fr, float(g["spin"]), float(g["lift"])))
    for f in range(5):
        clip[f] = blend(IDLE, clip[f], f / 5)
        clip[-1-f] = blend(IDLE, clip[-1-f], f / 5)
    return inertia(clip)

def inertia(clip, stiffness=.20, damping=.60):
    """La capa llega tarde y se pasa de largo."""
    i = P.index("cape")
    local = V(0, .55, 0)
    q, vel, last = np.array(clip[0][i][3:]), np.zeros(4), None
    for fr in clip:
        v = fr[i]
        target = np.array(v[3:])
        if target @ q < 0:
            target = -target
        vel = vel*damping + (target - q)*stiffness
        q = unit(q + vel)
        R0 = qmat(v[3:])
        top = V(*v[:3]) + R0 @ local
        move = np.zeros(3) if last is None else top - last
        last = top
        # vuela hacia atras segun hacia donde mira el cuerpo
        back = R0 @ V(0, 0, 1)
        flow = Q.rx(np.clip(np.linalg.norm(move[[0, 2]])*2.5 - move[1]*1.8, -.3, 1.2))
        R = qmat(q)
        yaw = np.arctan2(R[0, 2], R[2, 2])
        R = ry(yaw) @ flow @ ry(-yaw) @ R
        fr[i] = rounded([*(top - R @ local), *matq(R)])
    return clip

# ------------------------------------------------- combo: impactos en 12, 30 y 58
def basic():
    t = [
        K(0),
        # 1: se agazapa y sale disparado con un corte ascendente
        K(7, hand=(-.55, .75, -.75), blade=(-.3, -.15, -1), off=(.55, 1.5, .8), tor=(.55, -.75, .08),
          hip=(0, -.42, -.22), fl=(.10, 0, .35), fr=(-.15, 0, -.45), hold=True),
        K(10, hand=(-.95, .85, .55), blade=(-.85, -.25, .5), off=(.9, 1.3, .2), tor=(.42, -.25, 0),
          hip=(0, -.36, .15), fl=(.10, .25, .55), fr=(-.15, 0, -.45)),
        K(12, hand=(-.20, 1.55, 1.25), blade=(.05, .25, 1), off=(1.0, 1.2, -.5), tor=(.20, .35, -.10),
          hip=(0, -.22, .30), fl=(.10, 0, .65), fr=(-.15, 0, -.45)),
        K(15, hand=(.30, 2.55, .65), blade=(.65, .75, .1), off=(1.1, 1.3, -.7), tor=(-.20, .75, -.16),
          hip=(0, -.08, .28), fl=(.10, 0, .65), fr=(-.15, .12, -.25), hold=True),
        # 2: toma impulso y gira 360 grados con la espada extendida
        K(21, hand=(.25, 1.55, .55), blade=(.9, .1, -.45), off=(.45, 1.3, .65), tor=(.28, .95, 0),
          hip=(0, -.40, .05), fl=(.25, 0, .35), fr=(-.30, 0, -.20), spin=-.45, hold=True),
        K(24, hand=(-.95, 1.45, .20), blade=(-1, .02, -.3), off=(1.1, 1.6, -.2), tor=(.15, .30, .10),
          hip=(0, -.20, .05), lift=.20, spin=1.0, fl=(.20, .20, .10), fr=(-.20, .35, -.10)),
        K(28, hand=(-1.45, 1.50, .45), blade=(-1, 0, .25), off=(1.35, 1.7, -.1), tor=(.08, -.10, .14),
          hip=(0, -.12, .05), lift=.34, spin=3.9, fl=(.25, .30, .0), fr=(-.20, .50, -.1)),
        K(31, hand=(-.90, 1.40, 1.15), blade=(-.35, -.02, 1), off=(1.2, 1.5, -.4), tor=(.20, -.45, .05),
          hip=(0, -.30, .15), lift=.05, spin=2*pi, fl=(.20, 0, .40), fr=(-.25, .05, -.25)),
        K(36, hand=(.45, .90, .80), blade=(.9, -.45, .1), off=(1.15, 1.2, -.3), tor=(.45, -.85, -.08),
          hip=(0, -.45, .15), spin=2*pi, fl=(.20, 0, .45), fr=(-.25, 0, -.35), hold=True),
        # 3: salto alto, se arquea en el aire y cae con todo
        K(43, hand=(-.35, 1.00, .30), blade=(.1, -1, -.2), off=(.55, 1.0, .5), tor=(.65, -.2, 0),
          hip=(0, -.55, -.10), spin=2*pi, fl=(.15, 0, .15), fr=(-.20, 0, -.20), hold=True),
        K(49, hand=(-.20, 3.35, -.05), blade=(.0, .65, -.75), off=(.35, 3.0, .25), tor=(-.60, .10, 0),
          hip=(0, .0, -.05), lift=2.10, spin=2*pi, fl=(.15, .85, -.20), fr=(-.20, .70, -.55)),
        K(53, hand=(-.20, 3.45, -.25), blade=(.0, .25, -1), off=(.30, 3.05, .05), tor=(-.75, .10, 0),
          hip=(0, .0, -.10), lift=2.30, spin=2*pi, fl=(.18, .95, -.35), fr=(-.22, .80, -.70), hold=True),
        K(58, hand=(-.18, .75, 1.35), blade=(.0, -.35, .95), off=(.25, .85, 1.15), tor=(.80, .0, 0),
          hip=(0, -.55, .35), spin=2*pi, fl=(.30, 0, .65), fr=(-.35, 0, -.45), hold=True),
        K(68, hand=(-.20, .68, 1.32), blade=(.0, -.40, .92), off=(.95, .80, .2), tor=(.68, .0, 0),
          hip=(0, -.52, .30), spin=2*pi, fl=(.30, 0, .65), fr=(-.35, 0, -.45), hold=True),
        K(78, hand=(-.9, 1.3, .5), blade=(-.5, -.1, .85), tor=(.15, -.15, 0), hip=(0, -.12, .1), spin=2*pi),
        K(85, spin=2*pi),
    ]
    return choreo(t, 84, tremble=((7, 3), (43, 3), (61, 6)))

# ------------------------------------------------- revenge: revienta en el 16
def hurt(side):
    clip = []
    for f in range(12):
        k = keys(f, (0, 0), (2, 1), (5, .6), (11, 0))
        clip.append(retarget(IDLE, dict(
            torso=(-.40*k, .38*side*k, .16*side*k), head=(-.55*k, .3*side*k, .25*side*k),
            hips=(0, -.10*k, -.16*k), cape=-.25*k, lhand=(.25*k, .35*k, -.25*k),
            drill=(0, .12*k, -.22*k))))
    return clip

data["clips"].update(basic=basic(), hurt_a=hurt(1), hurt_b=hurt(-1))
data["clips"].pop("dm_break", None)
Q.ANIM.write_text(json.dumps(data, separators=(",", ":")))
print({k: len(data["clips"][k]) for k in ("basic", "hurt_a", "hurt_b")})
