#!/usr/bin/env python3
"""Episode 6, "Calling home": six phones, and one that was never on.
  python3 episode6.py [--sheet]     out/ep6-calling-home.mp4, or one picture of every shot"""
from functools import lru_cache
import math
from PIL import Image, ImageDraw, ImageFilter
import episode as ep
from episode import H, SR, W, draw_person, font, key, place, sofa, table, track, voice, zoomed
ep.use("6-calling-home", "home-night", "home")
ep.E.update(frozen=dict(wide=.8, brows=(2.6, 0, 2.6, 0), mouth="flat"), tired=dict(lid=.35, mouth="flat", brows=(1, -.6, 1, -.6)), tiredL=dict(lid=.35, mouth="flat", gaze=(-4, 0), brows=(-1, .6, -1, .6)), proud=dict(shut="happy", mouth="smile", brows=(2, 1, 2, 1)),
            hears=dict(gaze=(3, -1.4), brows=(1.8, .4, 1.8, .4), mouth="smile"), moved=dict(brows=(3, -.6, 3, -.6), mouth="flat", wide=.35), down=dict(gaze=(0, 3), brows=(2.8, -.6, 2.8, -.6), mouth="flat"), downR=dict(gaze=(3, 2.8), brows=(2.4, -.4, 2.4, -.4), mouth="flat"),
            fond=dict(brows=(2.6, 0, 2.6, 0), mouth="smile", gaze=(0, 0)), fondL=dict(gaze=(-3.6, .6), brows=(2.6, 0, 2.6, 0), mouth="smile"), fondR=dict(gaze=(3.6, .6), brows=(2.6, 0, 2.6, 0), mouth="smile"), eyesR=dict(gaze=(3.8, 1.4), brows=(3, -.4, 3, -.4), mouth="flat", wide=.3), home=dict(shut="line", mouth="smile", brows=(2.8, -.4, 2.8, -.4)))
SEATS = ("drake", "wren", "rook", "nova", "knox", "bishop"); K, G = 5.2, 2800; X = lambda i: W + (i - 2.5) * 57 * K

@lru_cache(2)
def couch(left=True):
    im = place("home-night").copy(); sofa(im, W - 170 * K, W + 170 * K, G - 20 * K, K, 6); table(im, W, 3020, 1.15); d = ImageDraw.Draw(im)
    if left: d.polygon([(W - 8, 3036), (W + 30, 3036), (W + 40, 3072), (W - 6, 3072)], fill=(16, 16, 20))   # Knox's phone, once it's been put down
    return im

def six(sh, t, loud, also):
    im = couch(sh.get("left", True)).copy(); f, p = sh["faces"], sh.get("poses", {})
    for i, who in enumerate(SEATS): draw_person(im, who, key(f.get(who, [(0, "neutral")]), t), key(p.get(who, [(0, "knees")]), t), X(i), G, K, t + sh["start"], 0.)
    z0, z1 = sh.get("zoom", (1.08, 1.13)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], sh.get("cx", .5), sh.get("cy", .72))

def pair(sh, t, loud, also):
    """Knox, and Bishop next to him."""
    k, g = 8.6, 2900; im = place("home-night").copy(); sofa(im, W - 100 * k, W + 100 * k, g - 20 * k, k, 3)
    for i, who in enumerate(("knox", "bishop")): draw_person(im, who, key(sh["faces"][i], t), key(sh["poses"][i], t), W + (i * 74 - 40) * k, g, k, t + sh["start"], loud if sh.get("who") == who else 0.)
    z0, z1 = sh.get("zoom", (1.4, 1.48)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .72)

@lru_cache(1)
def phone():
    """On the table, face up, and black."""
    bg = place("home-night").crop((500, 1700, 1580, 3620)).resize((W, H)).filter(ImageFilter.GaussianBlur(18)).convert("RGB"); d = ImageDraw.Draw(bg)
    d.ellipse((-420, 760, W + 420, 2300), fill=(92, 60, 40)); d.ellipse((-420, 720, W + 420, 2250), fill=(140, 94, 62)); d.arc((-330, 790, W + 330, 2180), 0, 360, fill=(124, 82, 54), width=8)
    q = Image.new("RGBA", (900, 1300)); e = ImageDraw.Draw(q); e.rounded_rectangle((232, 262, 688, 1062), 62, fill=(60, 38, 26, 255)); e.rounded_rectangle((220, 240, 676, 1040), 62, fill=(38, 39, 46, 255)); e.rounded_rectangle((242, 262, 654, 1018), 44, fill=(7, 7, 10, 255))
    m = Image.new("L", q.size); ImageDraw.Draw(m).polygon([(300, 262), (470, 262), (330, 1018), (242, 1018), (242, 580)], fill=22); q.paste((160, 170, 200, 255), (0, 0), m); e.rounded_rectangle((408, 278, 488, 292), 7, fill=(30, 31, 38, 255))
    q = q.rotate(-14, Image.BICUBIC); bg.paste(q, (90, 560), q); return bg

def black(sh, t, loud, also): return zoomed(phone(), 1.0 + .14 * t / sh["len"], .5, .62)

def zzz(im, sh, t):
    """Over everybody who's asleep."""
    d = ImageDraw.Draw(im, "RGBA")
    for i, (n, x, y) in enumerate(track(sh["scene"]).get(round((sh["from"] + t) * ep.FPS), ())):
        if n == "BISHOP" or y < 60: continue
        for j in range(2): u = (t * .5 + i * .37 + j * .5) % 1; d.text((x + 34 + 46 * u, y - 50 - 90 * u), "z", font=font(round(38 + 34 * u)), fill=(255, 255, 255, int(255 * min(1, 5 * u, 2.5 * (1 - u)))), anchor="mm")
    return im

def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **k)
    G_ = lambda scene, frm, n, **k: dict(kind="game", scene=scene, **{"from": frm}, len=n, **k)
    O = lambda draw, n, **k: dict(kind="own", draw=draw, len=n, **k)
    v1, v4, v6 = "01-rook-a", "04-nova-a", "06-bishop-a"; me = word(v6, 11); ear = dict(pose="phone"); calls = {w: [(0, "phone")] for w in SEATS}
    shots = [
        C("rook", v1, [(0, "smile"), (word(v1, 2), "guilty"), (word(v1, 3), "innocent")], at=.04, after=.1, gold=("mama", "boring"), **ear),
        G_("ep6-boring", .2, 3.1, tags=("ROOK",), stamp=(.2, "Very boring."), gold=("boring",)),
        C("drake", "02-drake-a", [(0, "smile"), (word("02-drake-a", 2), "proud")], after=.15, gold=("fixed",), **ear),
        G_("ep6-door", .35, 2.9, tags=("DRAKE",), signs=((.1, "DOOR", 450, 590), (1.75, "FIXED.", 450, 590))),
        C("wren", "03-wren-a", [(0, "calm")], after=.15, gold=("fell", "over"), **ear),
        G_("ep6-colleague", .4, 3.3, tags=("WREN", "ROOK"), tagup=("ROOK",), stamp=(.15, "Fell over."), gold=("fell", "over")),
        C("nova", v4, [(0, "tired"), (word(v4, 4) - .5, "tiredL")], after=.15, gold=("same", "again"), **ear),
        O(six, 1.35, poses={**calls, "rook": [(0, "phone"), (.3, "wave")]}, faces=dict(drake=[(0, "laugh")], wren=[(0, "calm")], rook=[(0, "lookR"), (.3, "proud")], nova=[(0, "tiredL")], knox=[(0, "stare")], bishop=[(0, "hears")]), zoom=(1.45, 1.55), cx=.47, left=False),
        C("knox", "05-knox-a", [(0, "stare"), (word("05-knox-a", 1) - .8, "lookL"), (word("05-knox-a", 2) - 1.2, "stare")], at=-.8, after=.35, gold=("office",), **ear),
        dict(kind="close", who="bishop", voice=v6, at=-.5, w1=11, len=me - .5 - .06, face=[(0, "smile"), (word(v6, 3) + .1, "hears"), (word(v6, 6) + .1, "fond"), (word(v6, 7) - .7, "soft")], gold=("ate", "warm", "good"), zoom=(1.0, 1.1), **ear),
        G_("ep6-guard", .8, 4.6, voice=v6, carry=1, at=-me + .06, w0=11, tags=("BISHOP",), night=1, over=zzz, gold=("after", "me"), hold=1.6),
        dict(kind="close", who="bishop", len=2.0, face=[(0, "hears"), (.7, "moved"), (1.45, "down")], zoom=(1.06, 1.12), **ear),
        C("rook", "07-rook-a", [(0, "lookR"), (.5, "soft")], after=.15),
        C("bishop", "08-bishop-a", [(0, "down"), (word("08-bishop-a", 2), "moved")], after=.4, gold=("head", "down"), zoom=(1.03, 1.1)),
        O(six, 1.7, faces=dict(drake=[(0, "frozen"), (.8, "down")], wren=[(0, "calm"), (.9, "shut")], rook=[(0, "moved")], nova=[(0, "down")], knox=[(0, "stare"), (.7, "down")], bishop=[(0, "down")])),
        C("rook", "09-rook-a", [(0, "moved"), (word("09-rook-a", 0), "soft")], at=-.3, after=.3, gold=("know",)),
        C("bishop", "10-bishop-a", [(0, "fond")], after=.4, gold=("always",), zoom=(1.04, 1.09)),
        dict(kind="close", who="nova", len=.95, face=[(0, "soft"), (.3, "downR")], zoom=(1.0, 1.05)),
        O(black, 1.7),
        C("nova", "11-nova-a", [(0, "eyesR")], after=.3, gold=("who",), zoom=(1.05, 1.1)),
        dict(kind="close", who="knox", len=1.9, face=[(0, "frozen"), (.6, "down")], zoom=(1.0, 1.08)),
        O(pair, .35 + L("12-bishop-a") + .5, who="bishop", voice="12-bishop-a", at=.35, faces=[[(0, "down"), (.9, "eyesR")], [(0, "fondL")]], poses=[[(0, "knees")], [(0, "offer")]], gold=("mother", "you")),
        dict(kind="close", who="knox", len=1.3, face=[(0, "eyesR"), (.7, "moved")], zoom=(1.04, 1.09)),
        C("knox", "13-knox-a", [(0, "moved"), (.45 + L("13-knox-a") + .25, "home")], at=.45, after=1.35, gold=("mama",), zoom=(1.08, 1.17), **ear),
        O(six, 2.2, poses=dict(knox=[(0, "phone")]), faces=dict(drake=[(0, "fondR")], wren=[(0, "home")], rook=[(0, "fondR")], nova=[(0, "fondR")], knox=[(0, "home")], bishop=[(0, "home")]), zoom=(1.12, 1.2)),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep6-calling-home", ("08-bishop-a", "end"))
