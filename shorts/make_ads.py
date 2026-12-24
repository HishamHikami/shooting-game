#!/usr/bin/env python3
"""
Instagram ads (Reels / Stories, 9:16, 1080x1920, 60 fps) cut from a landscape screen recording of the game.

Kept clear of what Instagram lays over an ad: the top ~270 px (account name, "Sponsored") and the bottom ~35 %
(the ad text and the Install button). So everything sits between 290 and 1240 px:
the SIEGELINE logo, the whole landscape screen, and at most one line of text. Every ad ends on a short card.
Sound: the game's own effects only, no music, levelled to -14 LUFS.

  python3 make_ads.py <recording.mp4> <out dir> [A B C]
"""
import os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")
BG, INK, GOLD = "0x070503", "0xefe6d4", "0xf5a742"
W, H, FPS = 1080, 1920, 60
LOGO_W, LOGO_Y = 860, 300      # 860 x ~151
VIDEO_Y = 500                  # 1080 x 498 picture: 500..998
LINE_Y = 1040                  # the ad's own line (if any)
PROMO_Y = 1120                 # "Free to download · No ads", on screen from the first frame; both above the Install button
PROMO = "Free to download · No ads"
CARD_S = 3.0

# Each ad: segments of the recording (seconds), lines of text [(start, end, text, colour)] on the joined
# footage, and the end card's lines (first in cream, the rest in gold).
ADS = {
    "A": ("A-gameplay", [(88.5, 93.0), (97.5, 103.5)], [],
          ["Free to download", "No ads"]),
    "B": ("B-one-tap", [(88.5, 93.0), (97.5, 103.5)],
          [(0, 10.5, "One tap. Your squad does the rest.", INK)],
          ["Season 1 is out", "Free to download · No ads"]),
    "C": ("C-trailer", [(56.0, 58.5), (89.0, 91.0), (101.0, 103.0), (235.0, 238.0), (342.5, 345.5), (361.0, 365.5)],
          [(0, 4.4, "Season 1 is out.", INK), (9.6, 14.9, "New chapter every 2 weeks.", INK)],
          ["Free to download. No ads.", "Play the campaign now."]),
    # Season 1, Chapter 1: the launch video for Operation Dust Gate (beats from the mission's own briefing).
    "CH1": ("S1-chapter-1-dust-gate",
            [(16.0, 19.0), (55.5, 58.5), (89.0, 91.0), (101.0, 103.0), (235.0, 238.0), (313.5, 317.5),
             (342.5, 345.5), (361.0, 366.0)],
            [(0, 3.0, "SEASON 1 · CHAPTER 1", GOLD, LINE_Y, 42),
             (0, 3.0, "OPERATION DUST GATE", INK, PROMO_Y - 6, 62),
             (3.1, 5.9, "Cut the power.", INK), (6.1, 9.9, "Take the guards quietly.", INK),
             (10.1, 12.9, "Clear the barracks.", INK), (13.1, 16.9, "Download the ledger.", INK),
             (17.1, 19.9, "Hold on. The squad's coming.", INK), (20.1, 25.0, "Get to the helicopter.", INK)],
            ["Chapter 1 · out now", "Free to download · No ads", "New chapter every 2 weeks"]),
}
# When the "Free to download · No ads" line comes in (default: the first frame).
PROMO_FROM = {"CH1": 3.1}


def esc(t):
    return t.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\u2019").replace(",", "\\,")


def text(t0, t1, s, colour, y, size=50):
    # From the first frame (t0 = 0): no fade-in, so it is already there when the ad starts.
    fade_in = "1" if t0 == 0 else f"if(lt(t,{t0 + 0.25}),(t-{t0})/0.25,1)"
    a = f"if(lt(t,{t0}),0,if(lt(t,{t1 - 0.2}),{fade_in},max(0,({t1}-t)/0.2)))"
    return (f"drawtext=fontfile={FONT}:fontsize={size}:fontcolor={colour}:x=(w-tw)/2:y={y}:text='{esc(s)}'"
            f":enable='between(t,{t0},{t1})':alpha='{a}'")


def build(rec, out, key):
    name, parts, lines, card = ADS[key]
    dur = sum(b - a for a, b in parts)
    # Each segment cut on its own first (seeking, 60 fps, 1080 wide), then joined: decoding them all at once
    # from the 120 fps recording would hold far too many frames in memory.
    tmp = os.path.join(out, f".{name}")
    os.makedirs(tmp, exist_ok=True)
    lst = os.path.join(tmp, "list.txt")
    with open(lst, "w") as fh:
        for i, (a, b) in enumerate(parts):
            seg = os.path.join(tmp, f"{i}.mkv")
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-ss", str(a), "-t", f"{b - a:.3f}", "-i", rec,
                            "-vf", f"fps={FPS},scale={W}:-2:flags=lanczos",
                            "-af", f"afade=t=in:d=0.02,afade=t=out:st={b - a - 0.02:.3f}:d=0.02",
                            "-c:v", "libx264", "-crf", "10", "-preset", "fast", "-c:a", "pcm_s16le", "-ar", "48000", seg], check=True)
            fh.write(f"file '{os.path.abspath(seg)}'\n")
    fc = ["[0:v]null[game]", "[0:a]anull[ac]"]
    fc.append(f"[1:v]format=rgba,colorkey={BG}:0.12:0.08,scale={LOGO_W}:-1:flags=lanczos,split[logo][logo2]")
    # The gameplay part.
    fc.append(f"color=c={BG}:s={W}x{H}:r={FPS}:d={dur:.3f}[bg]")
    fc.append(f"[bg][logo]overlay=(W-w)/2:{LOGO_Y}[g1]")
    def line(t0, t1, s, c, y=LINE_Y, size=50):
        return text(t0, t1, s, c, y, size)
    promo_from = PROMO_FROM.get(key, 0)
    draws = ",".join([line(*l) for l in lines] + [text(promo_from, dur + 1, PROMO, GOLD, PROMO_Y, 46)])
    fc.append(f"[g1][game]overlay=0:{VIDEO_Y}:shortest=1" + (f",{draws}" if draws else "") + ",format=yuv420p[gv]")
    # The end card: logo in the middle of the safe area, the lines under it.
    cy = 560
    card_draws = [text(0.15, CARD_S + 1, card[0], INK, cy + 230, 56)]
    for j, s in enumerate(card[1:]):
        card_draws.append(text(0.35 + 0.15 * j, CARD_S + 1, s, GOLD, cy + 320 + 76 * j, 46 if j else 48))
    fc.append(f"color=c={BG}:s={W}x{H}:r={FPS}:d={CARD_S}[cb]")
    fc.append(f"[cb][logo2]overlay=(W-w)/2:{cy}:shortest=1,{','.join(card_draws)},format=yuv420p[cv]")
    fc.append(f"anullsrc=r=48000:cl=stereo,atrim=0:{CARD_S}[ca]")
    fc.append("[ac]aresample=48000,loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000,"
              f"afade=t=out:st={dur - 0.25:.3f}:d=0.25[ga]")
    fc.append("[gv][ga][cv][ca]concat=n=2:v=1:a=1[v][a]")
    dst = os.path.join(out, f"siegeline-ad-{name}.mp4")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", lst, "-loop", "1", "-i", LOGO, "-filter_complex", ";".join(fc),
                    "-map", "[v]", "-map", "[a]", "-c:v", "libx264", "-preset", "slow", "-crf", "18", "-profile:v", "high",
                    "-r", str(FPS), "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dst], check=True)
    print(f"{dst}  {dur + CARD_S:.1f} s")


if __name__ == "__main__":
    rec, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for key in sys.argv[3:] or sorted(ADS):
        build(rec, out, key)
