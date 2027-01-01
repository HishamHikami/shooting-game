#!/usr/bin/env python3
"""Makes shared/.../core/EventLines.kt from voice/base/events.txt: the Base's events and requests.

    python3 voice/tools/events_kt.py

A speaker's n-th line in a block (every branch, sheet order) is clip base_<id>_<n>_1, as voice/tools/generate.py
records them.
"""
import os, re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHEET = os.path.join(ROOT, "base", "events.txt")
OUT = os.path.join(os.path.dirname(ROOT), "shared", "src", "commonMain", "kotlin", "com", "breachline", "game", "core", "EventLines.kt")

# The parade ground and the gate are out in the yard, not places: BaseEvents.spotOf has them.
PLACES = {"ops": "OPS", "quarters": "QUARTERS", "mess": "MESS", "range": "RANGE", "barracks": "BARRACKS", "armory": "ARMORY",
          "roof": "ROOF", "medbay": "MEDBAY", "gym": "GYM", "garage": "GARAGE",
          "bar": "BAR", "market": "MARKET", "river": "RIVER", "keep": "KEEP"}
TIMES = {"day": "DAY", "evening": "EVENING", "night": "NIGHT"}


def q(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'


def effects(s):
    out = []
    for e in [x.strip() for x in s.split(",") if x.strip()]:
        p = e.split()
        if p[0] == "trust": out.append(f'Effect(Effect.Kind.TRUST, {q(p[1])}, {int(p[2])})')
        elif p[0] == "bond": out.append(f'Effect(Effect.Kind.BOND, {q(p[1])}, {int(p[2])})')
        elif p[0] == "mood": out.append(f'Effect(Effect.Kind.MOOD, {q(p[1])}, {1 if p[1] == "up" else -1})')
        elif p[0] == "next": out.append(f'Effect(Effect.Kind.NEXT, {q(p[1])}, {1 if p[2] == "steady" else -1})')
        elif p[0] == "grudge": out.append(f'Effect(Effect.Kind.GRUDGE, {q(p[1])})')
        elif p[0] == "intel": out.append('Effect(Effect.Kind.INTEL, "")')
        elif p[0] == "edge": out.append(f'Effect(Effect.Kind.EDGE, {q(p[1])})')
        else: raise SystemExit("unknown effect: " + e)
    return out


def blocks():
    cur = None
    for raw in open(SHEET, encoding="utf-8"):
        l = raw.rstrip("\n")
        if l.startswith("## "):
            if cur: yield cur
            cur = {"head": l[3:], "rows": []}
            continue
        if cur is None: continue
        cur["rows"].append(l)
    if cur: yield cur


class Block:
    def __init__(self, b):
        parts = [p.strip() for p in b["head"].split("·")]
        self.id, self.kind = parts[0], parts[1]
        self.rows = b["rows"]
        self.parts = parts
        self.count = {}
        self.arriving = ""

    def line(self, spk, body):
        """A SceneLine for [spk]'s next line (numbered as the recordings are), and its effects."""
        self.count[spk] = self.count.get(spk, 0) + 1
        words, _, eff = body.partition(" | ")
        words = words.strip()
        tags = re.findall(r"\[([^\]]*)\]", words)
        sub = re.sub(r"\[[^\]]*\]\s*", "", words).strip()
        tag = next((t for t in tags if t != "pause"), "")
        clip = f"base_{self.id}_{self.count[spk]}_1"
        return f'SceneLine({q(spk)}, {q(sub)}, {q(sub)}, {q(tag)}, {q(clip)})', effects(eff)


def scene(bk, sid, kind, who, rows, places="emptySet()", times="emptySet()"):
    """A BaseScene from sheet rows: lines before the first reply, the replies (each with what comes back),
    and after '--' what follows."""
    before, choices, after = [], [], []
    mode = "before"
    for l in rows:
        if l.strip() == "--": mode = "after"; continue
        m = re.match(r"^(> )?([A-Z]+): (.*)$", l)
        if not m: continue
        spk = m.group(2).lower()
        sl, eff = bk.line(spk, m.group(3))
        if m.group(1):
            choices.append({"line": sl, "eff": eff, "reply": []}); mode = "choice"; continue
        if mode == "after": after.append(sl)
        elif mode == "choice":
            choices[-1]["reply"].append(sl); choices[-1]["eff"] += eff
        else: before.append(sl)
    ch = ", ".join(f'SceneChoice({c["line"]}, listOf({", ".join(c["eff"])}), listOf({", ".join(c["reply"])}))' for c in choices)
    return (f'BaseScene({q(sid)}, SceneKind.{kind}, listOf({", ".join(q(w) for w in who)}), {places}, {times}, listOf(),\n'
            f'            listOf({", ".join(before)}),\n            listOf({ch}),\n            listOf({", ".join(after)}))')


def set_of(words, table, enum):
    vals = [table[w] for w in words.split() if w in table]
    return f"setOf({', '.join(enum + '.' + v for v in vals)})" if vals else "emptySet()"


def main():
    events, requests = [], []
    for b in blocks():
        bk = Block(b)
        speakers = []
        for l in bk.rows:
            m = re.match(r"^(?:> )?([A-Z]+): ", l)
            if m and m.group(1) != "COMMAND" and m.group(1).lower() not in speakers: speakers.append(m.group(1).lower())
        if bk.kind == "event":
            places = set_of(bk.parts[2], PLACES, "Place")
            times = set_of(bk.parts[3], TIMES, "TimeOfDay")
            when = bk.parts[4].replace("when ", "") if len(bk.parts) > 4 else "any"
            trig = ("FALLEN" if "fell" in when else "CAPTURED" if "captured" in when else "LOST_OR_CLOSE" if "lost or close" in when
                    else "LOST" if "lost" in when else "WON" if "won" in when else "ANY")
            once = "once a chapter" in when
            arriving = next((re.sub(r'^# Arriving:\s*', '', l).strip().strip('"') for l in bk.rows if l.startswith("# Arriving:")), "")
            main_rows, alt_rows, mode = [], [], "main"
            for l in bk.rows:
                if l.startswith("# KNOX FELL"): mode = "alt"; continue
                if mode == "alt" and l.strip() == "--": mode = "main"
                (alt_rows if mode == "alt" else main_rows).append(l)
            # Who it needs: whoever speaks before the replies or in them (those after "--" join in if they're about).
            core = []
            for l in main_rows:
                if l.strip() == "--": break
                m2 = re.match(r"^(?:> )?([A-Z]+): ", l)
                if m2 and m2.group(1) != "COMMAND" and m2.group(1).lower() not in core: core.append(m2.group(1).lower())
            alt = "null"
            if alt_rows:
                # Knox fell: Bishop's ask, then his answer to each of the same three replies. (Numbered first:
                # on the sheet they come before the lines after "--".)
                m = re.compile(r"^BISHOP: (.*)$")
                bl = [bk.line("bishop", m.match(r).group(1))[0] for r in alt_rows if m.match(r)]
                alt = f"listOf({', '.join(bl)})"
            sc = scene(bk, bk.id, "EVENT", core, main_rows, places, times)
            events.append(f'        BaseEvent({q(bk.id)}, BaseEvent.Trigger.{trig}, {str(once).lower()}, {q(arriving)},\n            {sc},\n            knoxFell = {alt}),')
        elif bk.kind == "request":
            giver = bk.parts[2]
            places = set_of(bk.parts[3], PLACES, "Place")
            times = set_of(bk.parts[4], TIMES, "TimeOfDay")
            sec = {"ASK": [], "DONE": [], "MISSED": []}
            errand, cur = "", None
            for l in bk.rows:
                if l == "ASK": cur = "ASK"; continue
                if l == "DONE": cur = "DONE"; continue
                if l == "DONE missed": cur = "MISSED"; continue
                if l.startswith("ERRAND "): errand = l[7:].strip(); cur = None; continue
                if cur: sec[cur].append(l)
            who = [giver] + [s for s in speakers if s != giver]
            ask = scene(bk, bk.id, "REQUEST", [giver], sec["ASK"], places, times)
            done = scene(bk, bk.id + ":done", "REQUEST", who, sec["DONE"])
            missed = scene(bk, bk.id + ":missed", "REQUEST", [giver], sec["MISSED"]) if sec["MISSED"] else "null"
            requests.append(f'        BaseRequest({q(bk.id)}, {q(giver)}, {q(errand)},\n            {ask},\n            {done},\n            missed = {missed}),')
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("package com.breachline.game.core\n\n// Made by voice/tools/events_kt.py from voice/base/events.txt: edit the sheet and run it again, not this file.\n\n")
        f.write("/** The Base's events and requests (see [BaseEvents]). */\nobject EventLines {\n")
        f.write("    val EVENTS: List<BaseEvent> = listOf(\n" + "\n".join(events) + "\n    )\n\n")
        f.write("    val REQUESTS: List<BaseRequest> = listOf(\n" + "\n".join(requests) + "\n    )\n}\n")
    print(f"{len(events)} events, {len(requests)} requests -> {OUT}")


if __name__ == "__main__":
    main()
