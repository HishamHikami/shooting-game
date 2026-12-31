# Siegeline: level design rules

Rules every new mission and side mission must follow, and an audit of the current maps against them.
A mission isn't finished until it meets every rule, or the exception is written down here.

## The rules

### 1. Routes

1. **A main route.** The obvious way, the one the briefing points to. It's guarded, and it must be
   possible to win along it.
2. **At least two alternative routes.** They need different play, not the same corridor twice:
   - **stealth:** a gap, a drain, a duct, cover through boxcars or containers;
   - **loud:** a gate to fight through;
   - **environmental:** cut the power, set off an avalanche, use a disguise.
   Each one reaches the objective without crossing the main route's kill zone.
3. **At least one shortcut.** It saves real time or danger, and **costs something**:
   - a breaching charge (noise);
   - a keycard taken from a guard;
   - a breaker to find first;
   - a crouch-only crawl;
   - a risk, such as live water or thin ice.
   It's hinted on the briefing map with a "?" (for example "OLD WALL DAMAGE?", "THIN WALL").
4. **The way out isn't only back the way you came.** Exfil must be reachable from the objective by at
   least two paths.

4a. **Squad size:** how many go in is decided per mission with the owner (ask). Dust Gate: 4 (you
    and 3). It isn't fixed: later chapters will differ.

### 2. Challenges

5. **At least two different threats**, placed to cover routes rather than sit in a corner:
   - overwatch sniper;
   - heavy gunner;
   - dog handler;
   - searchlights or lamps;
   - cameras;
   - civilians;
   - a timer (evidence burning, a convoy, an engine starting);
   - weather (blizzard, rain, dark).
6. **Every threat has an answer**, such as a searchlight's substation, a radio to cut, a sniper's
   blind side, or a whiteout to move in.
7. **At least one optional bonus job** on the checklist (radio, power, manifest, take the target
   alive).
7a. **Guards guard something, not the same way every time** (new maps; Dust Gate does it). Give the
   level `duties` (each a thing guarded, the spots it can be guarded from with the way each faces,
   and how many) and a pool of `patrols`: each run takes some posts of every duty and a few rounds,
   walked either way from anywhere along them (see `Guards.kt`). The guards marked on the map are
   then only a picture of one run. Keep every alternative spot inside its danger hint, and keep the
   things that must always be guarded (the objective, the towers) at a minimum of one.

### 3. Story

8. **Every ending leads somewhere:** a side mission now, or a filed `StoryHook` (see
   [STORY.md](STORY.md)). `StoryHooksTest` enforces it.
9. **The briefing matches how the player got here.** If more than one ending opens a mission, its
   briefing must be true for all of them.
10. **Missions without a target** should get one when it adds to the story (see the open leads).

### 4. Checks (tests)

11. Generate the map with a script and keep it (`tools/maps/`). Run a reachability check (BFS)
    covering every route, the objective, every bonus job and the LZ.
12. **Safe start:** no guard sees the start, and no squadmate spawns in front of you. Squads spawn
    behind the player.
13. **At least three checkpoints** on a full-size map, one on each main stretch.
14. Add a test for the mission's own mechanic (a timer, a chase, civilians), and add the mission to
    `AlarmSoundTest`.
15. **Briefing hints** (`Level.hints`) are rough circles near things, never exact. Danger hints are
    marked `danger = true`.

## Audit of the current maps

✓ meets the rule · ✗ doesn't yet · – not applicable

| Map | Main route | Alternatives | Shortcut | Threats | Gaps |
|---|---|---|---|---|---|
| **1 Dust Gate** | South gate, under the tower sniper | West wall gap in the scrub; storm drain from the wadi (live water) | Breach the mud brick at the north wall (motor pool), east wall (from town), barracks back wall, or HQ east offices | Tower sniper, overwatch, heavy gunner, dog patrols; guards posted by duty, different every run (21 duties, 8 foot rounds, 3 dog rounds; pairs, shift changes) | ✓ |
| **2 Night Tide** | Cut the south fence, up the open yard | Container maze to the crane yard; along the west fence to the quay | Thin wall into the warehouse (hostage); thin walls into the harbour office (broker) | 2 searchlights (substation), sniper, heavy on the quay, dogs, rain and dark | ✓ |
| **3 Whiteout** | Down from the trees to a mine spot on the road | Blow the bridge; avalanche from the shelf; shoot the lead truck | Relay hut next to the start (cut the radio first); two footbridges over the gorge | Ridge sniper, dog, heavy above the road, checkpoint, convoy timer, blizzard | ✓ |
| **4 Deep Well** | Front tunnel lift (green card from the checkpoint guard) | Cargo lift; air intake on the ridge (crouch) | Ducts under every floor (for lockdown); two amber links down to Level 2; radar out gives a pickup at the silo hatch | 2 snipers, cameras, security, lockdown, gas purge timer | ✓ |
| **101 Ash Trail** | Road to the front gate | Gap in the north-west wall; the guarded service gate in the east wall, under the ridge sniper | Thin wall by the guard house; thin walls into the east wing | Ridge sniper, dog, heavy, burn timer | ✓ |
| **102 Riptide** | Stern ladder, along the deck | Through the superstructure; the air duct from the south deck into the suite (crouch) | Thin walls into the owner's suite (two sides) | Bridge sniper, heavy, lifeboat timer, storm | ✓ one boarding point (exception: a ship at anchor in a storm has one ladder; a second, up the anchor chain, would need a choice of start) |
| **103 Cold Trail** | Follow his tracks: footbridge, lake, fence gate | Fallen log over the gorge; across the lake ice | The culvert under the border wire, south of the gate (a crouch-only crawl, out of the searchlight) | Ridge sniper, dog, searchlight, blizzard, engine timer | ✓ |
| **104 Safe House** | Main street to the south gate, under the church tower | North street round the back; west side door | Breach the old damage in the compound's east wall (noise) | Church sniper, heavy, civilians, burn timer | ✓ |
| **105 Dead Drop** | Straight over the tracks to the platform | Between the boxcars; round by the sheds | Breach the parcels office's back wall from behind the station (noise, and the courier is right there) | 2 snipers, heavy at the gate, dog, courier's escape | ✓ |

### Other issues found in the review

- **Fixed:** Dust Gate's guards stood in the same places and walked the same rounds every time. They
  are now posted by duty (`GuardLayoutTest`: every run differs, the start is safe across 25 seeds,
  the commander's office is always guarded, every round is walkable).

- **Fixed:** Deep Well's director "escaped" 1.5 s after any alarm, though the map has no getaway. A
  target with nowhere to run now holds out at his post.
- **Fixed:** a required step that waits on something you can skip leaves the checklist stuck on it.
  Night Tide's broker (not needed to leave) is now a bonus, and Deep Well's cards step asks only for
  amber and red (green opens the tunnel and the security room, both optional).
- **Fixed:** Whiteout's convoy left 20 s after any alarm, with no word; now 45 s, with a message.
- **Story:** see [STORY.md](STORY.md): "Story issues to fix".
