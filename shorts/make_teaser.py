#!/usr/bin/env python3
"""
A chapter teaser (9:16) from a landscape screen recording: narrated beats that build to a cut on the worst
moment, then the title card. Same frame as the ads (logo on top, the whole screen, text above the Install
button), so it can run as an ad too. Narration: ElevenLabs lines (one mp3 per beat, made beforehand), shown
as captions for people watching muted; under it, the game's own sound, dipped while the voice speaks.
No music.

  python3 make_teaser.py <recording.mp4> <voice dir with 1.mp3 ... N.mp3> <out dir>
"""
import os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "trailer", "assets", "fonts", "DejaVuSansMono-Bold.ttf")
LOGO = os.path.join(HERE, "logo_line.png")
BG, INK, GOLD = "0x070503", "0xefe6d4", "0xf5a742"
W, H, FPS = 1080, 1920, 60
LOGO_W, LOGO_Y, VIDEO_Y, LINE_Y, PROMO_Y = 860, 300, 500, 1040, 1120
PROMO = "Free to download · No ads"

# Season 1, Chapter 1: Operation Dust Gate.
NAME = "S1-chapter-1-dust-gate-teaser"
# (recording start, shortest length, voice line number or None, caption)
BEATS = [
    (16.0, 3.0, 1, "Ash Meridian sells war to whoever pays."),
    (28.0, 2.6, 2, "Their ledger sits in one desert compound."),
    (44.0, 2.3, 3, "Four soldiers. No alarms."),
    (56.3, 2.0, 4, "Cut the lights."),
    (100.6, 2.1, 5, "Take them quietly."),
    (313.5, 1.8, 6, "Get the ledger..."),
    (109.0, 1.9, 7, "...before they find you."),
    (342.6, 1.5, None, ""),
]
CARD_VOICE = 8
CARD = ("OPERATION DUST GATE", "SEASON 1 · CHAPTER 1", "Out now · " + PROMO)


def esc(t):
    return t.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\u2019").replace(",", "\\,")


def text(t0, t1, s, colour, y, size=50):
    a = f"if(lt(t,{t0}),0,if(lt(t,{t1 - 0.15}),if(lt(t,{t0 + 0.12}),(t-{t0})/0.12,1),max(0,({t1}-t)/0.15)))"
    return (f"drawtext=fontfile={FONT}:fontsize={size}:fontcolor={colour}:x=(w-tw)/2:y={y}:text='{esc(s)}'"
            f":enable='between(t,{t0},{t1})':alpha='{a}'")


def run(cmd):
    subprocess.run(cmd, check=True)


def length(f):
    return float(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", f]))


def main(rec, vo, out):
    tmp = os.path.join(out, ".teaser")
    os.makedirs(tmp, exist_ok=True)
    # The voice lines, with the silence at either end trimmed off.
    lines = {}
    for n in [b[2] for b in BEATS if b[2]] + [CARD_VOICE]:
        dst = os.path.join(tmp, f"v{n}.wav")
        run(["ffmpeg", "-v", "error", "-y", "-i", os.path.join(vo, f"{n}.mp3"), "-af",
             "silenceremove=start_periods=1:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_threshold=-45dB,areverse",
             "-ar", "48000", "-ac", "2", dst])
        lines[n] = (dst, length(dst))
    # Each beat as long as its line needs (plus a breath), cut from the recording on its own.
    lst = os.path.join(tmp, "list.txt")
    at, cues = 0.0, []
    with open(lst, "w") as fh:
        for i, (a, least, n, cap) in enumerate(BEATS):
            d = max(least, lines[n][1] + 0.45) if n else least
            seg = os.path.join(tmp, f"s{i}.mkv")
            run(["ffmpeg", "-v", "error", "-y", "-ss", str(a), "-t", f"{d:.3f}", "-i", rec, "-vf", f"fps={FPS},scale={W}:-2:flags=lanczos",
                 "-af", f"afade=t=in:d=0.02,afade=t=out:st={d - 0.03:.3f}:d=0.03", "-c:v", "libx264", "-crf", "10", "-preset", "fast",
                 "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "2", seg])
            fh.write(f"file '{os.path.abspath(seg)}'\n")
            if n:
                cues.append((at + 0.12, n, cap, at, at + d))
            at += d
    game_len = at
    card_len = lines[CARD_VOICE][1] + 1.2
    total = game_len + card_len

    fc = ["[1:v]format=rgba,colorkey=%s:0.12:0.08,scale=%d:-1:flags=lanczos,split[logo][logo2]" % (BG, LOGO_W),
          f"color=c={BG}:s={W}x{H}:r={FPS}:d={game_len:.3f}[bg]", f"[bg][logo]overlay=(W-w)/2:{LOGO_Y}[g1]"]
    # A caption is as large as fits: DejaVu Sans Mono's letters are 0.602 of the size wide, kept within 960 px.
    def fit(cap):
        return int(min(50, 960 / (0.602 * len(cap))))
    draws = [text(s0, s1 - 0.05, cap, INK, LINE_Y + (50 - fit(cap)) // 2, fit(cap)) for (_, _, cap, s0, s1) in cues] + [text(0, game_len + 1, PROMO, GOLD, PROMO_Y, 46)]
    fc.append(f"[g1][0:v]overlay=0:{VIDEO_Y}:shortest=1,{','.join(draws)},format=yuv420p[gv]")
    cy = 640
    card = [text(0.25, card_len + 1, CARD[0], INK, cy + 210, 66), text(0.55, card_len + 1, CARD[1], GOLD, cy + 310, 44),
            text(0.85, card_len + 1, CARD[2], GOLD, cy + 390, 40)]
    fc.append(f"color=c={BG}:s={W}x{H}:r={FPS}:d={card_len:.3f}[cb]")
    fc.append(f"[cb][logo2]overlay=(W-w)/2:{cy}:shortest=1,{','.join(card)},format=yuv420p[cv]")
    fc.append("[gv][cv]concat=n=2:v=1:a=0[v]")
    # Sound: the game (padded through the card) dipped under the voice; the voice lines at their cues.
    ins, k = [], 2
    for (t, n, _, _, _) in cues:
        ins.append((lines[n][0], t))
    ins.append((lines[CARD_VOICE][0], game_len + 0.3))
    vparts = []
    for j, (_, t) in enumerate(ins):
        ms = int(t * 1000)
        fc.append(f"[{k + j}:a]adelay={ms}|{ms},volume=1.0[vo{j}]")
        vparts.append(f"[vo{j}]")
    fc.append("".join(vparts) + f"amix=inputs={len(vparts)}:normalize=0,apad=whole_dur={total:.3f},asplit[voice][key]")
    fc.append(f"[0:a]loudnorm=I=-20:TP=-3,aresample=48000,apad=whole_dur={total:.3f}[game]")
    fc.append("[game][key]sidechaincompress=threshold=0.03:ratio=6:attack=20:release=350[gd]")
    fc.append(f"[gd][voice]amix=inputs=2:normalize=0,loudnorm=I=-14:TP=-1.5:LRA=11,aresample=48000,atrim=0:{total:.3f}[a]")
    cmd = ["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", lst, "-loop", "1", "-i", LOGO]
    for f, _ in ins:
        cmd += ["-i", f]
    dst = os.path.join(out, f"siegeline-{NAME}.mp4")
    run(cmd + ["-filter_complex", ";".join(fc), "-map", "[v]", "-map", "[a]", "-t", f"{total:.3f}", "-c:v", "libx264", "-preset", "slow",
               "-crf", "18", "-profile:v", "high", "-r", str(FPS), "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", dst])
    print(f"{dst}  {total:.1f} s")


if __name__ == "__main__":
    main(*sys.argv[1:4])
