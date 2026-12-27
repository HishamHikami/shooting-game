#!/usr/bin/env python3
"""
A two-slide Instagram carousel (4:5, 1080x1350): a TV "breaking news" cover (a gameplay frame under a red
BREAKING NEWS bar, a headline bar and a ticker), then the footage it promises: a clip of the recording,
letterboxed under the SIEGELINE logo, with the game's own sound (no music).

  python3 make_breaking.py <recording.mp4> <out dir> [story names...]
"""
import os, subprocess, sys
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ANTON = os.path.join(HERE, "fonts", "Anton-Regular.ttf")
MONO = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")
W, H, FPS = 1080, 1350, 60
BLACK, RED, WHITE, INK, GOLD = (7, 5, 3), (204, 20, 20), (255, 255, 255), (16, 14, 12), (245, 167, 66)

IN, GOLD_TXT = "0xefe6d4", "0xf5a742"
# Each story: the footage (parts of the recording, joined in order), the cover frame and its crop, the
# headline (two lines) and the two caption lines under the footage.
STORIES = {
    "barracks": dict(parts=[(203.0, 240.0)], cover_at=224.0, crop=(645, 0, 1585, 800),
                     headline=["SQUAD STORMS DESERT BARRACKS,", "TAKES ONE GUARD ALIVE"],
                     lines=["Clear the barracks.", "Take one alive."]),
    # 262.08-264.03 is a field tip that pauses the game: cut out. Nova is revived, falls again and is
    # killed; then Knox goes down and the squad gets him back up.
    "man-down": dict(parts=[(256.0, 262.05), (264.05, 281.0)], cover_at=270.0, crop=(630, 70, 1490, 810),
                     headline=["SQUAD SAVES ONE SOLDIER,", "LOSES ANOTHER FOR GOOD"],
                     lines=["Squadmate down.", "Lose them, they're gone."]),
    # The download finishing, the run north, hit and pulled out by Knox, the helicopter in and away.
    "escape": dict(parts=[(313.5, 320.0), (336.0, 349.0), (352.5, 366.5)], cover_at=361.5, crop=(780, 266, 1424, 820),
                   headline=["LEDGER STOLEN, INTRUDERS", "ESCAPE BY HELICOPTER"],
                   lines=["Grab the ledger.", "Get to the chopper."]),
}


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


def cover(rec, tmp, dst, st):
    raw = os.path.join(tmp, "cover-frame.png")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(st["cover_at"]), "-i", rec, "-frames:v", "1", raw], check=True)
    shot = Image.open(raw).convert("RGB").crop(st["crop"])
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
    y = H - 206 - 92
    bf = ImageFont.truetype(ANTON, 64)
    bw = d.textlength("BREAKING NEWS", font=bf)
    d.polygon([(0, y), (bw + 90, y), (bw + 60, y + 92), (0, y + 92)], fill=RED)
    d.text((40, y + 2), "BREAKING NEWS", font=bf, fill=WHITE)
    y += 92
    d.rectangle((0, y, W, y + 206), fill=WHITE)
    for i, line in enumerate(st["headline"]):
        f = fit(d, line, ANTON, 84, W - 80)
        d.text((40, y + 8 + i * 98), line, font=f, fill=INK)
    im.save(dst, quality=94)


def esc(t):
    return t.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\u2019").replace(",", "\\,")


def footage(rec, tmp, dst, st):
    lst = os.path.join(tmp, "parts.txt")
    dur = 0.0
    with open(lst, "w") as fh:
        for i, (a, b) in enumerate(st["parts"]):
            d = b - a
            seg = os.path.join(tmp, f"part{i}.mkv")
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(a), "-t", f"{d:.3f}", "-i", rec, "-vf", f"fps={FPS},scale={W}:-2:flags=lanczos",
                            "-af", f"afade=t=in:d=0.04,afade=t=out:st={d - 0.06:.3f}:d=0.06",
                            "-c:v", "libx264", "-crf", "10", "-preset", "fast", "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "2", seg], check=True)
            fh.write(f"file '{os.path.abspath(seg)}'\n")
            dur += d
    logo = os.path.join(tmp, "logo.png")
    keyed_logo(760).save(logo)
    vy = 390                                   # the picture: 390..888
    al = "if(lt(t,0.15),0,min(1,(t-0.15)/0.35))"
    draws = [f"drawbox=x=0:y={vy - 64}:w=470:h=52:color=0xcc1414:t=fill",
             f"drawtext=fontfile={ANTON}:fontsize=36:fontcolor=white:x=24:y={vy - 60}:text='FOOTAGE · OPERATION DUST GATE'",
             f"drawbox=x=(iw-120)/2:y=968:w=120:h=6:color=0xf5a742:t=fill"]
    for i, (t, c) in enumerate(zip(st["lines"], (IN, GOLD_TXT))):
        draws.append(f"drawtext=fontfile={MONO}:fontsize=56:fontcolor={c}:x=(w-tw)/2:y={994 + i * 80}:alpha='{al}':text='{esc(t)}'")
    fc = [f"color=c=0x070503:s={W}x{H}:r={FPS}:d={dur:.3f}[bg]",
          "[bg][1:v]overlay=(W-w)/2:150[b1]",
          f"[b1][0:v]overlay=0:{vy}:shortest=1,{','.join(draws)},format=yuv420p[v]",
          f"[0:a]loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000,afade=t=in:d=0.05,afade=t=out:st={dur - 0.3:.3f}:d=0.3[a]"]
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", lst, "-loop", "1", "-i", logo, "-filter_complex", ";".join(fc),
                    "-map", "[v]", "-map", "[a]", "-t", f"{dur:.3f}", "-c:v", "libx264", "-preset", "slow", "-crf", "18",
                    "-profile:v", "high", "-r", str(FPS), "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dst], check=True)


def main(rec, out, names):
    for name in names or list(STORIES):
        st = STORIES[name]
        tmp = os.path.join(out, ".breaking", name)
        os.makedirs(tmp, exist_ok=True)
        c = os.path.join(out, f"siegeline-breaking-{name}-1-cover.jpg")
        v = os.path.join(out, f"siegeline-breaking-{name}-2-footage.mp4")
        cover(rec, tmp, c, st)
        footage(rec, tmp, v, st)
        print(c)
        print(v)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3:])
