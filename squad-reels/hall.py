#!/usr/bin/env python3
"""The great hall and its couch, for any number of soldiers, and the storyboard stills made with them (no video).
  python3 hall.py     writes storyboards/hall-*.png"""
import os
from functools import lru_cache
from PIL import Image, ImageChops, ImageDraw, ImageFilter
from acting import soldier, E, FEET, S
from studio import text, font, game, caption, GOLD, DARK, INK, HERE
W, H = 1080, 1920
Q = 2                       # the hall is drawn at twice the size, so the camera can move in
RED, NAVY = (122, 30, 34), (24, 30, 46)
mix = lambda a, b, k: tuple(int(x + (y - x) * k) for x, y in zip(a, b))

@lru_cache(4)
def hall(talking=False):
    w, h = W * Q, H * Q; im = Image.new("RGB", (w, h), NAVY); d = ImageDraw.Draw(im)
    vx, vy = w / 2, 2060                        # vanishing point
    L, R, T, B = 560, 1600, 900, 2300           # the far wall
    P = lambda x, y, k: (vx + (x - vx) * k, vy + (y - vy) * k)
    d.polygon([(0, 0), (w, 0), (R, T), (L, T)], fill=(17, 20, 32)); d.polygon([(0, 0), (L, T), (L, B), (0, h)], fill=(33, 38, 56)); d.polygon([(w, 0), (R, T), (R, B), (w, h)], fill=(30, 35, 52))
    d.polygon([(L, B), (R, B), (w * 1.6, h), (-w * .6, h)], fill=(58, 50, 52))
    for i in range(-14, 15):                    # floor tiles
        d.line((vx + i * 74, B, vx + i * 74 * 8, h * 1.02 + 900), fill=(74, 64, 64), width=4)
    z = B
    while z < h: d.line((0, z, w, z), fill=(74, 64, 64), width=4); z += (z - vy) * .22
    d.polygon([(vx - 210, B), (vx + 210, B), (vx + 1000, h), (vx - 1000, h)], fill=RED)
    for s in (-1, 1): d.line((vx + s * 200, B, vx + s * 960, h), fill=GOLD, width=16)
    # Far wall: tall windows, and Command, a loudspeaker the size of a car.
    d.rectangle((L, T, R, B), fill=(44, 50, 72))
    for x in (L + 40, L + 190, R - 330, R - 180):
        d.rounded_rectangle((x, T + 260, x + 130, B - 160), 65, fill=(92, 118, 160)); d.line((x + 65, T + 270, x + 65, B - 160), fill=(44, 50, 72), width=10)
        for y in range(T + 400, B - 170, 150): d.line((x, y, x + 130, y), fill=(44, 50, 72), width=8)
    d.rectangle((L, T, R, T + 60), fill=GOLD); d.rectangle((L, B - 60, R, B), fill=(70, 52, 40))
    cx, cy = w // 2, 1330
    d.rounded_rectangle((cx - 26, T + 40, cx + 26, cy), 6, fill=(60, 54, 48))
    for r, f in ((250, (104, 74, 30)), (234, (214, 158, 66)), (196, (150, 104, 42)), (160, (190, 138, 58)), (118, (92, 62, 26)), (70, (30, 24, 20))): d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=f)
    lamp = (255, 62, 48) if talking else (92, 30, 28); d.ellipse((cx - 32, cy - 32, cx + 32, cy + 32), fill=lamp)
    d.rounded_rectangle((cx - 190, cy + 275, cx + 190, cy + 365), 12, fill=DARK); text(d, cx, cy + 318, "COMMAND", 70, GOLD)
    # Columns and banners down both sides, nearer ones bigger.
    for k in (1.12, 1.5, 2.08):
        for s in (-1, 1):
            e = L if s < 0 else R; x0, yt = P(e, T, k); _, yb = P(e, B, k); t = 46 * k; c = mix((46, 52, 74), (74, 80, 104), (k - 1) / 1.1)
            d.rectangle((x0 - t, yt, x0 + t, yb), fill=c); d.rectangle((x0 - t, yt, x0 - t * .5, yb), fill=mix(c, (0, 0, 0), .25))
            d.rectangle((x0 - t * 1.35, yb - 50 * k, x0 + t * 1.35, yb), fill=mix(c, (255, 255, 255), .08)); d.rectangle((x0 - t * 1.35, yt, x0 + t * 1.35, yt + 40 * k), fill=GOLD)
            bw = 40 * k; by = yt + 130 * k; bb = by + 470 * k
            d.polygon([(x0 - bw, by), (x0 + bw, by), (x0 + bw, bb), (x0, bb - 50 * k), (x0 - bw, bb)], fill=RED); d.rectangle((x0 - bw, by, x0 + bw, by + 12 * k), fill=GOLD)
            r = 22 * k; yy = by + 190 * k; d.polygon([(x0, yy - r), (x0 + r, yy), (x0, yy + r), (x0 - r, yy)], fill=GOLD)
    # Spotlights from the ceiling, and a pool of light where they sit.
    li = Image.new("L", (w // 8, h // 8), 0); ld = ImageDraw.Draw(li)
    for a, b in ((330, 700), (820, 960), (1340, 1200), (1830, 1460)): 
        one = Image.new("L", li.size, 0); ImageDraw.Draw(one).polygon([((a - 14) / 8, 0), ((a + 14) / 8, 0), ((b + 330) / 8, 2950 / 8), ((b - 330) / 8, 2950 / 8)], fill=34); li = ImageChops.add(li, one)
    ImageDraw.Draw(li).ellipse((150 / 8, 2560 / 8, 2010 / 8, 3120 / 8), fill=86)
    if talking: ImageDraw.Draw(li).ellipse(((cx - 330) / 8, (cy - 330) / 8, (cx + 330) / 8, (cy + 330) / 8), outline=150, width=10)
    li = li.filter(ImageFilter.GaussianBlur(7)).resize((w, h))
    return Image.composite(Image.new("RGB", (w, h), (255, 226, 170)), im, li)

def couch(im, x0, x1, seat, k, n):
    """A long red couch; seat is the seat's height on the picture, k pixels per unit."""
    d = ImageDraw.Draw(im); a = 13 * k; back = seat - 47 * k; foot = seat + 20 * k
    sh = Image.new("L", (im.width // 4, im.height // 4), 0); ImageDraw.Draw(sh).ellipse(((x0 - a * 1.6) / 4, (foot - 9 * k) / 4, (x1 + a * 1.6) / 4, (foot + 13 * k) / 4), fill=150)
    im.paste((8, 8, 12), (0, 0), sh.filter(ImageFilter.GaussianBlur(2 * k / 4)).resize(im.size)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((x0 - a * .7, back, x1 + a * .7, seat + 8 * k), 10 * k, fill=(150, 38, 42)); d.rounded_rectangle((x0 - a * .7, back, x1 + a * .7, back + 5 * k), 2.5 * k, fill=GOLD)
    step = (x1 - x0) / n
    for i in range(n):
        for j in (.25, .75):
            for yy in (17, 31): q = 1.1 * k; X = x0 + (i + j) * step; d.ellipse((X - q, back + yy * k - q, X + q, back + yy * k + q), fill=(98, 22, 26))
        if i: d.line((x0 + i * step, back + 8 * k, x0 + i * step, seat), fill=(116, 28, 32), width=max(2, int(.9 * k)))
    d.rounded_rectangle((x0 - 2 * k, seat - 3 * k, x1 + 2 * k, seat + 9 * k), 4 * k, fill=(174, 48, 50)); d.rectangle((x0 - 2 * k, seat + 8 * k, x1 + 2 * k, seat + 16 * k), fill=(104, 24, 28))
    for x in (x0 - a * .6, x1 + a * .6): d.rounded_rectangle((x - a * .6, seat - 20 * k, x + a * .6, seat + 17 * k), 6 * k, fill=(138, 34, 38)); d.ellipse((x - 4 * k, seat - 17 * k, x + 4 * k, seat - 9 * k), fill=GOLD)
    for x in (x0, x1): d.rectangle((x - 2 * k, seat + 16 * k, x + 2 * k, foot), fill=GOLD)

def put(im, who, x, ground, k):
    p = soldier(*who); f = k / S; p = p.resize((int(p.width * f), int(p.height * f)), Image.LANCZOS); im.paste(p, (int(x - p.width / 2), int(ground - FEET * f)), p)

def seated(cast, talking=False):
    """The whole hall with everyone in [cast] on it: up to five to a couch, the rest on a second one, higher up behind."""
    im = hall(talking).copy(); rows = [cast] if len(cast) <= 5 else [cast[: len(cast) // 2], cast[len(cast) // 2:]]
    for r, row in enumerate(rows):
        front = r == len(rows) - 1; n = len(row); k = {2: 5.4, 3: 5.2, 4: 4.8, 5: 4.5}[n] * (1 if front else .84); gap = 62 * k; g = 2900 if front else 2580
        if len(rows) == 1: g = 2820
        x0 = W * Q / 2 - gap * n / 2
        if not front:
            d = ImageDraw.Draw(im); d.rectangle((x0 - 130, g - 20, W * Q - x0 + 130, g + 110), fill=(84, 62, 46)); d.rectangle((x0 - 130, g - 20, W * Q - x0 + 130, g), fill=GOLD)
        couch(im, x0, x0 + gap * n, g - 20 * k, k, n)
        for i, who in enumerate(row): put(im, who, x0 + gap * (i + .5), g, k)
    return im

def shot(im, zoom=1.0, cx=.5, cy=.5):
    w, h = W * Q / zoom, H * Q / zoom; x = min(max(cx * W * Q - w / 2, 0), W * Q - w); y = min(max(cy * H * Q - h / 2, 0), H * Q - h)
    return im.crop((int(x), int(y), int(x + w), int(y + h))).resize((W, H), Image.LANCZOS)

def tag(im, name, y=1640, x=W / 2, s=74):
    d = ImageDraw.Draw(im); w = font(s).getlength(name) + s; d.rounded_rectangle((x - w / 2, y - s * .75, x + w / 2, y + s * .75), 10, fill=GOLD); text(d, x, y, name, s, DARK)

def close(who, cap="", gold=(), k=16):
    """A face, in the centre, the hall soft behind."""
    im = shot(hall(), 1.35, .5, .42).filter(ImageFilter.GaussianBlur(9)); g = 530 + 115 * k
    d = ImageDraw.Draw(im); couch(im, -400, W + 400, g - 20 * k, k, 3)
    put(im, who, W / 2, g, k); tag(im, who[0].upper()); 
    if cap: caption(im, cap, gold=gold)
    return im

def group(cast, cap="", k=6.3):
    """Two or three side by side: one's in trouble, the others look."""
    im = shot(hall(), 1.35, .5, .42).filter(ImageFilter.GaussianBlur(7)); g = 1560; couch(im, -60, W + 60, g - 20 * k, k, len(cast)); step = W / len(cast)
    for i, who in enumerate(cast): put(im, who, step * (i + .5), g, k); tag(im, who[0].upper(), g + 90, step * (i + .5), 46)
    if cap: caption(im, cap)
    return im

def sheet(name, cells, cols, cw, ch, head=None):
    rows = -(-len(cells) // cols); out = Image.new("RGB", (cols * (cw + 20) + 20, rows * (ch + 76) + 20), (20, 19, 22)); d = ImageDraw.Draw(out)
    for i, (label, im) in enumerate(cells):
        x, y = 20 + i % cols * (cw + 20), 14 + i // cols * (ch + 76); text(d, x, y + 28, label, 34, INK, "lm"); out.paste(im.resize((cw, ch), Image.LANCZOS), (x, y + 56))
    out.save(f"{HERE}/storyboards/{name}.png", optimize=True)

def boards():
    a = lambda n, e="neutral", p="knees", t=0: (n, e, p, True, t)
    two = [a("rook", "smile", "shrug"), a("vega", "sideeyeL", "crossed")]
    four = [a("nova", "sigh", "knees"), a("knox", "stare", "crossed"), a("vega", "sideeye", "crossed"), a("rook", "guilty", "knees")]
    five = [a("nova", "sideeye", "crossed"), a("knox", "stare", "crossed"), a("rook", "guilty", "shrug"), a("vega", "sideeyeL", "crossed"), a("drake", "laugh", "knees")]
    ten = [a("hawk", "deadpan", "crossed"), a("sable", "brow", "crossed"), a("wren", "smile"), a("bishop", "shut", "crossed"), a("echo", "think", "chin"),
           a("nova", "sigh", "crossed"), a("knox", "stare", "crossed"), a("rook", "innocent", "shrug"), a("vega", "sideeyeL", "crossed"), a("drake", "laugh")]
    sheet("hall-1-any-number", [(f"{n} IN THE HALL", shot(seated(c))) for n, c in (("TWO", two), ("FOUR", four), ("FIVE", five), ("ALL TEN", ten))], 4, 540, 960)
    w = shot(seated(five, True), 1.0); caption(w, "Rook. Who set off the alarm?", y=420, gold=("alarm",)); tag(w, "COMMAND", 215, s=50)
    g = game(4.1, (W, H), 1.3, .62, .40); caption(g, "Like a mouse.", y=640, gold=("mouse",))
    sheet("hall-2-very-quiet", [
        ("1  COMMAND ASKS", w), ("2  ROOK, INNOCENT", close(a("rook", "innocent", "shrug"), "Me? I was very quiet.", ("quiet",))),
        ("3  WHAT REALLY HAPPENED", g), ("4  SILENCE. EVERYONE LOOKS.", group([a("knox", "sideeye", "crossed"), a("rook", "guilty"), a("vega", "sideeyeL", "crossed")])),
        ("5  VEGA, NOT MOVING", close(a("vega", "deadpan", "crossed"), "One kilometre away. I heard you.", ("heard",))), ("6  NOVA, DONE WITH HIM", close(a("nova", "sigh", "crossed")))], 3, 540, 960)
    faces = [("knox", "stare", "angry", "shut", "brow"), ("vega", "deadpan", "sideeye", "brow", "shut"), ("rook", "innocent", "guilty", "laugh", "shock"), ("nova", "sigh", "talk", "angry", "sideeyeL"),
             ("hawk", "think", "deadpan", "smile", "shock"), ("sable", "brow", "sideeye", "talk", "smile"), ("drake", "shout", "laugh", "squeeze", "innocent"), ("wren", "smile", "worry", "shut", "talk"),
             ("bishop", "deadpan", "brow", "laugh", "sigh"), ("echo", "think", "smile", "sideeyeL", "shock")]
    cw, chh = 230, 215; out = Image.new("RGB", (2 * (4 * cw + 190) + 40, 5 * (chh + 34) + 30), (20, 19, 22)); d = ImageDraw.Draw(out)
    names = dict(sideeyeL="side-eye", shock="shocked", shout="shouting", laugh="laughing", think="thinking", worry="worried", sideeye="side-eye", shut="eyes closed", brow="one eyebrow", squeeze="wincing", talk="talking", stare="the stare")
    for i, row in enumerate(faces):
        x, y = 20 + i // 5 * (4 * cw + 190), 16 + i % 5 * (chh + 34); text(d, x + 4, y + chh / 2, row[0].upper(), 46, GOLD, "lm")
        for j, e in enumerate(row[1:]):
            c = Image.new("RGB", (cw - 10, chh), (50, 56, 80)); put(c, (row[0], e, "none", False, 0), (cw - 10) / 2, 116 * 3.05, 3.05 * .97); X = x + 170 + j * cw
            out.paste(c, (X, y)); text(d, X + (cw - 10) / 2, y + chh + 15, names.get(e, e).upper(), 20, INK)
    out.save(f"{HERE}/storyboards/hall-3-faces.png", optimize=True)

if __name__ == "__main__": boards()
