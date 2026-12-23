# SPEC: Siegeline launch trailer, "The trail"

GOAL:    A stranger follows one chase from a stolen ledger to a live warhead, feels it escalate world by
         world, and leaves knowing two things: the game is out on iPhone, and how a mission ends changes
         what comes next.
OUTPUT:  HyperFrames, 1920 x 1080, 30 fps.
TIME:    41.1 s x 30 = 1233 frames. Music: pending (no source yet); cuts follow the picture, and the
         payoff (the warhead clock) and the mark land on hard hits.
LOOK:    The game's own palette and nothing else.
         - ground #0F0D0A (near-black, from the game's menus); paper of the intel documents #16120D
           with a 2% fibre noise; panel line #3A3024.
         - ink #EFE6D4; muted ink #A89B85.
         - accent amber #E8C547: only the highlighted line of each document, the clock, and the CTA.
         - logo orange #F2A33A with a hard red #D04030 offset of 4% of its height, as in the game.
         - display: DejaVu Sans Mono Bold (the game's logo face), titles 120-150 px, tracking +4%;
           document text DejaVu Sans Mono Bold 44-52 px; body Inter 700, 40-48 px.
         - the medium: the game's real frames (rendered by the game itself, HUD on, touch controls off)
           and the mission documents as typed sheets. No grain or vignette on the footage.
OBJECTS: the laptop's download bar (real HUD), the ledger, the ship's manifest, the convoy's papers
         (typed sheets: a header rule, a stamp, 4-6 typed lines, one highlighted); the squad (the game's
         soldiers); the warhead and its clock (real HUD).
MOTION:  enter power3.out 12 f; move power2.inOut 15-18 f; exit power3.in 9 f; camera push on footage
         sine.inOut over the shot's length, 1.00 -> 1.12; zoom-through seam power4.in 10 f into
         power4.out 12 f; type: lines strike in one at a time, 4 f apart; stamps scale 1.4 -> 1.0
         in 5 f, no spring.
SHOTS:   (seconds; each scene is its own file in compositions/)
  1  0-6       HOOK + TENSION (dust). Dust Gate, the commander's laptop: DOWNLOADING fills to 100%,
               "Ledger downloaded", then the alarm. Push 1.30 -> 1.50 on the bar. Game pickup, alarm x2.
  2  6-9.1     THE LEDGER (ledger). Typed sheet; "PORT HARROW · THE BROKER · TONIGHT" strikes amber at
               0.55 s and holds 2 s; zoom through at 2.72 s. Typing, key, whoosh.
  3  9.1-11.7  REVEAL (title). SIEGELINE slams in letter by letter, red plate 3 f behind;
               "SEASON ONE · THE ASH MERIDIAN FILES". Bass impact on the first letter.
  4  11.7-15.9 NIGHT TIDE (night). Rain, searchlights; a squadmate shoots out a searchlight at 3.7 s
               (game shot + glass). Line: "Port Harrow. Tonight." Push 1.25 -> 1.40.
  5  15.9-19   THE MANIFEST (manifest). "KEREM PASS · THREE TRUCKS · DAWN". Whoosh through.
  6  19-23.6   WHITEOUT (whiteout). Three trucks roll past in the snow, a firefight opens (game rifle
               shots from the shot's own log). Line: "They stole a warhead trigger." Push 1.20 -> 1.35.
  7  23.6-26.7 THE ORDERS (orders). "SITE 9 · VORSK RIDGE". Riser builds under it.
  8  26.7-32.5 PAYOFF (deepwell). Into the hangar: the klaxon, "The director's arming it: 3:00 to
               disarm", the clock counting down (real HUD), the warhead's edge at the right.
  9  32.5-35.3 CLAIM (claim). "How it ends" / "follows you." amber accent, bar strikes under it.
 10  35.3-41.1 END CARD (endcard). The squad marches up onto the ground line, the icon lands (bass),
               SIEGELINE wipes in, OUT NOW ON IPHONE, "Android early access · A new episode every
               month", siegeline.halacreative.com. Holds ~3 s.
BANNED:  the defaults in the HyperFrames spec list (dark void with floating small things, glow,
         particles, gradients, glass, cream paper + serif, everything centred and fading up, corner
         labels, frame borders, three cards, logo docked in a corner); a title over dimmed footage;
         invented UI; store badges drawn by hand; any claim not in the game, the store listing or the
         sign-up site.
QA:      f60 (download bar >= 80%), f150 (alarm toast readable), f240 (ledger highlight), f300 (logo),
         f400 (rain + searchlight), f600 (trucks on screen), f850 (clock on screen), f990 (claim),
         f1150 (end card complete).
