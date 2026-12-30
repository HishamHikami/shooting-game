# Squad reels

Vertical reels (1080x1920) in which the game's characters talk to each other over gameplay.

| Video | Cast | Voices | File |
|---|---|---|---|
| 1. The job | Rook, Vega, Nova, Knox | stand-ins; the real ones to come | `out/1-the-job-temp-voices.mp4` |

## Put the real voices in

Save them as `voices/1-the-job/1-rook.mp3`, `2-vega.mp3` ... `7-rook.mp3`, then:

    python3 make_reel.py videos/1-the-job.json      # needs ffmpeg, numpy, Pillow

Cuts, captions, mouths and bounces are timed from the files, so nothing else changes. Silence at the ends is
trimmed and every line is set equally loud. A line without a file uses its stand-in from `voices/<video>/temp/`
(made with Kokoro, an open text-to-speech model), and the output is then named `-temp-voices`.

## Another video

Copy `videos/1-the-job.json`: the cast (3 or 4), the lines (`*word` is gold) and the gameplay for each. The
fields are explained at the top of `make_reel.py`. `--still 3` saves one frame, to check a layout.

## The pictures

Both come from the game's own code, through `render/` (a small Gradle build; no Android SDK needed):

    cd render
    gradle film --args="sprites $PWD/../assets/soldiers"                 # all ten, 4 mouths, eyes open and shut
    gradle film --args="scenes $PWD/../assets/scenes [scene names...]"   # gameplay, filmed vertically

- **Soldiers:** `Soldiers.draw` with each `Roster` look, plus an opening mouth drawn over the closed one.
- **Gameplay:** the real game on Dust Gate, with its own sounds, in scenes staged in `render/src/SquadReel.kt`.
  It's filmed vertically and without the HUD; on a phone the game is landscape. Guards are moved into place and
  some are walked by the script, but there are never more than the mission's own 31.

`trailer/assets/squad.png`, left to right: Rook, Knox, Vega, the commander (you), Drake, Nova, Bishop.

## The podcast series (current direction)

Video 1, "The job", was rejected. The new format is the squad on a podcast, talking about something that happened in a
mission while the gameplay shows it.

- `voices/cast.json`: each character's approved ElevenLabs voice. Use the same one in every video.
- `studio.py`: draws the podcast set and the storyboards (`storyboards/`). Stills only, for approval before any video.
- `assets/studio/`: soldiers without weapons or legs (`gradle film --args="studio <dir>"`).
- `assets/scenes/quiet`: the staged incident for episode 1, "Very quiet".

### The hall (replaces the podcast desk; `studio.py` and `storyboards/1-very-quiet.png` are the earlier idea)

- `acting.py`: 18 or so expressions and the sitting poses, for all ten soldiers.
- `hall.py`: the great hall, "Command" (the unseen voice, a giant loudspeaker) and the couch, which fits however many
  are in the episode (up to five on one couch, more on two). The cast differs from video to video.
- `storyboards/hall-*.png`: stills for approval. No video until they're approved.

### Off duty (current; the formal hall and the uniforms were rejected)

- `casual.py`: the squad in everyday clothes, with hair, in casual places (home, beach, rooftop). Clothes change with
  the place; the mustard couch goes with them everywhere, and "Command" is the old radio on the table.
- `storyboards/casual-*.png`: approved. `acting.py` still supplies the expressions.

### Making an episode

- `episode.py` makes episode 1 (`out/ep1-very-quiet.mp4`): close-ups that talk and react, wide shots, and gameplay.
  `--sheet` makes one picture of every shot instead. The shots are listed in `plan()`.
- The gameplay is staged in `render/src/SquadReel.kt` (`episode1()`); its `.csv` files say where everyone is, for the name tags:
  `cd render && gradle film --offline -q --args="scenes $PWD/../assets/scenes ep1-loud ep1-truth ep1-dog ep1-patch"`
- `voices/1-very-quiet/`: two takes of each line, and `words.json` with the time of every word (captions and mouths).
- `episode2.py` makes episode 2 (`out/ep2-good-view.mp4`) with the same tools. Its gameplay is `episode2()` in `SquadReel.kt`: `ep2-cover ep2-rook ep2-scope`.
- `episode3.py` makes episode 3 (`out/ep3-the-door.mp4`). Its gameplay is `episode3()` in `SquadReel.kt`: `ep3-door`.
