#!/usr/bin/env python3
"""Episode 4, "The date": Hawk and Echo at a table for two. Vega, Rook and Drake on the roof across the street.
  python3 episode4.py [--sheet]     out/ep4-the-date.mp4, or one picture of every shot"""
from functools import lru_cache
import math
from PIL import Image, ImageDraw
import episode as ep
from episode import H, SR, W, chair, draw_person, key, place, scope_mask, shade, voice, zoomed
from casual import dinner
ep.use("4-the-date", "restaurant", "city")
ep.E.update(dreamy=dict(brows=(2.6, 0, 2.6, 0), mouth="smile", lid=.12), smug=dict(lid=.3, brows=(0, 0, 2.6, 3.4), mouth="smirk", gaze=(-2.4, 0)), smugR=dict(lid=.25, mouth="smirk", gaze=(3.4, 0), brows=(1, 0, 2, 1)),
            frozen=dict(wide=.8, brows=(2.6, 0, 2.6, 0), mouth="flat"), plantL=dict(gaze=(-3.6, 3), brows=(2.4, 0, 2.4, 0), mouth="smile"), betrayed=dict(gaze=(-3.6, 3), brows=(-1.6, 1, -1.6, 1), mouth="frown"),
            fond=dict(gaze=(3.4, .4), brows=(2.4, 0, 2.4, 0), mouth="smile"), fondL=dict(gaze=(-3.4, .4), brows=(2.4, 0, 2.4, 0), mouth="smile"), moved=dict(gaze=(3.4, 0), brows=(3, -.4, 3, -.4), mouth="flat", wide=.3), down=dict(gaze=(0, 3), brows=(2.6, -.4, 2.6, -.4), mouth="flat"),
            weepy=dict(brows=(3.2, -1, 3.2, -1), mouth="smile", wide=.5, lid=.05), hungry=dict(gaze=(-3, 2.6), brows=(2.6, 1, 2.6, 1), mouth="smile"))
K, G = 8, 2860

def tears(im, t, x, y, k):
    """Running down from both eyes."""
    d = ImageDraw.Draw(im)
    for s in (-1, 1):
        for o in (0, .45): u = (t * .75 + o + (s > 0) * .2) % 1; cx, cy = x + s * 10.5 * k, y + u * 17 * k; r = 1.7 * k * min(1, 4 * u); d.ellipse((cx - r, cy - r, cx + r, cy + r * 1.3), fill=(126, 200, 246)); d.polygon([(cx - r * .8, cy - r * .4), (cx, cy - r * 2.4), (cx + r * .8, cy - r * .4)], fill=(126, 200, 246))

def pair(sh, t, loud, also):
    """The table for two. gap: how far apart the chairs are, at a time. alone: only Hawk's there."""
    im = place("restaurant").copy(); (a, g0), (b, g1) = sh.get("gap", ((0, 80), (1, 80))); u = min(1, max(0, (t - a) / (b - a))); hop = abs(math.sin(u * math.pi * 3)) * 2.4 * K if 0 < u < 1 else 0
    g = g0 + (g1 - g0) * u; xs = (W - 80 * K / 2, W - 80 * K / 2 + g * K)   # his chair moves, hers doesn't
    for i, who in enumerate(("echo", "hawk")):
        h = hop if i else 0; chair(im, xs[i], G - 20 * K - h, K)
        if i or not sh.get("alone"): draw_person(im, who, key(sh["faces"][i], t), "knees", xs[i], G - h, K, t + sh["start"], loud if sh.get("who") == who else 0.)
    dinner(im, W, G - 27 * K, K); z0, z1 = sh.get("zoom", (1.3, 1.38)); im = zoomed(im, z0 + (z1 - z0) * t / sh["len"], sh.get("cx", .5), sh.get("cy", .76))
    if sh.get("scope"): im = im.convert("RGB"); im = Image.composite(Image.new("RGB", (W, H), (6, 6, 8)), im, scope_mask())
    return im

def spies(sh, t, loud, also):
    """The three of them behind the wall at the edge of the roof. duck: when they drop."""
    im = place("city").copy(); k = 8.2; top = 2500; d = sh.get("duck", 99); drop = min(1, max(0, (t - d) / .16)) * 62 * k
    for i, who in enumerate(("vega", "rook", "drake")): draw_person(im, who, key(sh["faces"][i], t), "knees", W + (i - 1) * 64 * k, top + 50 * k + drop, k, t + sh["start"], 0.)
    q = ImageDraw.Draw(im); q.rectangle((0, top, 2 * W, 2 * H), fill=(116, 74, 70)); q.rectangle((0, top - 26, 2 * W, top + 34), fill=(156, 108, 96))
    for r, y in enumerate(range(top + 50, 2 * H, 74)):
        for x in range(-180 + r % 2 * 90, 2 * W, 180): q.rounded_rectangle((x + 5, y, x + 173, y + 64), 6, fill=shade((132, 84, 76), (x * 7 + r * 31) % 3 * 5 - 5))
    z0, z1 = sh.get("zoom", (1.25, 1.32)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .62)

def five(sh, t, loud, also):
    """All of them, round a table for two. Nobody's on the roof any more."""
    im = place("restaurant-empty").copy(); k = 7.4; cast = (("rook", -86, "bread"), ("drake", 86, "bread"), ("vega", 43.5, "crossed"), ("echo", -43.5, "knees"), ("hawk", 0, "knees"))
    for who, x, pose in cast[:2] + cast[2:]:
        back = 0 if who in ("echo", "hawk") else 6 * k; chair(im, W + x * k, G - 20 * k - back, k)
        draw_person(im, who, key(sh["faces"][who], t), pose, W + x * k, G - back, k, t + sh["start"], 0.)
    dinner(im, W - 21 * k, G - 27 * k, k, False, 54); z0, z1 = sh.get("zoom", (1.2, 1.3)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .5)

def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **k)
    P = lambda faces, **k: dict(kind="own", draw=pair, faces=faces, **k)
    v3, v10 = "03-vega-a", "10-hawk-b"; h, m = word(v3, 1), word(v10, 2); roof = dict(where="roof")
    shots = [
        C("vega", "01-vega-b", [(0, "deadpan")], prop="scope", gold=("hour",), after=.2, **roof),
        P([[], [(0, "plantL")]], alone=1, scope=1, len=1.5, zoom=(1.75, 1.95), cx=.83, cy=.7),
        C("rook", "02-rook-a", [(0, "innocent")], gold=("saying",), after=.15, **roof),
        P([[], [(0, "plantL"), (.9, "shy")]], alone=1, scope=1, who="hawk", voice=v3, at=.15, w1=1, len=.15 + h - .1, gold=("hello",), zoom=(2.0, 2.06), cx=.83, cy=.7, hold=.7),
        dict(kind="close", who="vega", voice=v3, carry=1, at=-h + .1, w0=1, len=L(v3) - h + .5, face=[(0, "deadpan")], prop="scope", gold=("practising",), **roof),
        P([[(0, "fond")], [(0, "frozen"), (.5, "fondL")]], who="echo", voice="04-echo-a", at=.45, len=.45 + L("04-echo-a") + .15, gold=("long",), cy=.3),
        C("hawk", "05-hawk-b", [(0, "guilty"), (word("05-hawk-b", 1), "innocent")], gold=("just",), after=.25),
        C("echo", "06-echo-b", [(0, "smug"), (word("06-echo-b", 0), "smugR")], gold=("plant", "hour"), after=.15),
        P([[(0, "smugR")], [(0, "frozen"), (.4, "betrayed")]], len=1.3, zoom=(1.5, 1.6), cx=.5, cy=.55),
        C("hawk", "07-hawk-a", [(0, "sigh"), (.5, "shy")], gold=("far", "away"), after=.15),
        dict(kind="game", scene="ep4-shot", **{"from": .3}, len=3.5, tags=("HAWK", "ECHO", "RIFLEMAN"), foes=1.9, stamp=(.15, "From far away."), gold=("far", "away")),
        C("echo", "08-echo-a", [(0, "smile"), (word("08-echo-a", 2), "smugR")], gold=("up", "close"), after=.15),
        dict(kind="game", scene="ep4-crate", **{"from": .3}, len=3.4, tags=("HAWK", "ECHO"), stamp=(.15, "Up close."), gold=("up", "close")),
        C("echo", "09-echo-a", [(0, "think"), (word("09-echo-a", 5), "tender")], gold=("careful",), after=.3),
        dict(kind="close", who="hawk", voice=v10, at=.3, w1=2, len=.3 + m - .06, face=[(0, "down")], gold=("three",)),
        dict(kind="game", scene="ep4-corner", **{"from": .3}, len=9.2, tags=("ECHO",), voice=v10, carry=1, at=-m + .06, w0=2, gold=("corner", "couldn't"), scope=99, clock=(4.0, 7.4, 40), beat=(4.0, 7.5, .62)),
        C("hawk", "11-hawk-b", [(0, "down"), (word("11-hawk-b", 2), "soft")], gold=("forty", "counted"), after=.35, zoom=(1.04, 1.1)),
        dict(kind="close", who="echo", len=1.25, face=[(0, "moved")], zoom=(1.03, 1.08)),
        C("echo", "12-echo-a", [(0, "tender")], gold=("closer",), after=.35, at=.05, zoom=(1.08, 1.13)),
        P([[(0, "fond")], [(0, "frozen"), (.3, "shy"), (1.25, "fondL")]], gap=((.35, 80), (1.2, 51)), len=2.0, zoom=(1.4, 1.52), cx=.45, cy=.5),
        C("rook", "13-rook-b", [(0, "weepy")], gold=("beautiful",), after=.3, tears=1, **roof),
        C("drake", "14-drake-b", [(0, "hungry")], gold=("bread",), after=.25, **roof),
        C("echo", "15-echo-a", [(0, "calm"), (word("15-echo-a", 4), "smug")], gold=("three", "roof"), after=.3),
        dict(kind="own", draw=spies, faces=[[(0, "frozen")], [(0, "shock")], [(0, "frozen")]], duck=.85, len=1.5),
        C("vega", "16-vega-b", [(0, "deadpan"), (word("16-vega-b", 1), "brow")], gold=("good",), after=.35, **roof),
        dict(kind="own", draw=five, len=2.9, faces=dict(rook=[(0, "laugh")], drake=[(0, "shut")], vega=[(0, "sideeyeL"), (1.2, "deadpan")], echo=[(0, "fond")], hawk=[(0, "fondL"), (1.5, "dreamy")])),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep4-the-date", ("11-hawk-b", "13-rook-b"))
