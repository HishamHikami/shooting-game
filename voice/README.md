# Voices

Real voices for the squad and the enemies, made once with ElevenLabs (`eleven_v4`, one take per line) and
played in the game in place of the babble. The squad's voices are the ones in the content center
(`siegeline-content-center/characters.md`); the enemies' are chosen here.

Approved and generated: 4,540 lines, each made once (FLINT and JUNO, soldiers 11 and 12, added 2 Jan 2027). The masters are in `clips/<speaker>/<situation>_<n>.mp3`;
the app has smaller copies (see below). **Don't generate a line again** unless its text changes: a new
line costs credits, so add it to the sheet and run the tools, which only make what's missing.

## Making and packing

- `tools/generate.py` makes every line in the sheets that has no clip yet (direct ElevenLabs API, the key
  injected by the session's network proxy; `HISTORY_SINCE=<unix time>` first reuses clips already made in
  the account's history, so nothing is paid for twice).
- `tools/pack.py` turns the masters into the app's clips: mono AAC, 40 kbps, silence trimmed, the squad's
  with the radio sound baked in (thin, squeezed), in `app/src/main/assets/voice/<speaker>/` (Android and
  iPhone share them), and writes `index.tsv` (speaker, situation, take, length, caption).
- `VoiceTest` checks every line the game asks for is in every sheet and packed into the app.

## The files

`lines/<speaker>.txt`, one per voice. In each:

```
# KNOX · John 1qi4kxTS7w8scQffJRCv · English, with Nigerian Pidgin
## contact
[firm] Contact. Front.
Oya, two of them! || Come on, two of them!
```

- `## situation` starts a group: the moment in the game that plays one of its lines.
- Each line under it is one take, picked at random (never the same one twice in a row, and not again
  until the others have played).
- `[tags]` tell the voice how to say it (`[whispers]`, `[tired]`, `[laughs]`); they aren't spoken.
- After `||` is the bubble's text when the line isn't plain English. Without it, the bubble shows the line
  as spoken, minus the tags.

## Situations: the squad

| Situation | When |
|---|---|
| contact | Sees an enemy first (not while ordered SILENT) |
| roger, on_it | Answers you; on_it when given a job |
| moving, clear | The squad moves on; a room is clear |
| tango_down, nice_shot | They killed one; you did |
| reloading, covering | Reloading; covering you while you reload |
| frag_out, flash_out, breaching | Throws a grenade or flashbang; sets a charge |
| grenade | A grenade lands near them |
| hit, man_down | Hit; someone in the squad is down |
| pulling, patching, cant_reach, back_up | Dragging someone out; reviving; can't reach them; revived |
| intel | The intel is taken |
| order_silent … order_breach | Your eleven orders: SILENT, LOUD, FOLLOW, SPREAD, HOLD, PUSH, COVER ME, GO THERE, REGROUP, FLANK DOOR, BREACH (REGROUP ALL is answered as REGROUP) |
| quiet_kill | A takedown while silent (whispered) |
| lights_out | The power's cut |
| whisper_wait | An enemy is close and hasn't seen you (whispered) |
| alarm | The alarm is raised |
| surrender, civilian | An enemy gives up; a civilian is in the way |
| mission_start, extract, mission_done | The mission starts; heading for the way out; done |
| kia | A squadmate is dead for good |
| idle | Calm for a while: banter, in character. At most about once every two minutes |

## Situations: the enemies

| Situation | When |
|---|---|
| spotted, intruders | Sees the squad; raises the first alert |
| noise, lights, search | Heard something; the lights went out; looking for you |
| reloading, cover_me, grenade, hit | As it says |
| flanking, suppress | Going round the side; keeping your heads down |
| man_down | One of theirs is down |
| surrender | Gives up |
| idle | On patrol, nothing happening |

## How they're played

(`Audio.speak`, `VoiceBank`.)

- Only one squad voice at a time, on the radio: a line that comes while someone's still talking is dropped,
  unless it's urgent (contact, grenade, hit, man down, KIA, alarm), which cuts in.
- The squad comes over the radio, filtered, with a subtitle low in the middle ("VEGA: Copy that."; for a
  line not in English, its meaning). Enemies are heard from where they stand, up to three at once, with no subtitle.
- The silent moments (a quiet kill, lights out, waiting for a guard to pass, the SILENT order) have their
  own whispered lines.
- Each squadmate has their own voice. An enemy gets one voice for the whole mission (by who they are), so
  you can tell them apart. You, the player, don't speak: your orders show over your head and the squad answers
  each order with its own lines (HOLD gets "Holding", and so on).
- The takes of a situation play in a shuffled order, with no repeats until all have played.
- Quiet moments: now and then a squadmate talks (the idle lines), and a guard on patrol near you mutters.
- Settings → Options → Voices: Real, Babble or Off.

## Enemy voices

| File | Voice | Speaks |
|---|---|---|
| e01-us-gravel | Vane, `cymHWdiF8WjUCg6vvFxx` | American English, rough |
| e02-us-brooklyn | Tony, `ICwKbPHDHAM3eal5tHEZ` | New York English |
| e03-uk-gravel | Gravel Midnight, `M5E055lOUxMi0kJpGyE9` | British English, deep |
| e04-scot | Chris, `gcEKsrvQs8k57cA3W7bc` | Scottish English |
| e05-aus | Charlie, `IKne3meq5aSn9XLyUdCD` | Australian English |
| e06-za | Rudi, `YsEElf9dQgT9RoRC2i9D` | South African English |
| e07-iraq | Sarmad, `S8mzuGHWEKkvWxMxz6Q4` | Iraqi Arabic |
| e08-russia | Evgeniy, `sLRu3pLErGLelHUOiI1Y` | Russian |
| e09-spain | Leónidas, `YKrm0N1EAM9Bw27j8kuD` | Spanish (Spain) |
| e10-india | Satyam, `WqQfqE050CLgGVpPBOiO` | Hindi |
| e11-brazil | Gustavo, `AZftAtDnuzxbjoIJP1c8` | Brazilian Portuguese |
| e12-fr-woman | Elodie, `n9w8pJiXGGWBHpXrLmAm` | French (a woman) |
| e13-us-woman | Juliet, `Zcmn5ok6KSaf2Tikziif` | American English (a woman), cold |

## The squad talking (approved, recorded)

676 lines, recorded once each. `tools/generate.py` and `tools/pack.py` read `talk/` as well as `lines/`.
- In `lines/<speaker>.txt`, after "Talking (approved)": new situations for each squadmate: scouting ahead when you ask, a job of their
  own, answering "You okay?", checking on you, reacting to what they see.
- `talk/`: conversations between two squadmates (`NAME: line` per line): chit-chat for every pair
  (`calm`), the relationship stories in three steps (`stories`), where they are (`places`), reacting to
  each other (`reactions`) and grief when someone dies for good (`grief`).

`tools/talk_kt.py` turns these sheets into `shared/.../core/TalkLines.kt` (run it again after editing a
sheet). A line with no clip plays as babble with its subtitle. Clip names:
- a solo line: `<speaker>/<situation>_<n>.m4a`, `n` its place under the heading (`knox/ask_go_2.m4a`);
- a talk line: `<speaker>/talk_<id>_<n>_1.m4a`, `n` counting that speaker's lines in the exchange
  (`rook/talk_rook_nova_0_1_1.m4a`).

| Situation | When (`SquadTalk`, `TeammateBrain`) |
|---|---|
| `ask_go`, `ask_go_push` | You ask them to go ahead (the second and later times: `push`) |
| `scout_one`, `scout_few`, `scout_clear` | After a look round up ahead: what they saw (shown on your screen for 15 s) |
| `scout_seen` | Spotted while out ahead: coming back |
| `scout_back` | Back with you |
| `ask_job` | You ask them to watch a way (they stay until the next squad order) |
| `ask_okay_fine/hurt/sad/good` | "You okay?": hurt below 60 % health, sad if a squadmate's died, good if nobody's raised the alarm and someone's been dealt with |
| `to_boss` | You're badly hurt and it's quiet |
| `react_headshot/close/boom/body` | Sometimes, after you kill someone that way (body: the first quiet kill) |
| `react_dog` | The first dog you see |
| `talk/calm`, `talk/stories`, `talk/places` | A quiet moment (no fight, no guard within 14 m, the two within 12 m of each other): about every 45–75 s, each exchange once a mission. A pair's story plays the step their bond has reached |
| `talk/reactions` | Right after it happens, if both are there |
| `talk/grief` | A squadmate killed for good: the one closest to them, 2.5 s after the KIA call |

**Bonds** (`Settings.bonds`): a point for every mission won side by side, two for picking the other up
when they're down. Step 1 of a story at 3 points, step 2 at 7.

## The Base (approved and recorded, 31 Dec 2026)

`voice/base/*.txt`: what the squad says at the Base and Command's replies (overheard.txt, talks.txt,
romance.txt, idle.txt). `python3 voice/tools/base_kt.py` turns them into `core/BaseLines.kt`. A line's clip
is `voice/<speaker>/base_<id>_<n>_1.m4a`; Command's are under `voice/command/` (his voice: `lines/command.txt`,
Damyen). `generate.py` and `pack.py` take them in with the rest; at the Base nobody is on the radio, so
they're packed clean.

## Command in the missions (approved and recorded, 31 Dec 2026)

`lines/command.txt`: your own voice (Damyen). One section per moment: every order (`order_<x>`, the same keys
the squad answers from), the three asks, HUSH (TALK FREELY is recorded but no longer used: a hush lifts by itself), marking, the charges, man down, the alarm, the
radio, the ledger and the way out (Dust Gate only), the end, and a line by name for each of the twelve if they're
killed. `<moment>_whisper` is used instead while the squad is SILENT and no alarm is up. In the game
`World.commandSays(moment)` says it; the squad's answer waits until you've finished (Audio).

## Love, for whoever it turns out to be (approved and recorded, 31 Dec 2026)

No couple is scripted (see `Base.rollSparks`). Each soldier's sheet has the same `love_<moment>` sections
(notice, ask, together, tease/teased, partner_hit, partner_grief, walk, crush), none naming the other one;
`core/Love.kt` puts one soldier's half next to their partner's: the mission exchanges, the walks at the Base for
every possible couple, and each soldier's talk with Command about the one they like (Command's half:
`love_crush_her` / `love_crush_him` / `love_crush_wait` in `lines/command.txt`). The walks and crush talks are
packed clean (in the room); the rest over the radio. Echo's romance with Command is in `base/romance.txt`.

`love_saved` / `love_saving` (Vega, Sable, Echo, Wren) and `love_answer` (the men and Command): "I owe you a
night", after a save between two who are together (`SquadTalk.onSave`). Approved and recorded 31 Dec 2026.

## Team play (approved and recorded, 31 Dec 2026)

In `lines/command.txt`: a team's name before the order (`call_alpha` / `call_bravo` / `call_charlie`), moving
one into a team (`team_<x>`), ON MY MARK, GO (`order_execute`), BOUND, SUPPRESS, a lined-up mark (`mark_sync`),
HOLD DOOR and HIDE BODY (`ask_door`, `ask_body`) and REGROUP ALL, most with a `_whisper`. Command's lines queue
one after another, so "Bravo," comes before the order. In every soldier's sheet: the answers to the new orders
(`order_on_my_mark`, `order_bound`, `order_suppress`), and their own calls, played through `TalkLines.solo`:
`team_join`, `rep_position` / `rep_holding` / `rep_clear` / `rep_ready`, `bound_move` / `bound_cover`, and a
leader's `lead_follow` / `lead_hold` / `lead_down` / `lead_cover` / `lead_relay`, and `warn_other`.

A new line written for approval goes on a sheet in `proposed/` first: `VoiceTest` lets a line on a proposed
sheet be missing until it's recorded.

OTHER WAY (`order_other_way` and its whisper for Command and an answer for each soldier) was approved and
recorded once on 31 Dec 2026.

POOL AND BETS (330 lines: 312 for the squad, 18 for Command) was approved and recorded once on 31 Dec 2026:
the bets on operations (`bet_*`, over the radio) and the talk at the bar's pool table (`base_pool_*`, in the
room, packed clean like the other `base_` lines), in each speaker's own sheet. `tools/bets_kt.py` turns them
into `core/BetLines.kt` (take n is clip `<situation>_<n>`); run it again after editing them.

GIVING UP AND MEN DOWN (133 lines: 117 for the 13 enemy voices, 6 for Command, 10 for the squad) was approved and
recorded once on 1 Jan 2027. Enemies: `surrender_plea` (a frightened man, ~3 s after giving up and again when you
walk up), `surrender_defiant` (an old hand instead), `surrender_tied`, `surrender_rearm` (the mutter before he goes
for his gun, or the tell of a fake), `broken_run`, `down_help`, `rescue_grab`. Command: `order_hands_up` (and
`_whisper`), `tie_up`, `plea_answer`. The squad: `tied_done`.

QUESTIONING (15 lines) was approved and recorded once on 2 Jan 2027: Command's `question` (and `_whisper`),
asking a prisoner he's calmed who else is out there, and each enemy voice's `surrender_talk`, his answer.

WAITING FOR APPROVAL: `proposed/translators.txt` (47 lines, not recorded). A squadmate who speaks the
guards' language tells you what they said: Echo (Arabic), Hawk (Hindi), Vega and Bishop (Spanish), Sable
(French), each with `translate_noise`, `translate_intruders`, `translate_flanking`, `translate_surrender`,
`translate_surrender_plea`, `translate_surrender_talk`, `translate_surrender_rearm`, `translate_down_help`, and
`ask_prisoner` (asking a prisoner in his language); Command's `question_translate` (and `_whisper`), asking her
to put the question. Until they're recorded, the game plays the guard's line and the relay is silent.

**Who speaks in which mission:** the guards' voices come from the mission's mix (`Level.enemyVoices`,
`core/Tongues.kt`): Dust Gate is mostly `e07-iraq` (Iraqi Arabic) with a few English-speaking hired guns; the
harbour and the ship are crews from everywhere; Ash Trail's villa is Spanish-speaking; the mountain, the silo
and the railway are mostly Russian.
