#!/usr/bin/env python3
"""
Packs the voice clips for the app: each voice/clips/<speaker>/<key>.mp3 becomes a small mono AAC clip
in app/src/main/assets/voice/<speaker>/<key>.m4a (the squad's with the radio sound baked in), and
assets/voice/index.tsv lists them: speaker, situation, take, length in ms, and the caption (the English
meaning when the line isn't in English, otherwise the line without its delivery tags).

    python3 voice/tools/pack.py        (skips clips already packed; JOBS=n for threads)
"""
import os, re, subprocess, sys, json
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
from generate import lines, talk_lines, base_lines  # noqa: E402

OUT = os.path.join(os.path.dirname(ROOT), "app", "src", "main", "assets", "voice")
SQUAD = {"knox", "vega", "rook", "nova", "hawk", "sable", "drake", "wren", "bishop", "echo"}
# Over the radio: thin (at the Base they're in the room with you: clean).
# Over the radio: thin (no lows or top), squeezed, a touch of grit. Enemies stay clean (heard in the room).
RADIO = "highpass=f=320,lowpass=f=3300,acompressor=threshold=-20dB:ratio=6:attack=5:release=60,volume=2.2,alimiter=limit=0.95"
CLEAN = "highpass=f=80,acompressor=threshold=-18dB:ratio=3:attack=10:release=120,volume=1.4,alimiter=limit=0.95"


def caption(text_line):
    if "||" in text_line:
        return text_line.split("||", 1)[1].strip()
    return re.sub(r"\[[^\]]*\]\s*", "", text_line).strip()


def source_lines():
    """The full sheet lines (with subtitles), in the same order as generate.lines()."""
    import glob
    out = {}
    for f in sorted(glob.glob(os.path.join(ROOT, "lines", "*.txt"))):
        spk = os.path.basename(f)[:-4]; sit = None; n = 0; voice_seen = False
        for l in open(f, encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "): sit = l[3:].strip(); n = 0; continue
            if not l.strip() or l.startswith("#"): continue
            n += 1
            out[(spk, f"{sit}_{n}")] = l
    for spk, _, key, full in talk_lines() + base_lines():
        out[(spk, key)] = full
    return out


def pack(job):
    spk, key = job
    src = os.path.join(ROOT, "clips", spk, key + ".mp3")
    dst = os.path.join(OUT, spk, key + ".m4a")
    if not os.path.exists(src):
        return job, None, "missing"
    if not os.path.exists(dst):
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        tmp = dst + ".part.m4a"
        r = subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", src, "-af", (RADIO if spk in SQUAD and not key.startswith(("base_", "love_walk", "love_crush")) else CLEAN) +
                            ",silenceremove=start_periods=1:start_threshold=-50dB,areverse,silenceremove=start_periods=1:start_threshold=-50dB,areverse",
                            "-ac", "1", "-ar", "24000", "-c:a", "aac", "-b:a", "40k", "-movflags", "+faststart", tmp],
                           capture_output=True, text=True)
        if r.returncode:
            return job, None, r.stderr.strip()[:200]
        os.replace(tmp, dst)
    p = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", dst], capture_output=True, text=True)
    ms = int(float(json.loads(p.stdout)["format"]["duration"]) * 1000)
    return job, ms, None


def main():
    full = source_lines()
    jobs = [(spk, key) for spk, _, key, _ in lines()]
    rows, bad = [], []
    with ThreadPoolExecutor(int(os.environ.get("JOBS", "6"))) as ex:
        for (spk, key), ms, err in ex.map(pack, jobs):
            if err: bad.append(f"{spk}/{key}: {err}"); continue
            sit, take = key.rsplit("_", 1)
            rows.append("\t".join([spk, sit, take, str(ms), caption(full[(spk, key)]).replace("\t", " ")]))
    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "index.tsv"), "w", encoding="utf-8") as f:
        f.write("# speaker\tsituation\ttake\tms\tcaption\n" + "\n".join(rows) + "\n")
    print(f"{len(rows)} packed, {len(bad)} not")
    for b in bad: print("  ", b)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
