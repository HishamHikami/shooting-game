#!/usr/bin/env python3
"""The podcast set, drawn in code, and storyboard stills made with it (no video).
  python3 studio.py      writes storyboards/1-very-quiet.png and its frames"""
import os, subprocess
from PIL import Image, ImageDraw, ImageFilter, ImageFont
HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "shorts", "fonts", "Anton-Regular.ttf")
W, H = 1080, 1920
GOLD, DARK, INK = (245, 167, 66), (18, 16, 14), (239, 230, 212)
WALL = {"rook": (74, 52, 40), "vega": (78, 70, 46), "nova": (38, 62, 74), "knox": (48, 62, 42), None: (52, 50, 48)}
font = lambda s: ImageFont.truetype(FONT, s)

def text(d, x, y, s, size, fill, anchor="mm", stroke=0):
    d.text((x, y), s, font=font(size), fill=fill, anchor=anchor, stroke_width=stroke, stroke_fill=(10, 8, 6))

def game(t, box, zoom=1.0, cx=.5, cy=.5):
    p = subprocess.run(["ffmpeg", "-v", "error", "-ss", str(t), "-i", f"{HERE}/assets/scenes/quiet.mp4", "-frames:v", "1",
                        "-f", "image2pipe", "-c:v", "png", "-"], capture_output=True, check=True).stdout
    import io
    im = Image.open(io.BytesIO(p)).convert("RGB")
    w = W / zoom; h = w * box[1] / box[0]
    x = min(max(cx * W - w / 2, 0), W - w); y = min(max(cy * H - h / 2, 0), H - h)
    return im.crop((int(x), int(y), int(x + w), int(y + h))).resize(box, Image.LANCZOS)

def wall(who, w=W, h=H):
    """Planks, a warm lamp glow, and each seat's own things on the wall, so a cut is read at once."""
    c = WALL[who]; im = Image.new("RGB", (w, h), c); d = ImageDraw.Draw(im)
    for i, y in enumerate(range(0, h, 120)):
        k = 5 if i % 2 else -4
        d.rectangle((0, y, w, y + 119), fill=tuple(v + k for v in c)); d.rectangle((0, y + 114, w, y + 119), fill=tuple(int(v * .72) for v in c))
    if who == "rook":      # his trophies: ammo tins and a rubber duck
        d.rectangle((40, 900, 330, 924), fill=(38, 26, 18)); d.rectangle((760, 760, 1040, 784), fill=(38, 26, 18))
        for x in (60, 170): d.rectangle((x, 820, x + 95, 900), fill=(84, 96, 58)); d.rectangle((x, 836, x + 95, 850), fill=GOLD)
        d.ellipse((850, 690, 980, 762), fill=(250, 206, 60)); d.ellipse((925, 630, 1000, 706), fill=(250, 206, 60))
        d.polygon([(992, 664), (1030, 676), (992, 688)], fill=(236, 120, 40)); d.ellipse((960, 650, 974, 664), fill=DARK)
    if who == "vega":      # one target, one hole
        d.rectangle((800, 600, 1060, 900), fill=(232, 224, 204))
        for r, f in ((110, (30, 28, 26)), (82, (232, 224, 204)), (54, (30, 28, 26)), (26, (200, 50, 40))): d.ellipse((930 - r, 750 - r, 930 + r, 750 + r), fill=f)
        d.ellipse((924, 744, 936, 756), fill=(255, 255, 255)); d.rectangle((20, 640, 240, 820), fill=(232, 224, 204))
        text(d, 130, 700, "TALKING", 46, DARK); text(d, 130, 765, "0 DAYS", 46, (190, 50, 40))
    if who == "nova":      # the medic's cupboard, and the tally
        d.rounded_rectangle((820, 640, 1066, 910), 18, fill=(228, 230, 226)); d.rectangle((923, 690, 963, 860), fill=(208, 58, 48)); d.rectangle((858, 755, 1028, 795), fill=(208, 58, 48))
        d.rectangle((14, 640, 250, 900), fill=(232, 224, 204)); text(d, 132, 690, "ROOK SHOT", 44, DARK)
        for i in range(3):
            for j in range(4): d.line((30 + i * 72 + j * 13, 745, 30 + i * 72 + j * 13, 800), fill=(190, 50, 40), width=6)
            d.line((22 + i * 72, 796, 78 + i * 72, 750), fill=(190, 50, 40), width=6)
        text(d, 132, 850, "THIS WEEK", 34, DARK)
    g = Image.new("L", (w // 8, h // 8), 0); ImageDraw.Draw(g).ellipse((w * .02, h * .02, w * .105, h * .1), fill=150)
    im = Image.composite(Image.new("RGB", (w, h), (255, 214, 150)), im, g.filter(ImageFilter.GaussianBlur(26)).resize((w, h)).point(lambda v: v // 2))
    return im

def person(who, mouth, k):
    """[who] with headphones on; k is pixels per design unit. Returns the picture and the desk line in it."""
    S = 16; im = Image.open(f"{HERE}/assets/studio/{who}-m{mouth}.png").convert("RGBA"); d = ImageDraw.Draw(im)
    X = lambda u: 960 + u * S; Y = lambda u: 1952 + u * S
    top = -109 if who != "vega" else -106
    d.arc((X(-28), Y(top - 1), X(28), Y(-52)), 188, 352, fill=(24, 24, 26), width=int(3.4 * S))
    for s in (-1, 1):
        a, b = sorted((X(s * 24), X(s * 33))); d.rounded_rectangle((a, Y(-88), b, Y(-69)), 3 * S, fill=(24, 24, 26))
        a, b = sorted((X(s * 29), X(s * 33.5))); d.rounded_rectangle((a, Y(-84), b, Y(-73)), 2 * S, fill=GOLD)
    f = k / S
    return im.resize((int(1920 * f), int(1984 * f)), Image.LANCZOS), (1952 - 36 * S) * f

def mic(im, x, y, k, side=1):
    d = ImageDraw.Draw(im); q = lambda u: int(u * k)
    d.line((x + side * q(27), y + q(3), x + side * q(25), y - q(9), x + side * q(11), y - q(14)), fill=(20, 20, 22), width=q(1.7), joint="curve")
    d.rounded_rectangle((x + side * q(8) - q(5), y - q(22), x + side * q(8) + q(5), y - q(7)), q(4.4), fill=(58, 60, 66))
    d.rectangle((x + side * q(8) - q(5), y - q(13), x + side * q(8) + q(5), y - q(11.4)), fill=GOLD)
    for i in range(3): d.line((x + side * q(8) - q(3.4), y - q(19.5 - i * 2), x + side * q(8) + q(3.4), y - q(19.5 - i * 2)), fill=(92, 94, 100), width=max(1, q(.6)))

def desk(im, y, names):
    d = ImageDraw.Draw(im); w, h = im.size
    d.rectangle((0, y, w, h), fill=(66, 44, 30)); d.rectangle((0, y, w, y + 34), fill=(122, 84, 54)); d.rectangle((0, y + 34, w, y + 46), fill=(40, 26, 18))
    for x, n, big in names:
        s = 74 if big else 40; ww = font(s).getlength(n) + s; yy = y + (120 if big else 95)
        d.rounded_rectangle((x - ww / 2, yy - s * .75, x + ww / 2, yy + s * .75), 10, fill=GOLD); text(d, x, yy, n, s, DARK)

def caption(im, s, y=330, size=112, gold=()):
    d = ImageDraw.Draw(im); lines = [[]]
    for word in s.split():
        if font(size).getlength(" ".join(lines[-1] + [word])) > 930: lines.append([])
        lines[-1].append(word)
    y -= (len(lines) - 1) * (size + 14) / 2
    for l in lines:
        x = W / 2 - font(size).getlength(" ".join(l)) / 2
        for word in l:
            text(d, x, y, word, size, GOLD if word.strip(".,?") in gold else (255, 255, 255), "lm", 9); x += font(size).getlength(word + " ")
        y += size + 14

def onair(im):
    d = ImageDraw.Draw(im); d.rounded_rectangle((60, 120, 250, 184), 12, fill=(196, 44, 36)); d.ellipse((78, 142, 98, 162), fill=(255, 255, 255)); text(d, 170, 152, "ON AIR", 38, (255, 255, 255))

def single(who, mouth, cap, gold=(), k=11.4):
    im = wall(who); y = 1470; p, line = person(who, mouth, k)
    im.paste(p, (int(W / 2 - p.width / 2), int(y - line)), p); desk(im, y, [(W / 2, who.upper(), True)]); mic(im, W // 2, y + 6, k)
    onair(im); caption(im, cap, gold=gold); return im

def wide(t, cap, talking=None):
    im = wall(None); d = ImageDraw.Draw(im)
    d.rounded_rectangle((50, 330, 1030, 1070), 26, fill=(14, 14, 16)); im.paste(game(t, (940, 700), 1.0, .5, .36), (70, 350))
    y = 1490; k = 3.75; seats = [("nova", 147), ("knox", 409), ("vega", 671), ("rook", 933)]
    for n, x in seats:
        p, line = person(n, 2 if n == talking else 0, k); im.paste(p, (int(x - p.width / 2), int(y - line)), p)
    desk(im, y, [(x, n.upper(), False) for n, x in seats])
    for n, x in seats: mic(im, x, y + 4, k)
    onair(im)
    if cap: caption(im, cap, y=250)
    return im

def replay(t, who, mouth, cap, gold):
    im = game(t, (W, H), 1.3, .62, .40); d = ImageDraw.Draw(im)
    b = wall(who, 1080, 1080).crop((0, 200, 1080, 1080)).resize((400, 326)); p, line = person(who, mouth, 5)
    s = Image.new("RGB", (400, 400), WALL[who]); s.paste(p, (200 - p.width // 2, 40 - int(5 * 8)), p)
    m = Image.new("L", (400, 400), 0); ImageDraw.Draw(m).ellipse((6, 6, 394, 394), fill=255)
    d.ellipse((58, 758, 462, 1162), fill=GOLD); im.paste(s, (60, 760), m)
    caption(im, cap, y=640, gold=gold); return im

def split(t, who, mouth, cap, gold):
    im = single(who, mouth, "", k=7.6); im.paste(game(t, (W, 860), 1.0, .5, .37), (0, 0)); d = ImageDraw.Draw(im)
    d.rectangle((0, 854, W, 866), fill=GOLD); d.rounded_rectangle((60, 120, 270, 184), 12, fill=DARK); text(d, 165, 152, "REPLAY", 38, GOLD)
    caption(im, cap, y=440, size=100, gold=gold); return im

if __name__ == "__main__":
    shots = [
        ("1  NOVA, CENTRE", single("nova", 2, "Who set off the alarm?", ("alarm",))),
        ("2  CUT TO ROOK", single("rook", 1, "I was very quiet.", ("quiet",))),
        ("3  THE REAL INCIDENT, FULL SCREEN", replay(4.1, "rook", 2, "Like a mouse.", ("mouse",))),
        ("4  WHOLE TABLE, WATCHING IT", wide(4.5, "")),
        ("5  CUT TO VEGA", single("vega", 1, "One kilometre away. I heard you.", ("heard",))),
        ("6  REPLAY ABOVE, ROOK BELOW", split(3.6, "rook", 1, "...quiet for me.", ("me",)))]
    os.makedirs(f"{HERE}/storyboards", exist_ok=True)
    sheet = Image.new("RGB", (3 * 560 + 20, 2 * 1050 + 20), (24, 22, 20)); d = ImageDraw.Draw(sheet)
    for i, (label, im) in enumerate(shots):
        x, y = 20 + i % 3 * 560, 20 + i // 3 * 1050
        text(d, x, y + 24, label, 34, INK, "lm"); sheet.paste(im.resize((540, 960), Image.LANCZOS), (x, y + 56))
    sheet.save(f"{HERE}/storyboards/1-very-quiet.png")
