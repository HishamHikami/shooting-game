#!/usr/bin/env python3
"""
Vertical Shorts / Reels (1080x1920, 60 fps) cut from a landscape screen recording of the game.

Letterbox layout, clear of the platforms' own buttons and text:
  - the SIEGELINE logo (the title screen's letters, on one line) at the top, just under the app's header;
  - the whole landscape screen below it, touch controls included;
  - the hook caption under the picture, above the username/caption area and left of the like/comment column.
Sound is the recording's own (the game's sound effects; no music), levelled to -14 LUFS.

  python3 make_shorts.py <recording.mp4> <out dir> [clip numbers...]
"""
import os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")  # SIEGE and LINE from the title screen, set on one line
BG = "0x070503"          # the title screen's own black
INK = "0xefe6d4"
GOLD = "0xf5a742"

W, H = 1080, 1920
LOGO_W, LOGO_Y = 900, 316
VIDEO_Y = 590            # 1080 x 498 picture: 590..1088
CAP_Y = 1140             # two caption lines: 1140..1290, above the bottom 420 px

# Each Short: (file name, [(start, end) seconds in the recording, joined in order], caption line 1, line 2)
CLIPS = {
    1: ("01-go-silent", [(41.0, 66.0)], "Tell your squad", "to go silent."),
    2: ("02-mark", [(86.0, 108.0)], "Tap MARK.", "Your squad does the rest."),
    3: ("03-barracks", [(203.0, 240.0)], "Clear the barracks.", "Take one alive."),
    # 262.08-264.03 is a field tip that pauses the game: cut out.
    4: ("04-man-down", [(256.0, 262.05), (264.05, 281.0)], "Squadmate down.", "Lose them, they're gone."),
    5: ("05-exfil", [(312.0, 367.6)], "Grab the ledger.", "Get to the chopper."),
}


def esc(t):
    return t.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\u2019")


def build(rec, out, n):
    name, parts, l1, l2 = CLIPS[n]
    fc = []
    for i, (a, b) in enumerate(parts):
        fc.append(f"[0:v]trim={a}:{b},setpts=PTS-STARTPTS[v{i}];[0:a]atrim={a}:{b},asetpts=PTS-STARTPTS[a{i}]")
    k = len(parts)
    ins = "".join(f"[v{i}][a{i}]" for i in range(k))
    fc.append(f"{ins}concat=n={k}:v=1:a=1[vc][ac]")
    dur = sum(b - a for a, b in parts)
    fc.append("[vc]fps=60,scale=1080:-2:flags=lanczos[game]")
    fc.append(f"[1:v]format=rgba,colorkey=0x070503:0.12:0.08,scale={LOGO_W}:-1:flags=lanczos[logo]")
    fc.append(f"color=c={BG}:s={W}x{H}:r=60:d={dur:.3f}[bg]")
    fc.append(f"[bg][logo]overlay=(W-w)/2:{LOGO_Y}[b1]")
    fc.append(f"[b1][game]overlay=0:{VIDEO_Y}:shortest=1[b2]")
    # The caption: a gold rule, then two lines, fading in over the first half-second.
    alpha = "if(lt(t,0.15),0,min(1,(t-0.15)/0.35))"
    common = f"fontfile={FONT}:fontsize=50:x=(w-tw)/2:alpha='{alpha}'"
    fc.append(
        f"[b2]drawbox=x=(iw-120)/2:y={CAP_Y - 26}:w=120:h=6:color={GOLD}:t=fill,"
        f"drawtext={common}:fontcolor={INK}:y={CAP_Y}:text='{esc(l1)}',"
        f"drawtext={common}:fontcolor={GOLD}:y={CAP_Y + 70}:text='{esc(l2)}',format=yuv420p[v]"
    )
    fc.append("[ac]loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000,"
              f"afade=t=in:d=0.05,afade=t=out:st={dur - 0.3:.3f}:d=0.3[a]")
    dst = os.path.join(out, f"siegeline-short-{name}.mp4")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", rec, "-loop", "1", "-i", LOGO, "-filter_complex", ";".join(fc),
                    "-map", "[v]", "-map", "[a]", "-t", f"{dur:.3f}", "-c:v", "libx264", "-preset", "slow", "-crf", "18",
                    "-profile:v", "high", "-r", "60", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dst], check=True)
    print(f"{dst}  {dur:.1f} s")


if __name__ == "__main__":
    rec, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for n in [int(x) for x in sys.argv[3:]] or sorted(CLIPS):
        build(rec, out, n)
