#!/usr/bin/env python3
"""Episode 3, "The door": Drake and Knox at the beach. A quick one.
  python3 episode3.py [--sheet]     out/ep3-the-door.mp4, or one picture of every shot"""
from functools import lru_cache
import episode as ep
from episode import SR, W, draw_person, key, place, sofa, table, voice, zoomed
ep.use("3-the-door", "beach", "beach")
ep.E.update(proud=dict(shut="happy", mouth="smile", brows=(2, 1, 2, 1)), caught=dict(gaze=(4, 0), brows=(2.6, 0, 2.6, 0), mouth="flat", wide=.6), sulk=dict(gaze=(-3, 2), brows=(-1.4, .6, -1.4, .6), mouth="side"), slow=dict(gaze=(-4, 0), brows=(-1.2, .4, -1.2, .4), mouth="flat", lid=.25))
K, G = 8, 2860; X = lambda i: W + (i - .5) * 66 * K   # Drake left, Knox right

@lru_cache(1)
def couch():
    im = place("beach").copy(); sofa(im, W - 66 * K, W + 66 * K, G - 20 * K, K, 2); table(im, W, 3080, 1.25); return im

def two(sh, t, loud, also):
    im = couch().copy()
    for i, who in enumerate(("drake", "knox")): draw_person(im, who, key(sh["faces"][i], t), sh["poses"][i], X(i), G, K, t + sh["start"], loud if sh.get("who") == who else 0.)
    z0, z1 = sh["zoom"]; return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .74)

BOOM = 2.23   # when the wall goes, in the clip
def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]
    v1 = "01-drake-b"; c = word(v1, 5); say = L(v1) - c
    shots = [
        dict(kind="close", who="drake", voice=v1, at=.08, w1=5, len=.08 + c - .06, face=[(0, "stare"), (.9, "brow")], pose="shrug", gold=("no",)),
        dict(kind="game", scene="ep3-door", **{"from": BOOM - say - .12}, len=say + 1.75, tags=("DRAKE",), voice=v1, carry=1, at=-c + .06, w0=5, hold=1.0, gold=("door",)),
        dict(kind="close", who="drake", len=.95, face=[(0, "laugh")], pose="shrug", zoom=(1.0, 1.05)),
        dict(kind="close", who="knox", voice="02-knox-a", at=.75, len=.75 + L("02-knox-a") + .3, face=[(0, "stare")], pose="crossed", gold=("door",), zoom=(1.0, 1.1)),
        dict(kind="game", scene="ep3-door", **{"from": 5.0}, len=3.8, tags=("DRAKE", "KNOX"), signs=((1.75, "DOOR", 160, 470), (2.3, "DRAKE'S DOOR", 825, 470))),
        dict(kind="close", who="drake", voice="03-drake-a", at=1.15, len=1.15 + L("03-drake-a") + .35, face=[(0, "caught"), (.8, "sulk")], gold=("bigger",), zoom=(1.02, 1.1)),
        dict(kind="own", draw=two, faces=[[(0, "sulk"), (.8, "proud")], [(0, "stare"), (.35, "slow"), (1.05, "shut")]], poses=("drink", "crossed"), len=1.7, zoom=(1.3, 1.4)),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep3-the-door", None)
