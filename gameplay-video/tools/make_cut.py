#!/usr/bin/env python3
"""
Assembles the Dust Gate gameplay video from one played run (GameplayVideo, seed 22): each cut's frames
become a clip, the game's own recorded soundtrack is trimmed to match, and the edit (index.html) gets
the clips back to back, a caption per step, and a dot wherever a finger tapped.

  python3 tools/make_cut.py <run dir: frames/, sound-22.wav, taps-22.txt>
"""
import os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..")
RUN = sys.argv[1]
SEED = 22
FPS = 30

# (play-time start, end, caption shown at the start of the cut or "" to keep the last one)
CUTS = [
    (0.0, 3.0, "Squad: go silent"),
    (12.5, 18.6, "Take the pump-house guard, pull the breaker"),
    (18.6, 24.0, "The water's dead: through the storm drain"),
    (26.5, 34.0, "MARK him: the squad takes him quietly"),
    (69.5, 73.0, "Along the north wall"),
    (80.0, 85.0, ""),
    (95.0, 99.0, "In through the HQ's north door"),
    (105.5, 117.0, "Clear the room, download the ledger"),
    (119.0, 121.0, "Out the way we came"),
    (128.5, 131.0, "Through the north gate"),
    (141.0, 153.3, "To the helicopter. No alarm"),
]


def run(cmd):
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def main():
    foot = os.path.join(ROOT, "assets", "footage")
    os.makedirs(foot, exist_ok=True)
    taps = []
    for line in open(os.path.join(RUN, f"taps-{SEED}.txt")):
        t, x, y, what = line.split()
        if what in ("crouch", "stand"):
            what = "CROUCH"
        taps.append((float(t), float(x), float(y), what))

    clips, audio, caps, dots = [], [], [], []
    at = 0.0
    for i, (a, b, cap) in enumerate(CUTS, 1):
        f0, f1 = round(a * FPS), round(b * FPS)
        dur = (f1 - f0) / FPS
        name = f"cut{i:02d}"
        # The cut's frames, renumbered from 0, as an H.264 clip.
        lst = os.path.join(RUN, f"{name}.txt")
        with open(lst, "w") as fh:
            for f in range(f0, f1):
                fh.write(f"file '{os.path.join(RUN, 'frames', '%05d.png' % f)}'\nduration {1 / FPS}\n")
        run(["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", lst, "-r", str(FPS), "-c:v", "libx264", "-pix_fmt", "yuv420p",
             "-crf", "18", "-preset", "slow", "-movflags", "+faststart", os.path.join(foot, f"{name}.mp4")])
        # The same stretch of the game's soundtrack.
        run(["ffmpeg", "-y", "-ss", f"{a}", "-t", f"{dur}", "-i", os.path.join(RUN, f"sound-{SEED}.wav"),
             "-af", "afade=t=in:d=0.03,afade=t=out:st=%.3f:d=0.03" % max(0, dur - 0.03), "-ar", "44100",
             os.path.join(foot, f"{name}.wav")])
        clips.append(f'      <video id="{name}" class="clip" src="assets/footage/{name}.mp4" data-start="{at:.3f}" data-duration="{dur:.3f}" data-track-index="1" muted playsinline></video>')
        audio.append(f'      <audio id="{name}-sound" class="clip" src="assets/footage/{name}.wav" data-start="{at:.3f}" data-duration="{dur:.3f}" data-track-index="2" data-volume="1"></audio>')
        if cap:
            caps.append([at, cap])
        for (t, x, y, what) in taps:
            if a <= t < b:
                dots.append((at + t - a, x, y, what))
        at += dur
    total = at
    # Each caption holds until the next one, or for at most 4 s.
    cap_html = []
    for k, (s, text) in enumerate(caps):
        end = caps[k + 1][0] if k + 1 < len(caps) else total
        d = min(4.0, end - s - 0.05)
        cap_html.append(f'      <div id="cap{k + 1:02d}" class="clip cap" data-start="{s + 0.15:.3f}" data-duration="{d - 0.15:.3f}" data-track-index="3"><span>{text}</span></div>')
    dot_html = [f'      <div id="tap{k + 1:02d}" class="clip tap" data-start="{s:.3f}" data-duration="0.5" data-track-index="{4 + k % 2}" style="left:{x - 45:.0f}px;top:{y - 45:.0f}px"><i></i></div>'
                for k, (s, x, y, what) in enumerate(dots)]
    src = open(os.path.join(HERE, "index_template.html")).read()
    src = src.replace("{{DURATION}}", f"{total:.3f}").replace("{{CLIPS}}", "\n".join(clips + audio)).replace(
        "{{CAPTIONS}}", "\n".join(cap_html)).replace("{{TAPS}}", "\n".join(dot_html))
    open(os.path.join(ROOT, "index.html"), "w").write(src)
    print(f"{len(CUTS)} cuts, {total:.1f} s, {len(cap_html)} captions, {len(dots)} taps")


if __name__ == "__main__":
    main()
