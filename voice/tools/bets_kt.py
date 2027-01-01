#!/usr/bin/env python3
"""Builds shared/.../core/BetLines.kt: the words of the pool and bet lines (bet_*, base_pool_*), so the game can
show them while they're babbled, and knows which take it's playing. Read from the voice sheets
(voice/lines/<speaker>.txt) once recorded, else from voice/proposed/pool_bets.txt. Run it again after editing."""
import glob, os, re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(os.path.dirname(ROOT), "shared", "src", "commonMain", "kotlin", "com", "breachline", "game", "core", "BetLines.kt")
KEEP = re.compile(r"^(bet_|base_pool_)")
LINE = re.compile(r"^\[([^\]]+)\]\s*(.*)$")

def main():
    lines = {}  # (speaker, situation) -> [(tag, text)]
    # Recorded sheets first.
    for f in sorted(glob.glob(os.path.join(ROOT, "lines", "*.txt"))):
        spk = os.path.basename(f)[:-4]; sit = None
        for l in open(f, encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "): sit = l[3:].strip(); continue
            if not sit or not KEEP.match(sit) or not l.strip() or l.startswith("#"): continue
            m = LINE.match(l.split("||")[0].strip())
            if m: lines.setdefault((spk, sit), []).append((m.group(1), m.group(2)))
    # Then the sheet waiting for approval, for what isn't recorded yet.
    p = os.path.join(ROOT, "proposed", "pool_bets.txt")
    if os.path.exists(p):
        sit = None; got = {}
        for l in open(p, encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "): sit = l[3:].split(" ")[0].strip(); continue
            m = re.match(r"^([a-z]+): (.*)$", l)
            if not m or not sit: continue
            t = LINE.match(m.group(2).strip())
            if t: got.setdefault((m.group(1), sit), []).append((t.group(1), t.group(2)))
        for k, v in got.items(): lines.setdefault(k, v)
    def q(s): return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'
    out = ["package com.breachline.game.core", "",
           "// Made by voice/tools/bets_kt.py from the voice sheets: edit those and run it again, not this file.", "",
           "/** The pool and bet lines' words, by speaker and situation, in take order (take n is the clip <situation>_<n>). */",
           "object BetLines {",
           "    val LINES: Map<String, List<Pair<String, String>>> = mapOf("]
    for (spk, sit) in sorted(lines):
        takes = ", ".join(f"{q(t)} to {q(x)}" for t, x in lines[(spk, sit)])
        out.append(f"        {q(spk + '/' + sit)} to listOf({takes}),")
    out += ["    )", "", "    fun of(speaker: String, situation: String) = LINES[\"$speaker/$situation\"].orEmpty()", "}", ""]
    open(OUT, "w", encoding="utf-8").write("\n".join(out))
    print(f"{len(lines)} situations, {sum(len(v) for v in lines.values())} lines -> {os.path.relpath(OUT, os.path.dirname(ROOT))}")

if __name__ == "__main__":
    main()
