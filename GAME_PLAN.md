# Game Plan: **BREACH LINE**

A small **first-person** tactical shooter for Android, played in **landscape**
and built into an APK by GitHub Actions.

Status: **v0.3: landscape first person with full 3D aiming.** Every push builds an APK (see README).

---

## 1. Core idea

- One location: the **Kestrel Embassy**. You start at the van on the street,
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

## 3. Damage and score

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
| Headshot kill | +50 bonus |
| Grenade kill | +25 bonus |
| Assist (a squadmate kills someone you hurt in the last 5 s) | +40 |
| Intel secured | +250 |
| Extracted | +500, plus 1 per second under 10 minutes |

On screen you see the score in the top bar, popups like "+100 KILL", and damage
numbers floating from each hit (red for the head, white for the body, grey for
arms and legs). The results screen breaks down score, damage dealt and hits per
body part.

## 4. Dropped weapons and ammo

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

## 5. Weapons

There are 3 classes now. More named weapons can be added to each class later
in `core/Weapons.kt`.

| Class   | Name           | Notes                                    |
|---------|----------------|------------------------------------------|
| Pistol  | **VIPER-9**    | accurate, 12 rounds                      |
| SMG     | **HORNET MX**  | fast fire, 30 rounds (you start with it) |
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

## 6. Teams, characters and voices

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

## 7. Bots (no real players yet)

- **Squad:** three AI teammates with random names and genders. They follow you in formation,
  cover your flanks, call out contacts and shoot hostiles they can see.
- **Hostiles:** 14 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and call nearby hostiles when they spot you.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 8. Mission flow

1. Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows time, kills, accuracy, how often you were spotted,
   and squad survivors, with up to 3 stars.

## 9. Technology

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

## 10. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class, more locations, and settings
  (sensitivity, left-handed layout).
