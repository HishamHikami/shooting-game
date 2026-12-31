#!/usr/bin/env python3
"""An episode of the squad off duty: close-ups that act and talk, wide shots, and the gameplay they're talking about.
  python3 episode.py              out/ep1-very-quiet.mp4
  python3 episode.py --sheet      a contact sheet of every shot, to look at (no video)
The shots are in plan(). Voices: voices/1-very-quiet/takes, with the time of every word in words.json.
Later episodes import this file, call use() with their own voices, place and clothes, and main() with their own shots: see episode2.py."""
import json, math, os, subprocess, sys
from functools import lru_cache
from multiprocessing import Pool
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter
import acting
from acting import E, S, FEET, Y, HERE
from casual import W, H, person, place, sofa, chair, table, shade
from hall import tag
from studio import font, GOLD, DARK
FPS, SR = 30, 48000
def use(episode, where="home", clothes="home"):
    """Which episode's voices, which place, and which clothes."""
    global VD, WORDS, PLACE, WEAR
    VD = f"{HERE}/voices/{episode}"; WORDS = json.load(open(f"{VD}/words.json")); PLACE, WEAR = where, clothes
use("1-very-quiet")
E.update(away=dict(gaze=(4, 1), brows=(2.4, 0, 2.4, 0), mouth="flat"), shy=dict(gaze=(-3.4, 2.4), brows=(2.2, 0, 2.2, 0), mouth="smile"),
         lookR=dict(gaze=(4, 0), mouth="flat"), lookL=dict(gaze=(-4, 0), mouth="flat"), tender=dict(brows=(2.6, 0, 2.6, 0), mouth="smile", gaze=(3, 0)),
         soft=dict(brows=(2.6, -.2, 2.6, -.2), mouth="flat", wide=.2), calm=dict(lid=.3, mouth="flat"), plead=dict(brows=(3, -.4, 3, -.4), mouth="teeth", wide=.5, extra="sweat"))
RAIN = 0   # how loud it rains, all the way through
MOUTHS = [None, "small", "open", "shout"]

# ---------------------------------------------------------------- sound

def load(path, af="anull"):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-af", af, "-ac", "1", "-ar", str(SR), "-f", "f32le", "-"], capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).copy()

RADIO = "highpass=f=380,lowpass=f=2900,acompressor=threshold=0.1:ratio=5,volume=2,asoftclip"

@lru_cache(None)
def voice(name):
    """The samples with the silence cut off, loudness by frame (0..1), and the words timed from the new start."""
    a = load(f"{VD}/takes/{name}.mp3", RADIO if "command" in name or "radio" in name else "highpass=f=70"); n = SR // 100
    env = np.sqrt(np.mean(a[:len(a) // n * n].reshape(-1, n) ** 2, axis=1)); on = np.where(env > env.max() * .035)[0]
    i, j = max(0, on[0] - 4), on[-1] + 10; a = a[i * n:j * n]; env = env[on[0]:on[-1] + 1]
    a = a * (.12 / np.sqrt(np.mean(env[env > env.max() * .1] ** 2))); a[-960:] *= np.linspace(1, 0, len(a[-960:]))
    m = SR // FPS; e = np.sqrt(np.mean(np.pad(a, (0, -len(a) % m)).reshape(-1, m) ** 2, axis=1))
    # The direction in [brackets] isn't spoken.
    ws, inside = [], False
    for t, s, z in WORDS[name]["words"]:
        if t.startswith("["): inside = True
        if not inside: ws.append((t, max(0, s - i / 100), z - i / 100))
        if t.endswith("]"): inside = False
    return a, np.clip(e / np.percentile(e, 90), 0, 1), ws

# ---------------------------------------------------------------- pictures

@lru_cache(600)
def layers(who, expr, pose, mouth, lids, k):
    """The body and the head apart, so the head can move by itself."""
    key = f"{expr}/{mouth}/{lids}"
    if key not in E:
        e = dict(E[expr])
        if mouth: e["mouth"] = MOUTHS[mouth]
        if lids == 2: e["shut"] = "line"
        if lids == 1 and not e.get("shut"): e["lid"] = max(.6, e.get("lid", 0))
        E[key] = e
    p = person(who, WEAR, key, pose); f = k / S; cut = int(Y(-58))
    out = []
    for box in ((0, cut - 2 * S, 1920, 2048), (0, 0, 1920, cut)):
        q = Image.new("RGBA", p.size); q.paste(p.crop(box), box[:2]); out.append(q.resize((round(1920 * f), round(2048 * f)), Image.LANCZOS))
    return out

def lids_at(t, seed, slow=False):
    p = (t + seed * 1.37) % (3.4 + seed % 3 * .5); w = .14 if slow else .06
    return 1 if p < w else 2 if p < 3 * w else 1 if p < 4 * w else 0

def draw_person(im, who, expr, pose, x, ground, k, t, loud=0., shake=0.):
    mouth = 0 if loud < .12 else 1 if loud < .4 else 2 if loud < .8 else 3
    body, head = layers(who, expr, pose, mouth, lids_at(t, sum(map(ord, who)) % 7, who == "vega"), k)
    ox, oy = round(x - body.width / 2), round(ground - FEET * k / S)
    breathe = math.sin(t * 2.1 + len(who)) * .25 * k; nod = -loud * .9 * k
    im.paste(body, (ox, round(oy + breathe * .5)), body); im.paste(head, (round(ox + shake * k), round(oy + breathe + nod)), head)

def zoomed(im, z, cx=.5, cy=.5):
    w, h = im.size; a, b = w / z, h / z; x, y = (w - a) * cx, (h - b) * cy
    return im.resize((W, H), Image.BICUBIC, box=(x, y, x + a, y + b))

@lru_cache(4)
def close_set(where):
    k = 15.5; g = 640 + 117 * k
    bg = place("city" if where == "roof" else where).crop((300, 560, 1860, 3333)).resize((W, H), Image.LANCZOS).filter(ImageFilter.GaussianBlur(9))
    if where == "restaurant": chair(bg, W / 2, g - 20 * k, k * 1.2)
    elif where != "roof": sofa(bg, -500, W + 500, g - 20 * k, k, 3)
    return bg, g, k

@lru_cache(4)
def radio_set(on):
    bg = place(PLACE if PLACE.startswith("home") else "home").crop((500, 1900, 1580, 3820)).resize((W, H)).filter(ImageFilter.GaussianBlur(16)); table(bg, W / 2 - 310, 1190, 3.1, on); return bg

SEATS = ["nova", "rook", "vega", "knox"]; WK, WG = 6.9, 2860; WX = lambda i: W + (i - 1.5) * 60 * WK
@lru_cache(4)
def wide_set(on):
    im = place("home").copy(); sofa(im, W - 120 * WK, W + 120 * WK, WG - 20 * WK, WK, 4); table(im, W, 3080, 1.25, on); return im

@lru_cache(1)
def end_card():
    """The game's logo and one button. All there from the first frame, as it's up for a second."""
    im = Image.new("RGB", (W, H), (6, 5, 4)); logo = Image.open(f"{HERE}/../shorts/logo.png").convert("RGB").resize((884, 510), Image.LANCZOS)
    im.paste(ImageChops.lighter(logo, Image.new("RGB", logo.size, (6, 5, 4))), (98, 560)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((150, 1180, 930, 1370), 40, fill=GOLD); d.text((W / 2, 1275), "DOWNLOAD NOW", font=font(118), fill=DARK, anchor="mm"); return im

SCENES = {}
def game(scene, t, a=0., n=None):
    """Frames of a clip: the [n] seconds from [a], decoded once in each process."""
    k = (scene, a)
    if k not in SCENES:
        first = round(a * FPS); last = first + math.ceil((n or 999) * FPS) + 1
        raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{HERE}/assets/scenes/{scene}.mp4", "-vf", f"trim=start_frame={first}:end_frame={last}", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
        SCENES.clear(); SCENES[k] = np.frombuffer(raw, np.uint8).reshape(-1, H, W, 3)
    f = SCENES[k]; return Image.fromarray(f[min(len(f) - 1, max(0, round(t * FPS) - round(a * FPS)))])

@lru_cache(None)
def track(scene):
    out = {}
    for l in open(f"{HERE}/assets/scenes/{scene}.csv"): f, n, x, y = l.split(","); out.setdefault(int(f), []).append((n, int(x), int(y)))
    return out

@lru_cache(2)
def scope_mask():
    m = Image.new("L", (W, H), 255); d = ImageDraw.Draw(m); r = 520; c = (W // 2, 1010)
    d.ellipse((c[0] - r, c[1] - r, c[0] + r, c[1] + r), fill=0); m = m.filter(ImageFilter.GaussianBlur(5)); d = ImageDraw.Draw(m)
    for a in (0, 1):
        for s in (-1, 1):
            p = lambda u: (c[0] + (s * u if a else 0), c[1] + (0 if a else s * u)); d.line((*p(40), *p(r)), fill=210, width=4); d.line((*p(300), *p(r)), fill=235, width=14)
            for u in range(90, 290, 50): x, y = p(u); d.line((x - (0 if a else 14), y - (14 if a else 0), x + (0 if a else 14), y + (14 if a else 0)), fill=210, width=4)
    return m

@lru_cache(300)
def caption_layer(words, shown, gold, size=102, y=236):
    f = font(size); sp = f.getlength(" "); rows = [[]]; total = sum(f.getlength(w) for w in words) + sp * (len(words) - 1); n = math.ceil(total / 930)
    for w in words:
        cur = sum(f.getlength(q) + sp for q in rows[-1])
        if rows[-1] and (cur + f.getlength(w) > 940 or (len(rows) < n and cur + f.getlength(w) / 2 > total / n)): rows.append([])
        rows[-1].append(w)
    im = Image.new("RGBA", (W, H)); d = ImageDraw.Draw(im); i = 0
    for r, row in enumerate(rows):
        x = W / 2 - (sum(f.getlength(q) for q in row) + sp * (len(row) - 1)) / 2
        for w in row:
            if i < shown: d.text((x, y + r * (size + 24)), w, font=f, fill=GOLD if w.strip('.,?!"').lower() in gold else (255, 255, 255), stroke_width=10, stroke_fill=(12, 9, 7))
            x += f.getlength(w) + sp; i += 1
    return im

# ---------------------------------------------------------------- the shots

def key(track, t):
    v = track[0][1]
    for a, x in track:
        if t >= a: v = x
    return v

def frame(sh, t):
    """The picture of shot [sh], [t] seconds into it."""
    kind = sh["kind"]; loud = 0.
    said = lambda name, at: (lambda e, i: float(e[i]) if 0 <= i < len(e) else 0.)(voice(name)[1], int((t - at) * FPS))
    if "voice" in sh and sh.get("mouth", True):
        loud = said(sh["voice"], sh["at"])
    q = t / sh["len"]
    if kind == "close":
        bg, g, k = close_set(sh.get("where", PLACE)); im = bg.copy(); shake = 0.
        if "shake" in sh and sh["shake"][0] < t < sh["shake"][1]: shake = math.sin((t - sh["shake"][0]) * 19) * 1.7
        draw_person(im, sh["who"], key(sh["face"], t), sh.get("pose", "knees"), W / 2, g, k, t + sh["start"], loud, shake)
        if sh.get("prop") == "scope":   # to her eye
            d = ImageDraw.Draw(im); x, y = W / 2 + 10 * k, g - 84 * k + math.sin(t * 1.7) * 4; d.rounded_rectangle((x - 5 * k, y - 5 * k, x + 24 * k, y + 5 * k), 2 * k, fill=(30, 30, 36))
            for r, c in ((9, (22, 22, 26)), (7.4, (64, 92, 124)), (4.4, (122, 170, 204))): d.ellipse((x - r * k, y - r * k, x + r * k, y + r * k), fill=c)
            d.ellipse((x - 4.6 * k, y - 5 * k, x - 1.6 * k, y - 2 * k), fill=(240, 250, 255))
        if sh.get("tears"): from episode4 import tears; tears(im, t, W / 2, g - 77 * k, k)
        tag(im, sh["who"].upper(), 1628); z0, z1 = sh.get("zoom", (1.0, 1.045)); im = zoomed(im, z0 + (z1 - z0) * q, .5, .55)
    elif kind == "own": im = sh["draw"](sh, t, loud, said(sh["also"], sh["at"]) if "also" in sh else 0.)   # a shot only this episode has
    elif kind == "end": im = zoomed(end_card(), 1 + .05 * max(0, 1 - t / .15) + .02 * q)
    elif kind == "radio":
        im = radio_set(loud > .15).copy(); tag(im, "COMMAND", 1552); im = zoomed(im, 1.03 + .05 * q + .006 * loud, .5 + .1 * math.sin(t * 60) * (loud > .15), .5)
    elif kind == "wide":
        im = wide_set(False).copy()
        for i, who in enumerate(SEATS):
            draw_person(im, who, key(sh["faces"][who], t), key(sh.get("poses", {}).get(who, [(0, "crossed" if who in ("vega", "knox") else "knees")]), t), WX(i), WG, WK, t + sh["start"], loud if who == sh.get("who") else 0.)
        if "slice" in sh:   # the last slice of pizza goes from Nova's hand to Rook's
            a, b = sh["slice"]
            if a <= t < b:
                u = (t - a) / (b - a); u = u * u * (3 - 2 * u); x = WX(0) + 15 * WK + u * (WX(1) - WX(0)); y = WG - 48 * WK - math.sin(u * math.pi) * 9 * WK; d = ImageDraw.Draw(im); p = lambda c, f: d.polygon([(x + m * WK, y + n * WK) for m, n in c], fill=f)
                p([(-9, -8), (9, -6), (-1, 10)], (246, 200, 92)); p([(-10, -10), (10, -8), (9, -5), (-9, -7)], (190, 122, 62)); d.ellipse((x - 3 * WK, y - 4 * WK, x + WK, y), fill=(204, 66, 50))
        z0, z1 = sh.get("zoom", (1.22, 1.3)); im = zoomed(im, z0 + (z1 - z0) * q, sh.get("cx", .5), sh.get("cy", .72))
    else:
        im = game(sh["scene"], sh["from"] + t, sh["from"], sh["len"])
        if sh.get("night"): im = Image.merge("RGB", [c.point(lambda v, q=q: int(v * q)) for c, q in zip(im.split(), (.58, .66, 1))])
        if "over" in sh: im = sh["over"](im.copy(), sh, t)
        fr = round((sh["from"] + t) * FPS); f = font(44)
        for n, x, y in track(sh["scene"]).get(fr, ()):   # who's who, seen from above
            name = {"RIFLEMAN": "GUARD", "DOG": "GOOD BOY", "HOSTAGE": "JOURNALIST"}.get(n, n); foe = n in ("RIFLEMAN", "DOG")
            if n == "BODY" or n not in sh.get("tags", ()) or not 60 < x < W - 60 or t > sh.get("foes", 99) and foe or foe and y < 480 and "scope" not in sh: continue
            if n == sh.get("count", ("", 0))[0]: name += "  SHOT %d" % min(9, max(0, 1 + int((sh["from"] + t - sh["count"][1]) / .23)))
            d = ImageDraw.Draw(im); a = f.getlength(name) / 2 + 16; y += 76 if y < 1700 and n not in sh.get("tagup", ()) else -76
            d.rounded_rectangle((x - a, y - 30, x + a, y + 30), 10, fill=(206, 58, 46) if foe else GOLD); d.text((x, y), name, font=f, fill=(255, 255, 255) if foe else DARK, anchor="mm")
        for at, name, x, y in sh.get("signs", ()):   # a sign on something, from a time
            if t >= at: pop = 1 + .35 * max(0, 1 - (t - at) / .12); g = font(round(58 * pop)); a = g.getlength(name) / 2 + 20; d = ImageDraw.Draw(im); d.rounded_rectangle((x - a, y - 42 * pop, x + a, y + 42 * pop), 12, fill=GOLD); d.text((x, y), name, font=g, fill=DARK, anchor="mm")
        if "clock" in sh and t >= sh["clock"][0]:   # seconds going by, faster than they do
            a, b, n = sh["clock"]; im = im.copy(); u = min(1, (t - a) / (b - a)); late = (im, "0:%02d" % round(n * u))
        else: late = None
        if t < sh.get("scope", 0): im = Image.composite(Image.new("RGB", (W, H), (6, 6, 8)), im, scope_mask())
        if late: ImageDraw.Draw(im).text((W / 2, 1690), late[1], font=font(170), fill=GOLD, anchor="mm")
    if "top" in sh: im = sh["top"](im, sh, t)   # over the tags, under the words
    # The words, a sentence at a time, each as it's said.
    if "voice" in sh:
        ws = voice(sh["voice"])[2]; ws = ws[sh.get("w0", 0):sh.get("w1", len(ws))]; sent, out = [], []
        for w in ws:
            sent.append(w)
            if w[0].rstrip('"')[-1] in ".?!": out.append(sent); sent = []
        for n, s in enumerate(out):
            a = sh["at"] + s[0][1] - .05; z = sh["at"] + out[n + 1][0][1] - .05 if n + 1 < len(out) else sh["at"] + s[-1][2] + sh.get("hold", .5)
            if a <= t < z: lay = caption_layer(tuple(w[0] for w in s), sum(1 for w in s if sh["at"] + w[1] - .05 <= t), frozenset(sh.get("gold", ()))); im.paste(lay, (0, 0), lay)
    if "stamp" in sh and t >= sh["stamp"][0]:
        lay = caption_layer(tuple(sh["stamp"][1].split()), 9, frozenset(sh.get("gold", ()))); im.paste(lay, (0, 0), lay)
    return im

def plan():
    """The shots in order. at: when the voice starts in the shot; the same voice can run over a cut with [carry]."""
    L = lambda n: len(voice(n)[0]) / SR
    word = lambda n, i: voice(n)[2][i][1]
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **k)
    v6, v9 = "06-nova-a", "09-vega-b"; c1, c2 = word(v6, 3), word(v6, 10); c3 = word(v9, 6)
    say = L("x-rook-sorry-a")
    shots = [
        dict(kind="radio", voice="01-command-a", at=.12, len=.12 + L("01-command-a") + .1, gold=("alarm",)),
        dict(kind="wide", len=1.15, faces=dict(nova=[(0, "neutral"), (.3, "sideeye")], rook=[(0, "smile"), (.75, "guilty")], vega=[(0, "deadpan"), (.42, "sideeyeL")], knox=[(0, "shut"), (.54, "lookL")]),
             poses=dict(rook=[(0, "pizza")], nova=[(0, "mug")]), zoom=(1.18, 1.27), cx=.5),
        C("rook", "02-rook-b", [(0, "guilty"), (word("02-rook-b", 6), "innocent")], pose="shrug", gold=("quiet",), after=.12),
        dict(kind="game", scene="ep1-loud", **{"from": 1.0}, len=2.15, tags=("ROOK",), stamp=(.35, "Very quiet."), gold=("quiet",)),
        C("vega", "03-vega-b", [(0, "deadpan"), (word("03-vega-b", 5), "sideeyeL")], pose="crossed", gold=("kilometre", "heard"), after=.35),
        C("knox", "04-knox-a", [(0, "stare")], pose="crossed", gold=("sorry",), after=.15),
        dict(kind="game", scene="ep1-dog", **{"from": .5}, len=say + .15, tags=("ROOK", "DOG", "KNOX", "NOVA"), voice="x-rook-sorry-a", at=.05, gold=("sorry",)),
        C("rook", "05-rook-a", [(0, "worry")], pose="shrug", gold=("job",), after=.2),
        dict(kind="close", who="nova", voice=v6, at=.08, w1=3, len=.08 + c1 - .06, face=[(0, "angry")], pose="mug", gold=("four",)),
        dict(kind="game", scene="ep1-patch", **{"from": .3}, len=c2 - c1, tags=("ROOK", "NOVA"), voice=v6, carry=1, at=-c1 + .06, w0=3, w1=10, gold=("four",)),
        dict(kind="close", who="nova", voice=v6, carry=1, at=-c2 + .06, w0=10, len=L(v6) - c2 + .4, face=[(0, "worry")], pose="mug", gold=("wait",)),
        C("rook", "07-rook-a", [(0, "away"), (word("07-rook-a", 3), "shy")], gold=("bored",), after=.55),
        C("vega", "08-vega-b", [(0, "calm")], pose="crossed", gold=("not",), after=.4, zoom=(1.04, 1.1)),
        dict(kind="close", who="rook", len=1.35, face=[(0, "shock"), (.35, "plead")], shake=(.35, 1.25), zoom=(1.06, 1.12)),
        dict(kind="close", who="vega", voice=v9, at=.1, w1=6, len=.1 + c3 - .06, face=[(0, "calm")], pose="crossed", gold=("scope",), zoom=(1.08, 1.12)),
        dict(kind="game", scene="ep1-truth", **{"from": 0}, len=7.7, tags=("ROOK", "NOVA", "RIFLEMAN"), foes=4.3, voice=v9, carry=1, at=-c3 + .06, w0=6, gold=("behind", "nova"), scope=3.75),
        dict(kind="close", who="nova", len=1.25, face=[(0, "soft"), (.6, "shut")], zoom=(1.03, 1.08)),
        C("nova", "10-nova-a", [(0, "soft")], gold=("me",), after=.3, zoom=(1.08, 1.13)),
        C("rook", "11-rook-a", [(0, "shy"), (word("11-rook-a", 7), "guilty")], gold=("nice", "weird"), after=.4),
        dict(kind="wide", who="nova", voice="12-nova-a", at=1.75, len=2.8, gold=("eat",), slice=(.85, 1.3), zoom=(1.75, 1.85), cx=.16, cy=.74,
             faces=dict(nova=[(0, "shut"), (.45, "tender")], rook=[(0, "lookL"), (.9, "soft"), (2.35, "smile")], vega=[(0, "sideeyeL")], knox=[(0, "lookL")]),
             poses=dict(nova=[(0, "knees"), (.45, "pizza"), (.85, "knees")], rook=[(0, "knees"), (1.3, "pizza")])),
        dict(kind="radio", voice="13-command-b", at=.12, len=.12 + L("13-command-b") + .15, gold=("alarm",)),
        dict(kind="wide", len=1.0, faces=dict(nova=[(0, "lookR")], rook=[(0, "guilty")], vega=[(0, "deadpan"), (.4, "sideeye")], knox=[(0, "stare")]), poses=dict(rook=[(0, "pizza")]), zoom=(1.2, 1.25)),
        C("knox", "14-knox-b", [(0, "stare")], pose="crossed", gold=("idea",), after=.6, at=.3, zoom=(1.02, 1.1)),
        dict(kind="wide", len=1.2, faces=dict(nova=[(0, "smile")], rook=[(0, "laugh")], vega=[(0, "deadpan"), (.5, "brow")], knox=[(0, "shut")]), poses=dict(rook=[(0, "pizza")], nova=[(0, "mug")]), zoom=(1.27, 1.18)),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    return shots, t

# ---------------------------------------------------------------- the mix

def mix(shots, total, music):
    n = int(total * SR) + SR; vo, gm, fx = np.zeros(n), np.zeros(n), np.zeros(n); rng = np.random.default_rng(4)
    def add(b, a, t):
        i = int(t * SR); a = a[max(0, -i):]; i = max(0, i); a = a[:max(0, n - i)]; b[i:i + len(a)] += a
    for s in shots:
        if "voice" in s and not s.get("carry"): add(vo, voice(s["voice"])[0] * (.9 if s["kind"] == "game" else 1), s["start"] + s["at"])
        if "also" in s: add(vo, voice(s["also"])[0], s["start"] + s["at"])
        if s["kind"] == "game":
            a = load(f"{HERE}/assets/scenes/{s['scene']}.wav")[int(s["from"] * SR):][:int(s["len"] * SR)]; a[:300] *= np.linspace(0, 1, 300); a[-900:] *= np.linspace(1, 0, 900); add(gm, a * s.get("guns", 1), s["start"])
        for a in np.arange(*s["beat"]) if "beat" in s else ():   # a heart
            for o, v in ((0, .5), (.17, .34)): x = np.arange(int(.2 * SR)) / SR; add(fx, np.sin(2 * np.pi * 58 * x) * np.exp(-19 * x) * np.minimum(1, x / .008) * v, s["start"] + a + o)
        if s["kind"] == "end":     # one warm low note
            x = np.arange(SR) / SR; add(fx, sum(np.sin(2 * np.pi * f * x) for f in (110, 220, 277.2, 329.6)) * np.exp(-3.5 * x) * np.minimum(1, x / .006) * .05, s["start"])
        if s["kind"] == "radio":   # squelch at both ends, and a little hiss
            for t, l in ((.0, .07), (s["len"] - .09, .08)): z = rng.normal(size=int(l * SR)) * .05; add(fx, z * np.hanning(len(z)), s["start"] + t)
            add(fx, rng.normal(size=int(s["len"] * SR)) * .0035, s["start"])
    talk = np.convolve(np.abs(vo) > .004, np.ones(7200) / 7200, "same"); gm = np.tanh(gm) * (.62 - .49 * np.clip(talk * 1.5, 0, 1))
    # A few quiet notes under the part that matters, from one line until another.
    spans = (music if isinstance(music, list) else [music]) if music else []   # one part, or several
    spans = [[next(s for s in shots if s.get("voice") == m or s["kind"] == m)["start"] for m in p] for p in spans]
    chords = [(57, 64, 69, 72), (53, 60, 69, 72), (60, 64, 67, 76), (55, 62, 67, 71)]
    for t, b, i in [(a + 1.2, b, 0) for a, b in spans]:
      while t < b - 1.2:
        for j, m in enumerate(chords[i % 4]):
            f = 440 * 2 ** ((m - 69) / 12); x = np.arange(int(3.2 * SR)) / SR
            add(fx, (np.sin(2 * np.pi * f * x) + .25 * np.sin(4 * np.pi * f * x) * np.exp(-3 * x)) * np.exp(-1.5 * x) * np.minimum(1, x / .012) * np.minimum(1, (3.2 - x) / .2) * .017, t + j * .3)
        t += 2.4; i += 1
    if RAIN: x = rng.normal(size=n); x = np.convolve(x, [1, -.6], 'same'); x = np.convolve(x, np.hanning(9), 'same'); x[int(shots[-1]['start'] * SR):] = 0; fx += x / x.std() * RAIN * (1 + .25 * np.sin(np.arange(n) / SR * .7))
    if any("sea" in s for s in shots):   # waves, wherever there's a beach
        on = np.zeros(n)
        for s in shots: on[int(s['start'] * SR):int((s['start'] + s['len']) * SR)] = s.get('sea', 0)
        on = np.convolve(on, np.ones(4800) / 4800, 'same'); x = np.convolve(rng.normal(size=n), np.hanning(28), 'same'); u = np.arange(n) / SR; swell = .3 + .7 * np.clip(np.sin(u * 1.15) + .35 * np.sin(u * .47 + 1), 0, 2) ** 1.6
        fx += x / x.std() * on * swell
    if any("wind" in s for s in shots):   # a snowstorm
        on = np.zeros(n)
        for s in shots: on[int(s['start'] * SR):int((s['start'] + s['len']) * SR)] = s.get('wind', 0)
        on = np.convolve(on, np.ones(24000) / 24000, 'same'); u = np.arange(n) / SR; z = rng.normal(size=n)
        lo = np.convolve(z, np.hanning(120), 'same'); f = np.arange(1200) / SR; hi = np.convolve(z, np.sin(2 * np.pi * 430 * f) * np.hanning(1200), 'same')
        fx += (lo / lo.std() * (.7 + .3 * np.sin(u * .9)) + hi / hi.std() * .4 * np.clip(np.sin(u * .63) + .5 * np.sin(u * 1.7 + 2), 0, 2)) * on
    room = np.convolve(rng.normal(size=n), np.hanning(500), "same"); out = vo + gm + fx + room / room.std() * .0022
    out = out[:int(total * SR)]; out[-SR // 5:] *= np.linspace(1, 0, SR // 5); return out

def render(job):
    i, s, d = job; p = f"{d}/{i:02}.mp4"
    ff = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-", "-c:v", "libx264", "-threads", "2", "-preset", "veryfast", "-crf", "12", "-pix_fmt", "yuv420p", p], stdin=subprocess.PIPE)
    for f in range(s["n"]): ff.stdin.write(frame(s, f / FPS).convert("RGB").tobytes())
    ff.stdin.close(); assert ff.wait() == 0; SCENES.clear(); return p

def main(plan=plan, name="ep1-very-quiet", music=("08-vega-b", "13-command-b")):   # music: from "That is not what happened" until Command's back
    shots, total = plan(); print(f"{len(shots)} shots, {total:.1f} s"); os.makedirs(f"{HERE}/out", exist_ok=True)
    if "--sheet" in sys.argv:
        tw, th = 270, 480; out = Image.new("RGB", (8 * tw, 4 * th))
        with Pool(4) as p: ims = p.starmap(frame, [(s, s["len"] * (.62 if s["kind"] != "game" else .35)) for s in shots])
        for i, im in enumerate(ims): out.paste(im.convert("RGB").resize((tw, th), Image.LANCZOS), (i % 8 * tw, i // 8 * th))
        out.save(f"{HERE}/out/sheet.png"); return
    d = f"{HERE}/out/.parts"; os.makedirs(d, exist_ok=True)
    order = sorted(enumerate(shots), key=lambda x: -x[1]["n"])
    only = next((set(map(int, a[7:].split(","))) for a in sys.argv if a.startswith("--only=")), None)   # --only=10,12: the other shots as they were last time
    if only: order = [o for o in order if o[0] in only]
    with Pool(min(6, os.cpu_count())) as p: p.map(render, [(i, s, d) for i, s in order], chunksize=1)
    open(f"{d}/list", "w").write("".join(f"file '{i:02}.mp4'\n" for i in range(len(shots)))); mix(shots, total, music).astype(np.float32).tofile(f"{d}/mix")
    dst = f"{HERE}/out/{name}.mp4"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-i", f"{d}/list", "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", f"{d}/mix", "-af", "loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000",
                    "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-profile:v", "high", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k", "-ac", "2", "-movflags", "+faststart", dst], check=True); print(dst)

if __name__ == "__main__": main()
