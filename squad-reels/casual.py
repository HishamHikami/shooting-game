#!/usr/bin/env python3
"""The squad off duty: hair, everyday clothes for each place, the places, and their couch, which goes with them everywhere.
  python3 casual.py     writes storyboards/casual-*.png (stills, no video)"""
import math, random
from functools import lru_cache
from PIL import Image, ImageChops, ImageDraw, ImageFilter
from acting import E, _face, shade, X, Y, S, FEET, BROW, HERE
from studio import text, font, game, caption, GOLD, DARK, INK
from hall import tag, sheet
W, H, Q = 1080, 1920, 2
WHITE, DENIM, NAVY = (240, 236, 228), (74, 104, 146), (44, 54, 84)
ORDER = "knox vega rook nova hawk sable drake wren bishop echo".split()
HAIR = dict(knox=(30, 26, 22), vega=(74, 50, 36), rook=(164, 82, 42), nova=(30, 27, 24), hawk=(30, 27, 24), sable=(30, 27, 24),
            drake=(216, 178, 104), wren=(222, 184, 108), bishop=(32, 28, 25), echo=(78, 52, 38))
BANDAGED = set()   # on the shoulder
HAIR["journalist"] = (44, 28, 24)
BEARD = dict(knox=1, rook=2, hawk=2, drake=1, bishop=3)
# top: (kind, colour, second colour, sleeves long?) | legs: (kind, colour) | shoes | extra
HOME = dict(
    knox=(("polo", (62, 92, 74), WHITE, 0), ("long", (60, 62, 70)), "slides", None), vega=(("hoodie", (54, 56, 66), (150, 150, 158), 1), ("long", (36, 37, 44)), "socks", None),
    rook=(("duck", (250, 206, 92), (236, 126, 44), 0), ("check", (176, 60, 58)), "bunny", None), nova=(("knit", (196, 214, 226), (120, 156, 186), 1), ("long", (92, 104, 132)), "slides", None),
    hawk=(("kurta", (226, 206, 170), (168, 120, 66), 1), ("long", WHITE), "slides", None), sable=(("tee", (212, 88, 62), WHITE, 0), ("long", (40, 42, 52)), "trainers", None),
    drake=(("rugby", (44, 120, 82), WHITE, 1), ("short", (208, 196, 168)), "trainers", None), wren=(("knit", (238, 226, 206), (196, 92, 84), 1), ("long", DENIM), "socks", None),
    bishop=(("open", (132, 66, 52), WHITE, 1), ("long", (58, 76, 108)), "slides", None), echo=(("hoodie", (150, 108, 168), (226, 206, 234), 1), ("long", (52, 50, 66)), "trainers", None))
HOME["journalist"] = (("open", (74, 128, 142), WHITE, 1), ("long", (58, 60, 78)), "trainers", "press")   # what she was working in
BEACH = dict(
    knox=(("tank", WHITE, (62, 92, 74), 0), ("short", (62, 112, 92)), "flip", "shades"), vega=(("tee", (34, 35, 40), (90, 90, 96), 0), ("long", (34, 35, 40)), "boots", "shades"),
    rook=(("aloha", (222, 74, 62), (255, 214, 96), 0), ("short", (72, 146, 196)), "flip", "burn"), nova=(("tee", (160, 208, 214), WHITE, 0), ("short", (238, 226, 206)), "flip", "sunhat"),
    hawk=(("open", (238, 232, 216), (110, 160, 170), 0), ("short", (150, 120, 82)), "flip", None), sable=(("tee", (246, 176, 66), WHITE, 0), ("short", (46, 78, 96)), "flip", "shades"),
    drake=(("tank", (76, 170, 120), WHITE, 0), ("short", (238, 128, 74)), "flip", "burn"), wren=(("aloha", (110, 168, 206), WHITE, 0), ("short", (232, 222, 200)), "flip", None),
    bishop=(("aloha", (46, 112, 108), (242, 180, 92), 0), ("short", (222, 204, 164)), "flip", "sunhat"), echo=(("tee", (232, 130, 142), WHITE, 0), ("short", (72, 96, 130)), "flip", None))
CITY = dict(
    knox=(("open", (46, 50, 60), (214, 208, 196), 1), ("long", (58, 76, 108)), "trainers", None), vega=(("leather", (38, 36, 40), (150, 40, 44), 1), ("long", (34, 35, 42)), "boots", None),
    rook=(("flannel", (176, 54, 46), (40, 34, 36), 1), ("long", DENIM), "boots", None), nova=(("open", (206, 184, 150), (60, 66, 84), 1), ("long", (52, 60, 80)), "trainers", None),
    hawk=(("leather", (112, 74, 46), WHITE, 1), ("long", (50, 58, 74)), "boots", None), sable=(("leather", (196, 150, 52), (34, 34, 40), 1), ("long", (34, 34, 40)), "trainers", None),
    drake=(("hoodie", (52, 98, 74), (232, 226, 206), 1), ("long", DENIM), "trainers", None), wren=(("flannel", (76, 112, 148), WHITE, 1), ("long", (66, 72, 88)), "boots", None),
    bishop=(("open", (236, 228, 212), (110, 52, 46), 1), ("long", (52, 48, 50)), "boots", None), echo=(("knit", (62, 122, 122), (222, 206, 160), 1), ("long", DENIM), "trainers", None))

def rr(d, l, t, r, b, f, q=3): d.rounded_rectangle((X(l), Y(t), X(r), Y(b)), q * S, fill=f)
def el(d, x, y, r, f, ry=None): ry = ry or r; d.ellipse((X(x - r), Y(y - ry), X(x + r), Y(y + ry)), fill=f)
def po(d, pts, f): d.polygon([(X(a), Y(b)) for a, b in pts], fill=f)
SKIN = dict(journalist=(186, 130, 92))   # people who aren't soldiers
@lru_cache(None)
def skin_of(who): return SKIN.get(who) or Image.open(f"{HERE}/assets/studio/{who}-m0.png").convert("RGB").getpixel((int(X(0)), int(Y(-82))))

def pattern(im, kind, c, c2, who):
    """The torso and its print, cut to the shape of the body."""
    t = Image.new("RGBA", im.size); d = ImageDraw.Draw(t); full = lambda f: d.rectangle((X(-30), Y(-62), X(30), Y(-18)), fill=f); full(c); rnd = random.Random(who)
    if kind in ("knit", "rugby"):
        for i, y in enumerate(range(-52, -20, 11 if kind == "rugby" else 8)): d.rectangle((X(-30), Y(y), X(30), Y(y + (5.5 if kind == "rugby" else 2.4))), fill=c2)
    if kind == "flannel":
        for u in range(-28, 30, 8): d.rectangle((X(u), Y(-62), X(u + 2.6), Y(-18)), fill=shade(c, -42))
        for y in range(-58, -18, 8): d.rectangle((X(-30), Y(y), X(30), Y(y + 2.6)), fill=c2 if y % 16 else shade(c, -42))
    if kind == "aloha":
        for i in range(17):
            x, y = -17 + i % 4 * 11.5 + (i // 4 % 2) * 5.5, -55 + i // 4 * 9
            for a in range(5): el(d, x + 1.9 * math.cos(a * 1.257), y + 1.9 * math.sin(a * 1.257), 1.5, c2)
            el(d, x, y, 1.1, shade(c, -60))
    if kind == "duck":
        el(d, 0, -37, 7.5, WHITE, 5.4); el(d, 5, -44, 4.2, WHITE); po(d, [(8.4, -45), (13, -43.6), (8.4, -42.2)], c2); el(d, 6.2, -45, .8, DARK)
    if kind == "tee": rr(d, -8, -46, 8, -43.6, c2, .8); rr(d, -5, -41.6, 5, -39.4, c2, .8)
    if kind in ("open", "leather"):
        po(d, [(-9, -62), (9, -62), (6, -18), (-6, -18)], c2)
        for s in (-1, 1): po(d, [(s * 9, -62), (s * 15, -56), (s * 7, -44)], shade(c, 22 if kind == "leather" else -22))
        if kind == "leather": d.line((X(-6.4), Y(-42), X(-6), Y(-18)), fill=(190, 188, 184), width=9)
    if kind == "hoodie":
        d.line((X(-4.5), Y(-58), X(-4.5), Y(-46)), fill=c2, width=14); d.line((X(4.5), Y(-58), X(4.5), Y(-47.5)), fill=c2, width=14); rr(d, -12, -37, 12, -27, shade(c, -14), 3)
    if kind in ("polo", "kurta", "aloha", "flannel", "rugby"):
        for s in (-1, 1): po(d, [(0, -53), (s * 10, -60), (s * 11, -54), (s * 4, -49)], shade(c, 26) if kind != "rugby" else c2)
        d.line((X(0), Y(-53), X(0), Y(-38 if kind in ("polo", "kurta", "rugby") else -18)), fill=shade(c, -36), width=7)
        for y in range(-50, -38 if kind in ("polo", "kurta", "rugby") else -20, 6): el(d, 0, y, .9, c2)
    if kind == "kurta": d.rectangle((X(-3), Y(-56), X(-1.8), Y(-38)), fill=c2); d.rectangle((X(1.8), Y(-56), X(3), Y(-38)), fill=c2)
    m = Image.new("L", im.size, 0); ImageDraw.Draw(m).rounded_rectangle((X(-20), Y(-60), X(20), Y(-21)), 6 * S, fill=255); im.paste(t, (0, 0), m)

def hair_back(d, who, c):
    dk = shade(c, -10)
    if who == "vega": el(d, 0, -113, 9, dk)
    if who == "nova": rr(d, 18, -98, 31, -56, dk, 6); rr(d, 17, -93, 24, -89, (196, 70, 74), 1)
    if who == "wren":
        for s in (-1, 1): a, b = sorted((s * 14, s * 28)); rr(d, a, -100, b, -48, dk, 7)
    if who == "journalist": rr(d, -28, -104, 28, -60, dk, 9)
    if who == "echo":
        for s in (-1, 1):
            for i, y in enumerate((-92, -80, -68, -57)): el(d, s * (22 + i % 2 * 2), y, 7.6, dk)
    if who == "sable":
        for i in range(-2, 3): el(d, i * 10.5, -106, 9, c)
        for s in (-1, 1): el(d, s * 25, -95, 8.4, c); el(d, s * 26, -83, 7, c)

def hair_front(d, who, c, hat):
    hi = shade(c, 16)
    if who not in ("knox", "drake"):
        for s in (-1, 1): a, b = sorted((s * 17.4, s * 22.4)); rr(d, a, -98, b, -80 if who != "rook" else -66, c, 1)
    if hat: return
    if who == "knox": rr(d, -22.4, -105, 22.4, -94, c, 8); d.rectangle((X(-22.4), Y(-97), X(22.4), Y(-93.4)), fill=c)
    if who == "vega": rr(d, -23, -108, 23, -93, c, 10); po(d, [(-22, -96), (0, -96), (-22, -88)], c); po(d, [(22, -96), (2, -96), (22, -88)], c); rr(d, -5, -107, -3, -97, hi, 1)
    if who == "rook":
        rr(d, -23.5, -108, 23.5, -93, c, 8)
        for x, h, q in ((-18, 112, -6), (-8, 117, -3), (3, 116, 5), (14, 112, 8)): po(d, [(x - 8, -103), (x + q, -h), (x + 8, -103)], c)
        for x in (-16, -6, 5, 15): po(d, [(x - 5, -94), (x + 5, -94), (x - 1, -89.6)], c)
    if who == "nova": rr(d, -23.5, -109, 23.5, -91, c, 11); d.rectangle((X(-22), Y(-98), X(22), Y(-90.6)), fill=c); rr(d, 4, -106, 14, -103.6, hi, 1)
    if who == "hawk": rr(d, -23, -110, 24, -93, c, 9); po(d, [(-24, -100), (-14, -117), (22, -114), (25, -100)], c); po(d, [(-22, -95), (12, -95), (-20, -89.6)], c); po(d, [(-12, -112), (16, -110), (14, -107.6), (-12, -109)], hi)
    if who == "sable": rr(d, -23, -107, 23, -93, c, 9)
    if who == "drake":
        rr(d, -23, -106, 23, -94, c, 7)
        for x in (-18, -9, 0, 9, 18): po(d, [(x - 7, -101), (x + 3, -117 + abs(x) * .22), (x + 7, -101)], c)
    if who == "wren": rr(d, -24, -109, 24, -93, c, 11); po(d, [(-23, -97), (6, -97), (-23, -84)], c); po(d, [(23, -97), (4, -97), (23, -86)], c)
    if who == "bishop": rr(d, -23, -109, 23, -94, c, 10); [d.line((X(x), Y(-107), X(x * 1.12), Y(-96)), fill=hi, width=9) for x in (-14, -7, 0, 7, 14)]
    if who == "journalist": rr(d, -25, -110, 25, -95, c, 11); po(d, [(-24, -98), (-6, -98), (-24, -80)], c); po(d, [(24, -98), (-8, -98), (24, -82)], c); rr(d, 4, -107, 15, -104.6, hi, 1)
    if who == "echo": rr(d, -24, -110, 24, -93, c, 12); po(d, [(-23, -96), (12, -96), (-23, -82)], c); po(d, [(23, -96), (10, -96), (23, -86)], c)

def arms(im, pose, skin, top):
    d = ImageDraw.Draw(im); kind, c, c2, long = top; c = c if kind != "tank" else skin; sl = shade(c, 9 if kind != "tank" else -6); low = sl if long else shade(skin, -6)
    def arm(*p):
        q = [(X(a), Y(b)) for a, b in p]; w = int(8.4 * S)
        dot = lambda a, b, f, r=w / 2: d.ellipse((a - r, b - r, a + r, b + r), fill=f)
        d.line(q, fill=low, width=w, joint="curve"); [dot(a, b, low) for a, b in q[:-1]]
        a, b = q[-1]; h = 4.7 * S; d.rounded_rectangle((a - h, b - h, a + h, b + h), 3 * S, fill=skin)
    for s in (-1, 1):
        a, b = sorted((s * 19, s * 28)); rr(d, a, -58, b, -32, sl if long or kind == "tank" else shade(skin, -6), 4)
        if not long and kind != "tank": rr(d, a - .3, -58, b + .3, -43, sl, 4)
    if pose == "knees": arm((-23.6, -36), (-15, -25)); arm((23.6, -36), (15, -25))
    if pose == "crossed": arm((23.6, -37), (-9, -38)); arm((-23.6, -37), (9, -42.5))
    if pose == "shrug": arm((-23.6, -36), (-37, -45)); arm((23.6, -36), (37, -45))
    if pose in ("phone", "offer"):   # at the ear, or held out to whoever's on the left
        if pose == "phone": arm((-23.6, -36), (-15, -25)); arm((23.6, -37), (34, -48), (27.5, -66)); x, y = 26.4, -76
        else: arm((23.6, -36), (15, -25)); arm((-23.6, -37), (-41, -47)); x, y = -43, -56
        rr(d, x - 4, y - 10.5, x + 4, y + 10.5, (26, 27, 32), 2); rr(d, x - 3.1, y - 8.8, x + 3.1, y + 8, (70, 78, 96) if pose == "phone" else (176, 224, 250), 1); el(d, x, y + 13 if pose == "phone" else y + 9.5, 4.2, skin)
    if pose == "wave": arm((23.6, -36), (15, -25)); arm((-23.6, -38), (-33, -58), (-29, -92))
    if pose in ("finger", "bare"):   # one finger up, with or without the plaster
        arm((-23.6, -36), (-15, -25)); arm((23.6, -36), (27, -50)); rr(d, 24.2, -73, 29.8, -50, skin, 2.8)
        if pose == "finger": rr(d, 23.4, -68, 30.6, -63, (232, 176, 124), 1.2); rr(d, 25.4, -67.4, 28.6, -63.6, (246, 214, 176), .6)
    if pose == "chin": arm((-23.6, -36), (-15, -25)); arm((23.6, -38), (11, -57))
    if pose in ("mug", "drink", "pizza", "bread"):
        arm((-23.6, -36), (-15, -25)); arm((23.6, -36), (15, -44))
        if pose == "mug": rr(d, 8, -53, 20, -42, (226, 96, 72), 2); d.arc((X(17), Y(-51), X(25), Y(-44)), 270, 90, fill=(226, 96, 72), width=26)
        if pose == "drink": po(d, [(9, -56), (21, -56), (19, -41), (11, -41)], (250, 176, 72)); d.line((X(16), Y(-54), X(20), Y(-64)), fill=(232, 72, 80), width=18); el(d, 9.6, -56, 3.6, (240, 226, 90))
        if pose == "pizza": po(d, [(6, -56), (24, -54), (14, -38)], (246, 200, 92)); po(d, [(5, -58), (25, -56), (24, -53), (6, -55)], (190, 122, 62)); el(d, 13, -51, 1.8, (204, 66, 50)); el(d, 18, -50, 1.6, (204, 66, 50))
        if pose == "bread": rr(d, 6, -57, 25, -47, (204, 142, 74), 5); [d.line((X(x), Y(-55.4), X(x + 3), Y(-51)), fill=(240, 204, 144), width=20) for x in (9, 14, 19)]
        el(d, 15, -42, 4.2, skin)

@lru_cache(256)
def person(who, wear="home", expr="neutral", pose="knees"):
    """A picture 1920 x 2048, sitting, feet at y = 1952."""
    top, (lk, lc), shoes, extra = dict(home=HOME, beach=BEACH, city=CITY)[wear][who]; skin = skin_of(who); hair = HAIR[who]
    im = Image.new("RGBA", (1920, 2048)); d = ImageDraw.Draw(im); hat = extra == "sunhat"
    hair_back(d, who, hair)
    if top[0] == "hoodie": rr(d, -25, -66, 25, -50, shade(top[1], -16), 8)
    pattern(im, top[0], top[1], top[2], who); d = ImageDraw.Draw(im)
    if top[0] == "tank":
        for s in (-1, 1): a, b = sorted((s * 13, s * 21)); rr(d, a, -61, b, -46, skin, 3)
    for s in (-1, 1):
        a, b = sorted((s * 2.5, s * 18.5)); shin = lc if lk != "short" else skin
        rr(d, a + 1.2, -20, b - 1.2, -3, shade(shin, -14), 3); rr(d, a, -29, b, -14, lc, 5)
        if lk == "check":
            for u in (4, 9): d.rectangle((X(a + u), Y(-28), X(a + u + 1.4), Y(-4)), fill=shade(lc, 44))
            for y in (-24, -18, -11): d.rectangle((X(a + 1.2), Y(y), X(b - 1.2), Y(y + 1.3)), fill=shade(lc, 44))
        a, b = sorted((s * 2, s * 19))
        if shoes == "trainers": rr(d, a, -9, b, 0, WHITE, 3); rr(d, a, -2.4, b, 0, (208, 88, 66), 1); rr(d, a + 5, -8, b - 5, -5, (170, 172, 178), 1)
        if shoes == "boots": rr(d, a, -10, b, 0, (62, 44, 34), 3); rr(d, a, -2.2, b, 0, (30, 24, 20), .8)
        if shoes == "socks": rr(d, a + 1, -9, b - 1, 0, (222, 216, 204), 4); d.rectangle((X(a + 1.6), Y(-9), X(b - 1.6), Y(-7.4)), fill=(200, 84, 74))
        if shoes in ("slides", "flip"): rr(d, a + 1, -8, b - 1, -1, skin, 3); rr(d, a, -2.4, b, 0, (52, 54, 62), 1); rr(d, a + .4, -6.4, b - .4, -3.6, (52, 54, 62) if shoes == "slides" else (238, 104, 72), 1)
        if shoes == "bunny":
            rr(d, a, -9, b, 0, (246, 190, 200), 4); m = (a + b) / 2
            for q in (-3, 3): rr(d, m + q - 1.6, -17, m + q + 1.6, -7, (246, 190, 200), 1.6); el(d, m + q, -5, .9, DARK)
            el(d, m, -3, 1.2, (222, 96, 120))
    rr(d, -22, -102, 22, -58, skin, 10); [rr(d, a, -84, a + 5, -74, skin, 2) for a in (-25, 20)]
    if extra == "burn": d.rectangle((X(-14), Y(-75), X(14), Y(-71)), fill=(232, 128, 104)); rr(d, -5, -77, 5, -69.6, (232, 128, 104), 2)
    d.rectangle((X(-2), Y(-73), X(2), Y(-70)), fill=shade(skin, -22) if extra != "burn" else (214, 104, 84))
    b = BEARD.get(who)
    if b == 1:
        k = .28; rr(d, -20, -72, 20, -58, tuple(int(p + (q - p) * k) for p, q in zip(skin, hair)), 8)
    if b == 2: rr(d, -21, -72, 21, -57, hair, 9); [d.rectangle((X(a), Y(-80), X(a + 5), Y(-66)), fill=hair) for a in (-22, 17)]
    if hat:   # wide straw brim
        rr(d, -22.4, -98, 22.4, -92, hair, 3)
    hair_front(d, who, hair, hat)
    if hat: rr(d, -21, -117, 21, -96, (232, 204, 144), 11); rr(d, -21, -101, 21, -96, (188, 74, 62), 1); el(d, 0, -95, 37, (222, 190, 126), 4)
    e = E[expr]; _face(im, e, BROW.get(who, shade(hair, -14))); d = ImageDraw.Draw(im)
    if b == 3: rr(d, -9, -70.4, 9, -67.2, hair, 1.5); [el(d, s * 9, -68, 1.8, hair) for s in (-1, 1)]
    if extra == "shades":
        for s in (-1, 1): a, z = sorted((s * 3, s * 18)); rr(d, a, -103, z, -94.5, (24, 24, 28), 3); rr(d, a + 2, -101.6, a + 6, -99.8, (92, 100, 116), .8)
        d.rectangle((X(-22), Y(-102), X(22), Y(-100.4)), fill=(24, 24, 28))
    if who == "echo": [el(d, s * 23, -72, 1.5, GOLD) for s in (-1, 1)]
    if who == "drake" and wear != "beach": rr(d, -23, -99.4, 23, -96.4, (60, 62, 68), 1); [rr(d, a, -102, a + 11, -93.6, (111, 176, 216), 3) for a in (-14, 3)]
    if extra == "press": d.line((X(-7), Y(-58), X(0), Y(-46), X(7), Y(-58)), fill=(206, 74, 62), width=16); rr(d, -7, -47, 7, -36, WHITE, 1.4); d.text((X(0), Y(-41.5)), "PRESS", font=font(68), fill=DARK, anchor="mm")
    arms(im, pose, skin, top)
    if who in BANDAGED: d = ImageDraw.Draw(im); rr(d, -28.8, -53, -18.2, -44, WHITE, 1.6); d.line((X(-28.4), Y(-50), X(-18.6), Y(-50)), fill=(216, 212, 204), width=10); d.line((X(-28.4), Y(-47), X(-18.6), Y(-47)), fill=(216, 212, 204), width=10)
    return im

# ---------------------------------------------------------------- the places, twice the size

def glow(im, spots, colour, blur=22):
    w, h = im.size; g = Image.new("L", (w // 8, h // 8), 0)
    for x, y, r, a in spots:
        o = Image.new("L", g.size, 0); ImageDraw.Draw(o).ellipse(((x - r) / 8, (y - r) / 8, (x + r) / 8, (y + r) / 8), fill=a); g = ImageChops.add(g, o)
    return Image.composite(Image.new("RGB", im.size, colour), im, g.filter(ImageFilter.GaussianBlur(blur)).resize(im.size))

def bulbs(d, x0, y0, x1, y1, sag, n):
    p = lambda t: (x0 + (x1 - x0) * t, y0 + (y1 - y0) * t + sag * 4 * t * (1 - t)); d.line([p(i / 40) for i in range(41)], fill=(48, 40, 38), width=7); out = []
    for i in range(n): a, b = p((i + .5) / n); d.ellipse((a - 17, b + 4, a + 17, b + 44), fill=(255, 226, 150)); out.append((a, b + 24, 110, 90))
    return out

def plant(d, x, y, k, pot=(206, 112, 78)):
    for a in range(-4, 5):
        t = a * .33; ex, ey = x + math.sin(t) * 210 * k, y - 150 * k - math.cos(t) * 300 * k; n = (math.cos(t) * 34 * k, math.sin(t) * 34 * k); mx, my = (x + ex) / 2, (y - 110 * k + ey) / 2
        d.polygon([(x, y - 100 * k), (mx - n[0], my - n[1]), (ex, ey), (mx + n[0], my + n[1])], fill=(62 + a % 2 * 16, 122 + a % 2 * 18, 82))
    d.polygon([(x - 78 * k, y - 130 * k), (x + 78 * k, y - 130 * k), (x + 56 * k, y), (x - 56 * k, y)], fill=pot); d.rectangle((x - 86 * k, y - 150 * k, x + 86 * k, y - 112 * k), fill=shade(pot, 18))

@lru_cache(8)
def place(name):
    w, h = W * Q, H * Q; im = Image.new("RGB", (w, h)); d = ImageDraw.Draw(im); F = 2360
    if name in ("home", "home-night"):     # a big, lived-in loft: brick, a wall of windows, books, plants, a bicycle nobody owns up to
        late = name == "home-night"   # dark outside, and only the lamps on
        d.rectangle((0, 0, w, h), fill=(236, 214, 184)); d.rectangle((0, 0, w, 620), fill=(214, 186, 152))
        for x in range(-100, w, 420): d.polygon([(x, 0), (x + 90, 0), (x + 90, 620), (x, 620)], fill=(168, 120, 82))
        d.rectangle((0, 560, w, 640), fill=(150, 104, 70))
        d.rectangle((500, 820, 1660, 1960), fill=(122, 86, 62)); d.rectangle((530, 850, 1630, 1930), fill=(30, 34, 70) if late else (164, 214, 232))
        d.ellipse((1240, 960, 1400, 1120), fill=(255, 240, 190)); 
        for x, y, r in ((620, 1760, 220), (900, 1820, 250), (1240, 1780, 240), (1540, 1810, 220)): d.ellipse((x - r, y - r * .8, x + r, y + r), fill=(28, 46, 58) if late else (128, 178, 122))
        d.rectangle((530, 1900, 1630, 1930), fill=(24, 40, 50) if late else (110, 160, 106)); d.rectangle((380, 1500, 500, 2100), fill=(236, 214, 184)); d.rectangle((1660, 1500, 1800, 2100), fill=(236, 214, 184)); d.rectangle((500, 820, 530, 1960), fill=(122, 86, 62)); d.rectangle((1630, 820, 1660, 1960), fill=(122, 86, 62)); d.rectangle((500, 1930, 1660, 2200), fill=(236, 214, 184)); d.rectangle((470, 1930, 1690, 1974), fill=(150, 108, 78))
        for x in (890, 1260): d.rectangle((x, 850, x + 24, 1930), fill=(122, 86, 62))
        d.rectangle((530, 1360, 1630, 1384), fill=(122, 86, 62))
        for s, x in ((1, 440), (-1, 1620)): d.polygon([(x, 780), (x + 110, 780), (x + 110 + s * 20, 2060), (x - 10 * s, 2060)], fill=(222, 118, 88))
        d.rectangle((400, 760, 1760, 784), fill=(92, 66, 50))
        cols = [(204, 90, 70), (70, 130, 134), (236, 184, 88), (92, 104, 150), (232, 224, 208), (150, 98, 130)]
        for j, y in enumerate((1120, 1480, 1840)):
            d.rectangle((30, y, 390, y + 28), fill=(140, 96, 66)); x = 50; i = j * 2
            while x < 330: bw = 26 + i * 13 % 24; bh = 150 + i * 37 % 80; d.rectangle((x, y - bh, x + bw, y), fill=cols[i % 6]); x += bw + 5; i += 1
        for (x, y, a, b, c) in ((1800, 980, 300, 220, (92, 150, 150)), (1840, 1260, 240, 300, (236, 170, 96))): d.rectangle((x, y, x + a, y + b), fill=(92, 66, 50)); d.rectangle((x + 16, y + 16, x + a - 16, y + b - 16), fill=c); d.ellipse((x + a / 2 - 50, y + b / 2 - 50, x + a / 2 + 50, y + b / 2 + 50), fill=(250, 240, 220))
        d.rectangle((0, F - 60, w, F), fill=(196, 158, 122)); d.rectangle((0, F, w, h), fill=(190, 134, 88))
        for i, y in enumerate((F, F + 90, F + 210, F + 370, F + 580, F + 850, F + 1190)):
            d.line((0, y, w, y), fill=(166, 112, 72), width=7)
            for x in range(-300 + i * 173 % 500, w, 620): d.line((x, y, x, y + 90 + i * 60), fill=(166, 112, 72), width=6)
        d.ellipse((60, 2560, w - 60, 3420), fill=(60, 120, 124)); d.ellipse((120, 2595, w - 120, 3385), fill=(236, 220, 190)); d.ellipse((190, 2640, w - 190, 3340), fill=(74, 138, 140))
        plant(d, 190, 2480, 1.25); plant(d, 1990, 2500, 1.5, (232, 224, 208))
        sp = bulbs(d, 0, 640, w / 2, 660, 90, 8) + bulbs(d, w / 2, 660, w, 640, 90, 8)
        if late:
            im = Image.merge("RGB", [c.point(lambda v, q=q: int(v * q)) for c, q in zip(im.split(), (.66, .54, .58))])
            return glow(im, [(x, y, r * .9, a + 20) for x, y, r, a in sp] + [(260, 1300, 420, 50), (1960, 1300, 420, 50)], (255, 206, 130), 9)
        return glow(glow(im, sp, (255, 232, 170), 9), [(w / 2, 1500, 900, 60)], (255, 246, 214), 40)
    if name == "beach":
        for y in range(0, 1700, 20): t = y / 1700; d.rectangle((0, y, w, y + 20), fill=(int(96 + 130 * t), int(188 + 44 * t), int(232 - 4 * t)))
        d.ellipse((1500, 420, 1800, 720), fill=(255, 244, 196))
        for x, y, k in ((360, 640, 1.2), (1120, 900, .8), (1900, 1080, 1)): [d.ellipse((x + a * k - r * k, y + b * k - r * k, x + a * k + r * k, y + b * k + r * k), fill=(252, 252, 250)) for a, b, r in ((-130, 20, 70), (-40, -20, 100), (70, 0, 85), (150, 30, 60))]
        d.rectangle((0, 1690, w, 2240), fill=(48, 156, 180)); d.rectangle((0, 1900, w, 2240), fill=(74, 184, 196))
        d.polygon([(260, 1690), (520, 1560), (760, 1610), (980, 1690)], fill=(92, 146, 112))
        d.polygon([(1400, 1640), (1640, 1640), (1590, 1700), (1440, 1700)], fill=(214, 84, 66)); d.polygon([(1510, 1380), (1510, 1625), (1660, 1625)], fill=(252, 250, 244)); d.line((1505, 1370, 1505, 1640), fill=(110, 80, 60), width=10)
        for i in range(14): x = i * 170 + 40; y = 1790 + i * 97 % 330; d.rounded_rectangle((x, y, x + 120, y + 12), 6, fill=(190, 234, 232))
        for i in range(0, w + 200, 200): d.ellipse((i - 130, 2170, i + 130, 2290), fill=(250, 252, 248))
        d.rectangle((0, 2240, w, h), fill=(244, 214, 158)); [d.ellipse((i - 130, 2196, i + 130, 2310), fill=(244, 214, 158)) for i in range(100, w + 200, 200)]
        r = random.Random(3)
        for _ in range(260): x, y = r.randrange(w), r.randrange(2330, h); d.ellipse((x, y, x + 12, y + 7), fill=(224, 188, 130))
        for bx, tx, ty, k in ((150, 330, 1000, 1.25), (2060, 1880, 1240, 1)):   # palms
            pts = [(bx + (tx - bx) * t ** 1.6, 2460 + (ty - 2460) * t) for t in [i / 14 for i in range(15)]]
            for i, (a, b) in enumerate(pts[:-1]): z = (64 - i * 2.2) * k; d.polygon([(a - z, b), (a + z, b), (pts[i + 1][0] + z * .8, pts[i + 1][1]), (pts[i + 1][0] - z * .8, pts[i + 1][1])], fill=(158, 112, 74) if i % 2 else (142, 98, 64))
            for a in (-2.9, -2.3, -1.9, -1.2, -.8, -.3, .25, 2.85):
                ex, ey = tx + math.cos(a) * 430 * k, ty + math.sin(a) * 260 * k + 130 * k; mx, my = tx + math.cos(a) * 250 * k, ty + math.sin(a) * 250 * k - 40 * k
                d.polygon([(tx, ty - 24), (mx, my - 56 * k), (ex, ey), (mx, my + 50 * k), (tx, ty + 24)], fill=(56, 146, 92) if a < -1 else (72, 166, 102))
            [d.ellipse((tx + a - 30, ty + 10, tx + a + 30, ty + 70), fill=(112, 74, 48)) for a in (-34, 30)]
        d.rounded_rectangle((90, 3000, 420, 3200), 24, fill=(214, 74, 62)); d.rounded_rectangle((70, 2950, 440, 3020), 20, fill=WHITE)   # cool box
        d.ellipse((1780, 3060, 2020, 3300), fill=WHITE); [d.pieslice((1780, 3060, 2020, 3300), a, a + 45, fill=c) for a, c in ((0, (226, 84, 66)), (90, (246, 190, 74)), (180, (72, 156, 190)), (270, (92, 176, 120)))]
        return im
    if name.startswith("restaurant"):   # small, warm, and somebody's watching from the roof across the street
        d.rectangle((0, 0, w, h), fill=(150, 62, 52)); d.rectangle((0, 0, w, 420), fill=(112, 44, 42)); d.rectangle((0, 404, w, 440), fill=(196, 140, 84))
        d.rectangle((330, 640, 1830, 1900), fill=(74, 46, 36)); d.rectangle((370, 680, 1790, 1860), fill=(44, 40, 82))   # the window
        r = random.Random(5)
        for _ in range(26): x, y = r.randrange(380, 1780), r.randrange(690, 1000); d.ellipse((x, y, x + 8, y + 8), fill=(236, 224, 230))
        d.ellipse((1560, 730, 1680, 850), fill=(250, 236, 206)); d.rectangle((560, 1230, 1600, 1860), fill=(98, 62, 86)); d.rectangle((530, 1200, 1630, 1240), fill=(128, 84, 102))
        for y in range(1300, 1800, 170):
            for x in range(620, 1560, 160): d.rectangle((x, y, x + 80, y + 100), fill=(255, 214, 128) if r.random() < .5 else (62, 44, 70))
        for x, c, q in ((760, (74, 50, 36), 0), (880, (164, 82, 42), 1), (1000, (216, 178, 104), 1)) if name == "restaurant" else ():    # Vega, Rook, Drake
            d.rounded_rectangle((x - 32, 1150, x + 32, 1204), 10, fill=(38, 36, 44) if not q else (176, 54, 46) if x == 880 else (52, 98, 74)); d.rounded_rectangle((x - 36, 1080, x + 36, 1160), 12, fill=(226, 180, 146)); d.rounded_rectangle((x - 40, 1064, x + 40, 1100), 14, fill=c)
            if q: [d.polygon([(x + a - 14, 1072), (x + a, 1040), (x + a + 14, 1072)], fill=c) for a in (-22, 0, 22)]
            else: d.ellipse((x - 17, 1034, x + 17, 1070), fill=c)
            [d.rectangle((x + a - 5, 1118, x + a + 5, 1130), fill=(24, 22, 26)) for a in (-14, 14)]
        if name == "restaurant": d.rectangle((700, 1116, 766, 1136), fill=(20, 20, 24)); d.ellipse((684, 1106, 714, 1146), fill=(180, 226, 250))   # her scope
        d.rectangle((1068, 680, 1092, 1860), fill=(74, 46, 36)); d.rectangle((290, 1860, 1870, 1920), fill=(196, 140, 84))
        for s, x in ((1, 290), (-1, 1870)): d.polygon([(x, 600), (x + s * 250, 600), (x + s * 120, 1300), (x + s * 40, 1960), (x, 1960)], fill=(222, 178, 106))
        d.rectangle((250, 580, 1910, 612), fill=(74, 46, 36))
        for x in (30, 1930):
            for y in (900, 1240, 1580):
                d.rectangle((x, y, x + 200, y + 24), fill=(74, 46, 36))
                for i in range(4): a = x + 16 + i * 46; c = ((62, 98, 72), (110, 36, 48), (226, 196, 120))[(i + y // 340) % 3]; d.rounded_rectangle((a, y - 120, a + 34, y), 8, fill=c); d.rectangle((a + 11, y - 170, a + 23, y - 116), fill=c)
        d.rectangle((0, 2020, w, F), fill=(92, 52, 42)); d.rectangle((0, 2004, w, 2036), fill=(196, 140, 84))
        for x in range(60, w, 260): d.rectangle((x, 2080, x + 200, F - 40), outline=(116, 70, 54), width=10)
        n = 0
        for i, y in enumerate((F, F + 110, F + 250, F + 430, F + 660, F + 950, F + 1300)):
            z = (F, F + 110, F + 250, F + 430, F + 660, F + 950, F + 1300, h + 400)[i + 1]; k = 1 + (y - F) * .0011; k2 = 1 + (z - F) * .0011
            for j in range(-9, 9): d.polygon([(w / 2 + j * 170 * k, y), (w / 2 + (j + 1) * 170 * k, y), (w / 2 + (j + 1) * 170 * k2, z), (w / 2 + j * 170 * k2, z)], fill=(232, 214, 184) if (i + j) % 2 else (92, 74, 70))
        sp = []
        for x, y in ((420, 760), (1080, 560), (1740, 760)): d.line((x, 0, x, y - 90), fill=(40, 28, 28), width=10); d.pieslice((x - 120, y - 120, x + 120, y + 120), 180, 360, fill=(52, 98, 84)); d.ellipse((x - 40, y - 26, x + 40, y + 44), fill=(255, 236, 180)); sp.append((x, y + 30, 330, 120))
        plant(d, 130, 2560, 1.2, (232, 224, 208)); plant(d, 2040, 2560, 1.3)
        return glow(im, sp, (255, 214, 140), 12)
    for y in range(0, F, 20): t = y / F; d.rectangle((0, y, w, y + 20), fill=(int(40 + 196 * t ** 1.5), int(36 + 92 * t ** 1.4), int(84 + 26 * t)))    # rooftop, dusk
    r = random.Random(8)
    for _ in range(70): x, y = r.randrange(w), r.randrange(900); d.ellipse((x, y, x + 9, y + 9), fill=(236, 224, 230))
    d.ellipse((1560, 460, 1760, 660), fill=(250, 236, 206))
    for layer, (c, lo, hi) in enumerate((((104, 66, 104), 1250, 1650), ((66, 46, 84), 1500, 1900))):
        x = -40
        while x < w:
            bw = r.randrange(150, 290); top = r.randrange(lo, hi); d.rectangle((x, top, x + bw, F), fill=c)
            for yy in range(top + 40, 2200, 74):
                for xx in range(x + 26, x + bw - 40, 56):
                    if r.random() < .42: d.rectangle((xx, yy, xx + 24, yy + 34), fill=(255, 214, 128) if layer else (214, 148, 128))
            x += bw + 8
    d.rectangle((0, 2150, w, F + 40), fill=(146, 84, 72))
    for j, y in enumerate(range(2150, F + 40, 50)): d.line((0, y, w, y), fill=(120, 66, 60), width=6); [d.line((x, y, x, y + 50), fill=(120, 66, 60), width=6) for x in range(j % 2 * 70, w, 140)]
    d.rectangle((0, 2120, w, 2166), fill=(182, 120, 100)); d.rectangle((0, F + 40, w, h), fill=(104, 78, 82))
    for y in (F + 130, F + 260, F + 440, F + 680, F + 1000): d.line((0, y, w, y), fill=(88, 64, 72), width=8)
    d.ellipse((240, 2580, w - 240, 3260), fill=(176, 84, 74)); d.ellipse((310, 2624, w - 310, 3216), fill=(224, 176, 120))
    plant(d, 170, 2560, 1.15, (92, 128, 132)); 
    d.pieslice((1810, 2220, 2110, 2520), 0, 180, fill=(44, 40, 44)); d.pieslice((1810, 2180, 2110, 2480), 180, 360, fill=(190, 62, 54)); [d.line((1960 + a * .4, 2500, 1960 + a, 2760), fill=(44, 40, 44), width=16) for a in (-100, 0, 100)]
    for x in (90, w - 90): d.rectangle((x - 14, 900, x + 14, 2200), fill=(52, 40, 46))
    sp = bulbs(d, 90, 920, w - 90, 920, 210, 13) + bulbs(d, 90, 1080, w - 90, 1080, 260, 13)
    return glow(im, sp, (255, 214, 140), 9)

def sofa(im, x0, x1, seat, k, n):
    """Their couch: mustard, a bit saggy, odd cushions. The same one in every place."""
    a = 13 * k; back = seat - 43 * k; foot = seat + 20 * k; c = (232, 168, 62)
    sh = Image.new("L", (im.width // 4, im.height // 4), 0); ImageDraw.Draw(sh).ellipse(((x0 - a * 1.5) / 4, (foot - 8 * k) / 4, (x1 + a * 1.5) / 4, (foot + 9 * k) / 4), fill=110)
    im.paste((40, 26, 24), (0, 0), sh.filter(ImageFilter.GaussianBlur(2 * k / 4)).resize(im.size)); d = ImageDraw.Draw(im); st = (x1 - x0) / n
    for x in (x0 + 4 * k, x1 - 4 * k): d.rectangle((x - 2 * k, seat + 12 * k, x + 2 * k, foot), fill=(112, 74, 48))
    d.rounded_rectangle((x0 - a * .6, back + 4 * k, x1 + a * .6, seat + 15 * k), 9 * k, fill=shade(c, -34))
    for i in range(n): d.rounded_rectangle((x0 + i * st + k, back, x0 + (i + 1) * st - k, seat + 4 * k), 9 * k, fill=c); d.ellipse((x0 + (i + .5) * st - k, back + 20 * k, x0 + (i + .5) * st + k, back + 22 * k), fill=shade(c, -50))
    for i, f in enumerate(((78, 146, 148), (214, 92, 74), (240, 226, 200))[: n + 1 if n < 3 else 3]):
        x = x0 + min(n, [0.02, n - .02, n / 2][i]) * st; d.rounded_rectangle((x - 9 * k, seat - 27 * k, x + 9 * k, seat - 5 * k), 4 * k, fill=f)
    for i in range(n): d.rounded_rectangle((x0 + i * st + .5 * k, seat - 4 * k, x0 + (i + 1) * st - .5 * k, seat + 9 * k), 5 * k, fill=shade(c, 14))
    for x in (x0 - a * .5, x1 + a * .5): d.rounded_rectangle((x - a * .55, seat - 19 * k, x + a * .55, seat + 15 * k), 6.5 * k, fill=shade(c, -14))

def chair(im, x, seat, k):
    d = ImageDraw.Draw(im); c = (122, 78, 50)
    d.rounded_rectangle((x - 25 * k, seat - 50 * k, x + 25 * k, seat + 4 * k), 8 * k, fill=c); d.rounded_rectangle((x - 20 * k, seat - 45 * k, x + 20 * k, seat - 6 * k), 6 * k, fill=(178, 66, 58))
    for s in (-1, 1): d.rectangle((x + s * 21 * k - 2 * k, seat, x + s * 21 * k + 2 * k, seat + 22 * k), fill=shade(c, -20))

def dinner(im, x, y, k, bread=True, half=60):
    """A round table with a checked cloth: a candle, the bread, and the plant that Hawk has been talking to. y: the top's middle."""
    d = ImageDraw.Draw(im); w = half * k; red, white = (200, 62, 54), (246, 238, 224); foot = y + 40 * k
    d.ellipse((x - w * 1.1, foot - 6 * k, x + w * 1.1, foot + 9 * k), fill=(58, 42, 42))
    n = 14
    for i in range(n):
        a, b = (-1 + 2 * i / n) * w, (-1 + 2 * (i + 1) / n) * w; q = lambda v: math.sqrt(max(0, 1 - (v / w) ** 2)) * 8 * k
        d.polygon([(x + a, y + q(a)), (x + b, y + q(b)), (x + b * 1.03, foot - 3 * k + q(b)), (x + a * 1.03, foot - 3 * k + q(a))], fill=white if i % 2 else shade(red, -8))
    d.ellipse((x - w, y - 9 * k, x + w, y + 9 * k), fill=white); [d.arc((x - w * q, y - 9 * k * q, x + w * q, y + 9 * k * q), 0, 360, fill=red, width=round(1.4 * k)) for q in (.97, .62)]
    d.rounded_rectangle((x + 2 * k, y - 13 * k, x + 6 * k, y - 1 * k), k, fill=(250, 244, 226)); d.ellipse((x + 2 * k, y - 20 * k, x + 6 * k, y - 12 * k), fill=(255, 190, 70)); d.ellipse((x + 3 * k, y - 17.4 * k, x + 5 * k, y - 12.6 * k), fill=(255, 244, 190)); d.ellipse((x - k, y - 3 * k, x + 9 * k, y + k), fill=(196, 140, 84))
    px, py = x - 11 * k, y + 1 * k
    for a in range(-3, 4): t = a * .38; ex, ey = px + math.sin(t) * 9 * k, py - 7 * k - math.cos(t) * 13 * k; d.polygon([(px, py - 7 * k), (px + (ex - px) * .5 - 1.8 * k, (py - 7 * k + ey) / 2), (ex, ey), (px + (ex - px) * .5 + 1.8 * k, (py - 7 * k + ey) / 2)], fill=(72 + a % 2 * 20, 142 + a % 2 * 18, 92))
    d.polygon([(px - 5 * k, py - 8 * k), (px + 5 * k, py - 8 * k), (px + 3.6 * k, py), (px - 3.6 * k, py)], fill=(206, 112, 78))
    d.ellipse((x + 17 * k, y - 5 * k, x + 41 * k, y + 5 * k), fill=(160, 106, 62)); d.ellipse((x + 19 * k, y - 4.4 * k, x + 39 * k, y + 3 * k), fill=(120, 78, 46))
    if bread: [d.rounded_rectangle((x + a * k, y - 7.5 * k, x + (a + 9) * k, y - .5 * k), 3 * k, fill=c) for a, c in ((20, (204, 142, 74)), (29, (214, 154, 84)), (24.5, (224, 166, 94)))]

def put(im, who, x, ground, k):
    p = person(*who); f = k / S; p = p.resize((int(p.width * f), int(p.height * f)), Image.LANCZOS); im.paste(p, (int(x - p.width / 2), int(ground - FEET * f)), p)

def table(im, x, y, k, on=False):
    """Low table: pizza, and the old radio Command calls on."""
    d = ImageDraw.Draw(im); w = 300 * k; d.ellipse((x - w, y + 60 * k, x + w, y + 170 * k), fill=shade(im.getpixel((int(x), int(y + 100 * k))), -36))
    for s in (-1, 1): d.polygon([(x + s * w * .7, y), (x + s * w * .6, y), (x + s * w * .72, y + 130 * k), (x + s * w * .78, y + 130 * k)], fill=(112, 74, 48))
    d.ellipse((x - w, y - 62 * k, x + w, y + 70 * k), fill=(126, 84, 54)); d.ellipse((x - w, y - 74 * k, x + w, y + 54 * k), fill=(176, 122, 80))
    d.polygon([(x - 210 * k, y - 34 * k), (x - 40 * k, y - 34 * k), (x - 20 * k, y + 24 * k), (x - 240 * k, y + 24 * k)], fill=(238, 224, 196)); d.ellipse((x - 206 * k, y - 28 * k, x - 52 * k, y + 18 * k), fill=(226, 160, 74)); [d.ellipse((x + a * k - 9 * k, y + b * k - 5 * k, x + a * k + 9 * k, y + b * k + 5 * k), fill=(198, 62, 48)) for a, b in ((-160, -12), (-120, 2), (-92, -14))]
    a, b = x + 100 * k, y - 100 * k; d.line((a + 76 * k, b, a + 120 * k, b - 104 * k), fill=(150, 150, 150), width=int(6 * k)); d.rounded_rectangle((a - 90 * k, b, a + 90 * k, b + 108 * k), 14 * k, fill=(96, 110, 78)); d.ellipse((a - 74 * k, b + 18 * k, a - 2 * k, b + 90 * k), fill=(48, 54, 42))
    for q in range(3): d.line((a - 62 * k, b + (38 + q * 16) * k, a - 14 * k, b + (38 + q * 16) * k), fill=(120, 134, 98), width=int(4 * k))
    d.rectangle((a + 14 * k, b + 22 * k, a + 76 * k, b + 44 * k), fill=(240, 224, 170)); d.ellipse((a + 30 * k, b + 56 * k, a + 58 * k, b + 84 * k), fill=(255, 70, 52) if on else (110, 40, 36))

def wide(name, cast, on=False):
    im = place(name).copy(); n = len(cast); k = {2: 8, 3: 7.6, 4: 6.9, 5: 6}[n]; gap = 60 * k; g = 2860; x0 = W - gap * n / 2; sofa(im, x0, x0 + gap * n, g - 20 * k, k, n)
    for i, who in enumerate(cast): put(im, who, x0 + gap * (i + .5), g, k)
    table(im, W, 3080, 1.25, on); return im.resize((W, H), Image.LANCZOS)

def close(name, who, cap="", gold=(), k=15.5):
    bg = place(name).crop((300, 560, 300 + 1560, 560 + 2773)).resize((W, H), Image.LANCZOS).filter(ImageFilter.GaussianBlur(9)); g = 560 + 117 * k
    sofa(bg, -500, W + 500, g - 20 * k, k, 3); put(bg, who, W / 2, g, k); tag(bg, who[0].upper(), 1552)
    if cap: caption(bg, cap, gold=gold)
    return bg

def boards():
    p = lambda n, w, e="neutral", q="knees": (n, w, e, q)
    sheet("casual-1-places", [
        ("AT HOME, FIVE OF THEM", wide("home", [p("nova", "home", "sigh", "mug"), p("knox", "home", "stare", "crossed"), p("rook", "home", "innocent", "pizza"), p("vega", "home", "sideeyeL", "crossed"), p("drake", "home", "laugh")])),
        ("AT THE BEACH, FOUR", wide("beach", [p("bishop", "beach", "smile", "drink"), p("vega", "beach", "deadpan", "crossed"), p("rook", "beach", "laugh", "drink"), p("sable", "beach", "brow")])),
        ("ROOFTOP, JUST TWO", wide("city", [p("rook", "city", "guilty"), p("vega", "city", "sideeyeL", "crossed")])),
        ("CLOSE-UP AT HOME", close("home", p("rook", "home", "innocent", "shrug"), "Me? I was very quiet.", ("quiet",))),
        ("CLOSE-UP AT THE BEACH", close("beach", p("vega", "beach", "deadpan", "crossed"), "I don't do holidays.", ("holidays",))),
        ("CLOSE-UP ON THE ROOFTOP", close("city", p("hawk", "city", "brow", "chin"), "I saw everything.", ("everything",)))], 3, 540, 960)
    cw, ch = 214, 268; out = Image.new("RGB", (10 * cw + 20, 3 * (ch + 50) + 60), (246, 236, 218)); d = ImageDraw.Draw(out)
    ex = dict(knox="stare", vega="deadpan", rook="innocent", nova="sigh", hawk="think", sable="brow", drake="laugh", wren="smile", bishop="shut", echo="smile")
    for i, n in enumerate(ORDER):
        text(d, 10 + (i + .5) * cw, 32, n.upper(), 38, DARK)
        for j, (w, _) in enumerate((("home", 0), ("beach", 0), ("city", 0))): put(out, p(n, w, ex[n], "crossed" if n in ("knox", "vega") else "knees"), 10 + (i + .5) * cw, 60 + (j + 1) * (ch + 50) - 48, 2.15)
    for j, t in enumerate(("AT HOME", "AT THE BEACH", "OUT IN THE CITY")): text(d, W + 10 if 0 else out.width / 2, 60 + (j + 1) * (ch + 50) - 22, t, 28, (176, 90, 60))
    out.save(f"{HERE}/storyboards/casual-2-clothes.png", optimize=True)

if __name__ == "__main__": boards()
