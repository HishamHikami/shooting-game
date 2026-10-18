# Breach Line

A landscape, top-down stealth shooter for Android: a campaign of missions,
each a place held by hostiles where you take the intel and get out, with a bot
squad or solo.
Sneak through unseen with a suppressed pistol and silent takedowns, or go in
loud. Wear headphones: footsteps and gunfire tell you where the enemy is. See
[GAME_PLAN.md](GAME_PLAN.md) for the full design.

## Get the APK

1. Open the repository's **Actions** tab and click the latest **Build APK** run.
2. Under **Artifacts**, download **BreachLine-apk**. It's a zip file that
   contains the `.apk`.
3. Copy the APK to your phone and open it. You may need to allow "Install
   unknown apps" for your file manager or browser.

Every build is signed with the same development key in `keystore/`, so a new
build installs over the old one. This key is for testing only, not for
publishing on the Play Store.

To get a GitHub Release with the APK attached, push a tag such as `v0.1.0`.

## The view

You see the game **from above**: the map, soldiers drawn from the top, and
your vision. What's in your line of sight is clear in the middle of your view
and blurrier towards the sides and in the distance. Nothing goes black: what
walls hide from you is blurred and only slightly dimmed (a little more where
you haven't been yet). Hostiles show up when
you can see them. Sounds you can't see appear as rings.

- The map stays **north up**: the move stick moves you across the screen, and
  dragging on the right side turns you. In Settings → View you can make the
  map **turn with you** instead (you always face up the screen and the stick is
  relative to you).
- **Twin-stick aiming** (Settings → Controls → AIMING: AIM STICK): touch
  anywhere on the right side and a second stick appears; point it to face that
  way, push it to the edge to fire. The FIRE button still works, and the map
  stays north up while the aim stick is on.
- The crosshair sits a little ahead of you. Aiming height is automatic: at the
  chest of whoever you point at, or the head while aiming down sights (AIM),
  which also shows a laser and looks further ahead (much further through a
  sniper scope).

## Campaign

Pick the mission on the title screen with the ‹ › arrows; each one shows its
briefing. Winning one takes you on to the next (finished ones are marked ✓, and
you can replay any of them).

1. **Dust Gate:** a walled desert compound: gatehouse, barracks, headquarters,
   warehouse, motor pool and comms shed, with 19 guards on posts and patrol
   routes. Get in by the open main gate or the collapsed stretch of the west
   wall, **download the ledger** from the commander's laptop in the HQ (stand
   at it for 4 seconds; you can step away and come back), and leave by the
   back gate to the landing zone. **Optional:** cut the radio in the comms
   shed (2.5 s) and no guard can call the alarm in.
2. **Glass Ledger:** the Kestrel Embassy: take the intel from the top floor
   and get back to the van.

## Stealth

- Guards slowly notice you if they see you; a chevron around the crosshair
  points at each one, going white → yellow → orange, and red when they see you.
- A guard who spots you takes 3 seconds to **radio the alarm**. Kill him first
  and nobody else knows. The top bar shows HIDDEN / SUSPICIOUS / SPOTTED / ALARM.
- Guards who find a body come to look and radio it in.
- When something gives you away, only the **three nearest guards** come to
  look, each to a different spot and not all at once; the rest hold their
  posts and watch that way. A guard who loses you heads for his own side of
  where you were last seen.
- **In a fight guards don't just charge.** Most move to cover (behind a
  crate, vehicle, hedge or the corner of a wall, each to his own spot), duck,
  reload and pop up to fire short bursts; after a few rounds the keener ones
  push up to cover closer to you, the careful ones hold. Hit in the open, they
  dive for cover; badly hurt, they **fall back** to cover further away,
  calling for help. They throw **flashbangs** and **frags** at you when you
  hide or slip out of sight, and some go in right after a flash. Shotgunners
  still rush, often behind a flashbang.
- **TAKEDOWN** appears when you're right behind (or next to an unaware or
  stunned) guard: an instant, near-silent kill.
- Suppressed guns are heard only about 4–6 m away (the default loadout has a
  suppressed SMG and pistol).
- **COVER** (appears next to a wall or low cover): back to the wall,
  third-person view over your shoulder. Slide along it with the stick, pull
  away to leave. **AIM / FIRE** peeks out: you rise over low cover or lean
  round the corner at the end of a wall, with the weapon mounted.
- **Mounting:** aiming down sights at a desk, crate, sill or wall corner rests
  the weapon on it (much less recoil; the HUD shows MOUNTED).
- With a squad, your teammates hold fire until you're spotted, the alarm goes
  off, or you fire a loud shot. Choose **GO SOLO** on the title screen to play
  alone.

## Controls

- **Left thumb:** move stick (relative to where you look). Push it all the
  way forward to sprint; sprinting into a door kicks it open, which is loud.
- **Right thumb:** drag anywhere on the right side to look around, left/right
  and up/down. Hold **FIRE** and keep dragging to aim while shooting.
- **Headshots kill in one shot**; body shots do full damage, arms and legs less.
- **AIM:** aim down sights (zoom, steadier, slower).
- **MODE:** switch fire mode (full auto / 3-round burst / single) on weapons
  that have them.
- **CROUCH**, **RELOAD**, the two **tactical** buttons (they show what's in
  each slot), and tap the weapon name to switch between primary and secondary.
- **Ammo:** walk over dropped weapons to pick up ammo (up to your carry limit).
  Standing on a weapon you don't have shows **TAKE** to swap for it.

## Loadout

Tap **LOADOUT** on the title screen. Pick:
- **Primary:** assault rifle (KESTREL AR, TALON-7), SMG (HORNET MX, WASP-45),
  LMG (ANVIL-60), sniper rifle (HALCYON .338) or shotgun (BREAKER-12, MAUL-8).
- **Secondary:** VIPER-9 pistol or FANG knife (silent kills from behind).
- **Attachments**, one per slot, depending on the gun: optic (red dot, 2.5×,
  8× scope), muzzle (suppressor, compensator, choke), magazine (extended,
  fast), underbarrel (vertical grip, laser, bipod). The stat bars show what
  each one changes.
- **Two tactical slots:** frag, flashbang, smoke or decoy (2 each).

Tap a slot, then a weapon's picture: it shows large with its stats and two
buttons. **EQUIP** puts it in the slot; **CUSTOMIZE** opens that weapon's own
page, where you pick each attachment slot and see the part fitted on the
picture of the gun as the stat bars change. Every weapon remembers its own
attachments, equipped or not.

It's saved and used for every mission. See [GAME_PLAN.md](GAME_PLAN.md) for
every weapon's numbers.

## Settings

Open **SETTINGS** from the title screen, or tap the **pause** button (top left)
during a mission; the game is paused while it's open. Settings are saved on the
phone. Walking speed never changes with any setting.

- **Controls:**
  - look, aim-down-sights and up/down sensitivity; invert up/down
  - **AIM button:** tap to toggle, or hold to aim
  - **CROUCH button:** *tap = crouch (tap again to stand), hold = go prone*
    (hold again to get up; a tap from prone comes up to a crouch). Or set it to
    tap-to-toggle crouch only, or hold-to-crouch.
  - **left-handed layout**
  - **extra FIRE button** on the other side
  - move stick shown, shown only while touching, or hidden (still works)
  - AIM button shown or hidden (double-tap the look side to aim)
  - button size and opacity
  - **Edit button layout:** drag every button and the move stick where you want them
- **View:** map zoom, map north-up or turning with you, crosshair style (cross,
  dot, circle, cross + dot) and colour, damage numbers on/off, score popups
  on/off, graphics quality (low turns off the vision blur), frame rate
  (30 / 60 / max).
- **Audio:** effects, voices and footsteps volume; vibration off/light/strong
  (buzz on firing and when hit).
- **Game:** difficulty (easy/normal/hard) and squad or solo, applied from the
  next mission.

## Build locally

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk

# Render frames of the game (top-down view, then the HUD on top)
SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*TopDownTest*'
SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
# frames: build/screenshots/*.png
```
