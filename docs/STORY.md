# Siegeline: story map and open leads

How the operations connect, what each mission's ending opens, and the leads with no mission yet.
Keep this file up to date whenever a mission, a target or a side mission is added or changed.

## The rule

**Every way a mission can end leads somewhere: to a side mission now, or to a filed lead for later.**

- A mission with a target (an HVT to capture or kill) can end four ways: target **captured**,
  **killed**, **escaped** (only if the map has a getaway and the escape doesn't fail the mission),
  or **left alive** (only if the target isn't required). A mission without a target has one ending: done.
- Each ending must either open a side mission (`Level.sideOf` + `trigger`, or `alsoEarnedBy`) or be a
  `StoryHook` in `Campaign.storyHooks`, the list of open leads below.
- `StoryHooksTest` enforces this: the build fails if an ending leads nowhere, or if an ending has
  both a mission and a hook.

## The trigger: how a future mission connects

The game saves **every ending the player has reached** (`Settings.outcomes`: for each mission, a bit
per `HvtState`). Side missions open from that record, not only at the moment a mission ends. So:

1. Pick a hook below, say "Night Tide, broker captured".
2. Build the side mission with `sideOf = 2, trigger = HvtState.CAPTURED` (or add `2 to CAPTURED` to
   its `alsoEarnedBy` if another ending already opens it).
3. Take the hook off `Campaign.storyHooks` (the test tells you to).

Players who already captured the broker get the new mission **the first time they open the updated
game**, without replaying. Saves from before the record was kept are rebuilt from the side missions
they'd earned.

When a mission ends on a filed lead, the debrief says **"LEAD FILED: … · FOLLOWED UP IN A LATER
UPDATE"**, so the player knows that ending counts for something.

`HvtState` is saved by its number: add new states at the end only.

## Current chain

```
DUST GATE (1) ──► NIGHT TIDE (2) ──► WHITEOUT (3) ──► DEEP WELL (4)
                    │                   │
                    ├ broker killed ──► ASH TRAIL (101)
                    ├ broker escaped ─► RIPTIDE (102)
                    ├ broker captured ► (lead)
                    └ broker left ────► (lead)
                                        ├ commander captured ─► SAFE HOUSE (104)
                                        ├ commander killed ───► DEAD DROP (105)
                                        ├ commander escaped ──► COLD TRAIL (103) ─┬ captured ► SAFE HOUSE
                                        │                                         └ killed ──► DEAD DROP
                                        └ commander left ─────► (lead)
```

- Main operations open by career points (best score on every mission, added up): Night Tide 2,000,
  Whiteout 4,500, Deep Well 7,000.
- The Side Missions menu appears only once Whiteout is done (`Campaign.SIDE_AFTER`). An earned side
  mission waits until then.

| Mission | Target | Endings and where they lead |
|---|---|---|
| 1 Dust Gate | none | done → lead |
| 2 Night Tide | the broker | killed → Ash Trail · escaped → Riptide · captured → lead · left → lead |
| 3 Whiteout | the commander | captured → Safe House · killed → Dead Drop · escaped → Cold Trail · left → lead |
| 4 Deep Well | the director | captured → lead · killed → lead · left → lead (he has no getaway) |
| 101 Ash Trail | the lieutenant | every ending → lead |
| 102 Riptide | the broker | captured → lead · killed → lead (his escape fails the mission) |
| 103 Cold Trail | the commander | captured → Safe House · killed → Dead Drop (his escape fails the mission) |
| 104 Safe House | none | done → lead |
| 105 Dead Drop | the courier | every ending → lead |

## Open leads (ideas, not promises)

The same list as `Campaign.storyHooks`; the code holds the ideas too.

| Ending | Idea |
|---|---|
| Dust Gate done | Dust Gate has no target. Give it one (a courier in the compound) whose fate starts a thread. |
| Night Tide, broker captured | An interrogation lead (his buyers, his money), or his people trying to break him out. |
| Night Tide, broker left | He moves his business: find where. |
| Whiteout, commander left | He regroups: a later ambush, or he turns up at Deep Well. |
| Deep Well, director captured | Who bought Site 9 and who it was for: the next chapter's door. |
| Deep Well, director killed | His deputy runs the network now; his files lead on. |
| Deep Well, director left | He walks out after you: the next chapter's target. |
| Ash Trail, lieutenant captured | He knows the next shipment. |
| Ash Trail, lieutenant killed | The drive alone leads on. |
| Ash Trail, lieutenant escaped | A chase mission. |
| Ash Trail, lieutenant left | He burns what you didn't take. |
| Riptide, broker captured | As for Night Tide, captured. |
| Riptide, broker killed | His lieutenant takes over (an Ash Trail-like lead). |
| Safe House done | The paperwork names where the trigger was going: a lead into Deep Well's story. |
| Dead Drop, courier captured | Who he carries for. |
| Dead Drop, courier killed | The message alone: decode it in a later mission. |
| Dead Drop, courier escaped | Follow him. |
| Dead Drop, courier left | He makes the next drop: be there. |

## Story issues to fix

- **Fixed:** Deep Well's briefing now follows what became of the Kerem Pass commander, at Whiteout
  or Cold Trail (captured: he talked; killed: his codebook; escaped: his trail; left, or Whiteout
  not played: the convoy's papers). See `Campaign.briefingText`.
- **Safe House's briefing** says "The commander talked", which is right whichever way it was opened
  (it opens only on a capture).
- **Leaving a target alive** opens nothing yet and the debrief doesn't say why. The lead is filed;
  consider a debrief line for it too.
