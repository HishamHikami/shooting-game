#!/usr/bin/env python3
"""
A two-slide Instagram carousel (4:5, 1080x1350): a TV "breaking news" cover (a gameplay frame under a red
BREAKING NEWS bar, a headline bar and a ticker), then the footage it promises: a clip of the recording,
letterboxed under the SIEGELINE logo, with the game's own sound (no music).

  python3 make_breaking.py <recording.mp4> <out dir>
"""
import os, subprocess, sys
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ANTON = os.path.join(HERE, "fonts", "Anton-Regular.ttf")
MONO = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")
W, H, FPS = 1080, 1350, 60
BLACK, RED, WHITE, INK, GOLD = (7, 5, 3), (204, 20, 20), (255, 255, 255), (16, 14, 12), (245, 167, 66)

NAME = "barracks"
CLIP = (203.0, 240.0)                     # the footage: clear the barracks, take one alive
COVER_AT, COVER_CROP = 224.0, (620, 40, 1560, 760)
HEADLINE = ["SQUAD STORMS DESERT BARRACKS,", "TAKES ONE GUARD ALIVE"]
TICKER = "FREE TO DOWNLOAD  ·  NO ADS  ·  SEASON 1 OUT NOW  ·  OPERATION DUST GATE"
SWIPE = "SWIPE FOR THE FOOTAGE"
LINES = [("Clear the barracks.", "0xefe6d4"), ("Take one alive.", "0xf5a742")]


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


def cover(rec, tmp, dst):
    raw = os.path.join(tmp, "cover-frame.png")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(COVER_AT), "-i", rec, "-frames:v", "1", raw], check=True)
    shot = Image.open(raw).convert("RGB").crop(COVER_CROP)
    shot = shot.resize((W, round(W * shot.height / shot.width)), Image.LANCZOS)
    im = Image.new("RGB", (W, H), BLACK)
    im.paste(shot, (0, 150))
    d = ImageDraw.Draw(im)
    # Top: the logo on black, and a LIVE badge over the picture.
    logo = keyed_logo(560)
    im.paste(logo, ((W - logo.width) // 2, (150 - logo.height) // 2 + 4), logo)
    lf = ImageFont.truetype(ANTON, 40)
    d.rectangle((40, 186, 40 + 30 + d.textlength("LIVE", font=lf) + 24, 240), fill=RED)
    d.ellipse((54, 205, 70, 221), fill=WHITE)
    d.text((80, 186), "LIVE", font=lf, fill=WHITE)
    # The lower third: BREAKING NEWS, the headline on white, the ticker.
    y = 905
    bf = ImageFont.truetype(ANTON, 64)
    bw = d.textlength("BREAKING NEWS", font=bf)
    d.polygon([(0, y), (bw + 90, y), (bw + 60, y + 92), (0, y + 92)], fill=RED)
    d.text((40, y + 2), "BREAKING NEWS", font=bf, fill=WHITE)
    y += 92
    d.rectangle((0, y, W, y + 206), fill=WHITE)
    for i, line in enumerate(HEADLINE):
        f = fit(d, line, ANTON, 84, W - 80)
        d.text((40, y + 8 + i * 98), line, font=f, fill=INK)
    y += 206
    d.rectangle((0, y, W, H), fill=BLACK)
    d.rectangle((0, y, 230, H), fill=GOLD)
    sf = ImageFont.truetype(ANTON, 34)
    d.text((22, y + 34), "SIEGELINE", font=sf, fill=INK)
    tf = ImageFont.truetype(MONO, 26)
    d.text((252, y + 22), TICKER, font=tf, fill=WHITE)
    d.text((252, y + 74), "\u25B6 " + SWIPE, font=tf, fill=GOLD)
    im.save(dst, quality=94)


def esc(t):
    return t.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\u2019").replace(",", "\\,")


def footage(rec, tmp, dst):
    a, b = CLIP
    dur = b - a
    seg = os.path.join(tmp, "clip.mkv")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(a), "-t", f"{dur:.3f}", "-i", rec, "-vf", f"fps={FPS},scale={W}:-2:flags=lanczos",
                    "-c:v", "libx264", "-crf", "10", "-preset", "fast", "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "2", seg], check=True)
    logo = os.path.join(tmp, "logo.png")
    keyed_logo(760).save(logo)
    vy = 300                                   # the picture: 300..798
    al = "if(lt(t,0.15),0,min(1,(t-0.15)/0.35))"
    draws = [f"drawbox=x=0:y={vy - 64}:w=470:h=52:color=0xcc1414:t=fill",
             f"drawtext=fontfile={ANTON}:fontsize=36:fontcolor=white:x=24:y={vy - 60}:text='FOOTAGE · OPERATION DUST GATE'",
             f"drawbox=x=(iw-120)/2:y=878:w=120:h=6:color=0xf5a742:t=fill"]
    for i, (t, c) in enumerate(LINES):
        draws.append(f"drawtext=fontfile={MONO}:fontsize=56:fontcolor={c}:x=(w-tw)/2:y={904 + i * 80}:alpha='{al}':text='{esc(t)}'")
    draws.append(f"drawtext=fontfile={MONO}:fontsize=38:fontcolor=0xa89b85:x=(w-tw)/2:y=1180:text='Free to download · No ads'")
    fc = [f"color=c=0x070503:s={W}x{H}:r={FPS}:d={dur:.3f}[bg]",
          "[bg][1:v]overlay=(W-w)/2:70[b1]",
          f"[b1][0:v]overlay=0:{vy}:shortest=1,{','.join(draws)},format=yuv420p[v]",
          f"[0:a]loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000,afade=t=in:d=0.05,afade=t=out:st={dur - 0.3:.3f}:d=0.3[a]"]
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", seg, "-loop", "1", "-i", logo, "-filter_complex", ";".join(fc),
                    "-map", "[v]", "-map", "[a]", "-t", f"{dur:.3f}", "-c:v", "libx264", "-preset", "slow", "-crf", "18",
                    "-profile:v", "high", "-r", str(FPS), "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dst], check=True)


def main(rec, out):
    tmp = os.path.join(out, ".breaking")
    os.makedirs(tmp, exist_ok=True)
    c = os.path.join(out, f"siegeline-breaking-{NAME}-1-cover.jpg")
    v = os.path.join(out, f"siegeline-breaking-{NAME}-2-footage.mp4")
    cover(rec, tmp, c)
    print(c)
    footage(rec, tmp, v)
    print(v)


if __name__ == "__main__":
    main(*sys.argv[1:3])
