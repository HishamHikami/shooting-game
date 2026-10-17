# Game Plan — working title: **BREACH LINE**

A small 2D top-down tactical shooter for Android, played in **portrait**,
built automatically into an APK by GitHub Actions.

---

## 1. The core idea (what makes it different)

Most mobile shooters are either full 3D (CoD Mobile, PUBG) or arcade
twin-stick shooters where you see the whole map. Breach Line sits in between:

**You only see what your soldier can actually see.**

- The map is a building or compound seen from directly above.
- Walls block your vision. Everything outside your line of sight is dark,
  so a closed room stays dark until you open the door and look in.
  (This is the "Among Us" feel you described, but based on real line of sight
  instead of whole rooms.)
- **Sound reveals what you can't see.** When an enemy fires, runs or opens a
  door out of your sight, a short ripple flashes through the walls at that
  spot. You know roughly where they are, but not exactly. Your own gunfire
  makes the same ripples, so enemies hear you too.
- **The map is tall, not wide.** Each mission is a vertical push: you start at
  the bottom (the street) and fight upward (lobby, rooms, offices, roof).
  Portrait mode suits this because the screen shows more of the map ahead of
  you than to the sides.

Combining these gives a game that is short and tense: dark rooms, a door you
have to breach, a gunshot echoing two rooms away. None of the popular mobile
shooters play like this.

### Why it should feel natural
- The camera leans ahead slightly in the direction you're aiming, so you see
  more of what's in front of you.
- Small bits of polish: muzzle flash that lights the room for a moment, shell
  casings, slight screen shake, blood decals, recoil kick, footstep ripples.
- Enemies behave like people, not bullets on rails: they patrol, hear noise and
  investigate it, take cover behind furniture, and call to each other (shown as
  a sound ripple).
- No HUD clutter. Ammo sits next to the fire button and health shows as a red
  tint around the screen edges.

---

## 2. Screen layout (portrait)

```
┌─────────────────────────┐
│  ▮▮▮ 24/90   Obj: ↑ 3F  │  ← thin status strip
│                         │
│                         │
│     GAME VIEW           │  ← top ~65% of the screen
│     (top-down, fog)     │     player sits ~60% down the view
│           ▲             │     so there's more space ahead
│          (●)            │
│                         │
├─────────────────────────┤
│  [R]               [G]  │  ← reload / grenade (small)
│                         │
│   ( MOVE )     ( AIM )  │  ← two thumb sticks
│     stick       stick   │     aim stick = aim + fire when pushed out
│                  [◉]    │  ← optional separate fire button
└─────────────────────────┘
```

- **Left thumb, move stick:** a floating joystick that appears where you touch
  anywhere in the bottom-left area.
- **Right thumb, aim stick:** drag to aim (a laser line shows in the game view).
  Pushing it to the edge fires, so aiming and shooting stay on one thumb.
- **Small buttons** near the thumbs: Reload, Grenade or flashbang, and
  Sprint/Crouch. Crouching is quiet: it makes smaller sound ripples.
- **Doors:** walk into one to open it slowly and quietly, or sprint into it to
  kick it open, which is loud.

All touch areas sit in the bottom ~35% of the screen.

---

## 3. Game loop

1. **Mission briefing** (one screen): building name, goal, a rough map.
2. **Push up the building:** clear the rooms floor by floor.
3. **Objective:** one per mission, picked at random: rescue the hostage, grab
   the intel, plant the charge, or eliminate the target.
4. **Extract** at the roof or go back down to the street.
5. **Score:** time, accuracy, and stealth (how few enemies heard you). Earn
   stars and unlock the next building.

Each mission lasts 3–6 minutes. Buildings are generated at random from a set
of hand-made room pieces, so no two runs are the same.

### Content for v1 (kept small)
- 3 weapons: pistol, SMG, shotgun (swap by tapping the ammo counter)
- 2 enemy types: rifleman and shotgunner (rushes you when you're close)
- 1 grenade type (flashbang: blinds enemies and shows them for 2 s)
- 5 buildings, with difficulty going up
- Sound effects generated in code (no audio files needed)

---

## 4. Art style without heavy assets

- Everything is drawn in code: flat-shaded shapes with soft drop shadows. Think
  of the look of the "Door Kickers" or "Hotline Miami" blueprints, but cleaner.
- Soldiers are a circle for the body, a rounded rectangle for the gun, and
  small shoulder shapes that sway when they walk.
- Floors are tiled textures generated in code (wood, concrete, carpet), with
  a little noise so they don't look flat.
- **Lighting is what makes it look good:** you see through a vision cone, the
  muzzle flash lights the room, and the fog of war is dark blue-grey instead
  of pure black.
- Most likely result: APK size under 5 MB.

---

## 5. Technology

| Option | Pros | Cons |
|---|---|---|
| **Kotlin + Android Canvas/SurfaceView (custom mini-engine)** ✅ | Tiny APK, no third-party engine, simple and reliable Gradle build on GitHub Actions, full control over touch and feel | We write the game loop, collisions and rendering ourselves (all are manageable at this size) |
| Godot 4 | Built-in 2D lights and shadows | Exporting from CI needs templates and a keystore setup, larger APK, the project is mostly edited in the visual editor |
| LibGDX | Mature Java game framework | Extra dependency, more boilerplate for a small game |
| Flutter + Flame | Nice tooling | Larger APK, touch input is less low-level |

**Recommendation: Kotlin + SurfaceView.** The game logic (vision raycasting,
AI, collisions, building generator) is plain Kotlin, so it can be unit-tested
on the CI machine without a phone.

### Code layout
```
app/src/main/java/.../breachline/
  MainActivity.kt        – full-screen, locked to portrait
  GameView.kt            – SurfaceView + the fixed-timestep game loop
  input/TouchControls.kt – floating sticks and buttons
  world/Level.kt         – walls, doors, rooms
  world/LevelGen.kt      – stacks room pieces into a tall building
  world/Visibility.kt    – line-of-sight polygon (raycasting to wall corners)
  entity/Player.kt, Enemy.kt, Bullet.kt
  ai/EnemyBrain.kt       – patrol → hear → investigate → engage → take cover
  fx/Particles.kt, SoundRipples.kt, Audio.kt (generated sounds)
  render/Renderer.kt     – floors, shadows, fog, lighting
  ui/Hud.kt, Menus.kt
```

### GitHub Actions → APK
`.github/workflows/android.yml`:
- Runs on every push to the branch and can also be started by hand.
- Sets up JDK 17 and runs `./gradlew assembleRelease` (signed with a debug key
  so it installs straight away, no secrets needed).
- Runs the unit tests.
- Uploads `breachline.apk` as a downloadable build file on the workflow run.
- Optional: attaches the APK to a GitHub Release when a version tag is pushed.

---

## 6. Build order (milestones)

1. **Skeleton + CI.** Empty game screen in portrait, loop running, APK built
   by Actions.
2. **Movement + controls.** Two sticks, the player moves and aims, walls block
   movement.
3. **Vision + fog.** Line-of-sight polygon, dark rooms, doors.
4. **Shooting.** Bullets, muzzle flash, recoil, reloading, hit effects.
5. **Enemies + AI.** Patrolling, hearing, chasing, shooting back.
6. **Sound ripples and generated audio.**
7. **Building generator, objectives, extraction.**
8. **Menus, scoring, 5 buildings, polish.**

Every milestone produces an APK you can install and try.
