#!/usr/bin/env python3
"""Episode 10, "Three": on the field, in a snowstorm. The talking bubbles are episode 7's, with snow on them.
  python3 episode10.py [--sheet]     out/ep10-three.mp4, or one picture of every shot"""
from functools import lru_cache
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import episode as ep, episode7 as e7
from episode import DARK, FPS, GOLD, H, W, font, voice
ep.use("10-three"); ep.RAIN = 0
ep.E.update(eager=dict(wide=.6, brows=(3, .6, 3, .6), mouth="smile"), dry=dict(lid=.4, gaze=(3, 0), brows=(-.6, .4, 1.8, 1.4), mouth="flat"), oops=dict(gaze=(-3, 1), brows=(3, -.4, 3, -.4), mouth="teeth", extra="sweat"), calm=dict(lid=.2, brows=(1, .2, 1, .2), mouth="flat"),
            cheery=dict(brows=(2.6, .4, 2.6, .4), mouth="smile"), steady=dict(brows=(-.6, .4, -.6, .4), mouth="flat"), uneasy=dict(gaze=(3, 0), wide=.3, brows=(2.8, -.6, 2.8, -.6), mouth="flat"), uneasyL=dict(gaze=(-3, 0), wide=.3, brows=(2.8, -.6, 2.8, -.6), mouth="flat"),
            dreamy=dict(lid=.35, gaze=(0, -2.4), brows=(2, .2, 2, .2), mouth="smile"), sleepy=dict(lid=.62, brows=(1.6, -.8, 1.6, -.8), mouth="flat"), curious=dict(gaze=(0, -2), brows=(2.4, .4, 2.4, .4), mouth="smile"), knows=dict(wide=.5, brows=(3.2, -.8, 3.2, -.8), mouth="flat"),
            urgent=dict(wide=.7, brows=(3, -.6, 3, -.6), mouth="open"), lostit=dict(wide=.7, gaze=(-2, 1), brows=(3.4, -.8, 3.4, -.8), mouth="flat"), hears=dict(wide=1, gaze=(4, 0), brows=(3.2, 1, 3.2, 1), mouth="small"),
            weak=dict(lid=.5, brows=(2.4, -.8, 2.4, -.8), mouth="smile"), warm=dict(brows=(2.6, -.4, 2.6, -.4), mouth="smile", low=.2), glad=dict(shut="happy", brows=(2.6, 0, 2.6, 0), mouth="smile"), psst=dict(gaze=(4, 0), brows=(2.6, 1.6, 2.6, 1.6), mouth="smirk"), stare=dict(gaze=(4, 0), wide=.7, brows=(-1.6, .8, -1.6, .8), mouth="flat"))

plain = e7.face
@lru_cache(400)
def snowy(who, expr, pose, mouth, lids, r):
    """Snow has settled on whatever they wear on their head."""
    f = plain(who, expr, pose, mouth, lids, r).copy(); a = np.asarray(f)[..., 3]; d = ImageDraw.Draw(f); s = r / 226
    for x in range(0, 2 * r):
        c = np.flatnonzero(a[:, x] > 128)
        if len(c) and c[0] < r * .62: k = (15 + 7 * math.sin(x / s * .09) + 4 * math.sin(x / s * .23)) * s; d.line((x, c[0] - 3 * s, x, c[0] + k), fill=(248, 251, 255, 255))
    return f
e7.face = snowy

@lru_cache(4)
def radio(on, r): return ep.radio_set(on).convert("RGB").crop((170, 640, 910, 1380)).resize((2 * r, 2 * r), Image.LANCZOS)

def command(im, b, t, loud):
    u = min(1, max(0, t - b.get("t", 0)) / .14); r = round(b["r"] * u * (2 - u)); x, y = b["at"]
    if r < 20: return
    d = ImageDraw.Draw(im)
    for i in range(3 if loud > .12 else 0): q = r + 34 + i * 30 + loud * 10; d.arc((x - q, y - q, x + q, y + q), -62, 62, fill=GOLD, width=10); d.arc((x - q, y - q, x + q, y + q), 118, 242, fill=GOLD, width=10)
    d.ellipse((x - r - 11, y - r - 11, x + r + 11, y + r + 11), fill=GOLD); im.paste(radio(loud > .15, r), (x - r, y - r), e7.disc(r))
    if r > 120: f = font(46); n = f.getlength("COMMAND") / 2 + 20; d.rounded_rectangle((x - n, y + r - 30, x + n, y + r + 34), 12, fill=GOLD); d.text((x, y + r + 2), "COMMAND", font=f, fill=DARK, anchor="mm")

def slots(im, sh, t, loud):
    """Four went out: a place for each of them."""
    d = ImageDraw.Draw(im); y = sh.get("row", 1500)
    for i, who in enumerate(("vega", "drake", "bishop", "wren")):
        x, s = 150 + 260 * i, sh["slots"].get(who)
        if s is None or t < s[0]:
            for q in range(0, 360, 30): d.arc((x - 108, y - 108, x + 108, y + 108), q + t * 20, q + 17 + t * 20, fill=GOLD if who != "wren" else (222, 74, 60), width=9)
            if who == "wren" and sh.get("miss") is not None and t > sh["miss"]: d.text((x, y), "?", font=font(130), fill=(222, 74, 60), anchor="mm")
        else:
            e7.bubble(im, dict(who=who, at=(x, y), face=s[1], r=108, dry=1, quiet=1, bg=(104, 126, 148), t=(s[0], 99)), sh, t, loud if sh.get("who") == who else 0.); d = ImageDraw.Draw(im)
            if t > s[0] + .1: f = font(38); d.rounded_rectangle((x - 74, y + 92, x + 74, y + 142), 10, fill=GOLD); d.text((x, y + 117), who.upper(), font=f, fill=DARK, anchor="mm")

def top(im, sh, t):
    loud = 0.
    if "voice" in sh: e = voice(sh["voice"])[1]; i = int((t - sh["at"]) * FPS); loud = float(e[i]) if 0 <= i < len(e) else 0.
    if "slots" in sh: slots(im, sh, t, loud)
    for b in sh["bubbles"]:
        if b["who"] == "command": command(im, b, t, loud)
        else: e7.bubble(im, b, sh, t, loud if b.get("talks") else 0.)
    return im

@lru_cache(1)
def rim():
    m = Image.new("L", (W // 8, H // 8), 255); ImageDraw.Draw(m).ellipse((-10, 28, W // 8 + 10, 190), fill=0); return np.asarray(m.filter(ImageFilter.GaussianBlur(22)).resize((W, H), Image.BICUBIC), np.float32) / 255

def storm(im, sh, t):
    """The cold, the white, and the snow going sideways. [snow]: how hard, from and to."""
    a, b = sh.get("snow", (1, 1)); k = a + (b - a) * min(1, t / sh["len"]); im = im.convert("RGB"); clock = t + sh["start"]
    x = np.asarray(im, np.float32) * np.array([1 - .09 * k, 1 - .035 * k, 1.0], np.float32); v = np.clip(rim() * .8 * k + max(0, k - 1), 0, 1)[..., None]; x = x * (1 - v) + np.array([238, 243, 250], np.float32) * v
    im = Image.fromarray(np.clip(x, 0, 255).astype(np.uint8)); d = ImageDraw.Draw(im)
    for i in range(int(110 * min(1, k))):
        p, q = i * .6180339 % 1, i * .7548776 % 1; s = 900 + 900 * q; X = (p * 1500 + clock * s) % 1500 - 200; Y = (q * 2300 + clock * s * .42) % 2300 - 200; l = 26 + 46 * p
        d.line((X, Y, X - l, Y - l * .42), fill=(255, 255, 255) if i % 3 else (190, 206, 224), width=3 + i % 4)
    return im

def plan():
    B = lambda who, at, *face, **k: dict(who=who, at=at, face=list(face), dry=1, bg=(104, 126, 148), **k)
    R = lambda at=(540, 1470), t=0, r=200: dict(who="command", at=at, t=t, r=r)
    clock = {}; shots = []
    def G(scene, a, n, *bubbles, **k):
        """[a]: where in the clip, or None to carry on from its last shot. [n]: how long, or with a voice, how long after its last word."""
        a = clock.get(scene, 0) if a is None else a
        if "voice" in k: n += k["at"] + len(voice(k["voice"])[1]) / FPS
        clock[scene] = a + n
        shots.append({**dict(kind="game", scene="ep10-" + scene, len=n, bubbles=bubbles, over=storm, top=top, guns=.5, wind=.014), "from": a, **k})
    F = lambda at, e: (at, [(0, e)]); three = lambda e: dict(vega=F(-1, e), drake=F(-1, e), bishop=F(-1, e))
    all4 = ("VEGA", "DRAKE", "BISHOP", "WREN"); lo = (540, 1450)
    G("pass", .3, .1, B("drake", (800, 1370), (0, "eager"), talks=1), voice="01-drake-a", at=.1, gold=("red", "barrels"), tags=all4, snow=(.12, .12), wind=.004)
    G("pass", None, .1, B("vega", (800, 1370), (0, "dry"), talks=1, pop=1), voice="02-vega-a", at=.05, gold=("quietly",), tags=all4, snow=(.12, .12), wind=.004)
    G("pass", None, 7.35 - clock["pass"], guns=1, tags=all4, snow=(.12, .2), wind=.005)
    G("pass", None, .3, B("drake", (800, 1370), (0, "oops"), talks=1, pop=1), voice="03-drake-a", at=.1, gold=("quieter",), tags=all4, snow=(.2, .35), wind=.008)
    G("pass", None, 1.9, snow=(.35, 2.0), wind=.018, guns=.3)
    G("count", .2, .25, R(), voice="04-command-a", at=.5, gold=("four", "count"), snow=(1.9, .9), wind=.02)
    row = dict(vega=F(.12, "calm"))
    G("count", None, .05, slots=dict(row), who="vega", voice="05-vega-a", at=.0, tags=("VEGA",), gold=("one",))
    G("count", None, .05, slots=dict(row, vega=F(-1, "calm"), drake=F(0, "cheery")), who="drake", voice="06-drake-a", at=.0, tags=("DRAKE",), gold=("two",))
    G("count", None, .0, slots=dict(vega=F(-1, "calm"), drake=F(-1, "cheery"), bishop=F(.1, "steady")), who="bishop", voice="07-bishop-a", at=.0, tags=("BISHOP",), gold=("three",))
    G("count", None, 2.1, slots=dict(vega=[-1, [(0, "calm"), (.9, "uneasy")]], drake=[-1, [(0, "cheery"), (1.2, "uneasy")]], bishop=[-1, [(0, "steady"), (.7, "uneasy")]]), miss=.6, tags=("VEGA", "DRAKE", "BISHOP"), wind=.02)
    G("count", None, .3, R((540, 1215), r=150), slots=three("uneasy"), miss=-1, voice="08-command-a", at=.1, gold=("three",))
    G("lost", .2, .25, B("wren", lo, (0, "calm"), t=(.3, 99), talks=1), voice="09-wren-radio-a", at=.7, gold=("little", "lost"), tags=("WREN",), wind=.018)
    G("count", None, .1, B("drake", lo, (0, "curious"), talks=1, pop=1), voice="10-drake-a", at=.05, gold=("how",), tags=("DRAKE", "VEGA", "BISHOP"))
    G("lost", None, .3, B("wren", lo, (0, "dreamy"), talks=1), voice="11-wren-radio-a", at=.15, gold=("white", "pretty"), tags=("WREN",), wind=.018)
    G("count", None, .45, B("vega", lo, (0, "knows"), talks=1, r=250, pop=1), voice="12-vega-a", at=.6, gold=("bad",), tags=("VEGA", "DRAKE", "BISHOP"))
    G("tracks", .4, 2.2, B("vega", (820, 1500), (0, "knows"), t=(1.0, 99), r=170, quiet=1), tags=("VEGA",))
    G("tracks", None, .2, R((800, 1480)), voice="13-command-a", at=.1, gold=("wren", "talking"), tags=("VEGA", "DRAKE", "BISHOP"))
    clock["lost"] = 9.0
    G("lost", None, .3, B("wren", lo, (0, "sleepy"), talks=1), voice="14-wren-radio-a", at=.1, gold=("sit", "down"), tags=("WREN",), wind=.018)
    G("tracks", None, .15, B("bishop", (800, 1500), (0, "urgent"), talks=1, pop=1), voice="15-bishop-a", at=.05, gold=("don't", "dinner"), tags=("VEGA", "DRAKE", "BISHOP"))
    G("tracks", None, 12.6 - clock["tracks"], B("vega", (540, 1500), (0, "lostit"), t=(1.4, 99), r=190, quiet=1), tags=("VEGA", "DRAKE", "BISHOP"), snow=(1, 1.15), wind=.018)
    G("tracks", None, .15, B("vega", lo, (0, "lostit"), (.45, "hears"), r=250), voice="16-wren-a", at=.35, gold=("soup",), wind=.008, snow=(1.1, 1))
    G("tracks", None, 17.0 - clock["tracks"], tags=all4, wind=.014)
    G("tracks", None, .2, B("wren", (300, 1450), (0, "weak"), talks=1, pop=1), voice="17-wren-a", at=.1, gold=("calm",), tags=all4, wind=.012, snow=(.9, .8))
    G("tracks", None, .3, B("vega", (780, 1450), (0, "warm"), talks=1, pop=1), voice="18-vega-a", at=.1, gold=("knew",), tags=all4, wind=.012, snow=(.8, .8))
    G("home", .2, .15, R((540, 1215), r=150), slots=dict(vega=F(-1, "steady"), drake=F(-1, "cheery"), bishop=F(-1, "steady")), voice="19-command-a", at=.3, gold=("count",), snow=(1, .8), wind=.012)
    G("home", None, .75, slots=dict(vega=F(-1, "warm"), drake=F(-1, "cheery"), bishop=F(-1, "warm"), wren=[.2, [(0, "weak"), (.9, "glad")]]), who="wren", voice="20-wren-a", at=.1, gold=("four",), tags=all4, snow=(.8, .6), wind=.01)
    G("home", None, .15, R(), voice="21-command-a", at=.55, gold=("good", "soup"), tags=all4, snow=(.6, .35), wind=.008)
    G("home", None, .1, B("drake", (800, 1470), (0, "psst"), talks=1, pop=1), voice="22-drake-a", at=.1, gold=("onion",), tags=all4, snow=(.35, .3), wind=.006)
    G("home", None, 1.5, B("vega", (290, 1470), (0, "stare"), pop=1, r=190), B("drake", (800, 1470), (0, "psst"), (.5, "oops")), tags=all4, snow=(.3, .25), wind=.006)
    shots.append(dict(kind="end", len=1.0)); t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    for k, v in clock.items(): print(k, round(v, 1), end="  ")
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep10-three", [("12-vega-a", "16-wren-a"), ("17-wren-a", "end")])
