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
- **Natural field of view:**
  - About **45° each side** of where you look is sharp and clear.
  - From 45° to about **80°** the picture becomes **blurred** and darker, like
    peripheral vision.
  - Beyond that, and anything behind a wall, is dark.
  - The view cone turns with your aim.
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
│        [FLASH 2]        │  aim stick: auto-fires when the laser is on
│                         │  an enemy; push past the ring or tap = fire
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

The bots use their own named weapons: the **KESTREL AR** rifle and the
**MAUL-8** shotgun.

## 4. Bots (no real players yet)

- **Squad:** two AI teammates, ROOK and VEGA. They follow you in formation,
  cover your flanks, call out contacts and shoot hostiles they can see.
- **Hostiles:** 12 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and call nearby hostiles when they spot you.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 5. Mission flow

1. Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows time, kills, accuracy, how often you were spotted,
   and squad survivors, with up to 3 stars.

## 6. Technology

- Kotlin with the plain Android `Canvas`. No game engine and no image or sound
  files: everything is drawn and synthesised in code. The APK is under 100 KB.
- `core/` holds the pure game logic: map, line of sight, A* pathfinding, AI,
  weapons. It's unit-tested on the JVM.
- The blurred periphery uses `RenderEffect` on Android 12+. Older phones get
  the darker fade without blur.
- GitHub Actions runs the tests, builds the signed APK, uploads it as a build
  artifact, and renders screenshots of real frames for review.

## 7. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class, more locations, and settings
  (sensitivity, left-handed layout).
