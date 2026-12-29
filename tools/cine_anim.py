#!/usr/bin/env python3
"""Cinematica del rush, vista de perfil: python3 tools/cine_anim.py

Escribe unknown_cinematic.json. La escena se disena en "tiempo de accion" y despues se
insertan pausas de impacto. Coordenadas: +z delante del jefe, +y arriba; la camara esta en -x.
"""
import json, sys
from math import sin, cos, pi, atan2, degrees
from pathlib import Path
import numpy as np

sys.dont_write_bytecode = True
import qte_anim as Q
from qte_anim import V, keys, retarget, qmat, matq, unit

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "src/main/resources/data/threadbreaker/unknown_cinematic.json"
anim = json.loads(Q.ANIM.read_text())
P = Q.PARTS
IDLE = anim["clips"]["idle"][0]

# las funciones de pose de boss_anim, sin ejecutar su parte de escritura
src = (ROOT / "tools/boss_anim.py").read_text()
rig = {}
exec(src[:src.index("# ------------------------------------------------- combo")], rig)
spline, arms, place_sword, root, inertia = (rig[n] for n in
        ("spline", "arms", "place_sword", "root", "inertia"))
rounded = rig["rounded"]

END = 272   # duracion en tiempo de accion

# ---------------------------------------------------------------- jefe
REST = dict(rig["REST"], at=(0, 0, 0))      # at = donde esta el jefe en la escena

def K(f, **kw):
    return {**REST, **kw, "f": f}

def slash(f, z, kind, y=0.0):
    """Tres claves de un tajo que impacta en el fotograma f: carga, golpe y remate."""
    wind, hit, out = {
        "down": (dict(hand=(-.45, 2.9, .0), blade=(-.1, .7, -.7), tor=(-.30, -.35, 0)),
                 dict(hand=(-.20, 1.7, 1.30), blade=(0, .05, 1), tor=(.30, .15, 0)),
                 dict(hand=(.25, .75, 1.05), blade=(.35, -.75, .55), tor=(.62, .55, .10))),
        "up":   (dict(hand=(-.60, .65, -.55), blade=(-.3, -.55, -.8), tor=(.52, -.70, .08)),
                 dict(hand=(-.25, 1.55, 1.30), blade=(0, .25, 1), tor=(.18, .10, -.05)),
                 dict(hand=(.15, 2.75, .45), blade=(.4, .85, -.3), tor=(-.30, .60, -.12))),
        "side": (dict(hand=(-1.35, 1.55, -.25), blade=(-.95, .05, -.3), tor=(.15, -.95, .05)),
                 dict(hand=(-.45, 1.45, 1.35), blade=(-.15, 0, 1), tor=(.22, .0, 0)),
                 dict(hand=(.55, 1.35, .75), blade=(1, -.05, .1), tor=(.18, .90, -.08))),
    }[kind]
    body = dict(hip=(0, -.30, .15), fl=(.12, 0, .55), fr=(-.15, 0, -.45), off=(1.0, 1.3, -.4))
    air = dict(hip=(0, -.10, .05), fl=(.15, .75, -.15), fr=(-.20, .45, -.55), off=(1.2, 1.5, -.2))
    base = air if y > 1 else body
    return [K(f-5, **{**base, **wind}, at=(0, y, z - .35), hold=True),
            K(f, **{**base, **hit}, at=(0, y, z)),
            K(f+2, **{**base, **out}, at=(0, y, z + .10), hold=True)]

CROUCH = dict(hand=(-.55, .75, -.75), blade=(-.3, -.15, -1), off=(.55, 1.5, .8), tor=(.55, -.75, .08),
              hip=(0, -.50, -.20), fl=(.10, 0, .40), fr=(-.15, 0, -.50))

boss = [
    K(0, at=(0, 0, -3.0), tor=(-.05, 0, 0)),
    K(10, **CROUCH, at=(0, 0, -3.0), hold=True),
    K(15, **CROUCH, at=(0, 0, -3.0), hold=True),
    *slash(22, 1.0, "up"),
    *slash(32, 1.7, "side"),
    *slash(42, 2.4, "down"),
    K(47, **{**CROUCH, "hip": (0, -.62, 0)}, at=(0, 0, 2.6), hold=True),
    # 4: gancho que lo manda arriba
    K(52, hand=(-.20, 2.15, 1.25), blade=(0, .75, .65), off=(1.1, 1.2, -.6), tor=(-.15, .2, 0),
      hip=(0, -.05, .25), fl=(.10, .1, .5), fr=(-.15, .3, -.3), at=(0, 0, 3.6)),
    K(57, hand=(.05, 3.0, .15), blade=(.2, .8, -.55), off=(1.2, 1.6, -.5), tor=(-.45, .5, 0),
      hip=(0, .0, .1), lift=.0, at=(0, .5, 3.7), hold=True),
    # salta detras de el
    K(63, **{**CROUCH, "hip": (0, -.60, 0)}, at=(0, 0, 3.6), hold=True),
    *slash(73, 3.9, "up", 2.9),
    *slash(81, 4.3, "side", 3.2),
    *slash(89, 4.7, "down", 3.4),
    *slash(97, 5.0, "up", 3.6),
    # 8: voltereta por encima y espadazo hacia abajo
    K(104, hand=(-.20, 3.35, -.10), blade=(0, .5, -.85), off=(.35, 3.0, .2), tor=(-.70, .1, 0),
      hip=(0, 0, -.05), fl=(.15, .9, -.25), fr=(-.2, .75, -.6), at=(0, 4.5, 4.9), hold=True),
    K(110, hand=(-.18, .95, 1.35), blade=(0, -.55, .85), off=(.25, 1.0, 1.15), tor=(.85, 0, 0),
      hip=(0, -.2, .3), fl=(.2, .5, .1), fr=(-.25, .7, -.4), at=(0, 2.4, 5.0)),
    K(115, hand=(-.20, .68, 1.32), blade=(0, -.45, .9), off=(.95, .80, .2), tor=(.72, 0, 0),
      hip=(0, -.58, .30), fl=(.30, 0, .65), fr=(-.35, 0, -.45), at=(0, 0, 4.6), hold=True),
    K(126, hand=(-.20, .68, 1.32), blade=(0, -.45, .9), off=(.95, .80, .2), tor=(.68, 0, 0),
      hip=(0, -.55, .30), fl=(.30, 0, .65), fr=(-.35, 0, -.45), at=(0, 0, 4.6), hold=True),
    # lo levanta del suelo
    *slash(134, 5.0, "up"),
]
# rafaga: ocho tajos cada vez mas seguidos
FLURRY = [144, 150, 156, 161, 166, 170, 174, 178]
for i, f in enumerate(FLURRY):
    z = 5.2 + .12*i
    kind = ("side", "down", "up")[i % 3]
    k = slash(f, z, kind)
    boss += [{**k[0], "f": f-2}, k[1]]
boss += [
    # salto atras y carga del remate
    K(188, hand=(-.9, 2.0, -.3), blade=(-.4, .6, -.7), off=(.9, 1.8, .3), tor=(-.2, -.4, 0),
      hip=(0, -.1, -.2), fl=(.1, .6, -.1), fr=(-.15, .5, -.5), at=(0, 1.1, 3.0)),
    K(195, **{**CROUCH, "hip": (0, -.62, -.25), "tor": (.62, -.95, .10)}, at=(0, 0, 1.6), hold=True),
    K(212, **{**CROUCH, "hip": (0, -.66, -.25), "tor": (.66, -1.0, .12)}, at=(0, 0, 1.5), hold=True),
    # atraviesa
    K(216, hand=(-.35, 1.45, 1.40), blade=(-.1, 0, 1), off=(1.2, 1.4, -.8), tor=(.45, .1, 0),
      hip=(0, -.45, .35), fl=(.15, 0, .75), fr=(-.2, .2, -.6), at=(0, 0, 6.0)),
    K(220, hand=(.75, 1.15, -.25), blade=(.75, -.3, -.6), off=(1.0, 1.2, .4), tor=(.42, .95, -.1),
      hip=(0, -.48, .2), fl=(.2, 0, .55), fr=(-.3, 0, -.5), at=(0, 0, 7.8), hold=True),
    K(234, hand=(.75, 1.10, -.30), blade=(.75, -.35, -.6), off=(1.0, 1.15, .4), tor=(.36, .9, -.08),
      hip=(0, -.42, .2), fl=(.2, 0, .55), fr=(-.3, 0, -.5), at=(0, 0, 7.8), hold=True),
    K(245, hand=(-.95, 1.05, .1), blade=(-.2, -.95, .2), at=(0, 0, 7.8), tor=(-.05, 0, 0)),
    K(END, at=(0, 0, 7.8)),
]

# ---------------------------------------------------------------- el jugador
# (fotograma, z, altura de los pies, inclinacion: + cae de espaldas)
dummy = [
    (0, 2.5, 0, 0), (21, 2.5, 0, 0), (26, 3.1, 0, .45), (31, 3.1, 0, .10), (36, 3.8, 0, -.35),
    (41, 3.8, 0, .05), (46, 4.5, 0, .50), (50, 4.6, 0, -.15),
    (52, 4.7, .2, .2), (57, 4.9, 2.2, 1.1), (63, 5.0, 3.1, 1.5),
    (73, 5.2, 3.0, .9), (77, 5.6, 3.4, 1.9), (81, 5.6, 3.3, 1.2), (85, 6.0, 3.5, -.3),
    (89, 6.0, 3.5, .6), (93, 6.2, 3.8, 2.3), (97, 6.2, 3.7, 1.4), (103, 6.3, 4.1, .5),
    (110, 6.3, 3.0, 1.57), (115, 6.4, -.6, 1.57), (119, 6.5, .25, 1.45), (123, 6.6, -.6, 1.57),
    (129, 6.5, -.6, 1.57), (134, 6.3, -.4, 1.2), (139, 6.2, .9, .25),
]
for i, f in enumerate(FLURRY):
    z = 6.3 + .12*i
    dummy += [(f-1, z, .55 + .05*i, (-.2 if i % 2 else .2)), (f+1, z + .15, .65 + .05*i, (.55 if i % 2 else -.45))]
dummy += [
    (186, 7.1, .9, .15), (213, 7.1, .9, .15), (217, 7.1, .95, -.25), (232, 7.1, .95, -.25),
    (236, 7.8, 1.7, 1.2), (241, 9.0, .9, 2.0), (245, 9.8, -.6, 1.57), (END, 9.8, -.6, 1.57),
]

# ---------------------------------------------------------------- golpes: (fotograma, fuerza, pausa)
HITS = [(22, 1.2, 2), (32, 1.2, 2), (42, 1.6, 3), (52, 2.2, 5), (73, 1.3, 2), (81, 1.3, 2),
        (89, 1.5, 2), (97, 1.7, 3), (110, 2.6, 6), (115, 2.4, 3), (134, 1.6, 3),
        *[(f, .9, 1) for f in FLURRY[:-1]], (FLURRY[-1], 1.8, 5),
        (216, 3.0, 14), (232, 3.6, 3), (245, 2.0, 0)]
FINAL = 232         # aqui estalla el corte, un instante despues de atravesarle
CHARGE = (195, 232)

def pose_at(f):
    g = {k: spline(boss, f, k) for k in REST}
    fr = retarget(IDLE, dict(torso=tuple(g["tor"]), hips=tuple(g["hip"]),
                             head=(-g["tor"][0]*.45, -g["tor"][1]*.6, -g["tor"][2]*.5),
                             foot_l=tuple(g["fl"]), foot_r=tuple(g["fr"])))
    blade = unit(g["blade"])
    fr = arms(fr, g["hand"], g["off"])
    fr = place_sword(fr, g["hand"] + blade*.25, blade)
    fr = root(fr, float(g["spin"]), float(g["lift"]))
    return [rounded([*(V(*v[:3]) + g["at"]), *v[3:]]) for v in fr], np.array(g["at"], float)

def victim_at(f):
    fr = [d[0] for d in dummy]
    i = max(0, min(len(dummy) - 2, int(np.searchsorted(fr, f, "right")) - 1))
    a, b = dummy[i], dummy[i+1]
    u = min(1, max(0, (f - a[0]) / (b[0] - a[0])))
    e = 1 - (1-u)**2                       # sale disparado y frena
    if b[2] < a[2]:
        e = u*u                            # cae acelerando
    return tuple(a[k] + (b[k] - a[k]) * (e if k < 3 else u) for k in (1, 2, 3))

# tiempo real -> tiempo de accion, con las pausas
timeline = []
holds = {h[0]: h[2] for h in HITS}
for f in range(END):
    timeline += [f] * (1 + holds.get(f, 0))
real = {f: timeline.index(f) for f in set(timeline)}

def back(f):
    """El jefe se queda un paso mas atras durante los golpes: asi no tapa al jugador."""
    return .45*Q.smooth(16, 22, f)*(1 - Q.smooth(182, 195, f))

_pose_at = pose_at
def pose_at(f):
    fr, at = _pose_at(f)
    d = back(f)
    return [rounded([v[0], v[1], v[2] - d, *v[3:]]) for v in fr], at - (0, 0, d)

poses = [pose_at(f) for f in range(END)]
clip = [p[0] for p in poses]
clip = inertia(clip)

frames, victims = [], []
for f in timeline:
    z, h, pitch = victim_at(f)
    victims.append((z, h, pitch))
    torso = rounded([0, h + .75 + .375*cos(pitch), z + .375*sin(pitch), sin(pitch/2), 0, 0, cos(pitch/2)])
    frames.append(clip[f] + [torso])

# puntos de impacto: donde esta el pecho del jugador
hits = []
for f, size, _ in HITS:
    z, h, pitch = victim_at(f)
    hits.append([real[f], 0.0, round(max(.2, h + 1.15*max(.15, cos(pitch))), 3), round(z - .15, 3), size])

charge = []
for f in range(*CHARGE):
    t = real[f]
    z, h, _ = victim_at(f)
    u = min(1, (f - CHARGE[0]) / 17)
    at = pose_at(f)[1]
    if f < 213:      # crece en la hoja
        sw = clip[f][P.index("sword")]
        tip = V(*sw[:3]) + qmat(sw[3:]) @ V(0, 1.0, 0)
        charge.append([t, *[round(float(x), 3) for x in tip], round(.15 + 1.1*u, 3)])
    else:            # y se queda clavado en el
        charge.append([t, 0.0, round(h + 1.1, 3), round(z, 3), 1.3])

# estela: la punta de la hoja cuando va rapida
def tip_of(f):
    sw = clip[f][P.index("sword")]
    R = qmat(sw[3:])
    return V(*sw[:3]) + R @ V(0, 1.45, 0), V(*sw[:3]) + R @ V(0, .55, 0)

trail = []
for f in range(1, END):
    (a, m), (b, n) = tip_of(f-1), tip_of(f)
    if np.linalg.norm((b - a) - (pose_at(f)[1] - pose_at(f-1)[1])) < .75:
        continue
    for j in range(1, 9):
        u = j/8
        for x, y in ((a, b), (m*.4 + a*.6, n*.4 + b*.6)):
            trail.append([real[f], *[round(float(c), 2) for c in x*(1-u) + y*u], 1 if f >= 190 else 0])

# ---------------------------------------------------------------- camara: de perfil
# (fotograma de accion, x, y, z, yaw, pitch) para los planos cortos
def look(eye, target):
    d = V(*target) - V(*eye)
    return [*[round(float(c), 3) for c in eye],
            round(degrees(atan2(-d[0], d[2])), 2), round(degrees(atan2(-d[1], np.hypot(d[0], d[2]))), 2)]

camera, smooth_c, smooth_d = [], None, None
shake, hit_at = 0.0, {real[f]: s for f, s, _ in HITS}
previous_shot = None
for t, f in enumerate(timeline):
    z, h, pitch = victims[t]
    at = poses[f][1]
    boss_c = V(0, at[1] + 1.4, at[2])
    man_c = V(0, max(.4, h + 1.0), z)
    mid = (boss_c + man_c) / 2
    spread = max(abs(boss_c[2] - man_c[2]), 1.7*abs(boss_c[1] - man_c[1]))
    dist = min(7.4, max(4.3, 2.7 + .68*spread))
    if f < 16:                          # plano de entrada: el jefe
        shot = "intro"
        u = f/16
        c = look((-3.4 + .6*u, 1.0 + .3*u, at[2] + 2.6 - .6*u), (0, 1.55, at[2]))
    elif 195 <= f < 213:                # carga: contrapicado corto
        shot = "charge"
        u = (f - 195)/18
        c = look((-3.2 + .5*u, .55 + .25*u, at[2] + 2.9 - .7*u), (0, 1.5, at[2] + .2))
    else:
        shot = "side"
        want_c, want_d = mid, dist
        if f >= 213:                    # el pase final: plano abierto y quieto
            want_c, want_d = V(0, 1.3, 5.8), 6.6
        if smooth_c is None or previous_shot != "side":
            smooth_c, smooth_d = want_c.copy(), want_d
        smooth_c = smooth_c + (want_c - smooth_c)*.28
        smooth_d += (want_d - smooth_d)*.18
        c = look((-smooth_d, smooth_c[1] + .35, smooth_c[2]), (0, smooth_c[1], smooth_c[2]))
    cut = int(shot != previous_shot)
    previous_shot = shot
    if t in hit_at:
        shake = hit_at[t]
    if shake > .08:
        c[1] = round(c[1] + .085*shake*(1 if t % 2 else -1), 3)
        c[2] = round(c[2] + .05*shake*sin(t*2.3), 3)
        shake *= .68
    camera.append([*c, cut])

# ---------------------------------------------------------------- sonidos: (tick, sonido, tono)
# mismo orden que SOUNDS en UnknownRush.java
NAMES = ["rush.draw", "rush.dash", "rush.slash", "rush.heavy", "rush.unsheathe"]
sounds = [[real[6], "rush.draw", 1.0], [real[16], "rush.dash", 1.1], [real[58], "rush.dash", 1.3],
          [real[99], "rush.dash", .85], [real[182], "rush.dash", .9],
          # el remate purpura: desenvainado, con el brillo justo al atravesarle
          [real[216] - 9, "rush.unsheathe", 1.0]]
blow = 0
for f, size, _ in HITS:
    if f >= CHARGE[0]:
        continue
    pitch = 1.0 + .035*FLURRY.index(f) if f in FLURRY else (.95, 1.05, 1.12)[blow % 3]
    heavy = size >= 1.6
    # el tajo grabado revienta a los 4 ticks (5 si va mas grave)
    sounds.append([real[f] - (5 if heavy else 4), "rush.heavy" if heavy else "rush.slash",
                   1.0 if heavy else round(pitch, 2)])
    blow += 1
sounds = [[max(0, t), NAMES.index(n), p] for t, n, p in sounds]

last = timeline[-1]
data = dict(parts=P + ["dummy_torso"], frames=frames, camera=camera, hits=hits, charge=charge,
            trail=trail, finalHit=real[FINAL], sounds=sounds,
            bossEnd=[0.0, 0.0, round(float(poses[last][1][2]), 3)],
            victimEnd=[0.0, 0.0, round(float(victim_at(last)[0]), 3)])
OUT.write_text(json.dumps(data, separators=(",", ":")))
print("sonidos", len(sounds))
print("ticks", len(frames), "golpes", len(hits), "estela", len(trail), "final", data["finalHit"],
      data["bossEnd"], data["victimEnd"])
