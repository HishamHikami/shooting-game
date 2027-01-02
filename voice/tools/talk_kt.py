#!/usr/bin/env python3
"""Builds shared/.../core/TalkLines.kt from the talk sheets (the talk situations in voice/lines/*.txt, and voice/talk/*.txt).

The game shows these as subtitles (with babble) until they're recorded; once recorded, each line's clip is
voice/<speaker>/<situation>_<take>.m4a, where a talk line's situation is "talk_<id>_<n>" (n counts that speaker's
lines in the exchange from 1) and a solo line's is its sheet situation ("ask_go", "scout_one"...).

Run from the repo root: python3 voice/tools/talk_kt.py
"""
import os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SRC = os.path.join(ROOT, "voice", "lines")
TALK = os.path.join(ROOT, "voice", "talk")
# The situations the game's talk uses (the rest of each sheet is played by situation, see VoiceBank).
SOLO = {"ask_go", "ask_go_push", "scout_one", "scout_few", "scout_clear", "scout_seen", "scout_back", "ask_job",
        "ask_okay_fine", "ask_okay_hurt", "ask_okay_sad", "ask_okay_good", "to_boss",
        "react_headshot", "react_close", "react_boom", "react_dog", "react_body",
        # Team play: joining a team, reports, bounding, and a leader's own orders and calls between teams.
        "team_join", "rep_position", "rep_holding", "rep_clear", "rep_ready", "bound_move", "bound_cover",
        "lead_follow", "lead_hold", "lead_down", "lead_cover", "lead_relay", "warn_other"}
OUT = os.path.join(ROOT, "shared", "src", "commonMain", "kotlin", "com", "breachline", "game", "core", "TalkLines.kt")
SQUAD = ["knox", "vega", "rook", "nova", "hawk", "sable", "drake", "wren", "bishop", "echo", "flint", "juno"]

# Reactions: what sets each one off (who does what to whom), by id.
REACTIONS = {
    "nova_patches_rook": ("REVIVE", "nova", "rook"),
    "wren_patches_nova": ("REVIVE", "wren", "nova"),
    "bishop_lifts_rook": ("REVIVE", "bishop", "rook"),
    "hawk_covers_echo": ("COVER", "hawk", "echo"),
    "vega_rook_hit": ("HIT", "vega", "rook"),
    "drake_door": ("BREACH", "drake", "knox"),
    "sable_echo_count": ("COUNT", "sable", "echo"),
    "bishop_asleep_rook": ("STILL", "bishop", "rook"),
    "bishop_asleep_vega": ("STILL", "bishop", "vega"),
}

def kstr(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"').replace("$", "\\$") + '"'

def split_line(body):
    """'[tags] words || meaning' -> (spoken words without tags, subtitle, mood tag)."""
    meaning = None
    if "||" in body:
        body, meaning = [p.strip() for p in body.split("||", 1)]
    tags = re.findall(r"\[([^\]]+)\]", body)
    words = re.sub(r"\s*\[[^\]]+\]\s*", " ", body).strip()
    words = re.sub(r"\s+", " ", words)
    return words, (meaning or words), (tags[0] if tags else "")

def solo():
    out = {}
    # (Command too, for his half of the love scenes.)
    for who in list(SQUAD) + ["command"]:
        sit = None
        for l in open(os.path.join(SRC, who + ".txt"), encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "):
                sit = l[3:].strip()
            elif l.strip() and not l.startswith("#") and sit and (sit in SOLO or sit.startswith("love_")):
                out.setdefault(who, {}).setdefault(sit, []).append(split_line(l.strip()))
    return out

def talks():
    res = []
    for kind in ["calm", "stories", "places", "reactions", "grief"]:
        cur = None
        for l in open(os.path.join(TALK, kind + ".txt"), encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "):
                parts = [p.strip() for p in l[3:].split("·")]
                tid = parts[0]
                when = parts[1] if len(parts) > 1 else ""
                bond = 0; spark = ""
                for p in parts[2:]:
                    m = re.match(r"bond (\d)", p)
                    if m: bond = int(m.group(1))
                    m = re.match(r"spark (\w+)\+(\w+)", p)
                    if m: spark = "+".join(sorted([m.group(1), m.group(2)]))
                cur = {"id": tid, "kind": kind, "when": when, "bond": bond, "spark": spark, "lines": []}
                res.append(cur)
            elif cur and re.match(r"^[A-Z]+: ", l):
                name, body = l.split(": ", 1)
                cur["lines"].append((name.lower(),) + split_line(body))
    return res

def main():
    s = solo()
    t = talks()
    o = ["package com.breachline.game.core", "",
         "// Made by voice/tools/talk_kt.py from voice/lines and voice/talk: edit the sheets and run it again, not this file.", "",
         "/** What the squad says when you talk to them, and what they say to each other (see [SquadTalk]). */",
         "object TalkLines {"]
    o.append("    /** Per squadmate (callsign, lower case) and situation (\"ask_go\", \"scout_one\"...): the lines. */")
    o.append("    val solo: Map<String, Map<String, List<TalkLine>>> = mapOf(")
    for who, sits in s.items():
        o.append(f"        {kstr(who)} to mapOf(")
        for sit, lines in sits.items():
            ls = ", ".join(f"TalkLine({kstr(sit + '_' + str(k + 1))}, {kstr(w)}, {kstr(m)}, {kstr(tag)})" for k, (w, m, tag) in enumerate(lines))
            o.append(f"            {kstr(sit)} to listOf({ls}),")
        o.append("        ),")
    o.append("    )")
    o.append("")
    o.append("    /** Exchanges between two of them: chit-chat, the stories, places, reactions and grief. */")
    o.append("    val talks: List<Talk> = listOf(")
    for c in t:
        kind = {"calm": "CALM", "stories": "STORY", "places": "PLACE", "reactions": "REACTION", "grief": "GRIEF"}[c["kind"]]
        when = c["when"]
        trig = "null"
        if kind == "REACTION":
            r = REACTIONS.get(c["id"])
            if not r:
                sys.exit(f"no trigger for reaction {c['id']}: add it to REACTIONS")
            trig = f"Reaction.{r[0]}"
            when = ""
        elif kind == "GRIEF":
            m = re.match(r"grief_(\w+)_for_(\w+)", c["id"])
            when = m.group(2)
        elif kind in ("CALM", "STORY"):
            when = ""
        n = {}
        lines = []
        for who, w, m, tag in c["lines"]:
            n[who] = n.get(who, 0) + 1
            lines.append(f"TalkLine({kstr('talk_' + c['id'] + '_' + str(n[who]) + '_1')}, {kstr(w)}, {kstr(m)}, {kstr(tag)}, {kstr(who)})")
        o.append(f"        Talk({kstr(c['id'])}, TalkKind.{kind}, {kstr(when)}, {c['bond']}, {trig}, listOf(")
        for l in lines:
            o.append(f"            {l},")
        o.append(f"        ), spark = {kstr(c['spark'])})," if c["spark"] else "        )),")
    o.append("    )")
    o.append("}")
    open(OUT, "w", encoding="utf-8").write("\n".join(o) + "\n")
    print(f"{sum(len(v) for x in s.values() for v in x.values())} solo lines, {len(t)} exchanges ({sum(len(c['lines']) for c in t)} lines) -> {os.path.relpath(OUT, ROOT)}")

if __name__ == "__main__":
    main()
