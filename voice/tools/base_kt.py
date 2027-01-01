#!/usr/bin/env python3
"""Builds shared/.../core/BaseLines.kt from the Base's sheets (voice/base/*.txt): what you overhear at the
Base, the one-on-ones with Command's replies, romance, and the small idle lines.

Each line's clip, once recorded, is voice/<speaker>/base_<id>_<n>_1.m4a, where n counts that speaker's
lines in the scene from 1 (every branch counted, in sheet order). Command's lines are under voice/command/.

Run from the repo root: python3 voice/tools/base_kt.py
"""
import os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from talk_kt import split_line, kstr, ROOT

BASE = os.path.join(ROOT, "voice", "base")
OUT = os.path.join(ROOT, "shared", "src", "commonMain", "kotlin", "com", "breachline", "game", "core", "BaseLines.kt")
SHEETS = ["overheard", "talks", "romance", "idle"]
PLACES = {"ops": "OPS", "barracks": "BARRACKS", "mess": "MESS", "gym": "GYM", "range": "RANGE", "garage": "GARAGE",
          "medbay": "MEDBAY", "roof": "ROOF", "bar": "BAR", "market": "MARKET", "river": "RIVER"}
TIMES = {"day": "DAY", "evening": "EVENING", "night": "NIGHT"}

def need(n):
    w = n.split()
    k = w[0]
    if k == "trust":
        return f"Need(Need.Kind.TRUST, {kstr(w[1])}, {int(w[2])})"
    if k == "trust_below":
        return f"Need(Need.Kind.TRUST_BELOW, {kstr(w[1])}, {int(w[2])})"
    if k == "romance":
        if w[2].startswith("<"):
            return f"Need(Need.Kind.ROMANCE_BELOW, {kstr(w[1])}, {int(w[2][1:])})"
        return f"Need(Need.Kind.ROMANCE, {kstr(w[1])}, {int(w[2])})"
    if k == "bond":
        return f"Need(Need.Kind.BOND, {kstr(w[1])}, {int(w[2])})"
    if k == "seen":
        return f"Need(Need.Kind.SEEN, {kstr(w[1])})"
    if k == "secret":
        return f"Need(Need.Kind.SECRET, {kstr(w[1])})"
    if k == "mood":
        return f"Need(Need.Kind.MOOD, {kstr(w[1])})"
    if k == "fallen":
        return f"Need(Need.Kind.FALLEN, {kstr(w[1] if len(w) > 1 else '')})"
    if k == "single":
        return f"Need(Need.Kind.SINGLE, {kstr(w[1])})"
    if k in ("spark", "couple"):
        return f"Need(Need.Kind.{k.upper()}, {kstr(w[1])})"
    if k == "outcome":
        return f"Need(Need.Kind.OUTCOME, {kstr(w[2])}, {int(w[1])})"
    sys.exit(f"unknown need: {n}")

def effect(e):
    w = e.split()
    if w[0] == "trust":
        return f"Effect(Effect.Kind.TRUST, {kstr(w[1])}, {int(w[2])})"
    if w[0] == "romance":
        return f"Effect(Effect.Kind.ROMANCE, {kstr(w[1])}, {int(w[2])})"
    if w[0] == "bond":
        return f"Effect(Effect.Kind.BOND, {kstr(w[1])}, {int(w[2])})"
    if w[0] == "secret":
        return f"Effect(Effect.Kind.SECRET, {kstr(w[1])})"
    if w[0] == "fade":
        return "Effect(Effect.Kind.FADE, \"\")"
    sys.exit(f"unknown effect: {e}")

def scenes():
    res = []
    for sheet in SHEETS:
        cur = None
        part = None
        for l in open(os.path.join(BASE, sheet + ".txt"), encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "):
                p = [x.strip() for x in l[3:].split("·")]
                cur = {"id": p[0], "kind": p[1].upper(), "places": [], "times": [], "needs": [], "seeks": False,
                       "before": [], "choices": [], "after": [], "who": []}
                if p[2] != "any":
                    cur["places"] = [PLACES[x] for x in p[2].split()]
                if p[3] != "any":
                    cur["times"] = [TIMES[x] for x in p[3].split()]
                for x in p[4:]:
                    if x.startswith("needs "):
                        cur["needs"] = [need(n.strip()) for n in x[6:].split(";")]
                    elif x == "seeks":
                        cur["seeks"] = True
                    else:
                        sys.exit(f"{p[0]}: unknown field {x}")
                res.append(cur)
                part = "before"
            elif cur and l.strip() == "--":
                part = "after"
            elif cur and l.startswith("> COMMAND: "):
                body = l[len("> COMMAND: "):]
                eff = []
                if " | " in body:
                    body, e = body.split(" | ", 1)
                    eff = [effect(x.strip()) for x in e.split(",")]
                cur["choices"].append({"line": ("command",) + split_line(body), "effects": eff, "reply": []})
                part = "reply"
            elif cur and re.match(r"^[A-Z]+: ", l):
                name, body = l.split(": ", 1)
                who = name.lower()
                # What a reply changes may also sit at the end of the answer to it.
                if " | " in body:
                    if part != "reply":
                        sys.exit(f"{cur['id']}: effects outside a reply: {l}")
                    body, e = body.split(" | ", 1)
                    cur["choices"][-1]["effects"] += [effect(x.strip()) for x in e.split(",")]
                if who != "command" and who not in cur["who"]:
                    cur["who"].append(who)
                line = (who,) + split_line(body)
                if part == "reply":
                    cur["choices"][-1]["reply"].append(line)
                else:
                    cur[part].append(line)
    return res

def main():
    sc = scenes()
    ids = [s["id"] for s in sc]
    dup = {i for i in ids if ids.count(i) > 1}
    if dup:
        sys.exit(f"duplicate scene ids: {dup}")
    o = ["package com.breachline.game.core", "",
         "// Made by voice/tools/base_kt.py from voice/base: edit the sheets and run it again, not this file.", "",
         "/** The Base's conversations (see [Scenes]). */",
         "object BaseLines {",
         "    val SCENES: List<BaseScene> = listOf("]
    total = 0
    for s in sc:
        n = {}
        def L(t):
            nonlocal total
            who, w, m, tag = t
            n[who] = n.get(who, 0) + 1
            total += 1
            return f"SceneLine({kstr(who)}, {kstr(w)}, {kstr(m)}, {kstr(tag)}, {kstr('base_' + s['id'] + '_' + str(n[who]) + '_1')})"
        before = [L(t) for t in s["before"]]
        choices = []
        for c in s["choices"]:
            line = L(c["line"])
            reply = [L(t) for t in c["reply"]]
            choices.append(f"SceneChoice({line}, listOf({', '.join(c['effects'])}), listOf({', '.join(reply)}))")
        after = [L(t) for t in s["after"]]
        places = ", ".join("Place." + p for p in s["places"])
        times = ", ".join("TimeOfDay." + t for t in s["times"])
        o.append(f"        BaseScene({kstr(s['id'])}, SceneKind.{s['kind']}, listOf({', '.join(kstr(w) for w in s['who'])}),")
        o.append(f"            setOf({places}), setOf({times}), listOf({', '.join(s['needs'])}),")
        o.append(f"            listOf({', '.join(before)}),")
        o.append(f"            listOf({', '.join(choices)}),")
        o.append(f"            listOf({', '.join(after)}), seeks = {'true' if s['seeks'] else 'false'}),")
    o.append("    )")
    o.append("}")
    open(OUT, "w", encoding="utf-8").write("\n".join(o) + "\n")
    cmd = sum(1 for s in sc for c in s["choices"])
    print(f"{len(sc)} scenes, {total} lines ({cmd} by Command) -> {os.path.relpath(OUT, ROOT)}")

if __name__ == "__main__":
    main()
