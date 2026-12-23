# REVIEW: Siegeline launch trailer ("The trail")

## Creative calls

- Built storyline A, **The trail**: one chase where each operation ends on the clue that opens the
  next (ledger → broker → manifest → convoy → orders → silo). Not built: B "Gone for good" (one
  soldier to KIA) and C "Three soldiers, one shot" (type on the beat). Both are in `STORYLINES.md`.
- **All gameplay is the game itself.** `shared/src/desktopTest/.../TrailerFootage.kt` plays each
  mission with a scripted thumb and renders it frame by frame at 1920×1080/30 fps, HUD on and touch
  controls off. The setup is staged (the HQ is already cleared at Dust Gate; the convoy is sent off
  at once at Whiteout; the squad starts at the hangar door at Deep Well), but what plays is the
  game's own simulation. The searchlight shot-out at Night Tide and the firefight at Whiteout happened
  on their own.
- **The sounds on the gameplay are the game's own**, exported from its synth (`assets/sfx/game/`) and
  placed from each shot's sound log: the download pickup, the alarm, the searchlight's glass, the
  rifle fire, the klaxon. Typing, whooshes, the riser and the two bass hits are bundled HyperFrames
  effects (Pixabay licence).
- The intel sheets (ledger, manifest, orders) are story graphics, not product UI. Their lines follow
  the game's own briefings (the ledger names the broker at Port Harrow tonight; the manifest and ledger
  lead to the trigger crossing Kerem Pass at dawn in three trucks; the trigger was bound for Site 9
  under Vorsk Ridge). Their filler lines are flavour in the same fiction.
- End card: no store badges (they must be Apple's and Google's official artwork, which isn't in the
  project); the call to action is typed: "OUT NOW ON IPHONE" and "Android early access".

## Measured and inspected

- `hyperframes check`: passes with no errors or warnings (lint, runtime, layout, motion, contrast).
- `snapshot --review`: beat sheets, all nine seams and the phone sheet inspected. Fixed from it: the
  two footage lines were drawn twice (a text variable on an element split into words), footage too
  small at full frame (every shot now opens pushed in), and the Deep Well push hiding the clock.
- Audio: see "After rendering" below.

## Weakest shot

Deep Well (26.7-32.5 s): the hangar is a large grey floor; the squad is small and the warhead is a dark
slab at the right edge. The clock, the warning and the klaxon carry it. With more time: render the shot
with the camera on the warhead (the squad walking up to its panels) and the first panel opening.

## Still open

- **Music.** None yet: the free music catalog needs a HyperFrames/HeyGen sign-in
  (`npx hyperframes auth login`). Once signed in, add a tense percussion bed (about 110-120 bpm)
  under the whole film on its own lane, and land the title slam and the klaxon on its strong beats.
- Not watched in a player or heard: frames and audio were measured, not seen or heard in real time.

## After rendering

Rendered `renders/siegeline-trailer.mp4`: 1920×1080, 30 fps, 41.1 s, H.264 + AAC, 22.6 MB
(not committed: `npm run render` rebuilds it).

Audio, measured with `hyperframes audio` (measured, not heard):
- First pass: −4 LUFS integrated, much too loud (the game's synth and the bundled effects are full
  scale). Fixed by putting the whole mix 12 dB down (`GAIN` in `tools/make_audio.py`).
- Now: −15.4 LUFS integrated, short-term max −12.9 LUFS, true peak −5.6 dBTP, no clipping.
- Hits land on their pictures: the download at 2.81 s (picture 2.80 s), the searchlight's glass at
  15.46 s (picture 15.43 s), the Whiteout rifle fire at 21.55 and 22.69 s, the klaxon at 26.7 s,
  the end card's bass at 36.13 s (icon lands 36.10 s).
- No music bed yet (see "Still open").
