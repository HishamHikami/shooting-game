# Voices

Real voices for the squad and the enemies, made once with ElevenLabs (`eleven_v4`, one take per line) and
played in the game in place of the babble. The squad's voices are the ones in the content center
(`siegeline-content-center/characters.md`); the enemies' are chosen here.

Approved and generated: 1,561 lines, each made once. The masters are in `clips/<speaker>/<situation>_<n>.mp3`;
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
| order_silent … order_breach | Your eleven orders: SILENT, LOUD, FOLLOW, SPREAD, HOLD, PUSH, COVER ME, GO THERE, REGROUP, FLANK DOOR, BREACH |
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

## Waiting for approval: the squad talking *(proposed)*

`proposed/`: 676 new lines for the next feature, not recorded yet. They move into `lines/` (and a new
`talk/`) once approved, and each is recorded once.
- `proposed/<speaker>.txt`: new situations for each squadmate: scouting ahead when you ask, a job of their
  own, answering "You okay?", checking on you, reacting to what they see.
- `proposed/talk/`: conversations between two squadmates (`NAME: line` per line): chit-chat for every pair
  (`calm`), the relationship stories in three steps (`stories`), where they are (`places`), reacting to
  each other (`reactions`) and grief when someone dies for good (`grief`).
