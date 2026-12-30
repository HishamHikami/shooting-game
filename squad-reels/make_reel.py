#!/usr/bin/env python3
"""
Squad reels: the game's characters talking over gameplay. 1080x1920, 30 fps.

  python3 make_reel.py videos/1-the-job.json            the finished reel, to out/
  python3 make_reel.py videos/1-the-job.json --still 3  one frame at 3 s, to look at

Everything is timed from the voices: voices/<video>/<n>-<name>.mp3 (wav and m4a work too). A line with
no file yet uses its stand-in from voices/<video>/temp/, and the output is then named "-temp-voices".

A line in the video's JSON:
  who, text        the speaker and the caption (*word is gold)
  scene, from      the gameplay clip (assets/scenes) and where in it to start, in seconds
  cue, cue_after_line   instead of from: the moment at `cue` in the clip lands this long after the line ends
  before, after    pauses in seconds; during `before` a leading "…" already shows
Needs ffmpeg, numpy and Pillow.
"""
import json, os, subprocess, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS, SR = 1080, 1920, 30, 48000
INK, GOLD, DARK = (239, 230, 212), (245, 167, 66), (7, 5, 3)   # the brand's, as in shorts/
FONT = os.path.join(HERE, "..", "shorts", "fonts", "Anton-Regular.ttf")

# Clear of Instagram's own things: its header (top 220 px), the buttons (right edge) and the caption (bottom).
CAP_Y, CAP_W, CAP_SIZE = 250, 940, 116
FEET_Y = 1630
SOLDIER_H = 490          # a sprite is 124 units tall, soldier 110-120 of them
CENTRES = {3: [205, 515, 825], 4: [160, 395, 630, 865]}
GAME_VOLUME = 0.20       # the game's own sounds, under the voices


def run(*a, **k):
    return subprocess.run(a, check=True, **k)


# ---------------------------------------------------------------- sound

def load_audio(path):
    raw = run("ffmpeg", "-v", "error", "-i", path, "-ac", "1", "-ar", str(SR), "-f", "f32le", "-", capture_output=True).stdout
    return np.frombuffer(raw, np.float32).copy()


def load_voice(path):
    """The line without the silence round it, every line equally loud."""
    a = load_audio(path)
    n = SR // 100
    env = np.sqrt(np.mean(a[:len(a) // n * n].reshape(-1, n) ** 2, axis=1))
    loud = np.where(env > env.max() * 0.03)[0]
    a = a[max(0, loud[0] - 3) * n:(loud[-1] + 6) * n]
    env = env[loud[0]:loud[-1] + 1]
    return a * (0.12 / np.sqrt(np.mean(env[env > env.max() * 0.1] ** 2)))


def loudness(a):
    """0..1 for each video frame."""
    n = SR // FPS
    a = np.pad(a, (0, -len(a) % n)).reshape(-1, n)
    e = np.sqrt(np.mean(a ** 2, axis=1))
    return np.clip(e / np.percentile(e, 92), 0, 1)


# ---------------------------------------------------------------- pictures

class Soldier:
    """The sprites with a thin outline, so they stand clear of the game behind."""
    def __init__(self, name):
        self.f = {(m, b): self.load(f"{name.lower()}-m{m}{'-blink' if b else ''}.png") for m in range(4) for b in (0, 1)}

    @staticmethod
    def load(f):
        im = Image.open(os.path.join(HERE, "assets", "soldiers", f)).convert("RGBA")
        im = im.resize((round(im.width * SOLDIER_H / im.height), SOLDIER_H), Image.LANCZOS)
        pad = 12
        out = Image.new("RGBA", (im.width + 2 * pad, im.height + 2 * pad))
        out.alpha_composite(im, (pad, pad))
        solid = out.getchannel("A").point(lambda v: 255 if v > 140 else 0)   # not the shadow at the feet
        edge = solid.filter(ImageFilter.MaxFilter(11)).filter(ImageFilter.GaussianBlur(1))
        base = Image.new("RGBA", out.size, INK + (0,)); base.putalpha(edge)
        base.alpha_composite(out)
        return base


def wrap(words, font):
    """Up to three lines, as even as they'll go."""
    def width(ws): return font.getlength(" ".join(ws).upper())
    best = None
    for n in (1, 2, 3):
        def cuts(ws, k):
            if k == 1: yield [ws]; return
            for i in range(1, len(ws) - k + 2):
                for rest in cuts(ws[i:], k - 1): yield [ws[:i]] + rest
        for c in cuts(words, n):
            m = max(width(x) for x in c)
            if m <= CAP_W and (best is None or (n, m) < best[0]): best = ((n, m), c)
        if best: return best[1]
    raise SystemExit("Caption too long: " + " ".join(words))


def caption_frames(text):
    """One picture for each number of words showing; the words don't move as more arrive."""
    font = ImageFont.truetype(FONT, CAP_SIZE)
    words = text.split()
    gold = [w.startswith("*") for w in words]
    words = [w.lstrip("*") for w in words]
    rows = wrap(words, font)
    out = []
    for shown in range(len(words) + 1):
        im = Image.new("RGBA", (W, 520)); d = ImageDraw.Draw(im)
        i = 0
        for r, row in enumerate(rows):
            x = (W - font.getlength(" ".join(row).upper())) / 2
            for w in row:
                if i < shown:
                    d.text((x, 16 + r * (CAP_SIZE + 24)), w.upper(), font=font, fill=GOLD if gold[i] else (255, 255, 255),
                           stroke_width=9, stroke_fill=DARK)
                x += font.getlength(w.upper() + " "); i += 1
        a = im.getchannel("A").filter(ImageFilter.GaussianBlur(10)).point(lambda v: int(v * 0.55))
        sh = Image.new("RGBA", im.size, DARK + (0,)); sh.putalpha(a); sh.alpha_composite(im)
        out.append(sh)
    return words, out


def name_tag(name):
    font = ImageFont.truetype(FONT, 46)
    w = int(font.getlength(name)) + 44
    im = Image.new("RGBA", (w, 70)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, w - 1, 69), 14, fill=GOLD)
    d.text((w / 2, 34), name, font=font, fill=DARK, anchor="mm")
    return im


def floor_shade():
    """Darker towards the bottom, for the soldiers to stand on."""
    a = np.zeros((H, W), np.uint8)
    y = np.clip((np.arange(H) - 1180) / 560, 0, 1)
    a[:] = (170 * y ** 1.2)[:, None]
    im = Image.new("RGBA", (W, H), DARK + (0,)); im.putalpha(Image.fromarray(a)); return im


# ---------------------------------------------------------------- the reel

def main():
    spec_path = sys.argv[1]
    still = float(sys.argv[sys.argv.index("--still") + 1]) if "--still" in sys.argv else None
    video = os.path.splitext(os.path.basename(spec_path))[0]
    spec = json.load(open(spec_path, encoding="utf-8"))
    vdir = os.path.join(HERE, "voices", video)

    # Lay the lines out in time.
    t, temp, lines = 0.0, [], []
    for n, l in enumerate(spec["lines"], 1):
        stem = f"{n}-{l['who'].lower()}"
        found = [p for d in (vdir, os.path.join(vdir, "temp")) for e in ("mp3", "wav", "m4a") if os.path.exists(p := os.path.join(d, f"{stem}.{e}"))]
        if not found: raise SystemExit(f"No voice for {stem}")
        if os.path.dirname(found[0]).endswith("temp"): temp.append(stem)
        a = load_voice(found[0])
        l["a"], l["start"] = a, t
        l["speak"] = t + l.get("before", 0.0)
        l["end"] = l["speak"] + len(a) / SR
        last = n == len(spec["lines"])
        # Cuts fall on whole frames.
        t = l["stop"] = round((l["end"] + (spec["tail"] if last else l["after"])) * FPS) / FPS
        l["from"] = l["from"] if "cue" not in l else max(0.0, l["cue"] - (l["end"] + l["cue_after_line"] - l["start"]))
        l["loud"] = loudness(a)
        l["words"], l["caps"] = caption_frames(l["text"])
        lines.append(l)
    total = round(t * FPS)
    print(f"{video}: {t:.1f} s; stand-in voices: {', '.join(temp) or 'none'}")

    out = os.path.join(HERE, "out"); os.makedirs(out, exist_ok=True)
    name = f"{video}{'-temp-voices' if temp else ''}"

    # Sound: voices over the game.
    mix, game = np.zeros(int(t * SR) + SR), np.zeros(int(t * SR) + SR)
    for l in lines:
        i = int(l["speak"] * SR); mix[i:i + len(l["a"])] += l["a"]
        g = load_audio(os.path.join(HERE, "assets", "scenes", l["scene"] + ".wav"))[int(l["from"] * SR):][:int((l["stop"] - l["start"]) * SR)]
        k = min(480, len(g) // 2); g[:k] *= np.linspace(0, 1, k); g[-k:] *= np.linspace(1, 0, k)
        i = int(l["start"] * SR); game[i:i + len(g)] += g
    # The game's louder in the gaps between lines.
    talk = np.zeros_like(game)
    for l in lines: talk[int(l["speak"] * SR):int(l["end"] * SR)] = 1
    win = np.ones(4800) / 4800
    talk = np.convolve(talk, win, "same")
    # A faint wind under everything, so the quiet scenes aren't dead silent.
    wind = np.convolve(np.random.default_rng(1).normal(size=len(game)), np.hanning(400), "same")
    mix += wind / wind.std() * 0.004
    mix = (mix + np.tanh(game) * GAME_VOLUME * (1.7 - 0.95 * talk))[:int(t * SR)]
    mix[-SR // 4:] *= np.linspace(1, 0, SR // 4)

    cast = spec["cast"]; xs = CENTRES[len(cast)]
    men = {c: Soldier(c) for c in cast}; tags = {c: name_tag(c) for c in cast}
    shade = floor_shade()

    def frame(f, bg):
        im = Image.frombytes("RGB", (W, H), bg).convert("RGBA")
        now = f / FPS
        l = next(x for x in lines if now < x["stop"] - 1e-6)
        im.alpha_composite(shade)
        k = int((now - l["speak"]) * FPS)
        e = l["loud"]
        v = float(e[k]) if 0 <= k < len(e) else 0.0
        mouth = 0 if v < 0.10 else 1 if v < 0.38 else 2 if v < 0.75 else 3
        # The speaker's drawn last, over the neighbours.
        for c in sorted(cast, key=lambda c: c == l["who"]):
            i = cast.index(c)
            blink = (now + i * 1.31 + 0.6) % 3.7 < 0.12
            on = c == l["who"]
            s = men[c].f[(mouth if on else 0, int(blink))]
            up = 0.0
            if on and 0 <= now - l["speak"] and now < l["end"] + 0.05:
                q = now - l["speak"]
                hop = 26 * np.sin(np.pi * q / 0.24) if q < 0.24 else 0          # a hop as they start
                up = max(hop, 9 * abs(np.sin(np.pi * q * 3.2)) * (0.3 + 0.7 * v))  # then a small bounce
                s = s.resize((s.width, round(s.height * (1 + up / 900))), Image.BILINEAR)
            x = xs[i] - s.width // 2; y = round(FEET_Y + 12 - s.height - up)
            im.alpha_composite(s, (x, y))
            if on: im.alpha_composite(tags[c], (int(np.clip(xs[i] - tags[c].width // 2, 20, W - 20 - tags[c].width)), y - 66))
        # Words arrive with the voice, each taking its share of the line by length.
        ws = l["words"]; lead = 1 if ws[0] == "…" else 0
        spoken = ws[lead:]; weight = np.cumsum([0] + [len(w) + 1.5 for w in spoken]); weight = weight / weight[-1]
        q = (now + 0.07 - l["speak"]) / (l["end"] - l["speak"])
        shown = lead + (int(np.searchsorted(weight[:-1], q, "right")) if q >= 0 else 0)
        im.alpha_composite(l["caps"][min(shown, len(ws))], (0, CAP_Y))
        return im.convert("RGB")

    def backgrounds():
        for l in lines:
            n = round((l["stop"] - l["start"]) * FPS)
            p = subprocess.Popen(["ffmpeg", "-v", "error", "-ss", f"{l['from']:.3f}", "-i", os.path.join(HERE, "assets", "scenes", l["scene"] + ".mp4"),
                                  "-frames:v", str(n), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], stdout=subprocess.PIPE)
            last = None
            for _ in range(n):
                b = p.stdout.read(W * H * 3)
                if len(b) == W * H * 3: last = b
                yield last    # a clip that runs out holds its last frame
            p.stdout.close(); p.wait()

    if still is not None:
        for f, bg in enumerate(backgrounds()):
            if f == int(still * FPS):
                p = os.path.join(out, f"{video}-still-{still:g}.jpg"); frame(f, bg).save(p, quality=92); print(p); return
        return

    dst = os.path.join(out, name + ".mp4")
    wav = os.path.join(out, ".mix.f32"); mix.astype(np.float32).tofile(wav)
    ff = subprocess.Popen(["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
                           "-f", "f32le", "-ar", str(SR), "-ac", "1", "-i", wav, "-af", "loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000",
                           "-c:v", "libx264", "-preset", "slow", "-crf", "19", "-profile:v", "high", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "192k",
                           "-ac", "2", "-movflags", "+faststart", dst], stdin=subprocess.PIPE)
    for f, bg in enumerate(backgrounds()): ff.stdin.write(frame(f, bg).tobytes())
    ff.stdin.close()
    if ff.wait(): raise SystemExit("ffmpeg failed")
    os.remove(wav)
    print(dst, f"{total} frames")


if __name__ == "__main__":
    main()
