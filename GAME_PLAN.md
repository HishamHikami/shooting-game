# Game Plan: **BREACH LINE**

A small **first-person** tactical shooter for Android, played in **landscape**
and built into an APK by GitHub Actions.

Status: **v0.4: stealth first, with full 3D aiming; solo or with a squad.** Every push builds an APK (see README).

---

## 1. Core idea

- **Stealth first.** The game is built around getting in and out unseen:
  suppressed pistol, silent takedowns, guards who radio the alarm in. Going in
  loud still works; it's just harder and scores less.
- **Squad or solo.** Deploy with three bot teammates, or go in alone.
- One location (for now): the **Kestrel Embassy**. You start at the van on the street,
  cross the garden, then fight through the lobby, offices and corridors to the
  intel on the top floor, and get back to the van.
- **First person, real 3D:**
  - Low-poly look with lighting baked into the level: ceiling lamps per room,
    sunlight and shadows outside, and darker corners.
  - Muzzle flashes and explosions light up their surroundings.
  - Walls naturally hide what's behind them, so a closed room stays a mystery
    until you open the door.
- **Hear them coming (best with headphones):**
  - Every sound is placed by where it is relative to where you're looking:
    footsteps on your left are in your left ear.
  - Running is louder and quicker than walking; crouch-walking is almost silent.
  - Sounds behind you, or on the other side of a wall or door, are muffled.
  - Each floor type sounds different: carpet is a soft muffle, wood a hollow
    knock, concrete a gritty scuff, marble a sharp heel click, grass a rustle.
    Your own and your squad's steps are quiet; enemy steps are clear.
  - Unseen gunfire also shows as red marks on a ring around the crosshair
    (blue for your squad), and live grenades show a flashing "!".

## 2. Screen layout (landscape)

```
┌──────────────────────────────────────────────────────────┐
│ ➤ OBJECTIVE 31m                    HOSTILES 9  ROOK NOVA │
│                                         (FLASH)          │
│                    ─ ┼ ─           (FRAG)        (AIM)   │
│   ( MOVE )        full-screen 3D view                    │
│    stick                                  ( FIRE )       │
│                 [HORNET MX 24/120][BURST] (RELOAD)(CROUCH)│
└──────────────────────────────────────────────────────────┘
```

- **Left thumb:** move stick (floating, anywhere in the lower left).
- **Right thumb:** drag anywhere to look **left/right and up/down**. Hold FIRE
  and keep dragging to aim while shooting.
- **Pause** (top left) opens **Settings** (also on the title screen), with
  four tabs:
  - **Controls:** sensitivities, invert, aim tap/hold, crouch tap = duck & stay
    tap = crouch / hold = prone, left-handed, extra FIRE, move stick
    visibility, AIM button visibility (double-tap to aim), button size and
    opacity, drag-to-place button layout.
  - **View:** field of view, crosshair style and colour, damage numbers,
    score popups, graphics quality, frame rate.
  - **Audio:** effects, voices and footsteps volume; vibration.
  - **Game:** difficulty. Easy: enemies miss more, react slower, hit for 60%,
    and a headshot won't kill you. Hard: tighter aim, faster reactions, 125%
    damage.

**Stances:** standing, crouched and prone. Crouched: half speed, quieter,
steadier, lower. Prone: you lie flat (eye height 0.4 m), crawl at about a
quarter speed, make almost no noise, have the steadiest aim, are much harder
to spot and fully hidden behind desks, crates and hedges. Getting down or up
takes a moment, during which you can't move or fire.

## 3. Stealth

- **Guards don't know you're there at the start.** They patrol or stand watch.
  A guard who sees you slowly becomes suspicious, faster up close and slower
  when you're crouched, prone or far away. A chevron on the ring around the
  crosshair points at every guard who is noticing you. It turns from white to
  yellow to orange as they get closer to spotting you, and red when they can
  see you.
- **The alarm.** A guard who spots you shouts, and nearby guards come running.
  He then takes **3 seconds to radio the alarm in**. Kill him before he
  finishes and nobody else finds out. Once the alarm is up, every guard is on
  edge for the rest of the mission and the ones nearby go to where you were
  seen. The top bar shows **HIDDEN / SUSPICIOUS / SPOTTED / ALARM**.
- **Bodies.** A guard who sees a body (or sees someone die) comes over to look
  and radios it in. Kill guards where others won't walk past.
- **Silent takedown.** Get within arm's reach of a guard who hasn't spotted you,
  is facing away, or is stunned by a flashbang, and a **TAKEDOWN** button
  appears. It's instant and almost silent.
- **Suppressed pistol.** The VIPER-9 is suppressed and you start with it in
  your hands. Guards only hear it within about 4 m (less through walls).
  Every other gun is heard 13 to 20 m away.
- **Noise.** Running is loud, crouch-walking is quiet and crawling is near
  silent. Kicking a door open (sprinting into it) is heard 14 m away.
- **Your squad holds fire** while you're undetected: their rifles aren't
  suppressed. They copy your stance (crouch when you crouch) and don't run.
  They go weapons free when a guard is fighting any of you, when the alarm is
  up, or for 12 s after you fire an unsuppressed shot or throw a grenade.
- **Solo:** no squad, nobody else to give you away.

**Cover and mounting**
- **COVER** (appears next to a wall, pillar, the van, a desk, crate, hedge or
  window sill): put your back to it, like Splinter Cell. The camera moves out
  over your shoulder so you see yourself against the wall. If there's no room
  behind you, it moves off to the side along the cover.
  - The stick slides you along the wall, quietly, and stops you at its end.
    Pull away from the wall (or tap the button again) to leave cover.
  - Guards notice you half as fast while you're pressed against a wall.
  - Behind **low cover** you duck right down. A guard on the other side can't
    see you or shoot you unless he's close enough to look over it.
  - **AIM or FIRE peeks out** in first person with the weapon **mounted**:
    over low cover you stand up and rest on it; at the end of a wall you
    **lean out round the corner** (head and shoulders only, head tilted).
    Guards can only see and hit what's showing. Let go and you're back in
    cover; after firing you stay out for a moment.
- **Mounting without cover** (like Call of Duty): aim down sights with a desk,
  crate, hedge or sill right in front of you, or with a wall corner just to one
  side, and the weapon rests on it. At a corner you lean out past it.
- **Mounted:** recoil and bloom cut to about a third, spread nearly halved.
  The HUD shows **MOUNTED**.

## 4. Damage and score

Damage is **data**: every weapon has a damage profile, and every body part has a
multiplier. Adding a weapon means adding one entry in `core/Weapons.kt`; the
table below is generated from the code, and a test fails if it gets out of date.

**How a hit is worked out**

`damage = weapon base damage × range falloff × body-part multiplier`

- **Base damage:** per bullet, or per pellet for shotguns, at close range.
- **Range falloff:** full damage up to the weapon's "full damage to" distance,
  then dropping steadily to its lowest percentage at long range.
- **Body-part multipliers** (standard body, shared by every weapon unless a
  weapon overrides them):

  | Body part | Multiplier |
  |-----------|-----------|
  | Head      | **instant kill** within the weapon's headshot range, otherwise ×2.5 |
  | Body      | ×1.0 |
  | Arms      | ×0.6 |
  | Legs      | ×0.7 |

**Every weapon** (everyone has 100 health):

| Weapon | Class | Head | Body | Arms | Legs | Full damage to | Lowest (at) | Headshot kills within | Body shots to kill (close / far) |
|---|---|---|---|---|---|---|---|---|---|
| **VIPER-9** | pistol | kill (85 beyond) | 34 | 20 | 24 | 12 m | 75% (20 m) | 20 m | 3 / 4 |
| **HORNET MX** | smg | kill (53 beyond) | 21 | 13 | 15 | 8 m | 60% (17 m) | 17 m | 5 / 8 |
| **BREAKER-12** | shotgun | kill (38 ×8 beyond) | 15 ×8 | 9 ×8 | 11 ×8 | 3 m | 30% (11 m) | 6 m | 1 / 3 |
| **KESTREL AR** | rifle | kill (33 beyond) | 13 | 8 | 9 | 10 m | 70% (18 m) | 18 m | 8 / 11 |
| **MAUL-8** | shotgun | kill (28 ×7 beyond) | 11 ×7 | 7 ×7 | 8 ×7 | 3 m | 30% (9 m) | 5 m | 2 / 5 |

- Bullets travel in 3D along the crosshair, so you can shoot over low cover
  (desks, crates, the counter) or into it. Crouching behind cover makes shots
  go over your head.
- Recoil kicks your aim up a little; pull it back down.
- The same rules apply to you. Bots aim at the body with a tight vertical
  spread, so being headshot is rare, but it can happen.

**Score**

| Action | Points |
|--------|--------|
| Damage dealt to enemies | 1 per point of damage |
| Kill | +100 |
| Silent takedown | +100 bonus |
| Killing a guard who didn't know you were there (shot) | +50 bonus |
| Headshot kill | +50 bonus |
| Grenade kill | +25 bonus |
| Assist (a squadmate kills someone you hurt in the last 5 s) | +40 |
| Intel secured | +250 |
| Extracted | +500, plus 1 per second under 10 minutes |
| Ghost: extracted without the alarm ever being raised | +400 |

On screen you see the score in the top bar, popups like "+100 KILL", and damage
numbers floating from each hit (red for the head, white for the body, grey for
arms and legs). The results screen breaks down score, damage dealt and hits per
body part.

## 5. Dropped weapons and ammo

- Every soldier who dies **drops their weapon** with the rounds left in it (a
  magazine plus some spares). A small glint shows dropped weapons on the floor.
- **Ammo is limited.** Each weapon has a most you can carry (VIPER-9 72,
  HORNET MX 150, BREAKER-12 30, KESTREL AR 150 spare rounds).
- **Walking over a dropped weapon takes its ammo** for any of your weapons
  that use the same round, up to that limit, starting with the gun in your
  hands. If you're already full, nothing is taken and the HUD says
  **AMMO FULL**; the rest stays on the floor for later.
- Ammo types: **9mm** (VIPER-9, HORNET MX; shared), **5.56** (KESTREL AR),
  **12 gauge** (BREAKER-12, MAUL-8).
- Standing on a weapon you don't have shows a **TAKE** button to swap it for the
  one in your hands; yours is left on the floor.
- Bots never run out of ammo themselves, but what they drop is real and limited.
- Some hostile riflemen carry the HORNET MX, so 9mm turns up as well as 5.56.
- Bodies fall in four different ways (knocked back by the shot, sideways,
  dropping to the knees first, or twisting), in the direction of the shot.
  Explosions throw them further.

## 6. Weapons

There are 3 classes now. More named weapons can be added to each class later
in `core/Weapons.kt`.

| Class   | Name           | Notes                                    |
|---------|----------------|------------------------------------------|
| Pistol  | **VIPER-9**    | suppressed, accurate, 12 rounds (in your hands at the start) |
| SMG     | **HORNET MX**  | fast fire, 30 rounds                     |
| Shotgun | **BREAKER-12** | 8 pellets, deadly up close               |

**Fire modes depend on the weapon** (MODE button; each weapon remembers its mode):

| Weapon     | Full auto | Burst (3) | Single |
|------------|:---------:|:---------:|:------:|
| HORNET MX  | ✅        | ✅        | ✅     |
| VIPER-9    | –         | –         | ✅     |
| BREAKER-12 | –         | –         | ✅     |

Bots with the KESTREL AR pick a mode by range: single far away, bursts at
medium range, full auto up close.

**AIM** (aim down sights) zooms in, steadies your aim and slows you down.

Each weapon reloads at its own speed:

| Weapon     | Reload (rounds left) | Reload (empty)  |
|------------|----------------------|-----------------|
| VIPER-9    | 1.3 s                | 1.75 s          |
| HORNET MX  | 2.0 s                | 2.7 s           |
| BREAKER-12 | 0.5 s per shell, one at a time; fire to stop loading | |

**Grenades:** 2 **frag grenades** (they damage everyone within 5 m, you
included; crates and walls protect) and 2 **flashbangs**. Hostile riflemen
carry a frag each and will throw it at you if you hide behind cover. A flashing
"!" on the ring shows any live frag near you.

The bots use their own named weapons: the **KESTREL AR** rifle and the
**MAUL-8** shotgun.

## 7. Teams, characters and voices

- **Blue team vs red team.** The player is on blue for now; later, in
  multiplayer, players could choose blue or red. Each soldier's uniform,
  vest, headgear, backpack and skin tone is **randomly mixed**. The team
  shows as coloured **armbands**, plus HUD markers.
- **Voices:** 46 recorded voice lines (generated with Higgsfield): squad lines
  in a male and a female voice ("Contact!", "Roger that", "Reloading! Cover
  me!", "Tango down", "Frag out!", "Grenade!", "Man down!", "Room clear",
  "Nice shot", ...), and hostile lines in a male and a female voice ("There
  they are! Open fire!", "Intruders!", "Where did they go?", "I heard
  something", ...). Squad calls come over the radio; hostile voices are heard
  from where they stand, so they also give away positions.

## 8. Bots (no real players yet)

- **Squad** (unless you go solo): three AI teammates with random names and
  genders. They follow you in formation, copy your stance, cover your flanks,
  and hold fire until the shooting starts (see Stealth). Then they call out
  contacts and shoot hostiles they can see.
- **Hostiles:** 12 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and bodies, shout to nearby hostiles when they
    spot you, and radio the alarm in.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 9. Mission flow

1. On the title screen choose **DEPLOY WITH SQUAD** or **GO SOLO** (also in
   Settings → Game). Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows score, time, kills, accuracy, times spotted,
   whether the alarm went off, takedowns, and squad survivors.
   Stars: ★ mission complete, ★ alarm never raised, ★ never spotted.
   Your style is rated **GHOST** (never spotted), **SHADOW** (spotted, but no
   alarm) or **ASSAULT**.

## 10. Technology

- Kotlin with OpenGL ES 3.0. No game engine. Textures, models and sound effects
  are generated in code; only the voice lines are audio files
  (`assets/voice`). The APK is about 0.6 MB.
- `core/` holds the game logic (map, line of sight, A* pathfinding, AI,
  weapons, hearing) and is unit-tested on the JVM.
- `gfx/` is the 3D renderer. It talks to OpenGL through a small interface, so
  tests render real frames on a desktop GPU emulator (Mesa) and save PNGs.
- The game runs on the render thread; the HUD and controls are a normal
  Android view drawn on top from a per-frame snapshot.
- GitHub Actions runs the tests, builds the signed APK, uploads it as a build
  artifact, and renders screenshots of real 3D frames for review.

## 11. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class.
- The campaign below, whose maps become the multiplayer maps.

## 12. Campaign (draft for discussion)

A single-player campaign of six missions, one location each, played in order.
Each map is built so it can later be reused for multiplayer (several entry
points, loops instead of dead ends, two team spawn areas).

**Story:** the intel from the Kestrel Embassy names *Ash Meridian*, a private
network selling stolen weapons guidance systems. Each mission follows the trail
one step further.

| # | Operation | Location | Main objective | New idea it brings |
|---|-----------|----------|----------------|--------------------|
| 1 | Glass Ledger | Kestrel Embassy (day) | Steal the intel, extract | (done) the basics: stealth, alarm, takedowns |
| 2 | Night Tide | Harbour container yard (night) | Plant a tracker on a shipment, get out unseen | Darkness: shadows hide you, lights and flashlights don't; shoot out lights |
| 3 | Cold Archive | Mountain relay station (snow) | Copy a server, which takes 60 s while you hold the room | Hacking/holding a spot; footprints in snow; cameras |
| 4 | Velvet Room | Hotel gala, kitchens and rooftop | Find and photograph the buyer, then take him quietly | Civilians who panic and report you; carry and hide bodies |
| 5 | Undertow | Offshore platform in a storm | Rescue a captured agent and escort them to the boat | Escort; several floors; rain covers footsteps |
| 6 | Last Line | Ash Meridian's mountain estate | Capture the leader alive | Everything together; the leader runs if the alarm goes off |

**Across the campaign:**
- **Loadout screen** before each mission: pick a primary, a sidearm and
  gadgets (frags, flashbangs, and new ones such as a noise maker to distract
  guards). New weapons unlock with stars.
- **Squad or solo** on every mission, as now.
- **Each mission's score and stars are saved**; replay any finished mission.
- **Optional objectives** per mission (e.g. "no kills", "never spotted", find
  a hidden document) for extra stars.
- Short briefing text and voice lines before each mission.

**Order of work (suggested):** campaign menu + save, loadout screen, then one
new mission at a time (each with its new idea), then multiplayer on those
maps.
