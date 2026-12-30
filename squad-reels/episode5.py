#!/usr/bin/env python3
"""Episode 5, "Is that Command?": late at home, and somebody has left his radio on.
  python3 episode5.py [--sheet]     out/ep5-is-that-command.mp4, or one picture of every shot"""
from functools import lru_cache
from PIL import ImageDraw
import episode as ep
from episode import GOLD, SR, W, draw_person, font, key, place, sofa, table, track, voice, zoomed
ep.use("5-is-that-command", "home-night", "home")
ep.E.update(frozen=dict(wide=.9, brows=(2.6, 0, 2.6, 0), mouth="flat"), hush=dict(wide=.7, brows=(2.8, .4, 2.8, .4), mouth="small", gaze=(0, 2.6)), hurt=dict(brows=(3, -.8, 3, -.8), mouth="frown", gaze=(-3, 1.6)), glee=dict(shut="happy", mouth="laugh", brows=(2.4, 1.4, 2.4, 1.4)),
            offended=dict(lid=.25, brows=(-1.4, 1.6, -1.4, 1.6), mouth="side", gaze=(-3, 0)), radioL=dict(gaze=(0, 3.2), mouth="flat", brows=(1.8, 0, 1.8, 0)), touched=dict(brows=(3, -.5, 3, -.5), mouth="flat", wide=.35, gaze=(0, 2.6)), asleep=dict(shut="line", mouth="smile", brows=(1.4, 0, 1.4, 0)), listen=dict(gaze=(0, 3), brows=(-.8, .4, -.8, .4), mouth="flat"))
SEATS = ("drake", "rook", "knox", "bishop"); K, G = 6.9, 2860; X = lambda i: W + (i - 1.5) * 60 * K

@lru_cache(2)
def couch(on):
    im = place("home-night").copy(); sofa(im, W - 120 * K, W + 120 * K, G - 20 * K, K, 4); table(im, W, 3080, 1.25, on); return im

def four(sh, t, loud, also):
    """All four of them, looking at the radio."""
    im = couch(sh.get("on", True)).copy()
    for i, who in enumerate(SEATS): draw_person(im, who, key(sh["faces"][i], t), sh.get("poses", ("mug", "pizza", "crossed", "knees"))[i], X(i), G, K, t + sh["start"], 0.)
    z0, z1 = sh.get("zoom", (1.1, 1.16)); return zoomed(im, z0 + (z1 - z0) * t / sh["len"], .5, sh.get("cy", .72))

def aboard(im, sh, t):
    """How many are in the helicopter."""
    at = lambda s: 10 - len({r[0] for r in track(sh["scene"]).get(round((sh["from"] + s) * ep.FPS), ())}); n = at(t)
    pop = next((1 - k * .05 for k in range(4) if at(max(0, t - (k + 1) / 30)) < n), 0) if t > .2 else 0
    ImageDraw.Draw(im).text((W / 2, 1700), "TEN" if n == 10 else str(n), font=font(round((230 if n == 10 else 170) * (1 + .22 * pop))), fill=GOLD if n == 10 else (255, 255, 255), anchor="mm", stroke_width=10, stroke_fill=(12, 9, 7)); return im

def plan():
    L = lambda n: len(voice(n)[0]) / SR; word = lambda n, i: voice(n)[2][i][1]
    C = lambda who, v, face, after=.25, at=.08, **k: dict(kind="close", who=who, voice=v, at=at, len=at + L(v) + after, face=face, **k)
    R = lambda v, after=.12, at=.1, **k: dict(kind="radio", voice=v, at=at, len=at + L(v) + after, **k)
    F = lambda faces, **k: dict(kind="own", draw=four, faces=faces, **k)
    air = ((0, "COMMAND", W / 2, 1790),)
    v1, v11 = "01-command-a", "11-command-a"; soup = word(v1, 4)
    shots = [
        dict(kind="radio", voice=v1, at=.05, w1=4, len=.05 + soup - .06, gold=("onion", "onion..")),
        F([[(0, "laugh"), (.3, "hush")], [(0, "smile"), (.45, "frozen")], [(0, "calm"), (.6, "listen")], [(0, "asleep")]], voice=v1, carry=1, at=-soup + .06, w0=4, len=L(v1) - soup + .8, gold=("soup",)),
        C("rook", "02-rook-a", [(0, "hush"), (word("02-rook-a", 2), "frozen")], gold=("command",), after=.15),
        C("drake", "03-drake-a", [(0, "glee"), (.35, "innocent")], gold=("on",), after=.15),
        C("rook", "04-rook-a", [(0, "worry"), (word("04-rook-a", 3), "hurt")], gold=("shouts", "me"), after=.2),
        dict(kind="game", scene="ep5-wall", **{"from": 0}, len=7.2, tags=("ROOK",), voice="05-command-a", at=.4, gold=("wrong", "wall"), signs=air + ((4.25, "WALL", 540, 430),)),
        C("drake", "06-drake-a", [(0, "offended")], gold=("breathing",), after=.25),
        dict(kind="game", scene="ep5-breath", **{"from": .5}, len=1.0 + L("07-command-a") + .7, tags=("DRAKE", "RIFLEMAN"), voice="07-command-a", at=1.0, gold=("quieter",), signs=air),
        R("08-command-a", gold=("cry",)),
        C("drake", "09-drake-a", [(0, "glee"), (word("09-drake-a", 0), "innocent")], gold=("record",), after=.1),
        C("knox", "10-knox-a", [(0, "listen")], pose="crossed", gold=("wait",), after=.3, at=.15),
        dict(kind="game", scene="ep5-ten", **{"from": 0}, len=8.9, night=1, over=aboard, voice=v11, at=.95, gold=("ten", "good"), hold=1.2),
        F([[(0, "touched")], [(0, "touched")], [(0, "radioL"), (.8, "shut")], [(0, "asleep")]], len=1.8, on=False, zoom=(1.1, 1.17)),
        C("bishop", "12-bishop-a", [(0, "asleep")], gold=("counts", "every", "time"), after=.45, zoom=(1.03, 1.1)),
        R("13-command-a", gold=("listening",), after=.2),
        F([[(0, "frozen")], [(0, "guilty")], [(0, "stare")], [(0, "asleep"), (.35, "frozen")]], len=1.1, zoom=(1.16, 1.18)),
        C("knox", "14-knox-a", [(0, "stare")], pose="crossed", gold=("no",), after=.6, at=.1, zoom=(1.04, 1.12)),
        dict(kind="game", scene="ep5-hum", **{"from": 0}, len=3.4, tags=("ROOK", "BISHOP", "KNOX"), voice="15-rook-a", at=.35, gold=("onion", "onion..")),
        dict(kind="game", scene="ep5-hum", **{"from": 3.4}, len=3.3, tags=("ROOK", "BISHOP", "KNOX"), voice="16-command-a", at=.0, gold=("singing",), hold=1.0, signs=air),
        dict(kind="end", len=1.0),
    ]
    t = 0
    for s in shots: s["n"] = max(1, round(s["len"] * ep.FPS)); s["len"] = s["n"] / ep.FPS; s["start"] = t; t += s["len"]
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep5-is-that-command", ("11-command-a", "13-command-a"))
