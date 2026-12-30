#!/usr/bin/env python3
"""Episode 2, "Good view": Echo, Hawk and the rooftop. And Rook, behind the couch.
  python3 episode2.py [--sheet]     out/ep2-good-view.mp4, or one picture of every shot"""
from functools import lru_cache
from PIL import Image
import episode as ep
from episode import FEET, H, S, SR, W, draw_person, key, voice, zoomed, place, sofa, table
ep.use("2-good-view", "city", "city")
ep.E.update(dreamy=dict(brows=(2.6, 0, 2.6, 0), mouth="smile", lid=.12), smug=dict(lid=.3, brows=(0, 0, 2.6, 3.4), mouth="smirk", gaze=(-2.4, 0)), smugR=dict(lid=.25, mouth="smirk", gaze=(3.4, 0), brows=(1, 0, 2, 1)),
            frozen=dict(wide=.8, brows=(2.6, 0, 2.6, 0), mouth="flat"), sad=dict(brows=(3, -.8, 3, -.8), mouth="frown"), hope=dict(brows=(3, 1, 3, 1), wide=.4, mouth="smile"), both=dict(brows=(-1.6, .6, -1.6, .6), mouth="flat", gaze=(3, -1.6)), bothL=dict(brows=(-1.6, .6, -1.6, .6), mouth="flat", gaze=(-3, -1.6)))
K, G = 8, 2860; X = lambda i: W + (i - .5) * 66 * K   # Echo left, Hawk right

@lru_cache(2)
def couch():
    """The rooftop, and the couch and table apart, so that someone can hide behind them."""
    bg = place("city").copy(); im = bg.copy(); sofa(im, W - 66 * K, W + 66 * K, G - 20 * K, K, 2); table(im, W, 3080, 1.25)
    m = Image.new("L", im.size); m.paste(255, (0, G - 63 * K, 2 * W, 2 * H)); return bg, im, m

def two(sh, t, loud, also):
    """Echo and Hawk on the couch. rook: how far he's up behind it, 0 to 1, at a time."""
    bg, im, m = couch(); im = im.copy(); up = 0.
    for (a, x), (b, y) in zip(sh.get("rook", []), sh.get("rook", [])[1:] + [(99, None)]):
        if a <= t: u = min(1, (t - a) / max(.01, b - a)); u = u * u * (3 - 2 * u); up = x if y is None else x + (y - x) * u
    if up > 0:   # only what's above the back of the couch
        back = bg.copy(); draw_person(back, "rook", key(sh["rookface"], t), "knees", W, round(G + 12 * K - up * 61 * K), K, t + sh["start"], loud if sh.get("who") == "rook" else 0.)
        y = G - 62 * K; im.paste(back.crop((W - 260, 0, W + 260, y)), (W - 260, 0))
    for i, who in enumerate(("echo", "hawk")):
        l = loud if sh.get("who") == who else also if sh.get("alsowho") == who else 0.
        draw_person(im, who, key(sh["faces"][i], t), key(sh.get("poses", ([(0, "knees")],) * 2)[i], t), X(i), G, K, t + sh["start"], l)
    z0, z1 = sh.get("zoom", (1.3, 1.38)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], sh.get("cx", .5), sh.get("cy", .74))

def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **k)
    T = lambda faces, **k: dict(kind="own", draw=two, faces=faces, **k)
    v1, v8 = "01-echo-a", "08-hawk-radio-a"; c = word(v1, 2)
    shots = [
        dict(kind="close", who="echo", voice=v1, at=.1, w1=2, len=.1 + c - .05, face=[(0, "smugR")], gold=("eleven",)),
        dict(kind="game", scene="ep2-cover", **{"from": .3}, len=L(v1) - c + 1.5, tags=("ECHO", "RIFLEMAN"), voice=v1, carry=1, at=-c + .05, w0=2, gold=("every", "single", "one")),
        T([[(0, "smugR")], [(0, "lookL"), (.55, "away")]], len=1.35, zoom=(1.12, 1.22)),
        C("hawk", "02-hawk-a", [(0, "away"), (.9, "shy")], pose="chin", gold=("view",), after=.4),
        C("echo", "03-echo-a", [(0, "deadpan"), (.7, "smugR")], gold=("nine",), after=.25),
        C("hawk", "04-hawk-a", [(0, "guilty")], pose="shrug", gold=("hard",), after=.15),
        dict(kind="game", scene="ep2-rook", **{"from": .1}, len=2.9, tags=("ROOK",), count=("ROOK", .35), stamp=(.5, "Hard to see."), gold=("hard",)),
        C("echo", "05-echo-a", [(0, "smile"), (word("05-echo-a", 8), "smug")], gold=("radio", "all"), after=.2),
        dict(kind="close", who="hawk", len=.95, face=[(0, "frozen")], zoom=(1.0, 1.1)),
        C("hawk", "06-hawk-a", [(0, "plead")], gold=("all",), after=.35, zoom=(1.1, 1.14)),
        C("echo", "07-echo-a", [(0, "tender"), (word("07-echo-a", 5), "smug")], gold=("off",), after=.25, zoom=(1.03, 1.09)),
        dict(kind="game", scene="ep2-scope", **{"from": .5}, len=max(5.4, L(v8) + .8), tags=("ECHO",), voice=v8, at=.35, gold=("careful", "cool"), scope=99, hold=.9),
        dict(kind="close", who="hawk", len=1.0, face=[(0, "frozen"), (.45, "squeeze")], zoom=(1.06, 1.12)),
        C("hawk", "09-hawk-a", [(0, "sigh")], gold=("jump",), after=.45, zoom=(1.0, 1.05)),
        C("echo", "10-echo-a", [(0, "smugR"), (word("10-echo-a", 3), "dreamy")], gold=("saturday", "eight", "o'clock"), after=.3, zoom=(1.04, 1.12)),
        dict(kind="close", who="hawk", len=1.7, face=[(0, "frozen"), (.75, "dreamy")], zoom=(1.04, 1.12)),
        T([[(0, "dreamy")], [(0, "dreamy")]], who="rook", voice="11-rook-a", at=1.0, len=1.0 + L("11-rook-a") + .3, rook=[(0, 0), (.45, 0), (.7, 1)], rookface=[(0, "hope")], gold=("come",), zoom=(1.3, 1.36)),
        T([[(0, "both")], [(0, "bothL")]], who="echo", voice="12-echo-b", also="13-hawk-a", alsowho="hawk", at=.05, len=max(L("12-echo-b"), L("13-hawk-a")) + .5, rook=[(0, 1)], rookface=[(0, "hope"), (.35, "sad")], gold=("no",), zoom=(1.5, 1.52), cy=.72),
        T([[(0, "both"), (1.1, "lookR"), (1.5, "dreamy")], [(0, "bothL"), (1.1, "lookL"), (1.5, "shy")]], len=2.3, rook=[(0, 1), (.15, 1), (1.05, 0)], rookface=[(0, "sad")], zoom=(1.36, 1.26)),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep2-good-view", ("10-echo-a", "11-rook-a"))
