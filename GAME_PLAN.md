# Game Plan: **BREACH LINE**

A small 2D top-down tactical shooter for Android. It is played in **portrait**
and built into an APK by GitHub Actions.

Status: **v0.1, playable.** Every push builds an APK (see README).

---

## 1. Core idea

**You only see what your soldier can actually see.**

- One location, seen from above: the **Kestrel Embassy**. You start at the van
  on the street, cross the garden, then fight up through the lobby, the
  offices and the corridors to the top floor.
- **Natural field of view (no dark sides):**
  - About **60° each side** of where you look, and close to you, is sharp.
  - Further to the side, and further away, things get **more and more
    blurred**, like real peripheral vision. Blur increases with distance.
  - Enemies in your line of sight are always faintly visible as blurry
    shapes, even at the edge of your view. Behind you is only lightly dimmed.
  - Only what's **behind walls** is dark. The vision turns with your aim.
  - Blur needs Android 12+; older phones see the same thing without blur.
- **Rooms you haven't looked into are black.** Rooms you have seen stay faintly
  visible, like a memory of the layout, but you can't see enemies in them.
- **Sound shows what you can't see.** An unseen gunshot, kicked door or
  footstep makes a ring at that spot, drawn over the darkness. Red rings are
  hostiles; blue rings are your squad.
- **Muzzle flash lights up the room** around you for a moment.

## 2. Screen layout (portrait)

```
┌─────────────────────────┐
│ ◆ OBJECTIVE   HOSTILES 9│  status strip
│                         │
│      GAME VIEW (~66%)   │  camera looks ahead in the
│        ╲  sharp  ╱      │  direction you face
│    blur ╲  45°  ╱ blur  │
│          ╲ (●) ╱        │
├─────────────────────────┤
│ [CROUCH] [HORNET MX 24/120] [RELOAD]
│                         │
│  ( MOVE )      ( AIM )  │  floating thumb sticks
│        [FLASH 2]        │  aim stick: push past the ring = fire
└─────────────────────────┘
```

## 3. Weapons

There are 3 classes now. More named weapons can be added to each class later
in `core/Weapons.kt`.

| Class   | Name           | Notes                                    |
|---------|----------------|------------------------------------------|
| Pistol  | **VIPER-9**    | accurate, 12 rounds                      |
| SMG     | **HORNET MX**  | fast fire, 30 rounds (you start with it) |
| Shotgun | **BREAKER-12** | 8 pellets, deadly up close               |

Each weapon reloads at its own speed:

| Weapon     | Reload (rounds left) | Reload (empty)  |
|------------|----------------------|-----------------|
| VIPER-9    | 1.3 s                | 1.75 s          |
| HORNET MX  | 2.0 s                | 2.7 s           |
| BREAKER-12 | 0.5 s per shell, one at a time; fire to stop loading | |

**Grenades:** 2 **frag grenades** (they damage everyone within 5 m, you
included; crates and walls protect) and 2 **flashbangs**. Hostile riflemen
carry a frag each and will throw it at you if you hide behind cover. A red
warning circle shows any live frag near you.

The bots use their own named weapons: the **KESTREL AR** rifle and the
**MAUL-8** shotgun.

## 4. Teams, characters and voices

- **Blue team vs red team.** The player is on blue for now; later, in
  multiplayer, players could choose blue or red. Each soldier's uniform,
  vest, headgear, backpack and skin tone is **randomly mixed**. The team
  shows only as a coloured **armband** and a ring under the feet.
- **Voices:** 46 recorded voice lines (generated with Higgsfield): squad lines
  in a male and a female voice ("Contact!", "Roger that", "Reloading! Cover
  me!", "Tango down", "Frag out!", "Grenade!", "Man down!", "Room clear",
  "Nice shot", ...), and hostile lines in a male and a female voice ("There
  they are! Open fire!", "Intruders!", "Where did they go?", "I heard
  something", ...). Squad calls come over the radio; hostile voices are heard
  from where they stand, so they also give away positions.

## 5. Bots (no real players yet)

- **Squad:** three AI teammates with random names and genders. They follow you in formation,
  cover your flanks, call out contacts and shoot hostiles they can see.
- **Hostiles:** 12 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and call nearby hostiles when they spot you.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 6. Mission flow

1. Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows time, kills, accuracy, how often you were spotted,
   and squad survivors, with up to 3 stars.

## 7. Technology

- Kotlin with the plain Android `Canvas`. No game engine. Graphics and sound
  effects are drawn and synthesised in code; only the voice lines are audio
  files (`assets/voice`). The APK is about 0.6 MB.
- `core/` holds the pure game logic: map, line of sight, A* pathfinding, AI,
  weapons. It's unit-tested on the JVM.
- The blurred periphery uses `RenderEffect` on Android 12+. Older phones get
  the darker fade without blur.
- GitHub Actions runs the tests, builds the signed APK, uploads it as a build
  artifact, and renders screenshots of real frames for review.

## 8. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class, more locations, and settings
  (sensitivity, left-handed layout).
