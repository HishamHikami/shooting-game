#!/usr/bin/env python3
"""Episode 8, "Say please": on the field, by day. The talking bubbles are episode 7's.
  python3 episode8.py [--sheet]     out/ep8-say-please.mp4, or one picture of every shot"""
from PIL import Image, ImageEnhance
import episode as ep
from episode import FPS, W, H, voice
from episode7 import field, talk
ep.use("8-say-please"); ep.RAIN = 0
ep.E.update(tense=dict(wide=.4, brows=(-2, .8, -2, .8), mouth="teeth"), sly=dict(gaze=(-3, -1), brows=(1, 1.4, 3, 2.6), mouth="smirk"), grin=dict(brows=(2.6, .4, 2.6, .4), mouth="smile"),
            innocent=dict(wide=.5, gaze=(0, -3), brows=(3.4, -.2, 3.4, -.2), mouth="small"), sour=dict(lid=.35, brows=(-2.6, 1.2, -2.6, 1.2), mouth="flat"), give=dict(shut="squeeze", brows=(-1.6, .8, -1.6, .8), mouth="flat"),
            sideways=dict(gaze=(4, 0), lid=.2, brows=(-1, .6, -1, .6), mouth="flat"), touched=dict(wide=.5, brows=(3.4, -1, 3.4, -1), mouth="smile"), puff=dict(brows=(2.4, .2, 2.4, .2), mouth="open"), aha=dict(wide=.3, brows=(3, .8, 3, .8), mouth="smile"),
            warm=dict(brows=(1.8, -.2, 1.8, -.2), mouth="smirk"), proud=dict(shut="happy", brows=(2.8, 0, 2.8, 0), mouth="smile"), stunned=dict(wide=.8, brows=(3.4, -.2, 3.4, -.2), mouth="flat"), listen=dict(gaze=(-3, -2), brows=(1.6, .6, 1.6, .6), mouth="flat"))

def memory(im, sh, t):
    """The look back: a little faded."""
    return ImageEnhance.Brightness(Image.blend(ImageEnhance.Color(im.convert("RGB")).enhance(.45), Image.new("RGB", (W, H), (214, 178, 120)), .16)).enhance(1.06)

def plan():
    B = lambda who, at, *face, **k: dict(who=who, at=at, face=list(face), dry=1, bg=(86, 104, 116), **k)
    clock = {}; shots = []
    def G(scene, a, n, *bubbles, **k):
        """[a]: where in the clip, or None to carry on from its last shot. [n]: how long, or with a voice, how long after its last word."""
        a = clock.get(scene, 0) if a is None else a
        if "voice" in k: n += k["at"] + len(voice(k["voice"])[1]) / FPS
        clock[scene] = a + n
        shots.append({**dict(kind="game", scene="ep8-" + scene, len=n, bubbles=bubbles, over=field, top=talk, bright=1, guns=.42), "from": a, **k})
    kn, sa, dr = (290, 1440), (800, 1440), (740, 1420)
    G("shut", .3, .25, B("sable", sa, (0, "tense"), t=(.25, 99), talks=1), voice="01-sable-a", at=.4, gold=("only",), tags=("KNOX", "SABLE", "RIFLEMAN"))
    G("shut", None, .2, B("knox", kn, (0, "tense"), talks=1, pop=1), voice="02-knox-a", at=.1, guns=.25, gold=("way", "out"), tags=("KNOX", "SABLE", "RIFLEMAN"))
    G("lean", .3, .35, B("drake", dr, (0, "listen"), (.55, "sly"), t=(.15, 99), talks=1), voice="03-drake-a", at=.85, gold=("no", "door"), tags=("DRAKE",))
    G("shut", None, .25, B("knox", kn, (0, "stare"), talks=1, pop=1), B("sable", sa, (0, "sideways"), t=(.3, 99), r=160, quiet=1), voice="04-knox-a", at=.35, gold=("is",), tags=("KNOX", "SABLE", "RIFLEMAN"))
    G("lean", None, .2, B("drake", dr, (0, "innocent"), talks=1, pop=1), voice="05-drake-a", at=.15, gold=("use",), tags=("DRAKE",))
    G("busy", .1, .35, B("knox", kn, (0, "stare"), (.75, "stunned"), (1.35, "sour"), t=(.1, 99), talks=1), B("sable", sa, (0, "tense"), t=(.9, 99), r=160, quiet=1), voice="06-knox-a", at=1.75, gold=("busy",), tags=("KNOX", "SABLE", "RIFLEMAN"))
    G("lean", None, .25, B("drake", dr, (0, "sly"), talks=1, pop=1), voice="07-drake-a", at=.15, gold=("need",), tags=("DRAKE",))
    G("busy", None, 1.5, B("knox", (540, 1430), (0, "sour"), (.6, "give"), pop=1, r=250), tags=("KNOX", "SABLE"))
    G("busy", None, .15, B("sable", sa, (0, "brow"), (.1, "tense"), talks=1, pop=1, r=250), voice="08-sable-a", at=.1, guns=.14, gold=("say", "it"), tags=("KNOX", "SABLE"))
    G("busy", None, .4, B("knox", (540, 1430), (0, "give"), (.45, "sour"), talks=1, pop=1, r=250), voice="09-knox-a", at=.4, gold=("please",), tags=("KNOX", "SABLE"))
    G("lean", None, .3, B("drake", dr, (0, "touched"), talks=1, pop=1, r=250), voice="10-drake-a", at=.35, gold=("beautiful",), tags=("DRAKE",))
    G("boom", .7, 5.2, guns=1, tags=("KNOX", "SABLE", "DRAKE"))
    G("boom", None, .25, B("sable", (300, 1480), (0, "puff"), talks=1, pop=1), voice="11-sable-a", at=.2, gold=("fast",), tags=("KNOX", "DRAKE"))
    G("boom", None, .1, B("drake", (780, 1500), (0, "aha"), talks=1, pop=1), voice="12-drake-a", at=.15, gold=("before",), tags=("KNOX", "SABLE"))
    G("before", .5, 5.4, B("drake", (760, 1500), (0, "listen"), t=(.45, 1.1), r=170, quiet=1), B("drake", (760, 1500), (0, "listen"), (.5, "grin"), t=(4.2, 99), r=170, quiet=1), signs=((2.55, "CHARGE", 650, 700),), tags=("DRAKE",), over=memory)
    G("boom", None, .3, B("knox", (330, 1500), (0, "stunned"), (.55, "sideways"), (.95, "warm"), talks=1, pop=1, r=240), voice="13-knox-a", at=1.0, gold=("good",), tags=("SABLE", "DRAKE"))
    G("boom", None, 1.5, B("drake", (780, 1500), (0, "stunned"), (.45, "proud"), pop=1, r=240), tags=("KNOX", "SABLE"))
    shots.append(dict(kind="end", len=1.0)); t = 0
    for s in shots:
        s["n"] = max(1, round(s["len"] * FPS)); s["len"] = s["n"] / FPS; s["start"] = t; t += s["len"]
    for k, v in clock.items(): print(k, round(v, 1), end="  ")
    return shots, t

if __name__ == "__main__": ep.main(plan, "ep8-say-please", ("11-sable-a", "end"))
