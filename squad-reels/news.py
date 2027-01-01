#!/usr/bin/env python3
"""The news studio of "Siege Line News": a storyboard of the look (out/news-storyboard.png). No voices yet."""
from functools import lru_cache
import math
from PIL import Image, ImageDraw, ImageFilter
import acting, casual, episode as ep
from episode import W, H, GOLD, DARK, font
RED, NAVY, WHITE = (206, 40, 44), (16, 26, 52), (248, 248, 250)
casual.HOME["journalist"] = (("open", (38, 52, 92), WHITE, 1), ("long", (38, 52, 92)), "trainers", None)
casual.HOME["drake"] = (("open", (240, 242, 246), (76, 170, 120), 1), ("long", (58, 60, 78)), "trainers", None)   # a lab coat, he says
ep.E.update(anchor=dict(brows=(-.8, .6, -.8, .6), mouth="open"), proud=dict(shut="happy", brows=(2.8, 0, 2.8, 0), mouth="smile"), calm=dict(lid=.2, brows=(1, .2, 1, .2), mouth="smile"), blush=dict(gaze=(4, 0), wide=.3, brows=(3, -.4, 3, -.4), mouth="flat", extra="sweat"),
            tease=dict(gaze=(-4, 0), lid=.15, brows=(1, 1, 2.6, 3), mouth="smirk"), caught=dict(wide=.8, brows=(3.4, -.6, 3.4, -.6), mouth="teeth", extra="sweat"), fine=dict(brows=(1, .2, 1, .2), mouth="smile"), lookL=dict(gaze=(-4, .4), lid=.3, mouth="flat"), lookR=dict(gaze=(4, .4), lid=.3, mouth="flat"))

def T(d, xy, s, size, fill, anchor="lm", **k): d.text(xy, s, font=font(size), fill=fill, anchor=anchor, **k)
def clip(scene, t, box=None):
    im = ep.game(scene, t, max(0, t - .1), .3).convert("RGB"); return im.crop(box) if box else im

@lru_cache(1)
def studio():
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im)
    for y in range(H): k = y / H; d.line((0, y, W, y), fill=(int(14 + 20 * k), int(28 + 34 * k), int(66 + 60 * k)))
    for x in range(20, W, 34):                                    # a dotted map of the world
        for y in range(420, 1150, 34):
            if math.sin(x * .011 + 1) + math.sin(y * .017 + x * .006) + math.sin(x * .023) * .6 > .35: d.ellipse((x - 9, y - 9, x + 9, y + 9), fill=(54, 92, 160))
    for x in (0, W - 46): d.rectangle((x, 0, x + 46, H), fill=(60, 120, 214))
    return im.filter(ImageFilter.GaussianBlur(5))

def desk(im):
    d = ImageDraw.Draw(im); d.rounded_rectangle((-60, 1330, W + 60, H), 60, fill=(206, 214, 230)); d.rectangle((0, 1390, W, H), fill=(36, 56, 110)); d.rectangle((0, 1390, W, 1406), fill=GOLD)

def graphics(im, headline, kind="BREAKING NEWS", live=None, cap=None, ticker="ROOK SAYS IT WAS AN ACCIDENT  •  COMMAND HAS NO COMMENT  •  WANTED: ONE NEW DOOR"):
    d = ImageDraw.Draw(im); y = 1400
    f = font(54); n = f.getlength(kind); d.rectangle((40, y - 76, 40 + n + 56, y), fill=RED); T(d, (68, y - 38), kind, 54, WHITE)
    d.rectangle((40, y, W - 40, y + 130), fill=WHITE); s = 78
    while font(s).getlength(headline) > W - 140: s -= 2
    T(d, (70, y + 66), headline, s, NAVY); d.rectangle((40, y + 130, W - 40, y + 192), fill=NAVY); T(d, (210, y + 162), ticker[:50], 36, WHITE)
    d.rectangle((40, y + 130, 190, y + 192), fill=GOLD); T(d, (115, y + 162), "SL NEWS", 36, DARK, "mm")
    if live: d.rounded_rectangle((40, 90, 190, 158), 10, fill=RED); T(d, (115, 125), "LIVE", 50, WHITE, "mm"); T(d, (212, 125), live, 46, WHITE, stroke_width=5, stroke_fill=(0, 0, 0))
    if cap: T(d, (W / 2, 290), cap, 100, WHITE, "mm", stroke_width=9, stroke_fill=(10, 10, 12))
    return im

def guard(im, x, ground, k, mood="plain", pose="knees"):
    """A guard. They all look the same; only the eyes tell you which one he is."""
    p = acting.soldier("knox", "neutral", pose); d = ImageDraw.Draw(p); rr = lambda l, t, r, b, f, q=4: casual.rr(d, l, t, r, b, f, q); wide = dict(scared=1.6, bold=-.6).get(mood, 0); gx = dict(careful=2).get(mood, 0)
    rr(-26, -112, 26, -56, (40, 42, 46), 11); rr(-21, -87.5, 21, -72, (214, 164, 126), 4); inner, outer = dict(plain=(0, 0), bold=(-2.6, 1.6), careful=(1, 0), scared=(2.6, -1.4)).get(mood, (0, 0))
    for s in (-1, 1):
        rr(s * 9 - 3.8, -84 - wide, s * 9 + 3.8, -76 + wide, WHITE, 2.4); rr(s * 9 - 2 + gx, -82.4, s * 9 + 2 + gx, -77.4, DARK, 1.5); d.line((casual.X(s * 4), casual.Y(-88.6 - inner), casual.X(s * 15), casual.Y(-88.6 - outer)), fill=(24, 24, 26), width=30)
    if mood == "scared": casual.po(d, [(19, -96), (16.6, -90), (21.4, -90)], (128, 200, 240)); casual.el(d, 19, -89.6, 2.5, (128, 200, 240))
    if mood == "surrender": pass
    q = p.resize((round(1920 * k / 16), round(2048 * k / 16)), Image.LANCZOS); im.paste(q, (round(x - q.width / 2), round(ground - 1952 * k / 16)), q)

def who(im, n, e, pose, x, g, k): ep.draw_person(im, n, e, pose, x, g, k, 1.0, 0.)

def panels():
    out = []
    im = studio().copy(); who(im, "journalist", "anchor", "knees", W / 2, 1900, 12.5); desk(im); out.append(("1. The hook", graphics(im, "A GAS BOTTLE LEARNS TO FLY", cap="Breaking news.")))
    im = clip("ep8-boom", 1.2); out.append(("2. The footage", graphics(im, "ONE BULLET. FORTY WITNESSES.", live="THE COMPOUND")))
    im = studio().copy(); s = clip("ep10-pass", 5.1).crop((0, 300, 1080, 1100)).resize((1000, 741)); d = ImageDraw.Draw(im); who(im, "drake", "proud", "knees", W / 2, 1990, 9.4); d = ImageDraw.Draw(im); d.rectangle((28, 168, 1052, 933), fill=WHITE); im.paste(s, (40, 180))
    d.rounded_rectangle((60, 200, 520, 290), 12, fill=GOLD); T(d, (290, 246), "FIRE LOVES FUEL", 62, DARK, "mm"); out.append(("3. The expert", graphics(im, "DRAKE, \"SCIENTIST\"", kind="SCIENCE")))
    m = clip("ep10-pass", 1.0).filter(ImageFilter.GaussianBlur(1)); im = m; d = ImageDraw.Draw(im); who(im, "wren", "calm", "offer", 330, 1960, 10.5); d = ImageDraw.Draw(im)
    for x, y, a, b in ((800, 430, "SNOW", "-12°"), (800, 640, "WIND", "YES"), (800, 850, "AVALANCHE", "LIGHT")): d.rounded_rectangle((590, y - 84, 1010, y + 84), 22, fill=(24, 60, 130)); T(d, (x, y - 32), a, 58, WHITE, "mm"); T(d, (x, y + 36), b, 70, GOLD, "mm")
    out.append(("4. The weather", graphics(im, "BRING A JACKET", kind="WEATHER", cap="A small avalanche.")))
    im = clip("ep7-run", 3).filter(ImageFilter.GaussianBlur(9)); guard(im, W / 2, 2030, 12.5); d = ImageDraw.Draw(im); T(d, (212, 190), "", 40, WHITE)
    d.rounded_rectangle((790, 1230, 870, 1420), 30, fill=(40, 42, 48)); d.ellipse((755, 1100, 905, 1250), fill=(64, 66, 74)); d.rectangle((735, 1240, 925, 1300), fill=RED); T(d, (830, 1271), "SL NEWS", 44, WHITE, "mm")
    out.append(("5. The witness", graphics(im, "\"I GAVE HIM MY GUN. AND MY LUNCH.\"", kind="EYEWITNESS", live="A GUARD")))
    ep.use("2-good-view"); bg, _, _ = ep.close_set("roof"); im = bg.copy(); who(im, "hawk", "blush", "knees", 285, 1860, 9.6); who(im, "echo", "tease", "knees", 795, 1860, 9.6); out.append(("6. Chemistry", graphics(im, "\"WE ARE JUST COLLEAGUES\"", kind="OTHER NEWS", live="THE ROOFTOP"))); ep.use("10-three")
    im = Image.new("RGB", (W, H), NAVY)
    for i, (n, e) in enumerate((("knox", "lookR"), ("vega", "lookL"), ("nova", "lookR"), ("rook", "caught"))):
        q = studio().copy(); who(q, n, e, "knees", W / 2, 2000, 13); q = q.crop((90, 420, 990, 1470)).resize((534, 623)); im.paste(q, (4 + 538 * (i % 2), 60 + 633 * (i // 2)))
        T(ImageDraw.Draw(im), (30 + 538 * (i % 2), 110 + 633 * (i // 2)), n.upper(), 56, WHITE, stroke_width=5, stroke_fill=(0, 0, 0))
    out.append(("7. Who did it?", graphics(im, "\"IT WAS ONE BULLET!\"", kind="WHO DID IT?")))
    im = studio().copy(); d = ImageDraw.Draw(im)
    fire = clip("ep9-fire", 2.2).crop((0, 100, 1080, 1100)).resize((1080, 1000)); msk = Image.new("L", (1080, 1000), 0); px = fire.load(); md = msk.load()
    for y in range(0, 1000):
        for x in range(1080):
            r, g, b = px[x, y]; md[x, y] = max(0, min(255, (r - g - 20) * 4))
    im.paste(fire, (0, 420), msk); d = ImageDraw.Draw(im); who(im, "journalist", "fine", "knees", W / 2, 1900, 12.5); desk(im); d = ImageDraw.Draw(im)
    b = Image.new("RGBA", (420, 180)); q = ImageDraw.Draw(b); q.polygon([(0, 90), (120, 40), (80, 90), (120, 140)], fill=(255, 150, 40)); q.rounded_rectangle((110, 40, 360, 140), 46, fill=(214, 60, 52)); q.rounded_rectangle((350, 70, 400, 110), 8, fill=(190, 194, 200)); b = b.rotate(24, expand=True); im.paste(b, (560, 400), b)
    out.append(("8. The ending", graphics(im, "EVERYTHING IS UNDER CONTROL", cap="That's the news.")))
    return out

def old(im):
    """Like a game from long ago: big pixels, few colours, a curved screen."""
    im = im.convert("RGB").resize((W // 12, H // 12), Image.BOX).quantize(20).convert("RGB").resize((W, H), Image.NEAREST); d = ImageDraw.Draw(im)
    for y in range(0, H, 12): d.line((0, y, W, y), fill=(18, 22, 18), width=3)
    return im

def same():
    """Episode 11: enemies then, and now."""
    out = []; tick = "ROOK IS MISSING. SO ARE THE SANDWICHES"
    im = studio().copy(); who(im, "journalist", "anchor", "knees", W / 2, 1900, 12.5); desk(im); out.append(("1. The hook", graphics(im, "ENEMIES ARE NOT THE SAME", cap="Breaking news.", ticker=tick)))
    im = Image.new("RGB", (W, H), (112, 126, 84)); d = ImageDraw.Draw(im)
    for x in range(0, W, 180):
        for y in range(0, H, 180):
            if (x + y) // 180 % 2: d.rectangle((x, y, x + 180, y + 180), fill=(102, 116, 76))
    [guard(im, 200 + 340 * i, 1300, 5.6) for i in range(3)]; im = old(im); d = ImageDraw.Draw(im)
    for i in range(3):
        x = 200 + 340 * i; d.rectangle((x - 152, 400, x + 152, 560), fill=WHITE, outline=(20, 20, 20), width=10); d.polygon([(x - 24, 552), (x + 24, 552), (x, 604)], fill=WHITE); T(d, (x, 450), "MUST BE", 52, DARK, "mm"); T(d, (x, 510), "THE WIND", 52, DARK, "mm")
    d.rectangle((40, 90, 330, 200), fill=(20, 20, 20)); T(d, (185, 147), "BEFORE", 84, (150, 220, 120), "mm"); out.append(("2. Before", graphics(im, "ALL OF THEM. EVERY TIME.", kind="OLD GAMES", ticker=tick)))
    im = Image.new("RGB", (W, H), NAVY)
    for i, (m, n) in enumerate((("bold", "\"I'M GOING IN!\""), ("careful", "\"I'M STAYING HERE.\""), ("scared", "\"I HAVE A FAMILY!\""))):
        q = studio().copy(); guard(q, 290, 1560, 9, m); q = q.crop((0, 470, 1080, 900)); im.paste(q, (0, 40 + 442 * i)); d = ImageDraw.Draw(im); s = 76
        while font(s).getlength(n) > 470: s -= 2
        T(d, (565, 255 + 442 * i), n, s, GOLD, stroke_width=5, stroke_fill=(10, 10, 12))
    d.rectangle((820, 60, 1040, 170), fill=GOLD); T(d, (930, 117), "NOW", 84, DARK, "mm"); out.append(("3. Now", graphics(im, "THREE GUARDS. THREE BRAINS.", kind="SIEGE LINE", ticker=tick)))
    im = studio().copy(); who(im, "rook", "caught", "knees", W / 2, 1330, 7.4); [guard(im, 190 + 350 * i, 1900, 7, m) for i, m in enumerate(("careful", "careful", "scared"))]; desk(im); out.append(("4. The ending", graphics(im, "\"YES. THE WIND.\"", live="THE STUDIO", ticker=tick)))
    return out

if __name__ == "__main__":
    ep.use("10-three"); ps = same(); w, h = 405, 720; s = Image.new("RGB", (4 * w + 100, h + 100), (18, 20, 26)); d = ImageDraw.Draw(s)
    for i, (t, im) in enumerate(ps): x, y = 20 + i % 4 * (w + 20), 20 + i // 4 * (h + 80); T(d, (x, y + 26), t.upper(), 42, GOLD); s.paste(im.resize((w, h), Image.LANCZOS), (x, y + 56))
    s.save(ep.HERE + "/out/news-not-the-same.png")
