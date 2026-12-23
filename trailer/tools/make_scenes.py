#!/usr/bin/env python3
"""Writes the repeated scenes from one template each: the three intel sheets and the four game shots.
Edit the text in DOCS / SHOTS (or in the generated files, in the Studio) and run again."""
import os, re
HERE = os.path.dirname(os.path.abspath(__file__))
COMP = os.path.join(HERE, "..", "compositions")

DOCS = {
    "ledger":   ("INTERCEPTED · ASH MERIDIAN", "THE LEDGER", "COURIER CELL · DUST GATE", "EVERY BUYER · EVERY SHIPMENT", "NEXT SHIPMENT · BY SEA", "PORT HARROW · THE BROKER · TONIGHT"),
    "manifest": ("INTERCEPTED · THE BROKER'S SHIP", "THE MANIFEST", "CARGO · NOT ON THE BOOKS", "CONSIGNEE · ASH MERIDIAN", "ONE ITEM · A WARHEAD TRIGGER", "KEREM PASS · THREE TRUCKS · DAWN"),
    "orders":   ("INTERCEPTED · THE CONVOY", "THE ORDERS", "DELIVER THE TRIGGER", "DO NOT STOP · DO NOT RADIO", "FOR FITTING · BY HAND", "SITE 9 · VORSK RIDGE"),
}

def doc(name, vals):
    src = open(os.path.join(HERE, "doc_template.html")).read()
    keys = ["kicker", "title", "l1", "l2", "l3", "hi"]
    for k, v in zip(keys, vals):
        src = re.sub(r'(\{"id":"%s"[^}]*"default":")[^"]*(")' % k, lambda m: m.group(1) + v + m.group(2), src)
        src = re.sub(r'(data-var-text="%s">)[^<]*(<)' % k, lambda m: m.group(1) + v + m.group(2), src)
    src = src.replace('data-composition-id="doc"', f'data-composition-id="{name}"').replace('__timelines["doc"]', f'__timelines["{name}"]')
    src = src.replace("doc-", f"{name}-").replace('"#doc', f'"#{name}')
    return src

# name: (video, line or "", transform-origin of the push, push to)
SHOTS = {
    "dust":     ("assets/footage/dust_download.mp4", "", "50% 60%", 1.3, 1.5, 7),
    "night":    ("assets/footage/night_yard.mp4", "Port Harrow. Tonight.", "45% 62%", 1.25, 1.4, 6),
    "whiteout": ("assets/footage/whiteout_convoy.mp4", "They stole a warhead trigger.", "62% 58%", 1.2, 1.35, 7),
    "deepwell": ("assets/footage/deepwell_hangar.mp4", "", "0% 0%", 1.0, 1.14, 7),
}

def shot(name, video, line, origin, start, push, length):
    words = "".join(f'<span class="{name}-w">{w}</span> ' for w in line.split())
    plate = f'''
    <div id="{name}-plate">
      <div id="{name}-line">{words.strip()}</div>
    </div>''' if line else ""
    line_css = f'''
    #{name}-plate {{ position: absolute; left: 192px; bottom: 150px; padding: 22px 34px; background: #0f0d0a; border-left: 8px solid #e8c547; }}
    #{name}-line {{ font-family: Inter, sans-serif; font-weight: 700; font-size: 64px; color: #efe6d4; white-space: nowrap; }}
    .{name}-w {{ display: inline-block; }}''' if line else ""
    line_js = f'''
      tl.fromTo("#{name}-plate", {{ x: -60, opacity: 0 }}, {{ x: 0, opacity: 1, duration: 0.4, ease: "power3.out" }}, 0.5);
      gsap.utils.toArray(".{name}-w").forEach((w, i) => tl.fromTo(w, {{ opacity: 0, y: 30 }}, {{ opacity: 1, y: 0, duration: 0.2, ease: "power3.out" }}, 0.6 + i * 0.18));''' if line else ""
    vars_ = ""  # the line is split into words for its entrance: edit it in SHOTS and run this again
    return f'''<html{vars_}>
<template>
  <style>
    #root {{ position: absolute; inset: 0; background: #0f0d0a; overflow: hidden; }}
    #{name}-cam {{ position: absolute; inset: 0; transform-origin: {origin}; }}
    #{name}-video {{ position: absolute; left: 0; top: 0; width: 1920px; height: 1080px; object-fit: cover; }}{line_css}
  </style>
  <div id="root" data-composition-id="{name}" data-width="1920" data-height="1080">
    <div id="{name}-cam">
      <video id="{name}-video" class="clip" src="{video}" data-start="0" data-duration="{length}" data-track-index="0" muted playsinline></video>
    </div>{plate}
  </div>
  <script>
    (function () {{
      const tl = gsap.timeline({{ paused: true }});
      // A slow push into the action for the whole shot.
      tl.fromTo("#{name}-cam", {{ scale: {start} }}, {{ scale: {push}, duration: 7, ease: "sine.inOut" }}, 0);{line_js}
      window.__timelines["{name}"] = tl;
    }})();
  </script>
</template>
</html>
'''

for n, v in DOCS.items():
    open(os.path.join(COMP, n + ".html"), "w").write(doc(n, v))
for n, v in SHOTS.items():
    open(os.path.join(COMP, n + ".html"), "w").write(shot(n, *v))
print("scenes written")
