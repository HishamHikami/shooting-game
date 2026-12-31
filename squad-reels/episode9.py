#!/usr/bin/env python3
"""Episode 9, "Day off": Nova, Rook and a paper cut, at the beach.
  python3 episode9.py [--sheet]     out/ep9-day-off.mp4, or one picture of every shot"""
from functools import lru_cache
import math
from PIL import Image, ImageDraw, ImageFilter
import casual, episode as ep
from episode import DARK, GOLD, H, SR, W, draw_person, key, place, sofa, track, voice, zoomed
ep.use("9-day-off", "beach", "beach"); casual.BANDAGED.add("rook")
ep.E.update(peace=dict(shut="happy", brows=(2, 0, 2, 0), mouth="smile"), peek=dict(gaze=(-3.4, .4), brows=(2.6, 0, 2.6, 0), mouth="smile", wide=.3), oneeye=dict(gaze=(4, 0), lid=.45, brows=(-1.4, .6, -1.4, .6), mouth="flat"), hurt=dict(gaze=(-2, 0), brows=(3.2, -.8, 3.2, -.8), mouth="flat", wide=.3),
            grave=dict(brows=(2.8, -.6, 2.8, -.6), mouth="flat", wide=.2), tired=dict(lid=.35, brows=(1, -.6, 1, -.6), mouth="flat"), skyward=dict(gaze=(0, -3), lid=.2, brows=(1.4, -.4, 1.4, -.4), mouth="flat"), sulky=dict(gaze=(4, .6), brows=(-1.2, .8, -1.2, .8), mouth="side"),
            looks=dict(gaze=(3.4, 2.4), brows=(1.6, .4, 1.6, .4), mouth="flat"), puzzled=dict(gaze=(3.6, 0), brows=(.4, .2, 3.2, 1.6), mouth="flat"), caught=dict(gaze=(-4, .6), brows=(2.6, -.4, 2.6, -.4), mouth="flat"), gentle=dict(gaze=(3.6, .3), brows=(2.6, -.2, 2.6, -.2), mouth="flat"),
            sea=dict(gaze=(4, -1), brows=(2.2, -.4, 2.2, -.4), mouth="flat"), toher=dict(gaze=(-3.4, .4), brows=(2.8, -.4, 2.8, -.4), mouth="flat"), struck=dict(wide=.7, gaze=(0, 0), brows=(3.4, -.4, 3.4, -.4), mouth="flat"), sinks=dict(gaze=(-2, 3), brows=(3.4, -1.2, 3.4, -1.2), mouth="flat"),
            down=dict(gaze=(0, 3), lid=.25, brows=(3.4, -1.2, 3.4, -1.2), mouth="flat"), warm=dict(gaze=(-2.6, .6), brows=(2.4, 0, 2.4, 0), mouth="smile"), athand=dict(gaze=(-2, 3), brows=(2.6, -.2, 2.6, -.2), mouth="flat"), laughing=dict(shut="happy", brows=(3, .4, 3, .4), mouth="laugh"), after=dict(brows=(2.6, -.2, 2.6, -.2), mouth="smile", gaze=(3, .4)))
SKIN_N, SKIN_R = casual.skin_of("nova"), casual.skin_of("rook"); PLASTER = (226, 166, 112)
K, G = 9.2, 2900; X = lambda i: W + (i - .5) * 74 * K   # Nova left, Rook right

@lru_cache(1)
def couch(): im = place("beach").copy(); sofa(im, W - 78 * K, W + 78 * K, G - 20 * K, K, 2); return im

def two(sh, t, loud, also):
    im = couch().copy()
    for i, who in enumerate(("nova", "rook")): draw_person(im, who, key(sh["faces"][i], t), sh["poses"][i], X(i), G, K, t + sh["start"], loud if sh.get("who") == who else 0.)
    z0, z1 = sh["zoom"]; return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .66)

def peek(sh, t, loud, also):
    """She has her eyes shut. A head comes in from the side."""
    bg, _, _ = ep.close_set("beach"); im = bg.copy(); k = 13.4; u = min(1, max(0, (t - sh["slide"]) / 1.05)); u = u * u * (3 - 2 * u)
    draw_person(im, "nova", key(sh["faces"][0], t), "knees", 350, 2350, k, t + sh["start"], loud if sh.get("who") == "nova" else 0.)
    a = Image.new("RGBA", (1700, 2300)); draw_person(a, "rook", key(sh["faces"][1], t), "knees", 850, 2280, k, t + sh["start"], loud if sh.get("who") == "rook" else 0.)
    a = a.rotate(27, Image.BICUBIC, center=(850, 2280)); im.paste(a, (round(1500 - 960 * u), 640 - 860 + 100), a)
    ep.tag(im, (sh.get("who") or "nova").upper(), 1628); return im

@lru_cache(1)
def blur(): return place("beach").crop((300, 560, 1860, 3333)).resize((W, H)).filter(ImageFilter.GaussianBlur(16)).convert("RGB")
shade = casual.shade

def rounded(d, box, r, f): d.rounded_rectangle(box, r, fill=f)

@lru_cache(2)
def strip(w=330, h=132):
    q = Image.new("RGBA", (w + 40, h + 40)); d = ImageDraw.Draw(q); rounded(d, (20, 20, 20 + w, 20 + h), 58, (*PLASTER, 255)); rounded(d, (20 + w * .33, 32, 20 + w * .67, 8 + h), 14, (*shade(PLASTER, 18), 255))
    for x in (.12, .2, .8, .88):
        for y in (.3, .7): d.ellipse((20 + w * x - 6, 20 + h * y - 6, 20 + w * x + 6, 20 + h * y + 6), fill=(*shade(PLASTER, -26), 255))
    return q

def bare(sh, t, loud, also):
    """His finger, her hand, and nothing under the plaster."""
    im = blur().copy(); d = ImageDraw.Draw(im); s = SKIN_R; dk = shade(s, -20)
    rounded(d, (330, 1330, 900, 2100), 150, s); rounded(d, (390, 640, 610, 1560), 110, s)                          # the finger, and the rest of his hand
    for i in range(3): rounded(d, (600 + i * 95 - 10, 1270 + i * 26, 690 + i * 95, 1560), 46, s if i % 2 else shade(s, -7))
    rounded(d, (440, 668, 560, 800), 56, shade(s, 14)); [d.line((430, y, 570, y), fill=dk, width=7) for y in (1150, 1172)]; rounded(d, (300, 1450, 640, 1590), 70, shade(s, -9))
    u = min(1, max(0, (t - .55) / .5)); u = u * u * (3 - 2 * u); hand = min(1, t / .35); hand = hand * (2 - hand)
    x, y, a = 500 + 330 * u, 940 - 210 * u, 26 * u; q = strip().rotate(a, Image.BICUBIC, expand=True); im.paste(q, (round(x - q.width / 2), round(y - q.height / 2)), q); d = ImageDraw.Draw(im)
    hx, hy = x + 150 + 520 * (1 - hand), y - 30 * u; s = SKIN_N                                                     # hers
    rounded(d, (hx + 130, hy - 40, hx + 900, hy + 420), 150, s); rounded(d, (hx - 30, hy - 78, hx + 420, hy + 22), 50, shade(s, 6)); rounded(d, (hx - 20, hy + 16, hx + 380, hy + 118), 50, shade(s, -10))
    if t > 1.15: # clean as a whistle
        v = min(1, (t - 1.15) / .2)
        for i in range(6): b = i * math.pi / 3 + .3; r0, r1 = 150, 150 + 62 * v; d.line((500 + math.cos(b) * r0 * 1.05, 940 + math.sin(b) * r0, 500 + math.cos(b) * r1 * 1.05, 940 + math.sin(b) * r1), fill=(255, 255, 255), width=12)
    return zoomed(im, 1.0 + .08 * t / sh["len"], .45, .48)

def stick(sh, t, loud, also):
    """The plaster goes on the back of her hand."""
    im = blur().copy(); d = ImageDraw.Draw(im); s = SKIN_N
    rounded(d, (400, 1500, 760, 2100), 90, shade(s, -5)); rounded(d, (290, 1000, 830, 1640), 170, s)
    for i, (x, y) in enumerate(((300, 720), (432, 620), (564, 640), (696, 760))): rounded(d, (x, y, x + 122, 1200), 60, s); rounded(d, (x + 28, y + 16, x + 94, y + 92), 30, shade(s, 14))
    for x in (428, 560, 692): d.line((x, 1010, x, 1110), fill=shade(s, -20), width=7)
    rounded(d, (170, 1130, 420, 1260), 62, s)
    u = min(1, t / .75); u = u * u * (3 - 2 * u); away = min(1, max(0, (t - 1.25) / .4)); press = math.sin(min(1, max(0, (t - .78) / .35)) * math.pi)
    x, y = 560 + 420 * (1 - u), 1300 - 420 * (1 - u) + 10 * press; q = strip().rotate(-9 + 24 * (1 - u), Image.BICUBIC, expand=True); im.paste(q, (round(x - q.width / 2), round(y - q.height / 2)), q); d = ImageDraw.Draw(im)
    s = SKIN_R; hx, hy = x + 105 + 640 * away * away, y - 60 - 160 * away
    rounded(d, (hx + 150, hy - 190, hx + 960, hy + 330), 160, s); rounded(d, (hx - 20, hy - 60, hx + 460, hy + 60), 60, shade(s, 6)); rounded(d, (hx + 20, hy + 54, hx + 420, hy + 168), 56, shade(s, -10))
    return zoomed(im, 1.02 + .06 * t / sh["len"], .5, .6)

def behind(sh, t, loud, also):
    """The two of them from behind, and the sea."""
    im = place("beach").copy().convert("RGB"); k = 8.6; g = 2960; clock = t + sh["start"]; S = 2
    def back(who, x, lean):
        q = Image.new("RGBA", (1100, 1300)); d = ImageDraw.Draw(q); X = lambda a: 550 + a * k; Y = lambda b: 1250 + (b + 30) * k
        rr = lambda l, tp, r, b, f, c=4: d.rounded_rectangle((X(l), Y(tp), X(r), Y(b)), c * k, fill=f); po = lambda p, f: d.polygon([(X(a), Y(b)) for a, b in p], fill=f)
        skin = SKIN_N if who == "nova" else SKIN_R; top = casual.BEACH[who][0][1]; hair = casual.HAIR[who]
        rr(-28, -62, 28, -30, top, 8); rr(-8, -66, 8, -54, shade(skin, -12), 3); [rr(a, -84, a + 5, -74, skin, 2) for a in (-25, 20)]; rr(-22, -102, 22, -58, skin, 10)
        if who == "rook":
            rr(-23, -108, 23, -62, hair, 9)
            for a, h, c in ((-18, 112, -6), (-8, 117, -3), (3, 116, 5), (14, 112, 8)): po([(a - 8, -103), (a + c, -h), (a + 8, -103)], hair)
            rr(18, -56, 28.6, -46, (240, 236, 228), 1.5)
        else:
            rr(-22.6, -104, 22.6, -64, hair, 9); rr(-8, -98, 8, -50, shade(hair, 12), 6); rr(-7, -82, 7, -78, (196, 70, 74), 1)
            rr(-21, -117, 21, -96, (232, 204, 144), 11); rr(-21, -101, 21, -96, (188, 74, 62), 1); d.ellipse((X(-37), Y(-99), X(37), Y(-91)), fill=(222, 190, 126))
        q = q.rotate(lean, Image.BICUBIC, center=(550, 1250)); im.paste(q, (round(x - 550), round(g - 30 * k - 1250 + math.sin(clock * 2 + len(who)) * 3)), q)
    u = min(1, max(0, (t - .7) / .9)); u = u * u * (3 - 2 * u)
    back("nova", W - 34 * k, -7 * u); back("rook", W + 34 * k, 1.5 * u); d = ImageDraw.Draw(im); c = (232, 168, 62); x0, x1 = W - 82 * k, W + 82 * k
    d.ellipse((x0 - 60, g - 60, x1 + 60, g + 90), fill=(214, 178, 122)); [d.rectangle((x - 18, g - 60, x + 18, g + 20), fill=(112, 74, 48)) for x in (x0 + 60, x1 - 60)]
    d.rounded_rectangle((x0, g - 60 * k, x1, g - 5 * k), 9 * k, fill=c); d.rounded_rectangle((x0, g - 20 * k, x1, g - 5 * k), 5 * k, fill=shade(c, -26)); d.line((W, g - 58 * k, W, g - 21 * k), fill=shade(c, -30), width=8); d.line((x0 + 50, g - 50 * k, x1 - 50, g - 50 * k), fill=shade(c, -18), width=6)
    return zoomed(im, 1.34 - .16 * t / sh["len"], .5, .62)

def thumb(im, sh, t):
    """Still up."""
    if t < sh["up"]: return im
    x, y = next((x, y) for n, x, y in track(sh["scene"])[round((sh["from"] + t) * ep.FPS)] if n == "ROOK"); u = min(1, (t - sh["up"]) / .16); r = 104 * (u * (2 - u)); y -= 200; d = ImageDraw.Draw(im); f = lambda *b: tuple(v * r / 100 + (x, y)[i % 2] for i, v in enumerate(b))
    if r < 10: return im
    d.polygon([(x - 26, y + r * .8), (x + 26, y + r * .8), (x, y + r * 1.45)], fill=GOLD); d.ellipse(f(-100, -100, 100, 100), fill=GOLD); s = SKIN_R
    d.rounded_rectangle(f(-34, -8, 48, 58), 14, fill=s); d.rounded_rectangle(f(-32, -66, -2, 20), 13, fill=s); [d.line(f(4, v, 46, v), fill=shade(s, -34), width=5) for v in (9, 25, 41)]; d.rounded_rectangle(f(-62, -6, -38, 60), 6, fill=(66, 74, 88)); return im

def dusk(im, sh, t):
    r, g, b = im.convert("RGB").split(); return Image.merge("RGB", [r.point(lambda v: int(v * .8)), g.point(lambda v: int(v * .84)), b.point(lambda v: min(255, int(v * 1.08 + 6)))])

def lighter(im, sh, t): return im.convert("RGB").point(LUT)
LUT = [min(255, int(255 * (v / 255) ** .66 * 1.08)) for v in range(256)] * 3

def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]; S = dict(sea=.011)
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **{**S, **k})
    Q = lambda who, n, face, **k: dict(kind="close", who=who, len=n, face=face, **{**S, **k})
    O = lambda draw, n, **k: dict(kind="own", draw=draw, len=n, **{**S, **k})
    G_ = lambda scene, frm, n, **k: dict(kind="game", scene="ep9-" + scene, **{"from": frm}, len=n, **k)
    v1, v5, v7, v12 = "01-nova-a", "05-nova-a", "07-nova-a", "12-rook-a"; c1 = word(v1, 7) - .15; c5 = word(v5, 8) - .06; a, b, c = word(v7, 6) - .1, word(v7, 7) - .04, word(v7, 9) - .04
    shots = [
        dict(kind="close", who="nova", voice=v1, at=.1, w1=7, len=.1 + c1, face=[(0, "peace")], pose="drink", gold=("off",), zoom=(1.0, 1.06), **S),
        O(peek, L(v1) - c1 + .85, voice=v1, carry=1, at=-c1, w0=7, who="nova", slide=.25, faces=[[(0, "peace")], [(0, "peek")]], gold=("rook",)),
        O(peek, .02 + L("02-rook-a") + .2, voice="02-rook-a", at=.02, who="rook", slide=-9, faces=[[(0, "peace")], [(0, "peek")]]),
        O(peek, .3 + L("03-nova-a") + .45, voice="03-nova-a", at=.3, who="nova", slide=-9, faces=[[(0, "shut")], [(0, "peek"), (.62, "hurt")]], gold=("no",)),
        C("rook", "04-rook-a", [(0, "grave")], pose="finger", at=.3, after=.55, gold=("emergency",), zoom=(1.0, 1.08)),
        dict(kind="close", who="nova", voice=v5, at=.12, len=.12 + c5, face=[(0, "oneeye"), (1.1, "tired")], gold=("shot",), **S),
        G_("fine", .5, 3.5, voice=v5, carry=1, at=-c5, w0=6, hold=.9, tags=("ROOK", "NOVA"), gold=("fine",), up=.85, over=thumb, guns=.7),
        C("rook", "06-rook-a", [(0, "grave"), (word("06-rook-a", 4) - .1, "hurt")], pose="finger", after=.35, gold=("different", "paper", "cut"), zoom=(1.02, 1.1)),
        dict(kind="close", who="nova", voice=v7, at=.1, w1=7, len=.1 + a, face=[(0, "skyward")], gold=("river",), **S),
        G_("river", .2, b - a, voice=v7, carry=1, at=-a, w1=7, tags=("ROOK", "NOVA"), gold=("river",), over=lighter),
        G_("fire", .5, c - b, voice=v7, carry=1, at=-b, w0=7, w1=9, tags=("ROOK", "NOVA"), gold=("fire",), guns=.7),
        G_("kitchen", .35, max(1.5, L(v7) - c + .8), voice=v7, carry=1, at=-c, w0=9, hold=.9, tags=("ROOK", "NOVA"), gold=("kitchen",), guns=.7),
        C("rook", "08-rook-a", [(0, "sulky")], pose="shrug", after=.3, gold=("not",)),
        O(bare, 2.2),
        C("nova", "09-nova-a", [(0, "looks"), (word("09-nova-a", 1) - .1, "puzzled")], after=.25, gold=("no",)),
        C("rook", "10-rook-a", [(0, "caught")], pose="bare", at=.45, after=.35, zoom=(1.03, 1.06)),
        C("nova", "11-nova-a", [(0, "puzzled"), (.7, "gentle")], after=.3, gold=("why",)),
        C("rook", v12, [(0, "sea"), (word(v12, 7) - .25, "sea"), (word(v12, 9), "toher")], at=.5, after=.35, gold=("nobody", "you"), zoom=(1.0, 1.1)),
        G_("alone", 1.3, 5.6, tags=("NOVA", "ROOK"), over=dusk, guns=.6),
        O(two, .25 + L("13-rook-a") + .45, voice="13-rook-a", at=.25, who="rook", faces=[[(0, "struck")], [(0, "toher")]], poses=("knees", "knees"), zoom=(1.36, 1.44), gold=("hurt",)),
        C("nova", "14-nova-a", [(0, "struck"), (.9, "sinks"), (1.75, "down")], at=2.0, after=1.0, gold=("everywhere",), zoom=(1.0, 1.16)),
        O(stick, 1.9),
        C("rook", "15-rook-a", [(0, "athand"), (word("15-rook-a", 1) - .1, "warm")], after=.35, gold=("fixed",), zoom=(1.03, 1.08)),
        C("nova", "16-nova-a", [(0, "athand"), (.62, "laughing"), (.35 + L("16-nova-a") + .1, "after")], at=.35, after=.75, w1=0, zoom=(1.02, 1.08)),
        O(behind, 3.0, sea=.015),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep9-day-off", ("13-rook-a", "end"))
