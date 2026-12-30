#!/usr/bin/env python3
"""Episode 7, "Any questions?": the whole story on the field. Whoever talks does it from a bubble with their face in it.
  python3 episode7.py [--sheet]     out/ep7-any-questions.mp4, or one picture of every shot"""
from functools import lru_cache
import math
from PIL import Image, ImageChops, ImageDraw, ImageFilter
import acting, casual, episode as ep
from episode import H, SR, W, FPS, DARK, GOLD, font, key, lids_at, track, voice
ep.use("7-any-questions"); ep.RAIN = .0055
ep.E.update(hiss=dict(brows=(-1.6, .6, -1.6, .6), mouth="flat", wide=.2), glare=dict(brows=(-3, 1.4, -3, 1.4), lid=.3, mouth="flat"), oops=dict(gaze=(-3, 1), brows=(3, -.4, 3, -.4), mouth="teeth", extra="sweat"),
            keen=dict(wide=.6, brows=(2.6, 1.6, 2.6, 1.6), mouth="smile"), run=dict(brows=(2.6, -.2, 2.6, -.2), mouth="small", wide=.5), fight=dict(brows=(-2.6, 1.6, -2.6, 1.6), mouth="teeth", wide=.2), fear=dict(wide=.9, brows=(3.4, -.8, 3.4, -.8), mouth="drop"),
            down=dict(gaze=(0, 3), brows=(2.6, -.6, 2.6, -.6), mouth="flat"), away=dict(gaze=(4, 1), brows=(2, -.2, 2, -.2), mouth="flat"), honest=dict(brows=(2.8, -.6, 2.8, -.6), mouth="flat"), gentle=dict(brows=(2.4, 0, 2.4, 0), mouth="smile"),
            weak=dict(lid=.5, brows=(2.6, -1, 2.6, -1), mouth="smile"), pain=dict(shut="squeeze", brows=(2, -1, 2, -1), mouth="teeth"), relief=dict(shut="happy", brows=(2.6, 0, 2.6, 0), mouth="smile"), snort=dict(shut="line", brows=(1, .4, 1, .4), mouth="smirk"))
R = 226   # a bubble

@lru_cache(400)
def face(who, expr, pose, mouth, lids, r):
    k = f"{expr}/{mouth}/{lids}"
    if k not in ep.E:
        e = dict(ep.E[expr])
        if mouth: e["mouth"] = ep.MOUTHS[mouth]
        if lids == 2: e["shut"] = "line"
        if lids == 1 and not e.get("shut"): e["lid"] = max(.6, e.get("lid", 0))
        ep.E[k] = e
    p = casual.person(who, "home", k, pose) if who == "journalist" else acting.soldier(who, k, pose)
    a, t = 41 * acting.S, acting.Y(-124); return p.crop((960 - a, int(t), 960 + a, int(t + 2 * a))).resize((2 * r, 2 * r), Image.LANCZOS)

@lru_cache(8)
def disc(r):
    m = Image.new("L", (4 * r, 4 * r)); ImageDraw.Draw(m).ellipse((8, 8, 4 * r - 8, 4 * r - 8), fill=255); return m.resize((2 * r, 2 * r), Image.LANCZOS)

def bubble(im, b, sh, t, loud):
    a, z = b.get("t", (0, 99))
    if not a <= t < z: return
    u = min(1, (t - a) / .14); r = round(b.get("r", R) * (u * (2 - u) if a > 0 or b.get("pop") else 1)); who = b["who"]
    if r < 20: return
    x, y = b["at"]; clock = t + sh["start"]
    y += round(math.sin(clock * 2.2 + len(who)) * 5); mouth = 0 if loud < .12 else 1 if loud < .4 else 2 if loud < .8 else 3
    d = ImageDraw.Draw(im); where = {n: (px, py) for n, px, py in track(sh["scene"]).get(round((sh["from"] + t) * FPS), ())}.get("HOSTAGE" if who == "journalist" else who.upper())
    if where and not b.get("quiet"):   # the tail, towards whoever it is
        dx, dy = where[0] - x, where[1] - y; q = math.hypot(dx, dy) or 1; dx /= q; dy /= q; n = q - 62
        if n > r: d.polygon([(x - dy * 58, y + dx * 58), (x + dy * 58, y - dx * 58), (x + dx * n, y + dy * n)], fill=GOLD)
    d.ellipse((x - r - 11, y - r - 11, x + r + 11, y + r + 11), fill=GOLD)
    p = Image.new("RGB", (2 * r, 2 * r), b.get("bg", (44, 58, 82))); g = ImageDraw.Draw(p)
    f = face(who, key(b["face"], t - a), b.get("pose", "knees"), mouth, lids_at(clock, sum(map(ord, who)) % 7), r); p.paste(f, (0, round((-loud * .9 + math.sin(clock * 2.1)) * r * .012)), f)
    if not b.get("dry"):   # the rain
        for i in range(15):
            v = (clock * (1.7 + i % 4 * .2) + i * .618) % 1.2; q = (i * .377) % 1 * 2 * r; g.line((q - 14 * v, v * 2 * r - 40, q - 14 * v - 5, v * 2 * r), fill=(150, 176, 206), width=3)
    im.paste(p, (x - r, y - r), disc(r))
    if r > 120 and not b.get("quiet"):
        f = font(50); n = f.getlength(who.upper()) / 2 + 22; g = ImageDraw.Draw(im); g.rounded_rectangle((x - n, y + r - 34, x + n, y + r + 34), 12, fill=GOLD); g.text((x, y + r), who.upper(), font=f, fill=DARK, anchor="mm")

LUT = [min(255, int(255 * (v / 255) ** .74 * 1.06)) for v in range(256)] * 3

def field(im, sh, t):
    if not sh.get("bright"): im = im.convert("RGB").point(LUT)   # a phone in daylight has to show this night
    if "torch" in sh and sh["torch"][0] <= t < sh["torch"][1]:   # Rook's light
        x, y = next((px, py) for n, px, py in track(sh["scene"])[round((sh["from"] + t) * FPS)] if n == "ROOK")
        g = Image.new("RGB", (W // 4, H // 4)); d = ImageDraw.Draw(g); x /= 4; y /= 4
        d.polygon([(x - 4, y - 6), (x + 4, y - 6), (x + 118, -10), (x - 118, -10)], fill=(92, 84, 58)); d.ellipse((x - 26, y - 34, x + 26, y + 18), fill=(150, 138, 100)); g = g.filter(ImageFilter.GaussianBlur(7)).resize((W, H), Image.BILINEAR)
        im = ImageChops.screen(im, g)
        u = t - sh["torch"][0]
        if u < .16: im = Image.blend(im, Image.new("RGB", (W, H), (255, 246, 214)), .75 * (1 - u / .16))
    return im

def talk(im, sh, t):
    for b in sh.get("bubbles", ()):
        loud = 0.
        if b.get("talks"): e = voice(sh["voice"])[1]; i = int((t - sh["at"]) * FPS); loud = float(e[i]) if 0 <= i < len(e) else 0.
        bubble(im, b, sh, t, loud)
    return im

def plan():
    ALL = ("KNOX", "ROOK", "SABLE", "NOVA", "HOSTAGE")
    B = lambda who, at, *face, **k: dict(who=who, at=at, face=list(face), **k)
    def G(scene, a, z, *bubbles, **k): return dict(kind="game", scene="ep7-" + scene, **{"from": a}, len=z - a, bubbles=bubbles, over=field, top=talk, **k)
    low = (540, 1500)
    shots = [
        G("dark", .3, 3.3, B("knox", (250, 1440), (0, "hiss"), talks=1), voice="01-knox-a", at=.06, gold=("off", "sound"), tags=("KNOX", "ROOK", "RIFLEMAN")),
        G("dark", 3.3, 6.78, B("knox", (240, 1500), (0, "shut"), (.4, "glare"), t=(.35, .98)), B("rook", (830, 1500), (0, "oops"), t=(.98, 9), talks=1), voice="02-rook-a", at=1.0, gold=("sorry",), tags=("KNOX", "ROOK", "RIFLEMAN"), torch=(.08, 9)),
        G("dark", 6.78, 8.7, B("sable", (540, 1330), (0, "brow"), t=(.3, 9), talks=1), voice="03-sable-a", at=.5, gold=("welcome",), tags=("SABLE",)),
        G("free", .5, 3.75, B("knox", (270, 1440), (0, "soft"), t=(1.9, 9), talks=1, dry=1), voice="04-knox-a", at=2.05, gold=("safe",), tags=("KNOX", "HOSTAGE"), bright=1),
        G("free", 3.75, 7.8, B("journalist", (760, 1470), (0, "gentle"), (1.1, "keen"), talks=1, dry=1, pop=1), voice="05-journalist-a", at=.0, gold=("journalist", "questions"), tags=("KNOX", "ROOK", "NOVA", "SABLE"), bright=1),
        G("free", 7.8, 9.2, B("knox", (320, 1440), (0, "stare"), talks=1, dry=1), voice="06-knox-a", at=.2, gold=("no",), tags=("NOVA", "SABLE"), bright=1),
        G("run", .5, 3.3, B("journalist", (840, 1210), (0, "run"), (.8, "keen"), t=(.3, 9), talks=1, r=200), voice="07-journalist-a", at=-.05, gold=("together",), tags=("KNOX", "RIFLEMAN", "NOVA")),
        G("run", 3.3, 4.75, B("nova", (270, 1480), (0, "fight"), talks=1, r=250, pop=1), voice="08-nova-a", at=.1, gold=("long",), tags=("NOVA", "RIFLEMAN")),
        G("run", 4.75, 6.9, B("journalist", (840, 1210), (0, "run"), t=(.2, 9), talks=1, r=200), voice="09-journalist-a", at=-.25, gold=("plan",), tags=("KNOX", "RIFLEMAN", "ROOK")),
        G("plan", .4, 5.75, B("sable", (800, 1590), (0, "brow"), (.7, "smirkish"), t=(.35, 2.7)), B("sable", (800, 1590), (0, "deadpan"), t=(4.75, 9)), tags=("SABLE", "RIFLEMAN"), signs=((1.75, "DECOY", 790, 1010),)),
        G("plan", 5.75, 7.15, B("sable", (800, 1590), (0, "deadpan"), talks=1), voice="10-sable-a", at=.05, gold=("was",), tags=("SABLE", "RIFLEMAN")),
        G("afraid", .3, 3.4, B("journalist", (770, 1480), (0, "soft"), t=(1.0, 9), talks=1), voice="11-journalist-a", at=1.1, gold=("afraid",), tags=("HOSTAGE", "ROOK")),
        G("afraid", 3.4, 6.7, B("sable", (200, 1560), (0, "away"), t=(.25, 2.1), r=150, quiet=1), B("knox", (540, 1560), (0, "stare"), (.8, "down"), t=(.6, 2.1), r=150, quiet=1), B("nova", (880, 1560), (0, "down"), t=(.95, 2.1), r=150, quiet=1), tags=("HOSTAGE", "ROOK")),
        G("afraid", 6.7, 9.0, B("nova", (540, 1480), (0, "fear"), talks=1, r=260, pop=1), voice="12-nova-a", at=.12, gold=("rook",), tags=("ROOK",)),
        G("jetty", 1.0, 3.3, B("nova", (760, 1420), (0, "fight"), (.9, "honest"), t=(.35, 9)), tags=("ROOK", "NOVA")),
        G("jetty", 3.3, 6.2, B("knox", (330, 1420), (0, "stare"), (.35, "honest"), t=(.1, 9), talks=1, r=250), voice="13-knox-a", at=.75, gold=("every", "time"), hold=1.2, tags=("KNOX", "HOSTAGE")),
        G("boat", .5, 4.1, B("sable", (800, 1500), (0, "stare"), (.75, "brow"), t=(.15, 1.6))),
        G("boat", 4.1, 6.7, B("journalist", (770, 1500), (0, "soft"), t=(.3, 9), talks=1), voice="14-journalist-a", at=.5, gold=("you",)),
        G("boat", 6.7, 8.6, B("sable", (200, 1560), (0, "away"), t=(.1, 9), r=150, quiet=1), B("knox", (540, 1560), (0, "down"), t=(.35, 9), r=150, quiet=1), B("nova", (880, 1560), (0, "down"), t=(.6, 9), r=150, quiet=1)),
        G("boat", 8.6, 12.2, B("rook", (540, 1480), (0, "pain"), (.55, "weak"), pose="wave", talks=1, r=270, pop=1), voice="15-rook-a", at=.75, gold=("accident",), hold=.8),
        G("boat", 12.2, 14.1, B("sable", (200, 1560), (0, "snort"), t=(.05, 9), r=150, quiet=1), B("knox", (540, 1560), (0, "shut"), (.7, "relief"), t=(.25, 9), r=150, quiet=1), B("nova", (880, 1560), (0, "down"), (.5, "relief"), t=(.45, 9), r=150, quiet=1), B("journalist", (540, 1200), (0, "smile"), t=(.7, 9), r=150, quiet=1)),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    return shots, t
ep.E["smirkish"] = dict(gaze=(-2, -1), brows=(1.6, 1, 2.6, 2.4), mouth="smirk")

if __name__ == "__main__": ep.main(plan, "ep7-any-questions", ("13-knox-a", "end"))
