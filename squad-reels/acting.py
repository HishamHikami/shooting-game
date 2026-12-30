"""The soldiers acting: expressions and sitting poses, drawn over the game's own pictures (assets/studio/<name>-m0.png).
Units are the game's: a soldier is 120 tall, feet at y = 0, up is negative."""
import os
from functools import lru_cache
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__))
S = 16; CX = 960; FEET = 1952; LIFT = 5
HAT = {"hawk": -87, "wren": -87, "vega": -86, "echo": -86, "sable": -91}   # where the hat ends; a helmet's is -85
BROW = {"drake": (176, 132, 62), "knox": (20, 16, 14)}                       # no hair shows beside the eyes to copy
BLACK = (28, 26, 24)
X = lambda u: CX + u * S
Y = lambda u: FEET + u * S
shade = lambda c, k: tuple(max(0, min(255, v + k)) for v in c[:3])

# gaze x,y | lid 0..1 closed from above | low 0..1 from below | wide | shut: line, happy, squeeze
# brows (left inner, left outer, right inner, right outer), up is positive | mouth | extra
E = dict(
    neutral=dict(), talk=dict(mouth="open"), shout=dict(mouth="shout", brows=(-1.5, 2, -1.5, 2), wide=.4),
    innocent=dict(brows=(2.5, 0, 2.5, 0), mouth="smile", gaze=(0, -1.2), wide=.35),
    guilty=dict(gaze=(4, 0), brows=(2.6, -.5, 2.6, -.5), mouth="teeth", extra="sweat"),
    sideeye=dict(gaze=(4, .4), lid=.42, mouth="flat"), sideeyeL=dict(gaze=(-4, .4), lid=.42, mouth="flat"),
    deadpan=dict(lid=.45, mouth="flat"), brow=dict(lid=.3, brows=(0, 0, 2.6, 3.4), mouth="smirk"),
    shut=dict(shut="line", mouth="flat"), sigh=dict(shut="line", brows=(1.8, -.8, 1.8, -.8), mouth="small"),
    squeeze=dict(shut="squeeze", brows=(-2, 1, -2, 1), mouth="teeth"), laugh=dict(shut="happy", mouth="laugh", brows=(1.5, 1, 1.5, 1)),
    shock=dict(wide=1, brows=(3, 2.4, 3, 2.4), mouth="drop"), angry=dict(brows=(-2.4, 2, -2.4, 2), lid=.2, mouth="frown"),
    stare=dict(brows=(-1.2, .4, -1.2, .4), mouth="flat"), worry=dict(brows=(3, -.8, 3, -.8), mouth="frown", wide=.25),
    smile=dict(low=.25, mouth="smile", brows=(1, .5, 1, .5)), think=dict(gaze=(3, -2.4), brows=(0, 0, 2.4, 2.8), mouth="side"))

def _mouth(d, kind, skin):
    line = shade(skin, -70); dark, teeth, tongue = (42, 18, 16), (246, 240, 230), (190, 86, 78)
    def rr(l, t, r, b, f, q=1.8): d.rounded_rectangle((X(l), Y(t), X(r), Y(b)), q * S, fill=f)
    def arc(l, t, r, b, a, z, w=1.7): d.arc((X(l), Y(t), X(r), Y(b)), a, z, fill=line, width=int(w * S))
    if kind == "flat": rr(-5, -65.8, 5, -64, line, .8)
    if kind == "small": rr(-2.4, -66, 2.4, -62.6, dark, 1.6)
    if kind == "smile": arc(-7, -73, 7, -62.6, 25, 155)
    if kind == "smirk": arc(-4, -72, 9, -63, 20, 120)
    if kind == "side": rr(1, -65.8, 8, -64, line, .8)
    if kind == "frown": arc(-6, -66.4, 6, -57, 205, 335)
    if kind == "open": rr(-5.4, -67, 5.4, -61, dark, 2.2); rr(-4, -66.6, 4, -65.2, teeth, .5); rr(-3.4, -62.8, 3.4, -61.4, tongue, .7)
    if kind == "drop": rr(-4.6, -67, 4.6, -58.8, dark, 4); rr(-3, -61.6, 3, -59.6, tongue, 1)
    if kind == "shout": rr(-8, -67, 8, -59.4, dark, 2.6); rr(-6.4, -66.6, 6.4, -64.8, teeth, .5); rr(-5, -61.8, 5, -59.9, tongue, .9)
    if kind == "teeth":
        rr(-7.4, -67, 7.4, -62.2, dark, 1.6); rr(-6.6, -66.3, 6.6, -62.9, teeth, 1)
        for i in range(-2, 3): d.line((X(i * 2.5), Y(-66.2), X(i * 2.5), Y(-63)), fill=(170, 160, 150), width=5)
        d.line((X(-6.4), Y(-64.6), X(6.4), Y(-64.6)), fill=(170, 160, 150), width=5)
    if kind == "laugh":
        d.pieslice((X(-8), Y(-73.6), X(8), Y(-59.8)), 0, 180, fill=dark); d.rectangle((X(-6.8), Y(-66.7), X(6.8), Y(-65.2)), fill=teeth); d.ellipse((X(-3.6), Y(-62.8), X(3.6), Y(-60.6)), fill=tongue)

def _face(im, e, brow=None):
    px = im.getpixel; skin = px((X(0), int(Y(-82)))); jaw = px((int(X(-9.5)), int(Y(-65)))); hair = px((int(X(-19.5)), int(Y(-84.4))))
    d = ImageDraw.Draw(im)
    d.rectangle((X(-15.5), Y(-84.6), X(15.5), Y(-75.2)), fill=skin); d.rounded_rectangle((X(-8.6), Y(-67.1), X(8.6), Y(-60)), 4, fill=jaw)
    gx, gy = e.get("gaze", (0, 0)); wide = e.get("wide", 0); shut = e.get("shut")
    for s in (-1, 1):
        x = s * 10
        if shut == "line": d.arc((X(x - 4.4), Y(-84), X(x + 4.4), Y(-77)), 20, 160, fill=BLACK, width=int(1.6 * S))
        elif shut == "happy": d.arc((X(x - 4.4), Y(-81.5), X(x + 4.4), Y(-73.5)), 200, 340, fill=BLACK, width=int(1.8 * S))
        elif shut == "squeeze":
            a, b = x - s * -4, x - s * 3.6
            d.line((X(a), Y(-83), X(b), Y(-79.6), X(a), Y(-76.4)), fill=BLACK, width=int(1.7 * S), joint="curve")
        else:
            if wide >= 1:   # whites all round
                d.ellipse((X(x - 6.6), Y(-87), X(x + 6.6), Y(-73.6)), fill=(255, 255, 255)); d.ellipse((X(x - 2.6), Y(-83), X(x + 2.6), Y(-77.8)), fill=BLACK); continue
            g = wide * 1.4; l, r, t, b = x + gx - 3.2 - g, x + gx + 3.2 + g, -83.4 + gy - g, -75.9 + gy + g
            d.rounded_rectangle((X(l), Y(t), X(r), Y(b)), 1.7 * S, fill=BLACK)
            d.rectangle((X(l + 1), Y(t + 1.1), X(l + 3.2), Y(t + 3.3)), fill=(255, 255, 255))
            if e.get("lid"):
                z = t + (b - t) * e["lid"]; d.rectangle((X(l - .6), Y(t - .6), X(r + .6), Y(z)), fill=shade(skin, -16)); d.rectangle((X(l - .8), Y(z - .5), X(r + .8), Y(z + .5)), fill=BLACK)
            if e.get("low"): d.rectangle((X(l - .6), Y(b - (b - t) * e["low"]), X(r + .6), Y(b + .6)), fill=skin)
    li, lo, ri, ro = e.get("brows", (0, 0, 0, 0)); c = brow or shade(hair, -14); up = -87.2 - (1.6 if wide >= 1 else 0)
    for i, o, s in ((li, lo, -1), (ri, ro, 1)):
        d.polygon([(X(s * 5.4), Y(up - i - 1.3)), (X(s * 15), Y(up - o - 1.3)), (X(s * 15), Y(up - o + 1.3)), (X(s * 5.4), Y(up - i + 1.3))], fill=c)
    _mouth(d, e.get("mouth", "flat"), skin)
    if e.get("extra") == "sweat":
        d.ellipse((X(16.4), Y(-85), X(20.6), Y(-80)), fill=(140, 205, 240)); d.polygon([(X(18.5), Y(-89)), (X(16.6), Y(-83.4)), (X(20.4), Y(-83.4))], fill=(140, 205, 240))

def _arms(im, pose, skin, cloth):
    d = ImageDraw.Draw(im); sl = shade(cloth, 8)
    def arm(*p):
        q = [(X(a), Y(b)) for a, b in p]; w = int(8.4 * S); d.line(q, fill=sl, width=w, joint="curve")
        for a, b in q[:-1]: d.ellipse((a - w / 2, b - w / 2, a + w / 2, b + w / 2), fill=sl)
        a, b = q[-1]; h = 4.7 * S; d.rounded_rectangle((a - h, b - h, a + h, b + h), 3 * S, fill=skin)
    if pose == "knees": arm((-23.6, -36), (-15, -25)); arm((23.6, -36), (15, -25))
    if pose == "crossed": arm((23.6, -37), (-9, -38)); arm((-23.6, -37), (9, -42.5))
    if pose == "shrug": arm((-23.6, -36), (-37, -45)); arm((23.6, -36), (37, -45))
    if pose == "point": arm((-23.6, -36), (-15, -25)); arm((23.6, -38), (40, -47))
    if pose == "wave": arm((23.6, -36), (15, -25)); arm((-23.6, -38), (-33, -58), (-30, -92))
    if pose == "chin": arm((-23.6, -36), (-15, -25)); arm((23.6, -38), (11, -57))

@lru_cache(256)
def soldier(who, expr="neutral", pose="knees", legs=True, tilt=0):
    """A full picture (1920 x 2048, feet at y = 1952), sitting."""
    src = Image.open(f"{HERE}/assets/studio/{who}-m0.png").convert("RGBA"); cut = HAT.get(who, -85)
    skin = src.getpixel((CX, int(Y(-82)))); cloth = src.getpixel((int(X(-24)), int(Y(-42))))
    # The hat goes up a little, so there's a forehead for the brows.
    im = Image.new("RGBA", (1920, 2048)); im.paste(src, (0, 0)); row = src.crop((int(X(-23)), int(Y(-84.4)), int(X(23)), int(Y(-84.4)) + 1))
    hat = src.crop((0, 0, 1920, int(Y(cut)))); im.paste((0, 0, 0, 0), (0, 0, 1920, int(Y(cut) - LIFT * S)))
    if who != "sable":
        for l, r in ((0, X(-23)), (X(23), 1920)): im.paste((0, 0, 0, 0), (int(l), int(Y(cut - LIFT)), int(r), int(Y(cut))))
    im.paste(row.resize((46 * S, int((LIFT + cut * -1 - 84.4) * S) + 2)), (int(X(-23)), int(Y(cut - LIFT))))
    im.alpha_composite(hat.crop((0, LIFT * S, 1920, hat.height)), (0, 0))
    _face(im, E[expr], BROW.get(who))
    if tilt:
        head = im.crop((0, 0, 1920, int(Y(-58)))); im.paste((0, 0, 0, 0), (0, 0, 1920, int(Y(-58))))
        big = Image.new("RGBA", im.size); big.paste(head, (0, 0)); im.alpha_composite(big.rotate(tilt, Image.BICUBIC, center=(CX, int(Y(-60)))))
    d = ImageDraw.Draw(im); tr = shade(cloth, -14)
    if legs:
        for s in (-1, 1):
            a, b = sorted((X(s * 2.5), X(s * 18.5))); d.rounded_rectangle((a + 10, Y(-20), b - 10, Y(-3)), 3 * S, fill=shade(tr, -14)); d.rounded_rectangle((a, Y(-29), b, Y(-14)), 5 * S, fill=tr)
            a, b = sorted((X(s * 2), X(s * 19))); d.rounded_rectangle((a, Y(-8), b, Y(0)), 3 * S, fill=(42, 38, 34))
    _arms(im, pose, skin, cloth)
    return im
