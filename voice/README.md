# Voices *(proposed: waiting for approval)*

Real voices for the squad and the enemies, made once with ElevenLabs (`eleven_v4`, one take per line) and
played in the game in place of the babble. The squad's voices are the ones in the content center
(`siegeline-content-center/characters.md`); the enemies' are chosen here.

**Nothing is generated until the user has approved these sheets.** Each line is generated once.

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

- Only one squad voice at a time. Urgent lines (man down, grenade, hit) cut in over chatter.
- The squad comes over the radio, slightly filtered. Enemies are heard from where they stand.
- Ordered SILENT, the squad uses its whispered lines.
- An enemy gets one voice for the whole mission, so you can tell them apart.
- Settings → Audio → Voices: Real, Babble or Off.

## Enemy voices *(proposed)*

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
