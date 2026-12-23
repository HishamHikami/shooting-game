#!/usr/bin/env python3
"""Writes the trailer's sound effects into index.html (between the SFX markers), each placed so its
first strong transient lands one frame after its picture. Picture times come from SPEC.md and from
the game's own sound log for each footage shot (TrailerFootage writes <shot>.sounds.txt)."""
import os, re
HERE = os.path.dirname(os.path.abspath(__file__))
INDEX = os.path.join(HERE, "..", "index.html")
F = 1 / 30
# The game's synth and the bundled effects are mastered loud: the whole mix sits 12 dB down, for about -16 LUFS.
GAIN = 0.25
# file: (duration, first strong transient)
SRC = {
    "game/pickup.wav": (0.42, 0.175), "game/alarm.wav": (1.6, 0.015), "game/klaxon.wav": (1.3, 0.264),
    "game/glass.wav": (0.7, 0.005), "game/shot_suppressed_heavy.wav": (0.2, 0.005), "game/shot_rifle.wav": (0.35, 0.005),
    "typing.mp3": (1.541, 0.451), "key-press.mp3": (0.432, 0.07), "whoosh.mp3": (0.575, 0.065),
    "whoosh-short.mp3": (0.575, 0.065), "whoosh-cinematic.mp3": (5.544, 0.53), "impact-bass-1.mp3": (2.116, 0.045),
    "impact-bass-2.mp3": (2.592, 0.015), "riser.mp3": (10.032, 3.472),
}
# (id, file, picture time, volume, how long to play or None for all, align: "onset" or "peak" seconds into file)
# Scene starts (index.html) and, in each intel sheet, when the lines type (0.15 s), the amber bar
# strikes (0.55 s) and the zoom-through peaks (3.05 s).
SC = {"dust": 0, "ledger": 6, "title": 9.1, "night": 11.7, "manifest": 15.9, "whiteout": 19.0, "orders": 23.6, "deepwell": 26.7, "endcard": 35.3}
WHITEOUT_SHOTS = [2.533, 2.667, 2.8, 2.933, 3.667, 3.8, 3.933, 4.067, 4.2]  # from whiteout_convoy.sounds.txt
EV = [
    ("pickup", "game/pickup.wav", SC["dust"] + 2.8, 1.0, None, None),
    ("alarm-1", "game/alarm.wav", SC["dust"] + 4.233, 0.85, None, None),
    ("alarm-2", "game/alarm.wav", SC["dust"] + 5.8, 0.85, None, None),
    ("type-ledger", "typing.mp3", SC["ledger"] + 0.15, 0.55, 0.6, None),
    ("key-ledger", "key-press.mp3", SC["ledger"] + 0.55, 0.9, None, None),
    ("whoosh-ledger", "whoosh.mp3", SC["ledger"] + 3.05, 0.8, None, 0.162),
    ("slam", "impact-bass-1.mp3", SC["title"] + 0.22, 1.0, 1.8, None),
    ("night-shot", "game/shot_suppressed_heavy.wav", SC["night"] + 3.733, 0.9, None, None),
    ("night-glass", "game/glass.wav", SC["night"] + 3.733, 0.9, None, None),
    ("type-manifest", "typing.mp3", SC["manifest"] + 0.15, 0.55, 0.6, None),
    ("key-manifest", "key-press.mp3", SC["manifest"] + 0.55, 0.9, None, None),
    ("whoosh-manifest", "whoosh-short.mp3", SC["manifest"] + 3.05, 0.8, None, 0.162),
    *[(f"rifle-{i + 1}", "game/shot_rifle.wav", SC["whiteout"] + t, 0.45, None, None) for i, t in enumerate(WHITEOUT_SHOTS)],
    ("type-orders", "typing.mp3", SC["orders"] + 0.15, 0.55, 0.6, None),
    ("key-orders", "key-press.mp3", SC["orders"] + 0.55, 0.9, None, None),
    ("whoosh-orders", "whoosh-cinematic.mp3", SC["orders"] + 3.05, 0.7, 0.8, 2.503),
    ("riser", "riser.mp3", SC["deepwell"], 0.75, None, "riser"),
    ("klaxon", "game/klaxon.wav", SC["deepwell"], 1.0, None, None),
    ("mark", "impact-bass-2.mp3", SC["endcard"] + 0.8, 1.0, 2.2, None),
]

clips = []
for cid, f, t, vol, dur, align in EV:
    length, onset = SRC[f]
    media = 0.0
    if align == "riser":
        # A riser builds into its moment: its peak is the hit, and it stops there.
        start, media, dur = t + F - onset, 0.0, onset
    elif align is not None:
        media = max(0.0, align - 0.3)
        start, dur = t + F - (align - media), dur or (length - media)
    else:
        if onset > 0.1:
            media = onset - 0.02
        start = t + F - (onset - media)
        dur = dur or (length - media)
    clips.append([cid, f, round(start, 3), round(dur, 3), round(media, 3), vol])

# Lanes: a sound goes on the lowest lane (from 3) where it overlaps nothing.
lanes = {}
for c in sorted(clips, key=lambda c: c[2]):
    lane = 3
    while any(not (c[2] >= o[2] + o[3] or c[2] + c[3] <= o[2]) for o in lanes.get(lane, [])):
        lane += 1
    lanes.setdefault(lane, []).append(c)
    c.append(lane)

lines = []
for cid, f, start, dur, media, vol, lane in sorted(clips, key=lambda c: c[2]):
    ms = f' data-media-start="{media}"' if media else ""
    lines.append(f'      <audio id="sfx-{cid}" class="clip" src="assets/sfx/{f}" data-start="{start}" data-duration="{dur}"{ms} data-track-index="{lane}" data-volume="{round(vol * GAIN, 3)}"></audio>')
block = "\n".join(lines)
src = open(INDEX).read()
src = re.sub(r"(<!-- SFX -->\n).*?(      <!-- /SFX -->)", lambda m: m.group(1) + block + "\n" + m.group(2), src, flags=re.S)
open(INDEX, "w").write(src)
print(len(clips), "sounds on lanes", sorted(lanes))
