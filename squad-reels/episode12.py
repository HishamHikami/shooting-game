#!/usr/bin/env python3
"""Episode 12, "Nine minutes": Maya, the journalist of episode 7, tells us about the night they came for her.
  python3 episode12.py [--sheet]     out/ep12-nine-minutes.mp4, or one picture of every shot
The night is episode 7's own gameplay, seen closer and following her."""
from functools import lru_cache
import json, math, os, subprocess
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
import casual, episode as ep, episode7 as e7, news
from episode import DARK, FPS, GOLD, H, W, font, track, voice
from news import T, WHITE
casual.CITY["journalist"] = (("open", (74, 128, 142), WHITE, 1), ("long", (58, 60, 78)), "trainers", "press")   # that night
casual.HOME["journalist"] = (("knit", (236, 226, 208), (214, 176, 140), 1), ("long", (58, 60, 78)), "trainers", None)
casual.HOME["rook"] = (("tee", (214, 226, 232), (190, 206, 214), 0), ("long", (190, 206, 214)), "socks", None); casual.BANDAGED.add("rook")
VD = ep.HERE + "/voices/12-nine-minutes"; ep.RAIN = 0
ep.E.update(warm=dict(brows=(2, .2, 2, .2), mouth="smile"), flat=dict(lid=.15, brows=(.6, .4, .6, .4), mouth="flat"), amused=dict(brows=(1.2, 0, 3, 2.4), mouth="smirk"), honest=dict(gaze=(-1, 2), brows=(2.6, -.6, 2.6, -.6), mouth="flat"), admit=dict(wide=.2, brows=(2.8, -.8, 2.8, -.8), mouth="smile"),
            hurt=dict(gaze=(0, 2.4), lid=.25, brows=(3, -1, 3, -1), mouth="flat"), shutsad=dict(shut="line", brows=(3, -1, 3, -1), mouth="flat"), fond=dict(gaze=(2, -1), brows=(2.4, -.2, 2.4, -.2), mouth="smile"), giggle=dict(shut="happy", brows=(2.8, 0, 2.8, 0), mouth="smile"), promise=dict(lid=.1, brows=(2, 0, 2, 0), mouth="smile"),
            patient=dict(lid=.42, gaze=(-2, 0), brows=(2.4, -.6, 2.4, -.6), mouth="smile"), faint=dict(lid=.5, brows=(2.6, -.8, 2.6, -.8), mouth="smile"), near=dict(gaze=(-3, 2), brows=(3, -.8, 3, -.8), mouth="flat"))

plain_face = e7.face
def that_night(who, expr, pose, mouth, lids, r):
    if who != "journalist": return plain_face(who, expr, pose, mouth, lids, r)
    real = casual.person; casual.person = lambda w, wear, *a: real(w, "city", *a)
    try: return plain_face(who, expr, pose, mouth, lids, r)
    finally: casual.person = real
e7.face = that_night

def split():
    """A few lines in two, so the pictures have time: the same recording, cut where she breathes. {line: first word of each part}"""
    P = f"{VD}/words.json"; w = json.load(open(P)); cuts = {"02-maya-a": [4], "05-maya-a": [8], "09-maya-a": [5], "10-maya-a": [7]}
    for n, at in cuts.items():
        ws = w[n]["words"]; ws = ws[next(i for i, q in enumerate(ws) if q[0].endswith("]")) + 1:] if ws[0][0].startswith("[") else ws; ends = [w[n]["secs"]]; k = at[0]
        if n[:-2] + "-b1" in w: continue
        mid = (ws[k - 1][2] + ws[k][1]) / 2
        for part, a, z, q in (("b1", max(0, ws[0][1] - .05), mid, ws[:k]), ("b2", mid, ends[0], ws[k:])):
            name = n[:-2] + "-" + part; subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f"{VD}/takes/{n}.mp3", "-ss", str(a), "-to", str(z), "-b:a", "192k", f"{VD}/takes/{name}.mp3"], check=True)
            w[name] = dict(text=" ".join(x[0] for x in q), secs=z - a, words=[[x[0], max(0, x[1] - a), x[2] - a] for x in q])
    json.dump(w, open(P, "w"), indent=1)
split(); ep.use("12-nine-minutes")

# ---------------------------------------------------------------- her, after the show

@lru_cache(1)
def evening():
    """The studio when everybody's gone home: one lamp on."""
    im = np.asarray(news.studio(), np.float32) * np.array([.55, .5, .55]); y, x = np.mgrid[0:H, 0:W]; g = np.exp(-(((x - 960) / 520) ** 2 + ((y - 900) / 620) ** 2))[..., None]
    im = Image.fromarray(np.clip(im + g * np.array([190, 128, 62]), 0, 255).astype(np.uint8)); d = ImageDraw.Draw(im)
    d.line((985, 1340, 985, 800), fill=(52, 40, 36), width=16); d.polygon([(900, 830), (1070, 830), (1030, 660), (940, 660)], fill=(255, 214, 140)); d.rectangle((900, 826, 1070, 838), fill=(255, 238, 196)); return im.filter(ImageFilter.GaussianBlur(4))

@lru_cache(1)
def table():
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im); d.rounded_rectangle((-60, 1330, W + 60, H), 60, fill=(122, 100, 104)); d.rectangle((0, 1390, W, H), fill=(28, 32, 62)); d.rectangle((0, 1390, W, 1404), fill=(170, 116, 52))
    d.arc((270, 1190, 350, 1290), -90, 90, fill=(228, 232, 238), width=18); d.rounded_rectangle((130, 1160, 310, 1360), 22, fill=(228, 232, 238)); d.ellipse((130, 1146, 310, 1182), fill=(206, 212, 220)); d.ellipse((144, 1152, 296, 1177), fill=(140, 84, 44)); T(d, (220, 1270), "SL NEWS", 40, news.RED, "mm"); return im

def maya(sh, t, loud, _):
    im = evening().copy(); clock = t + sh["start"] + .7; e = ep.key(sh["face"], t); ep.draw_person(im, "journalist", e, "knees", W / 2, 1900, 12.5, clock, loud, .5 * math.sin(t * 26) if e == "giggle" else 0.); d = ImageDraw.Draw(im)
    if "tear" in sh and t > sh["tear"]:                           # one, slowly
        u = min(1, (t - sh["tear"]) / 1.5); x, y = W / 2 + 128, 975 + 205 * u * u; r = 15; d.ellipse((x - r, y - r, x + r, y + r * 1.3), fill=(150, 210, 246)); d.polygon([(x - r * .8, y - r * .4), (x, y - r * 2.3), (x + r * .8, y - r * .4)], fill=(150, 210, 246))
    im.paste(table(), (0, 0), table()); ov = Image.new("RGBA", (W, H)); q = ImageDraw.Draw(ov)
    for i in range(3):                                            # the tea's still hot
        p = [(185 + 36 * i + 13 * math.sin(clock * 1.7 + i + k * .5), 1130 - 15 * k) for k in range(9)]; q.line(p, fill=(255, 255, 255, 46), width=9)
    im.paste(ov, (0, 0), ov); z0, z1 = sh.get("zoom", (1.0, 1.06)); return ep.zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, .5)

def hospital(sh, t, loud, _):
    im = Image.new("RGB", (W, H), (176, 204, 206)); d = ImageDraw.Draw(im); d.rectangle((0, 1100, W, H), fill=(150, 184, 188)); d.rectangle((60, 130, 420, 700), fill=(236, 244, 246)); d.rectangle((80, 150, 230, 680), fill=(150, 200, 236)); d.rectangle((250, 150, 400, 680), fill=(150, 200, 236))
    d.line((950, 380, 950, 1500), fill=(120, 132, 140), width=14); d.line((890, 384, 1010, 384), fill=(120, 132, 140), width=12); d.rounded_rectangle((900, 400, 1000, 590), 20, fill=(222, 240, 246)); d.rounded_rectangle((908, 480, 992, 582), 14, fill=(170, 214, 232)); im = im.filter(ImageFilter.GaussianBlur(6)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((60, 850, 1020, 1900), 60, fill=(206, 214, 218)); d.rounded_rectangle((130, 740, 950, 1390), 130, fill=(250, 250, 252)); ep.draw_person(im, "rook", ep.key(sh["face"], t), "knees", W / 2, 2060, 11.5, t, 0.); d = ImageDraw.Draw(im)
    d.rounded_rectangle((-40, 1560, W + 40, H + 60), 70, fill=(112, 164, 186)); d.rounded_rectangle((-40, 1560, W + 40, 1660), 50, fill=(246, 248, 250))
    im = ep.zoomed(im, 1.02 + .05 * t / sh["len"], .5, .5); ep.tag(im, "ROOK", 1745); return im

@lru_cache(1)
def paper():
    """The front page."""
    pw, ph = 1400, 2100; im = Image.new("RGB", (pw, ph), (240, 234, 218)); d = ImageDraw.Draw(im); ink = (34, 32, 34); d.rectangle((70, 60, pw - 70, 70), fill=ink); T(d, (pw / 2, 170), "THE DAILY SIEGE", 170, ink, "mm"); d.rectangle((70, 268, pw - 70, 274), fill=ink); T(d, (70, 310), "by MAYA", 52, ink); T(d, (pw - 70, 310), "FRONT PAGE", 52, ink, "rm"); d.rectangle((70, 350, pw - 70, 356), fill=ink)
    T(d, (pw / 2, 500), "THE LIGHT WAS", 236, ink, "mm"); T(d, (pw / 2, 740), "AN ACCIDENT", 262, ink, "mm")
    ph1 = ep.game("ep7-dark", 4.6, 4.5, .3).crop((60, 620, 1020, 1400)).convert("L").point(lambda v: min(255, int(40 + v * 2.3))).convert("RGB").resize((1260, 1000), Image.LANCZOS, box=(0, 0, 960, 762)); im.paste(ph1, (70, 900)); d.rectangle((70, 900, 1330, 1900), outline=ink, width=8)
    for c in range(3):
        for i in range(6): d.rectangle((70 + c * 430, 1940 + i * 28, 70 + c * 430 + (400 if i % 4 != 3 else 260), 1950 + i * 28), fill=(150, 144, 136))
    return im

def front(sh, t, loud, _):
    im = evening().filter(ImageFilter.GaussianBlur(12)); im = Image.blend(im, Image.new("RGB", (W, H), (70, 48, 40)), .5); u = min(1, t / .4); u = u * (2 - u); k = .57 + .10 * u + .012 * t; p = paper(); q = p.resize((round(p.width * k), round(p.height * k)), Image.LANCZOS).convert("RGBA").rotate(-3 + 5 * (1 - u), Image.BICUBIC, expand=True)
    sdw = Image.new("RGBA", q.size, (10, 6, 8, 255)); sdw.putalpha(q.getchannel("A").point(lambda v: v // 2)); x, y = round(W / 2 - q.width / 2), round(1095 - q.height * .5 + 500 * (1 - u)); im.paste(sdw, (x + 18, y + 26), sdw); im.paste(q, (x, y), q); return im

# ---------------------------------------------------------------- the night, from where she was

def seen(im, sh, t):
    """Closer than episode 7, and following somebody. The name tags come along."""
    if sh.get("wet"): im = e7.field(im, sh, t)
    pts = track(sh["scene"]).get(round((sh["from"] + t) * FPS), ()); z, cy = sh.get("z", 1), sh.get("cy", 900); ox = oy = 0.
    if z > 1:
        who = sh.get("on", "HOSTAGE"); a = [(x, y) for n, x, y in pts if n == who]; x, y = sh.get("fix") or a[0]
        w, h = W / z, H / z; ox, oy = min(W - w, max(0, x - w / 2)), min(H - h, max(0, y - cy / z)); im = im.resize((W, H), Image.BICUBIC, box=(ox, oy, ox + w, oy + h))
    d = ImageDraw.Draw(im); f = font(50)
    for n, x, y in pts:
        name = "MAYA" if n == "HOSTAGE" else n
        if name in sh.get("names", ()) and t >= sh.get("namefrom", 0):
            X, Y = (x - ox) * z, (y - oy) * z + 62 * z + 24; a = f.getlength(name) / 2 + 18; d.rounded_rectangle((X - a, Y - 34, X + a, Y + 34), 10, fill=GOLD); d.text((X, Y), name, font=f, fill=DARK, anchor="mm")
            if name == "MAYA" and sh.get("asks"):                 # a question, and another one
                for i in range(7):
                    u = (t - .3 - i * .42) / .9
                    if 0 < u < 1: s = font(round(70 + 40 * min(1, u * 5))); d.text((X + (-1) ** i * (100 + 60 * u), Y - 120 - 190 * u), "?", font=s, fill=GOLD, anchor="mm", stroke_width=7, stroke_fill=(12, 9, 7))
    if "extra" in sh: sh["extra"](im, sh, t)
    for b in sh.get("bubbles", ()): e7.bubble(im, {**b, "quiet": 1}, sh, t, 0.)
    for b in sh.get("bubbles", ()):
        if t > b.get("t", (0,))[0] + .15: number = "MAYA" if b["who"] == "journalist" else "ROOK"; x, y = b["at"]; n = f.getlength(number) / 2 + 20; d = ImageDraw.Draw(im); d.rounded_rectangle((x - n, y + 181, x + n, y + 249), 12, fill=GOLD); d.text((x, y + 215), number, font=f, fill=DARK, anchor="mm")
    return im

def van(im, sh, t):
    c = sh["from"] + t; m = 154; d = ImageDraw.Draw(im)
    if c > 2.6:                                                   # her notebook
        x, y = 455, 1555; q = Image.new("RGBA", (90, 110)); g = ImageDraw.Draw(q); g.rounded_rectangle((6, 6, 84, 104), 8, fill=(206, 60, 52)); g.rectangle((22, 14, 78, 96), fill=(244, 240, 230))
        for i in range(5): g.line((28, 28 + i * 14, 70, 28 + i * 14), fill=(140, 150, 170), width=3)
        q = q.rotate(24, Image.BICUBIC, expand=True); im.paste(q, (x, y), q)
    a = min(1, max(0, c - .3) / 1.0); a = 1 - (1 - a) ** 2.4; b = max(0, c - 4.0); nose = -300 + 1110 * a - 620 * b * b; x = 540; w, l = 168, 760
    ov = Image.new("RGBA", (W, H)); q = ImageDraw.Draw(ov)
    for s in (-1, 1): q.polygon([(x + s * 120, nose - 6), (x + s * 120 - 190, nose + 700), (x + s * 120 + 190, nose + 700)], fill=(255, 240, 190, 50))
    ov = ov.filter(ImageFilter.GaussianBlur(14)); im.paste(ov, (0, 0), ov); d = ImageDraw.Draw(im); top = nose - l
    d.rounded_rectangle((x - w - 14, top + 16, x + w + 14, nose + 14), 50, fill=(5, 7, 11)); d.rounded_rectangle((x - w, top, x + w, nose), 44, fill=(58, 64, 76)); d.rounded_rectangle((x - w + 20, top + 20, x + w - 20, nose - 220), 26, fill=(72, 79, 92))
    for i in range(3): d.line((x - w + 50, top + 120 + i * 130, x + w - 50, top + 120 + i * 130), fill=(54, 60, 72), width=10)
    d.polygon([(x - w + 26, nose - 190), (x + w - 26, nose - 190), (x + w - 44, nose - 96), (x - w + 44, nose - 96)], fill=(22, 30, 42)); d.line((x - 80, nose - 176, x - 120, nose - 110), fill=(80, 100, 124), width=10)
    for s in (-1, 1): d.rounded_rectangle((x + s * 120 - 34, nose - 26, x + s * 120 + 34, nose + 2), 10, fill=(255, 246, 210)); d.rounded_rectangle((x + s * (w + 14) - 14, nose - 190, x + s * (w + 14) + 14, nose - 140), 8, fill=(40, 44, 54))
    if sh.get("says"): T(d, (W / 2, 0), "", 20, WHITE)

def days(im, sh, t):
    n = min(11, 1 + int(max(0, t - .1) / (sh["len"] - .9) * 11)); u = (max(0, t - .1) / (sh["len"] - .9) * 11) % 1 if n < 11 else 1; T(ImageDraw.Draw(im), (W / 2, 1560), f"DAY {n}", round(190 + 26 * max(0, 1 - u * 4)), GOLD, "mm", stroke_width=12, stroke_fill=(12, 9, 7))

# ---------------------------------------------------------------- the shots

def plan():
    L = lambda n: len(voice(n)[1]) / FPS; w = lambda n, i: voice(n)[2][i][1]; shots = []
    def M(v=None, at=.08, after=.15, n=None, **k):
        d = dict(kind="own", draw=maya, len=n or at + L(v) + after, **k)
        if v: d.update(voice=v, at=at)
        shots.append(d)
    def G(scene, a, n, v=None, at=.1, **k):
        d = {**dict(kind="game", scene=scene, len=n, over=seen, guns=.7), "from": a, **k}
        if v: d.update(voice=v, at=at)
        shots.append(d)
    M("01-maya-a", at=.0, face=[(0, "flat"), (1.8, "warm")], gold=("kidnapped", "best", "night"), zoom=(1.04, 1.12))
    G("ep12-van", .55, 4.9, "02-maya-b1", at=1.0, extra=van, gold=("three", "one"), guns=.3, engine=1)
    G("ep12-room", .0, .35 + L("02-maya-b2") + .7, "02-maya-b2", at=.3, extra=days, gold=("eleven", "days"), guns=.3)
    c = w("03-maya-a", 6) - .1
    G("ep7-free", .35, .25 + c, "03-maya-a", at=.25, w1=6, gold=("four",), names=("MAYA",), z=1.15, fix=(560, 900), hold=.2)
    G("ep7-dark", .25, 3.0, "03-maya-a", at=-c, carry=1, w0=6, gold=("quiet", "professional"), wet=1, z=1.25, fix=(560, 1330), cy=1000, hold=.3)
    four = "04-maya-a"; c = w(four, 10) - .12
    G("ep7-dark", 3.25, .55 + c, four, at=.55, w1=10, wet=1, torch=(.06, 99), z=1.25, fix=(560, 1230), cy=1000, gold=("light", "accident"), hold=.3, guns=.5)
    M(four, at=-c, carry=1, w0=10, n=L(four) - c + .45, face=[(0, "amused")], gold=("rook",), zoom=(1.08, 1.12))
    G("ep7-run", .5, .1 + L("05-maya-b1") + .5, "05-maya-b1", at=.1, wet=1, z=1.3, cy=1020, names=("MAYA",), asks=1, gold=("questions",), guns=.3)
    M("05-maya-b2", face=[(0, "honest"), (w("05-maya-b2", 5) - .1, "admit")], gold=("brave", "scared"), after=.3)
    G("ep7-afraid", .3, 3.9, "06-maya-a", at=.2, wet=1, z=1.2, cy=950, names=("MAYA",), gold=("afraid",), guns=.5)
    G("ep7-afraid", 4.2, 3.3, wet=1, z=1.35, cy=950, names=("MAYA", "ROOK"), guns=1)
    M("07-maya-a", at=.35, after=1.1, face=[(0, "hurt"), (3.5, "shutsad")], gold=("mine", "rook"), tear=2.6, zoom=(1.08, 1.16))
    G("ep7-jetty", 1.2, .5 + L("08-maya-a") + .5, "08-maya-a", at=.5, wet=1, z=1.25, on="ROOK", names=("ROOK",), gold=("nine", "minutes"), guns=.4)
    R = lambda who, at, *f, **k: dict(who=who, at=at, face=list(f), r=215, **k)
    G("ep7-boat", 8.7, 2.7, wet=1, z=1.25, fix=(570, 1080), cy=760, bubbles=(R("rook", (300, 1440), (0, "faint")), R("journalist", (780, 1440), (0, "near"), (1.3, "fond"), t=(.35, 9))), guns=.4)
    M("09-maya-b1", face=[(0, "promise")], gold=("why",), after=.25)
    shots.append(dict(kind="own", draw=hospital, voice="09-maya-b2", at=.1, len=.1 + L("09-maya-b2") + .5, face=[(0, "patient"), (1.5, "faint"), (2.6, "patient")], gold=("questions",)))
    M(n=1.7, face=[(0, "fond"), (.35, "giggle"), (1.3, "fond")], zoom=(1.06, 1.1))
    M("10-maya-b1", at=.05, face=[(0, "fond"), (1.4, "promise")], gold=("one", "thing"), after=.2)
    shots.append(dict(kind="own", draw=front, voice="10-maya-b2", at=.05, len=3.9, gold=("wrote",), hold=.35))
    shots.append(dict(kind="end", len=1.0)); t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    return shots, t

plain_mix = ep.mix
def mix(shots, total, music):
    SR = ep.SR; out = plain_mix(shots, total, music); rng = np.random.default_rng(5)
    for s in shots:
        if s.get("engine"):                                       # the van: comes, waits, goes
            n = int(s["len"] * SR); x = np.arange(n) / SR; c = x + s["from"]; rev = 42 + 26 * np.clip(1.3 - c, 0, 1) + 44 * np.clip(c - 3.9, 0, 1.4); ph = np.cumsum(rev) / SR * 2 * np.pi
            z = np.convolve(rng.normal(size=n), np.hanning(90), "same"); v = .35 + .65 * np.clip(1.4 - c, 0, 1) + .8 * np.clip(c - 3.9, 0, 1); a = (np.sin(ph) + .6 * np.sin(2 * ph) + .35 * np.sin(3 * ph) + z / z.std() * .25) * v * .045 * np.minimum(1, x / .1) * np.minimum(1, (x[-1] - x) / .5); i = int(s["start"] * SR); out[i:i + n] += a[:len(out) - i]
    return out
ep.mix = mix

if __name__ == "__main__": ep.main(plan, "ep12-nine-minutes", [("01-maya-a", "04-maya-a"), ("08-maya-a", "end")])
