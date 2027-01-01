#!/usr/bin/env python3
"""Episode 11, "Not the same": SL News. One shot, three guards, three answers. The studio is news.py's.
  python3 episode11.py [--sheet]     out/ep11-not-the-same.mp4, or one picture of every shot"""
from functools import lru_cache
import math, sys
from PIL import Image, ImageDraw, ImageFilter
import acting, casual, episode as ep, news
from episode import DARK, FPS, GOLD, H, W, caption_layer, font, track, voice
from news import NAVY, RED, WHITE, T, studio
ep.use("11-not-the-same"); ep.RAIN = 0
ep.E.update(ask=dict(brows=(-.6, 1.6, 2.4, .6), mouth="flat"), sure=dict(brows=(1.4, 0, 1.4, 0), mouth="smile"), sly=dict(gaze=(-1, 3), lid=.25, brows=(2.6, .6, 2.6, .6), mouth="smirk"), still=dict(gaze=(0, 2), wide=.4, brows=(3, -.4, 3, -.4), mouth="flat"),
            reads=dict(brows=(-.4, .5, -.4, .5), mouth="flat"))
TICKER = "ROOK IS MISSING.  SO ARE THE SANDWICHES.   •   COMMAND HAS NO COMMENT   •   THE WIND SAYS IT WASN'T HIM   •   WANTED: ONE NEW DOOR   •   "

# ---------------------------------------------------------------- the guard: one face, three men

@lru_cache(200)
def guard_img(mood, pose, lids, talk, k, dx, dy):
    """The mask moves when he talks; all he's got to act with is his eyes."""
    p = acting.soldier("knox", "neutral", pose); d = ImageDraw.Draw(p); rr = lambda l, t, r, b, f, q=4: casual.rr(d, l, t, r, b, f, q)
    wide = dict(scared=1.8, bold=-.6, start=1.2).get(mood, 0); inner, outer = dict(plain=(0, 0), bold=(-2.8, 1.8), careful=(1, 0), scared=(2.8, -1.6), proud=(-1.4, 2.2), glad=(2.4, .6), start=(2.6, 1)).get(mood, (0, 0))
    rr(-26, -112, 26, -56, (40, 42, 46), 11); rr(-21, -87.5, 21, -72, (214, 164, 126), 4)
    for s in (-1, 1):
        if mood == "glad" or lids == 2: d.arc((casual.X(s * 9 - 4.5), casual.Y(-82 - (1 if mood == "glad" else 4)), casual.X(s * 9 + 4.5), casual.Y(-76 - (1 if mood == "glad" else 4))), 190 if mood == "glad" else 10, 350 if mood == "glad" else 170, fill=DARK, width=26)
        else:
            rr(s * 9 - 3.8, -84 - wide, s * 9 + 3.8, -76 + wide, WHITE, 2.4); rr(s * 9 - 2 + dx, -82.4 + dy, s * 9 + 2 + dx, -77.4 + dy, DARK, 1.5)
            if lids == 1 or mood == "careful": rr(s * 9 - 4.4, -85, s * 9 + 4.4, -82 if lids != 1 else -80, (196, 148, 112), 1)
        d.line((casual.X(s * 4), casual.Y(-88.6 - inner), casual.X(s * 15), casual.Y(-88.6 - outer)), fill=(24, 24, 26), width=30)
    if talk: casual.rr(d, -5 - talk, -67.5 - talk * .6, 5 + talk, -64.5 + talk * .8, (24, 25, 28), 2)   # a mouth, behind the cloth
    if mood == "scared": casual.po(d, [(19, -96), (16.6, -90), (21.4, -90)], (128, 200, 240)); casual.el(d, 19, -89.6, 2.5, (128, 200, 240))
    return p.resize((round(1920 * k / 16), round(2048 * k / 16)), Image.LANCZOS)

def guard(im, x, ground, k, mood, t, loud=0., pose="knees", look=(0, 0), seed=0, shake=0.):
    talk = 0 if loud < .12 else 1 if loud < .45 else 2 if loud < .8 else 3
    q = guard_img(mood, pose, ep.lids_at(t, seed) if mood != "scared" else 0, talk, k, *look); im.paste(q, (round(x - q.width / 2 + shake * k), round(ground - 1952 * k / 16 - loud * .9 * k + math.sin(t * 2.1 + seed) * .25 * k)), q)

# ---------------------------------------------------------------- the programme

def bar(im, sh, t):
    """The red tag, the headline and the moving text. Everything a news programme has."""
    clock = sh["start"] + t; d = ImageDraw.Draw(im); y = 1400; kind, head = sh.get("kindof", "BREAKING NEWS"), sh["head"]
    u = min(1, t / .18) if sh.get("fresh") else 1; u = u * (2 - u); f = font(54); n = f.getlength(kind)
    d.rectangle((40, y - 76, 40 + (n + 56) * u, y), fill=RED)
    if u > .95: T(d, (68, y - 38), kind, 54, WHITE)
    d.rectangle((40, y, 40 + (W - 80) * u, y + 130), fill=WHITE); s = 78
    while font(s).getlength(head) > W - 140: s -= 2
    if u > .95: T(d, (70, y + 66), head, s, NAVY)
    strip = Image.new("RGB", (W - 80, 62), NAVY); q = ImageDraw.Draw(strip); l = font(36).getlength(TICKER); x = 180 - clock * 150 % l
    for i in range(3): T(q, (x + i * l, 32), TICKER, 36, WHITE)
    q.rectangle((0, 0, 150, 62), fill=GOLD); T(q, (75, 32), "SL NEWS", 36, DARK, "mm"); im.paste(strip, (40, y + 130)); d = ImageDraw.Draw(im)
    if sh.get("live"):
        d.rounded_rectangle((40, 90, 190, 158), 10, fill=RED if clock % 1 < .7 else (150, 30, 34)); T(d, (115, 125), "LIVE", 50, WHITE, "mm"); T(d, (212, 125), sh["live"], 46, WHITE, stroke_width=5, stroke_fill=(0, 0, 0))
    if "false" in sh and t >= sh["false"]:
        u = min(1, (t - sh["false"]) / .12); z = false_stamp(round(100 + 90 * (1 - u))); im.paste(z, (round(540 - z.width / 2), round(1500 - z.height / 2)), z)
    return im

@lru_cache(20)
def false_stamp(pc):
    z = Image.new("RGBA", (760, 300)); q = ImageDraw.Draw(z); q.rounded_rectangle((12, 12, 748, 288), 24, fill=(255, 255, 255, 240), outline=RED, width=22); T(q, (380, 155), "FALSE", 250, RED, "mm")
    z = z.rotate(9, Image.BICUBIC, expand=True); return z.resize((z.width * pc // 100, z.height * pc // 100), Image.LANCZOS)

@lru_cache(2)
def back():
    im = studio().copy(); return im

@lru_cache(1)
def desk_img():
    im = Image.new("RGBA", (W, H)); news.desk(im); return im
def desk(im, y=0): im.paste(desk_img(), (0, y), desk_img())

def anchor(sh, t, loud, _):
    im = back().copy(); ep.draw_person(im, "journalist", ep.key(sh["face"], t), "knees", W / 2, 1900, 12.5, t + sh["start"] + .6, loud); desk(im)
    z0, z1 = sh.get("zoom", (1.0, 1.05)); return ep.zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .5)

def one(sh, t, loud, _):
    """One guard, close."""
    im = back().copy(); guard(im, W / 2, 1900, 12.5, ep.key(sh["face"], t), t + sh["start"], loud, look=ep.key(sh.get("look", [(0, (0, 0))]), t), seed=sh["no"]); desk(im)
    im = ep.zoomed(im, 1 + .05 * t / sh["len"], .5, .5); number(im, sh["no"], 200, 560); return im

def number(im, no, x, y, s=92):
    d = ImageDraw.Draw(im); n = font(s).getlength(f"No. {no}") / 2 + 24; d.rounded_rectangle((x - n, y - s * .68, x + n, y + s * .68), 14, fill=GOLD); T(d, (x, y + 3), f"No. {no}", s, DARK, "mm")

def three(sh, t, loud, _):
    """All three at the desk, and now and then somebody behind them."""
    im = back().copy(); clock = t + sh["start"]; jolt = 0.
    if "bang" in sh and 0 < t - sh["bang"] < .5: jolt = (.5 - (t - sh["bang"])) * 40 * math.sin(t * 70)
    if "rook" in sh:
        a, expr = sh["rook"]; u = min(1, max(0, t - a) / 1.3); u = u * u * (3 - 2 * u)
        ep.draw_person(im, "rook", expr, "knees", W / 2, 2060 - 750 * u, 8, clock, loud if sh.get("who") == "rook" else 0.); sandwich(im, 790, 1310 - 750 * u + 330)
    for i in range(3):
        l = loud if sh.get("who") in (i + 1, "all") else 0.
        guard(im, 190 + 350 * i, 1700, 6.6, ep.key(sh["moods"][i], t), clock, l, look=ep.key(sh.get("looks", [[(0, (0, 0))]] * 3)[i], t), seed=i + 1)
    desk(im)
    for i in range(3) if sh.get("numbers") else (): number(im, i + 1, 190 + 350 * i, 890, 54)
    z0, z1 = sh.get("zoom", (1.0, 1.03)); im = ep.zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .6)
    return im if not jolt else Image.fromarray(__import__("numpy").roll(__import__("numpy").asarray(im), round(jolt), 0))

def sandwich(im, x, y):
    d = ImageDraw.Draw(im); p = lambda pts, f: d.polygon([(x + a, y + b) for a, b in pts], fill=f)
    d.rounded_rectangle((x - 30, y + 20, x + 50, y + 90), 24, fill=(244, 200, 168))
    p([(-80, 30), (90, 30), (5, -95)], (176, 118, 62)); p([(-62, 22), (72, 22), (5, -78)], (244, 222, 180)); p([(-80, 30), (90, 30), (84, 44), (-74, 44)], (112, 176, 78)); p([(-76, 44), (86, 44), (80, 56), (-70, 56)], (214, 72, 58)); p([(-72, 56), (82, 56), (82, 70), (-72, 70)], (206, 148, 84))

def field(im, sh, t):
    """Over the gameplay: who's who, the gun he lets go of, and the programme."""
    at = [(x, y) for n, x, y in track(sh["scene"]).get(round((sh["from"] + t) * FPS), ()) if n == "RIFLEMAN"]; d = ImageDraw.Draw(im)
    for no, (x, y) in zip(sh.get("nos", ()), at):
        if sh.get("drop") is not None and no == 3: toss(im, x, y, t - sh["drop"], sh.get("big", 1))
        number(im, no, x, y - sh.get("above", 110), 60)
    if "later" in sh: T(d, (W / 2, 1020), sh["later"], 118, GOLD, "mm", stroke_width=10, stroke_fill=(12, 9, 7))
    if "pops" in sh and t > sh["pops"]:                           # and the man himself
        u = min(1, (t - sh["pops"]) / .16); e = voice(sh["voice"])[1]; i = int((t - sh["at"]) * FPS); guard(im, W / 2, 2500 - 560 * u * (2 - u), 9.5, "scared", t, float(e[i]) if 0 <= i < len(e) else 0., shake=.5 * math.sin(t * 40)); d = ImageDraw.Draw(im)
    return bar(im, sh, t)

def toss(im, x, y, t, k):
    """His gun, going over his shoulder."""
    if t < 0: return
    u = min(1, t / .55); g = Image.new("RGBA", (200, 70)); q = ImageDraw.Draw(g); q.rectangle((10, 24, 190, 38), fill=(28, 30, 33)); q.rectangle((20, 24, 80, 50), fill=(44, 46, 50)); q.rectangle((92, 36, 110, 66), fill=(44, 46, 50))
    s = k * (1 + .5 * math.sin(u * math.pi)); g = g.resize((round(200 * s), round(70 * s)), Image.LANCZOS).rotate(90 + 560 * u, Image.BICUBIC, expand=True); X, Y = x + 210 * k * u, y - 30 * k - 90 * k * math.sin(u * math.pi) + 20 * u
    im.paste(g, (round(X - g.width / 2), round(Y - g.height / 2)), g)

# ---------------------------------------------------------------- the shots

def plan():
    L = lambda n: len(voice(n)[1]) / FPS; shots = []
    def S(draw, v=None, at=.06, after=.1, n=None, **k):
        d = dict(kind="own", draw=draw, top=bar, len=n or at + L(v) + after, **k)
        if v: d.update(voice=v, at=at)
        shots.append(d)
    def G(scene, a, n, v=None, at=.1, **k):
        d = {**dict(kind="game", scene="ep11-" + scene, len=n, top=field, guns=.8), "from": a, **k}
        if v: d.update(voice=v, at=at)
        shots.append(d)
    same, plain = "ALL ENEMIES ARE THE SAME", [[(0, "plain")]] * 3
    S(anchor, "01-anchor-a", at=.0, after=.0, head=same, face=[(0, "reads")], gold=("same",), zoom=(1.0, 1.08))
    G("quit", .0, 2.15, "02-guard3-a", at=.5, head=same, nos=(3,), false=.95, drop=.3, big=1.5, pops=.42, above=170, guns=.3, gold=("family",), hold=.6)
    S(anchor, "03-anchor-a", after=.15, head="NOT IN SIEGE LINE", fresh=1, face=[(0, "sure")], gold=("siege", "line"))
    G("three", .15, 4.0, head="ONE SHOT. THREE GUARDS.", fresh=1, live="THE YARD", nos=(1, 2, 3), drop=1.4, big=.9, guns=1)
    S(one, "04-guard1-a", no=1, head="No. 1 IS GOING IN", kindof="THE GUARDS", fresh=1, face=[(0, "bold")], gold=("in",), after=.05)
    G("one", .1, 4.3, head="No. 1 IS GOING IN", kindof="THE GUARDS", live="THE YARD", nos=(1,), guns=.9)
    S(one, "05-guard2-a", no=2, head="No. 2 IS STAYING", kindof="THE GUARDS", fresh=1, face=[(0, "careful")], look=[(0, (2, 0)), (.7, (-2, 0))], gold=("here",), after=.15)
    G("two", .3, 4.0, head="No. 2 IS STAYING", kindof="THE GUARDS", live="A SMALL ROOM", nos=(2,), above=-115)
    G("two", 7.0, 1.7, head="No. 2 IS STILL STAYING", kindof="THE GUARDS", live="A SMALL ROOM", nos=(2,), above=-115, night=1, later="Nine hours later.")
    what = "06-anchor-a"; cut = voice(what)[2][4][1] - .1
    S(three, what, at=.1, n=.1 + cut, head="THREE GUARDS. THREE BRAINS.", fresh=1, live="THE STUDIO", moods=plain, numbers=1, w1=4, gold=("same",))
    shots.append(dict(kind="own", draw=anchor, top=bar, voice=what, carry=1, at=-cut, w0=4, len=L(what) - cut + .15, head="THREE GUARDS. THREE BRAINS.", face=[(0, "ask")], gold=("happened",), zoom=(1.05, 1.1)))
    S(one, "07-guard1-a", no=1, head="BRAVE", kindof="No. 1", fresh=1, face=[(0, "proud")], gold=("brave",), at=.02)
    S(one, "08-guard2-a", no=2, head="CAREFUL", kindof="No. 2", fresh=1, face=[(0, "careful")], look=[(0, (-2, 0)), (1.0, (2, 0))], gold=("careful",), at=.02)
    S(one, "09-guard3-a", no=3, head="ALIVE", kindof="No. 3", fresh=1, face=[(0, "scared"), (.8, "glad")], gold=("alive",), at=.02, after=.45)
    S(three, n=1.5, head="THREE GUARDS. THREE BRAINS.", live="THE STUDIO", bang=.45, moods=[[(0, "proud"), (.5, "start"), (1.1, "plain")], [(0, "careful"), (.5, "start"), (1.1, "plain")], [(0, "glad"), (.5, "scared"), (1.1, "plain")]], looks=[[(0, (0, 0)), (.6, (2, 0)), (1.2, (0, 0))], [(0, (0, 0)), (.6, (-2, 0)), (.85, (2, 0)), (1.2, (0, 0))], [(0, (0, 0)), (.6, (-2, 0)), (1.2, (0, 0))]])
    S(three, "10-guard1-a", at=.1, after=.35, head="THREE GUARDS. THREE BRAINS.", live="THE STUDIO", who="all", moods=plain, gold=("wind",), all3=1)
    S(three, n=1.7, head="THREE GUARDS. ONE WIND.", fresh=1, live="THE STUDIO", rook=(.15, "still"), moods=plain)
    S(three, "13-rook-a", at=.05, after=.9, head="THREE GUARDS. ONE WIND.", live="THE STUDIO", who="rook", rook=(-9, "sly"), moods=plain, gold=("wind",), looks=[[(0, (0, 0)), (2.1, (0, -1.4))]] * 3, zoom=(1.03, 1.12))
    shots.append(dict(kind="end", len=1.0)); t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    return shots, t

# ---------------------------------------------------------------- the sound a news programme makes

plain_mix = ep.mix
def mix(shots, total, music):
    import numpy as np
    SR = ep.SR; out = plain_mix(shots, total, music); fx = np.zeros(len(out)); rng = np.random.default_rng(3)
    def add(a, t): i = int(t * SR); a = a[:max(0, len(out) - i)]; fx[i:i + len(a)] += a
    def note(f, l, v, d=6): x = np.arange(int(l * SR)) / SR; return (np.sin(2 * np.pi * f * x) + .4 * np.sin(4 * np.pi * f * x) + .2 * np.sin(6 * np.pi * f * x)) * np.exp(-d * x) * np.minimum(1, x / .004) * v
    def thump(v): x = np.arange(int(.5 * SR)) / SR; return (np.sin(2 * np.pi * (48 * x + 9 * (1 - np.exp(-18 * x)))) * np.exp(-8 * x) + rng.normal(size=len(x)) * np.exp(-60 * x) * .5) * v
    for s in shots:
        if s.get("fresh"):                                       # a new headline: two quick notes
            for i, f in enumerate((587, 880)): add(note(f, .4, .022, 11), s["start"] + i * .09)
        if "false" in s: add(thump(.1), s["start"] + s["false"] + .08)
        if "bang" in s: add(thump(.5), s["start"] + s["bang"]); z = rng.normal(size=int(.7 * SR)); x = np.arange(len(z)) / SR; add(np.sin(2 * np.pi * 1900 * x) * np.exp(-14 * x) * .05 + z * np.exp(-9 * x) * .05, s["start"] + s["bang"] + .12)
        if s.get("all3"):                                        # the other two, at the same moment
            w0 = voice(s["voice"])[2][0][1]
            for n in ("11-guard2-a", "12-guard3-a"): add(voice(n)[0] * .8, s["start"] + s["at"] + w0 - voice(n)[2][0][1])
    for s in shots[:1]: add(note(147, 1.2, .05, 3), 0); add(note(294, 1.2, .025, 3), 0)
    end = shots[-1]["start"]; beat = .5; t = 0                     # the clock under a news programme, until the noise
    stop = next(s["start"] + s["bang"] for s in shots if "bang" in s)
    while t < stop - .2: add(note(98 if int(t / beat) % 4 else 147, .3, .022, 12), t); add(note(1760, .05, .004, 60), t + beat / 2); t += beat
    return out + fx
ep.mix = mix

if __name__ == "__main__": ep.main(plan, "ep11-not-the-same", None)
