"""Animaciones del jugador. qte_anim.py las escribe en PlayerPose.java.

Columnas extra: flip (voltereta, + hacia delante), spin (giro sobre si mismo), up (pixeles).
"""
from math import sin, pi

def table(cols, length, *ks):
    """ks: (frame, {columna: valor}); lo que no se nombra vale 0. Suavizado entre claves."""
    rows = []
    for f in range(length):
        a, b = ks[0], ks[-1]
        for x, y in zip(ks, ks[1:]):
            if x[0] <= f <= y[0]:
                a, b = x, y
                break
        u = min(1, max(0, (f - a[0]) / max(1, b[0] - a[0])))
        u = u*u*(3 - 2*u)
        rows.append({c: a[1].get(c, 0)*(1-u) + b[1].get(c, 0)*u for c in cols})
    return rows

def build(cols):
    T = lambda n, *ks: table(cols, n, *ks)
    ready = dict(rax=-.5, lax=-.3, rleg=.25, lleg=-.3, lean=.12)
    out = {}
    out["HIT"] = T(12, (0, {}), (2, dict(rax=.7, lax=.9, ray=.5, lay=-.5, headx=-.6, twist=-.5, lean=-.45,
                                          rleg=.55, lleg=-.2, up=1)),
                   (6, dict(rax=.3, lax=.4, headx=-.2, lean=-.2, rleg=.35)), (11, {}))
    # sale volando con voltereta, cae de espaldas, rueda y se levanta
    out["LAUNCH"] = T(44, (0, {}),
                      (3, dict(rax=-2.4, lax=-2.6, headx=-.6, flip=-.5, up=8, rleg=-.7, lleg=-.3)),
                      (8, dict(rax=-3.0, lax=-2.8, flip=-2.6, up=15, rleg=-1.3, lleg=-.6, spin=.5)),
                      (14, dict(rax=-2.9, lax=-2.9, flip=-4.71, up=-10, rleg=-.2, lleg=.1, headx=.3)),
                      (17, dict(rax=-1.6, lax=-1.9, flip=-4.55, up=-6, rleg=-.9, lleg=-.5, headx=.5)),
                      (23, dict(rax=-.3, lax=-.2, flip=-4.71, up=-10, headx=.4)),
                      (31, dict(rax=-1.2, lax=.6, flip=-5.6, up=-7, rleg=-1.3, lleg=.6, headx=.2)),
                      (37, dict(rax=-.6, lax=-.4, flip=-6.2832, rleg=.6, lleg=-.7, lean=.6, up=-1)),
                      (43, dict(flip=-6.2832)))
    # esquiva rodando
    out["DIVE"] = T(16, (0, {}), (3, dict(rax=-2.6, lax=-2.6, flip=.9, up=1, rleg=.6, lleg=-.3, headx=-.3)),
                    (7, dict(rax=-1.4, lax=-1.4, flip=3.3, up=-4, rleg=-1.5, lleg=-1.3, headx=.6)),
                    (11, dict(rax=-.8, lax=-.8, flip=5.6, up=-4, rleg=-.9, lleg=.5, lean=.4)),
                    (15, dict(flip=6.2832)))
    # brazos delante de la cara contra la onda
    guard = dict(rax=-2.0, ray=-.7, lax=-2.1, lay=.7, headx=.45, lean=.35, rleg=.65, lleg=-.55)
    out["GUARD"] = T(30, (0, {}), (4, guard), (10, {**guard, "lean": .15, "headx": .3, "twist": .25}),
                     (16, {**guard, "lean": .4, "twist": -.15}), (23, guard), (29, {}))
    # carga con el hombro y rebota
    out["TACKLE"] = T(26, (0, dict(lean=.7, rax=.8, lax=-1.2, rleg=.9, lleg=-.9, twist=.3)),
                      (4, dict(lean=1.0, rax=1.1, lax=-1.5, lay=.9, twist=.8, up=3, flip=.25, rleg=1.0, lleg=-.4)),
                      (9, dict(rax=-2.2, lax=-1.9, flip=-.7, up=9, rleg=-1.0, lleg=-.5, headx=-.4)),
                      (15, dict(lean=.55, rax=-.9, lax=.5, rleg=-.9, lleg=.8, up=-3)),
                      (25, {}))
    # combo del arma propia (ticks de Combo.java): tajo, reves, carga y estocada
    out["ATTACK"] = T(40, (0, ready),
                      (2, dict(rax=-2.9, ray=-.7, lax=-.9, twist=-.75, lean=-.2, rleg=-.3, lleg=.2)),
                      (6, dict(rax=-.25, ray=.75, lax=.7, twist=.8, lean=.5, rleg=.75, lleg=-.8, headx=.15)),
                      (9, dict(rax=-1.3, ray=1.0, lax=.3, twist=.9, lean=.15, rleg=.4, lleg=-.4)),
                      (13, dict(rax=-1.55, ray=-1.1, lax=-.9, lay=.6, twist=-.85, lean=.3, rleg=-.75, lleg=.7)),
                      (16, dict(rax=-1.2, ray=-.9, twist=-.6, lean=.2, rleg=-.4, lleg=.3)),
                      (21, dict(rax=.95, ray=-.3, lax=-1.5, lay=.3, twist=.95, lean=-.2, rleg=.8, lleg=-.5, up=1)),
                      (24, dict(rax=-1.62, lax=.9, twist=-.65, lean=.65, rleg=1.0, lleg=-1.0, headx=-.3)),
                      (36, dict(rax=-1.55, lax=1.1, twist=-.6, lean=.75, rleg=.9, lleg=-1.1, headx=-.35)),
                      (39, ready))
    return out
