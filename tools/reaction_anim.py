#!/usr/bin/env python3
"""Clips de quad, esquiva, bloqueo, lanzamiento, revenge y desperation: python3 tools/reaction_anim.py"""
import json
from math import sin, pi
import numpy as np
import qte_anim as Q
from qte_anim import V, keys, smooth, mix, retarget, qmat, matq, ry, unit

data = json.loads(Q.ANIM.read_text())
P = Q.PARTS
IDLE = data["clips"]["idle"][0]

def blend(a, b, u):
    out = []
    for x, y in zip(a, b):
        x, y = np.array(x), np.array(y)
        qa, qb = x[3:], y[3:] if x[3:] @ y[3:] >= 0 else -y[3:]
        v = [*(x[:3]*(1-u) + y[:3]*u), *unit(qa*(1-u) + qb*u)]
        out.append([round(float(n), 4) for n in v])
    return out

def shoulder(frame, s):
    v = frame[P.index("upper" + s)]
    return V(*v[:3]) + qmat(v[3:]) @ V(0, Q.HALF["upper" + s], 0)

def rigid(frame, R, pivot, lift=(0, 0, 0)):
    """Gira el cuerpo entero (espada incluida) alrededor de pivot."""
    out = []
    for v in frame:
        p = pivot + R @ (V(*v[:3]) - pivot) + V(*lift)
        out.append([round(float(x), 4) for x in (*p, *matq(R @ qmat(v[3:])))])
    return out

def armed(hand, blade, pitch=0, yaw=0, low=0, fwd=0, left=None):
    """Pose con la mano de la espada en hand y la hoja apuntando a blade."""
    blade = unit(V(*blade))
    fr = retarget(IDLE, dict(torso=(pitch, yaw, 0), hips=(0, low, fwd), head=(-pitch*.3, -yaw*.5, 0),
                             cape=max(0, pitch)*2.0, lhand=(.15*abs(yaw), .25*abs(yaw), -.3*yaw)))
    hand = V(*hand)
    fr = arms(fr, hand - shoulder(fr, "r"), (0, 0, 0) if left is None else V(*left) - shoulder(fr, "l"), 1)
    fr[P.index("sword")] = [round(float(x), 4) for x in (*(hand + blade*.25), *matq(Q.swing(V(0, 1, 0), blade)))]
    return fr

# +x es la izquierda del jefe, -x la derecha
# (frame, mano, hoja, torso pitch, torso yaw, pelvis baja, avanza)
QUAD = [
    (0,  (-.80, 1.10, .20),  (-.20, -.30, .90),  0,    0,    0,    0),
    (7,  (.15, 1.05, .70),   (.80, -.50, .35),   .22,  .50,  -.14, -.04),
    (10, (-.30, 1.55, 1.05), (.05, .15, 1.0),    .06,  .00,  -.08, .10),
    (13, (-.95, 2.20, .35),  (-.55, .80, .15),   -.14, -.50, -.02, .08),
    (16, (-.95, 2.25, .30),  (-.50, .85, .10),   -.16, -.55, -.02, .06),
    (19, (-.30, 1.50, 1.15), (.05, -.10, 1.0),   .12,  .00,  -.10, .12),
    (22, (.30, .95, .80),    (.75, -.55, .35),   .28,  .48,  -.18, .12),
    (26, (.30, 1.40, .50),   (1.0, .00, .00),    .06,  .60,  -.16, .02),
    (31, (-.55, 1.45, 1.00), (-.45, .00, .90),   .05,  -.10, -.12, .06),
    (36, (-1.15, 1.40, .45), (-1.0, .00, .10),   .06,  -.45, -.14, .04),
    (40, (.20, 2.30, .10),   (.60, .75, -.30),   .10,  .35,  -.30, -.04),
    (50, (-.20, 1.40, 1.10), (-.35, -.35, .87),  .30,  -.10, -.05, .12),
    (54, (-.45, .95, 1.00),  (-.45, -.65, .60),  .42,  -.25, -.30, .14),
    (59, (-.45, .95, 1.00),  (-.45, -.65, .60),  .34,  -.22, -.26, .12),
    (71, (-.80, 1.10, .20),  (-.20, -.30, .90),  0,    0,    0,    0),
]

def quad():
    """Diagonal hacia arriba, diagonal hacia abajo, giro de izquierda a derecha y voltereta."""
    clip = []
    for f in range(72):
        for k0, k1 in zip(QUAD, QUAD[1:]):
            if k0[0] <= f <= k1[0]:
                break
        u = (f - k0[0]) / (k1[0] - k0[0])
        u = u*u*(3 - 2*u) if k0[0] in (0, 13, 36, 59) else u      # los golpes van seguidos
        hand, blade = (V(*k0[i])*(1-u) + V(*k1[i])*u for i in (1, 2))
        fr = armed(hand, blade, *(k0[i]*(1-u) + k1[i]*u for i in (3, 4, 5, 6)))
        if 24 <= f <= 37:                       # giro completo
            fr = rigid(fr, ry(-2*pi*smooth(24, 37, f)), V(0, 0, 0))
        if 40 <= f <= 55:                       # voltereta hacia delante
            u = (f - 40) / 15
            a = 2*pi*(.3*u + .7*smooth(0, 1, u))
            fr = rigid(fr, Q.rx(a), V(0, 1.35, 0), (0, 1.5*sin(pi*u), 0))
        clip.append(fr)
    for f in range(1, 7):
        clip[-7 + f] = blend(clip[-7 + f], IDLE, smooth(0, 6, f))
        clip[f - 1] = blend(IDLE, clip[f - 1], smooth(0, 6, f))
    return clip

def revenge():
    """Aura (0-12), guardia con los brazos cruzados (12-26), carga (26-40), explosion (40) y vuelta."""
    guard = armed((.20, 1.60, .55), (.45, .90, .05), .30, 0, -.18, 0, left=(-.25, 1.55, .65))
    wide = armed((-1.75, 1.90, .15), (-.75, .65, .05), -.34, 0, -.04, 0, left=(1.75, 1.90, .15))
    low = armed((-.80, 1.10, .25), (-.20, -.30, .90), .16, 0, -.16, 0)
    clip = []
    for f in range(64):
        if f <= 12:
            fr = blend(IDLE, low, smooth(0, 12, f))
        elif f <= 26:
            fr = blend(low, guard, smooth(12, 21, f))
        elif f <= 39:                            # el torso empuja hacia fuera
            fr = blend(guard, wide, .45*smooth(26, 39, f))
        elif f <= 50:
            fr = blend(blend(guard, wide, .45), wide, smooth(39, 42, f))
        else:
            fr = blend(wide, IDLE, smooth(50, 63, f))
        if 26 <= f < 40:                         # inestable
            shake = .035*sin(f*2.9)*smooth(26, 39, f)
            fr = [[round(v[0] + shake, 4), *v[1:]] for v in fr]
        clip.append(fr)
    return clip

def shock():
    """Clava la espada (0-8), cruza los brazos en X sobre el pecho, aguanta temblando y los abre (28)."""
    def limb(fr, s_, hand, elbow):      # brazo con la mano en hand y el codo hacia elbow
        up, fo = "upper" + s_, "fore" + s_
        hu, hf = Q.HALF[up], Q.HALF[fo]
        sh = shoulder(fr, s_)
        e, h = Q.ik(sh, V(*hand), 2*hu, 2*hf, V(*elbow))
        for n, a, b in ((up, sh, e), (fo, e, h)):
            R = Q.swing(qmat(fr[P.index(n)][3:]) @ V(0, 1, 0), a - b) @ qmat(fr[P.index(n)][3:])
            fr[P.index(n)] = [round(float(x), 4) for x in (*(a+b)/2, *matq(R))]
    def body(hands, elbows, pitch, low):
        fr = [list(v) for v in retarget(IDLE, dict(torso=(pitch, 0, 0), hips=(0, low, 0), head=(-pitch*.3, 0, 0),
                                                   cape=max(0, pitch)*2.0))]
        for s_, hand, elbow in zip("rl", hands, elbows):
            limb(fr, s_, hand, elbow)
        return fr
    def planted(fr):    # la espada queda clavada a su derecha, punta abajo
        out = [list(v) for v in fr]
        blade = V(0, -1, 0)
        out[P.index("sword")] = [round(float(x), 4) for x in
                                 (*(V(-1.75, 2.05, .10) + blade*.25), *matq(Q.swing(V(0, 1, 0), blade)))]
        return out
    def cross(k):       # k = cuanto se encoge
        y, d = 2.28 - .12*k, .10*k
        return planted(body(((.80, y, .95), (-.80, y - .04, 1.12)),
                            ((-1.05, 1.12 - d, .70), (1.05, 1.12 - d, .85)), .04 + .12*k, -.08 - .12*k))
    wide = planted(body(((-1.75, 1.90, .15), (1.75, 1.90, .15)), ((-.95, 1.55, -.3), (.95, 1.55, -.3)), -.30, -.04))
    clip = []
    for f in range(52):
        if f <= 10:
            fr = blend(IDLE, cross(0), smooth(0, 10, f))
        elif f <= 27:
            fr = cross(smooth(10, 27, f))
            shake = .03*sin(f*2.9)*smooth(10, 27, f)
            fr = [[round(v[0] + shake, 4), *v[1:]] if i != P.index("sword") else v for i, v in enumerate(fr)]
        elif f <= 30:
            fr = blend(cross(1), wide, smooth(27, 30, f))
        elif f <= 40:
            fr = wide
        else:
            fr = blend(wide, IDLE, smooth(40, 51, f))
        clip.append(fr)
    return clip

def evade():
    clip = []
    for f in range(14):
        k = keys(f, (0, 0), (3, 1), (8, .8), (13, 0))
        clip.append(retarget(IDLE, dict(torso=(.28*k, 0, .22*k), head=(-.1*k, 0, -.15*k),
                                        hips=(0, -.24*k, -.1*k), cape=.7*k)))
    return clip

def block():
    up = armed((-.15, 1.70, .75), (.60, .80, .05), .12, .15, -.14, 0)
    return [blend(IDLE, up, keys(f, (0, 0), (2, 1), (10, 1), (15, 0))) for f in range(16)]

def throw():
    back = armed((-.95, 2.35, -.40), (-.10, .30, -.95), -.24, -.55, -.08, -.08)
    out = armed((-.30, 1.55, 1.20), (.00, -.10, 1.0), .26, .35, -.16, .14)
    clip = []
    for f in range(22):
        if f <= 6:
            clip.append(blend(IDLE, back, smooth(0, 6, f)))
        elif f <= 10:
            clip.append(blend(back, out, smooth(6, 10, f)))
        else:
            clip.append(blend(out, IDLE, smooth(15, 21, f)))
    return clip

def arms(frame, right, left, weight):
    """Lleva las manos a puntos relativos a cada hombro (0 = pose original)."""
    pos = {n: V(*v[:3]) for n, v in zip(P, frame)}
    rot = {n: qmat(v[3:]) for n, v in zip(P, frame)}
    out = {n: list(v) for n, v in zip(P, frame)}
    for s, target in (("r", right), ("l", left)):
        if not any(target):
            continue
        up, fo = "upper" + s, "fore" + s
        hu, hf = Q.HALF[up], Q.HALF[fo]
        sh = pos[up] + rot[up] @ V(0, hu, 0)
        elbow = pos[up] - rot[up] @ V(0, hu, 0)
        hand = pos[fo] - rot[fo] @ V(0, hf, 0)
        goal = hand*(1-weight) + (sh + V(*target))*weight
        pole = elbow*(1-weight) + (sh + V(0, -.6, -.5))*weight
        e2, h2 = Q.ik(sh, goal, 2*hu, 2*hf, pole)
        for n, a, b in ((up, sh, e2), (fo, e2, h2)):
            R = Q.swing(rot[n] @ V(0, 1, 0), a - b) @ rot[n]
            out[n] = [round(float(x), 4) for x in (*(a+b)/2, *matq(R))]
    return [out[n] for n in P]

def sword(frame, pos, spin, tilt=0, weight=1):
    """La espada suelta: hoja hacia arriba, girando."""
    i = P.index("sword")
    hand = [list(v) for v in frame]
    free = [round(float(x), 4) for x in (*pos, *matq(ry(spin) @ Q.rz(tilt)))]
    hand[i] = blend([hand[i]], [free], weight)[0]
    return hand

def desperation():
    open_r, open_l = (-1.80, .10, 0), (1.80, .10, 0)
    loop = []
    for f in range(40):
        a = 2*pi*f/40
        fr = retarget(IDLE, dict(torso=(-.14 + .03*sin(a), 0, 0), head=(-.30 + .04*sin(a - .8), 0, 0),
                                 hips=(0, .02*sin(a), 0), cape=.55 + .15*sin(a - 1.2) + .04*sin(5*a)))
        fr = arms(fr, (open_r[0], open_r[1] + .06*sin(a), 0), (open_l[0], open_l[1] + .06*sin(a), 0), 1)
        loop.append(sword(fr, (0, 5.2 + .2*sin(a), 0), a))
    intro = []
    for f in range(30):                # lanza la espada sin mirarla y abre los brazos
        dip = keys(f, (0, 0), (6, 1), (10, 0))
        toss = keys(f, (6, 0), (10, 1), (17, 0))
        fr = retarget(IDLE, dict(torso=(.10*dip - .06*toss, .20*dip - .12*toss, 0),
                                 hips=(0, -.08*dip, 0), cape=.3*toss))
        base = arms(fr, (-.35, -1.3 + 2.4*toss, .5 + .3*toss), (.3, -1.5, .1), max(dip, toss))
        out = arms(base, open_r, open_l, smooth(15, 27, f))
        if f > 9:                      # la espada ya vuela
            u = (f - 9) / 20
            start = V(*intro[9][P.index("sword")][:3])
            end = V(0, 5.2, 0)
            where = start + (end - start) * (1 - (1 - min(1, u))**2)
            out = sword(out, where, u*4*pi, 2*pi*min(1, u))
        intro.append(out)
    for f in range(22, 30):
        intro[f] = blend(intro[f], loop[0], smooth(21, 29, f))
    out = [blend(loop[0], IDLE, smooth(0, 17, f)) for f in range(18)]
    return intro, loop, out

intro, loop, outro = desperation()
data["clips"].update(quad=quad(), evade=evade(), block=block(), throw=throw(), revenge=revenge(), shock=shock(),
                     dm_in=intro, dm_loop=loop, dm_out=outro)
Q.ANIM.write_text(json.dumps(data, separators=(",", ":")))
print({k: len(data["clips"][k]) for k in ("quad", "evade", "block", "throw", "revenge", "shock", "dm_in", "dm_loop", "dm_out")})
