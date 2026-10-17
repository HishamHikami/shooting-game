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
  - Each floor type sounds different: wood, carpet, concrete, marble, grass.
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

## 3. Hits and damage

Bullets travel in 3D from your eyes along the crosshair, so where you aim
matters:

| Hit      | Damage                    |
|----------|---------------------------|
| **Head** | **one shot kills**        |
| Body     | full weapon damage        |
| Arms     | 60%                       |
| Legs     | 70%                       |

- You can shoot over low cover (desks, crates, the counter) or into it; crouch
  behind it and shots go over your head.
- Shots that hit the floor or ceiling kick up sparks and dust there.
- Recoil kicks your aim up a little; pull it back down.
- Headshots show **HEADSHOT** with a red hit marker and a distinct sound, and
  are counted on the results screen.
- The same rules apply to you. Bots aim at the body with a tight vertical
  spread, so being headshot is rare, but it can happen.

## 4. Weapons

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

## 5. Teams, characters and voices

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

## 6. Bots (no real players yet)

- **Squad:** three AI teammates with random names and genders. They follow you in formation,
  cover your flanks, call out contacts and shoot hostiles they can see.
- **Hostiles:** 14 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and call nearby hostiles when they spot you.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 7. Mission flow

1. Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows time, kills, accuracy, how often you were spotted,
   and squad survivors, with up to 3 stars.

## 8. Technology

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

## 9. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class, more locations, and settings
  (sensitivity, left-handed layout).
