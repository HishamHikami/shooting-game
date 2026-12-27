#!/usr/bin/env python3
"""
"Leaked map" carousel (4:5, 1080x1350 slides): a breaking-news cover, then the chapter's whole map as one
panorama cut across slides 2 and 3 (so the swipe runs on), with the quiet ways in on one side and the loud
ones on the other. Only ways in, the start, the objective and the way out: never where the enemies are.

The map is the game's own drawing (MapPoster test: MAP_POSTER=<dir> ./gradlew :shared:desktopTest
--tests com.breachline.game.MapPoster), at 16 px per metre.

  python3 make_leak.py <map.png> <out dir>
"""
import os, sys
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ANTON = os.path.join(HERE, "fonts", "Anton-Regular.ttf")
MONO = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")
W, H = 1080, 1350
SRC_PX = 16                                   # the map image's pixels per metre
BLACK, RED, WHITE, INK, GOLD = (7, 5, 3), (204, 20, 20), (255, 255, 255), (16, 14, 12), (245, 167, 66)
QUIET, LOUD = (110, 240, 160), (255, 70, 55)

# Dust Gate, in metres (map tiles).
VIEW = (8, 0, 140, 120)                       # the part of the map shown
START, LEDGER, HELI = (30.5, 107.5), (79.5, 27.5), (101.5, 5.5)
QUIET_WAYS = [
    ("1", "THE WEST WALL", "A collapsed stretch, hidden in the scrub.", (34.5, 52.0),
     [(30.5, 106), (24, 98), (24, 64), (30.5, 52.0), (34.5, 52.0)]),
    ("2", "THE STORM DRAIN", "Cut the pump house power first. The water's live.", (35.0, 79.0),
     [(30.5, 106), (22, 96), (21, 82), (20.5, 74.5), (22, 78.5), (35.0, 79.0)]),
]
LOUD_WAYS = [
    ("A", "THE MAIN GATE", "Straight in. Everyone sees you.", (62.0, 96.5)),
    ("B", "MOTOR POOL WALL", "Blow the mud brick.", (111.5, 14.5)),
    ("C", "EAST WALL", "Blow the mud brick.", (124.5, 79.5)),
    ("D", "BARRACKS BACK WALL", "Blow the mud brick.", (38.5, 25.5)),
    ("E", "HQ OFFICES", "Blow the mud brick.", (92.5, 27.5)),
]
FUSE = (20.5, 73.5)
COVER_HEAD = ["LEAKED MAP SHOWS EVERY", "SECRET WAY INTO DUST GATE"]


def keyed_logo(width):
    logo = Image.open(LOGO).convert("RGBA")
    px = logo.load()
    for j in range(logo.height):
        for i in range(logo.width):
            r, g, b, _ = px[i, j]
            if r < 30 and g < 26 and b < 22:
                px[i, j] = (0, 0, 0, 0)
    return logo.resize((width, round(width * logo.height / logo.width)), Image.LANCZOS)


def fit(d, text, path, size, width):
    f = ImageFont.truetype(path, size)
    while d.textlength(text, font=f) > width:
        size -= 2
        f = ImageFont.truetype(path, size)
    return f


def dashed(d, pts, colour, width, dash=22, gap=14):
    """A dashed polyline through pts (pixels)."""
    on, left = True, dash
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        seg = ((x1 - x0) ** 2 + (y1 - y0) ** 2) ** 0.5
        t = 0.0
        while t < seg:
            step = min(left, seg - t)
            a, b = t / seg, (t + step) / seg
            if on:
                d.line((x0 + (x1 - x0) * a, y0 + (y1 - y0) * a, x0 + (x1 - x0) * b, y0 + (y1 - y0) * b), fill=colour, width=width)
            t += step
            left -= step
            if left <= 0:
                on = not on
                left = dash if on else gap


def marker(d, x, y, label, colour, r=30, f=None):
    d.ellipse((x - r - 5, y - r - 5, x + r + 5, y + r + 5), fill=BLACK)
    d.ellipse((x - r, y - r, x + r, y + r), fill=colour)
    tw = d.textlength(label, font=f)
    d.text((x - tw / 2, y - r * 0.78), label, font=f, fill=INK)


def tag(d, x, y, text, colour, f, anchor="l"):
    tw = d.textlength(text, font=f)
    x0 = x if anchor == "l" else x - tw - 24
    d.rectangle((x0, y, x0 + tw + 24, y + 44), fill=colour)
    d.text((x0 + 12, y + 3), text, font=f, fill=INK)


def map_layer(src, scale):
    """The map cropped to VIEW at scale px/m, a little darker so the marks stand out."""
    x0, y0, x1, y1 = VIEW
    m = src.crop((x0 * SRC_PX, y0 * SRC_PX, x1 * SRC_PX, y1 * SRC_PX))
    m = m.resize((round((x1 - x0) * scale), round((y1 - y0) * scale)), Image.LANCZOS)
    return ImageEnhance.Brightness(ImageEnhance.Color(m).enhance(0.8)).enhance(0.78)


def panorama(src):
    pw, ph = 2 * W, H
    im = Image.new("RGB", (pw, ph), BLACK)
    scale = 10.0                               # px per metre: 132 x 120 m -> 1320 x 1200
    mp = map_layer(src, scale)
    ox, oy = (pw - mp.width) // 2, 90
    im.paste(mp, (ox, oy))
    d = ImageDraw.Draw(im)
    d.rectangle((ox - 3, oy - 3, ox + mp.width + 2, oy + mp.height + 2), outline=(60, 52, 40), width=3)

    def P(p):
        return ox + (p[0] - VIEW[0]) * scale, oy + (p[1] - VIEW[1]) * scale

    mf = ImageFont.truetype(ANTON, 40)
    sf = ImageFont.truetype(ANTON, 30)
    # Quiet routes: dashed, from the start to the gap and the drain.
    for n, _, _, at, path in QUIET_WAYS:
        dashed(d, [P(p) for p in path], BLACK, 13)
        dashed(d, [P(p) for p in path], QUIET, 7)
    fx, fy = P(FUSE)
    d.rectangle((fx - 13, fy - 13, fx + 13, fy + 13), fill=GOLD, outline=BLACK, width=4)
    tag(d, fx - 22, fy - 62, "CUT THE POWER", GOLD, sf, anchor="r")
    for n, _, _, at, _ in QUIET_WAYS:
        marker(d, *P(at), n, QUIET, f=mf)
    for n, _, _, at in LOUD_WAYS:
        marker(d, *P(at), n, LOUD, f=mf)
    # The start, the objective, the way out.
    x, y = P(START)
    d.polygon([(x, y - 30), (x - 24, y + 18), (x + 24, y + 18)], fill=WHITE, outline=BLACK)
    tag(d, x + 34, y - 22, "YOU START HERE", WHITE, sf)
    x, y = P(LEDGER)
    d.rectangle((x - 18, y - 18, x + 18, y + 18), fill=GOLD, outline=BLACK, width=4)
    tag(d, x - 40, y + 34, "THE LEDGER", GOLD, sf)
    x, y = P(HELI)
    d.ellipse((x - 26, y - 26, x + 26, y + 26), outline=WHITE, width=6)
    d.text((x - 10, y - 25), "H", font=mf, fill=WHITE)
    tag(d, x + 36, y - 22, "WAY OUT", WHITE, sf)

    # Side panels: quiet on the left (slide 2), loud on the right (slide 3).
    hf, nf, bf = ImageFont.truetype(ANTON, 64), ImageFont.truetype(ANTON, 40), ImageFont.truetype(MONO, 23)

    def panel(x, title, colour, ways, subtitle):
        d.rectangle((x, 140, x + 70, 150), fill=colour)
        for i, t in enumerate(title.split("\n")):
            d.text((x, 166 + i * 74), t, font=hf, fill=WHITE)
        d.text((x, 330), subtitle, font=bf, fill=colour)
        y = 400
        for w in ways:
            n, name, note = w[0], w[1], w[2]
            marker(d, x + 28, y + 26, n, colour, r=26, f=ImageFont.truetype(ANTON, 34))
            d.text((x + 72, y), name, font=fit(d, name, ANTON, 40, 280), fill=WHITE)
            words, line, lines = note.split(), "", []
            for wd in words:
                t = (line + " " + wd).strip()
                if d.textlength(t, font=bf) > 290:
                    lines.append(line)
                    line = wd
                else:
                    line = t
            lines.append(line)
            for i, l in enumerate(lines):
                d.text((x + 72, y + 54 + i * 30), l, font=bf, fill=(200, 192, 178))
            y += 70 + 30 * len(lines) + 34

    panel(46, "THE QUIET\nWAYS IN", QUIET, QUIET_WAYS, "NOBODY HEARS YOU")
    panel(1772, "THE LOUD\nWAYS IN", LOUD, LOUD_WAYS, "EVERYONE HEARS YOU")
    # Swipe cue on slide 2, logo on slide 3.
    cf = ImageFont.truetype(ANTON, 34)
    d.text((46, ph - 92), "SWIPE \u2192", font=cf, fill=GOLD)
    logo = keyed_logo(330)
    im.paste(logo, (pw - 46 - logo.width, ph - 40 - logo.height), logo)
    d.text((46, ph - 140), "DUST GATE \u00b7 SEASON 1", font=ImageFont.truetype(MONO, 22), fill=(150, 140, 125))
    return im


def cover(src):
    im = Image.new("RGB", (W, H), BLACK)
    # The picture: the drain corner of the map, close up, with the quiet route on it.
    x0, y0, x1, y1 = 4, 62, 48, 104
    m = src.crop((x0 * SRC_PX, y0 * SRC_PX, x1 * SRC_PX, y1 * SRC_PX)).resize((W, round(W * (y1 - y0) / (x1 - x0))), Image.LANCZOS)
    m = ImageEnhance.Brightness(m).enhance(0.85)
    s = W / (x1 - x0)
    d = ImageDraw.Draw(m)
    route = [(p[0], p[1]) for p in QUIET_WAYS[1][4]]
    pts = [((p[0] - x0) * s, (p[1] - y0) * s) for p in route]
    dashed(d, pts, BLACK, 22, 40, 24)
    dashed(d, pts, QUIET, 12, 40, 24)
    fx, fy = (FUSE[0] - x0) * s, (FUSE[1] - y0) * s
    d.rectangle((fx - 20, fy - 20, fx + 20, fy + 20), fill=GOLD, outline=BLACK, width=5)
    im.paste(m, (0, 150))
    d = ImageDraw.Draw(im)
    logo = keyed_logo(560)
    im.paste(logo, ((W - logo.width) // 2, (150 - logo.height) // 2 + 4), logo)
    # A "LEAKED" stamp, tilted, over the map.
    st = Image.new("RGBA", (520, 170), (0, 0, 0, 0))
    sd = ImageDraw.Draw(st)
    sd.rectangle((6, 6, 513, 163), outline=RED + (235,), width=10)
    sf = ImageFont.truetype(ANTON, 120)
    sd.text((260 - sd.textlength("LEAKED", font=sf) / 2, 4), "LEAKED", font=sf, fill=RED + (235,))
    st = st.rotate(12, resample=Image.BICUBIC, expand=True)
    im.paste(st, (W - st.width - 40, 200), st)
    y = H - 206 - 92
    bf = ImageFont.truetype(ANTON, 64)
    bw = d.textlength("BREAKING NEWS", font=bf)
    d.polygon([(0, y), (bw + 90, y), (bw + 60, y + 92), (0, y + 92)], fill=RED)
    d.text((40, y + 2), "BREAKING NEWS", font=bf, fill=WHITE)
    y += 92
    d.rectangle((0, y, W, H), fill=WHITE)
    for i, line in enumerate(COVER_HEAD):
        d.text((40, y + 8 + i * 98), line, font=fit(d, line, ANTON, 84, W - 80), fill=INK)
    return im


def main(map_png, out):
    os.makedirs(out, exist_ok=True)
    src = Image.open(map_png).convert("RGB")
    pages = [cover(src)]
    pano = panorama(src)
    pages += [pano.crop((0, 0, W, H)), pano.crop((W, 0, 2 * W, H))]
    pano.save(os.path.join(out, "leak-panorama.jpg"), quality=90)
    for i, p in enumerate(pages, 1):
        dst = os.path.join(out, f"siegeline-leak-dust-gate-{i}.jpg")
        p.save(dst, quality=94)
        print(dst)


if __name__ == "__main__":
    main(*sys.argv[1:3])
