# Breach Line

A landscape, first-person tactical shooter for Android. Fight through an
embassy with your bot squad, take the intel, get out. Wear headphones:
footsteps and gunfire tell you where the enemy is. See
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

## Controls

- **Left thumb:** move stick (relative to where you look). Push it all the
  way forward to sprint; sprinting into a door kicks it open, which is loud.
- **Right thumb:** drag anywhere on the right side to look around, left/right
  and up/down. Hold **FIRE** and keep dragging to aim while shooting.
- **Headshots kill in one shot**; body shots do full damage, arms and legs less.
- **AIM:** aim down sights (zoom, steadier, slower).
- **MODE:** switch fire mode (full auto / 3-round burst / single) on weapons
  that have them.
- **CROUCH**, **RELOAD**, **FRAG**, **FLASH**, and tap the weapon name to switch
  weapons.
- **Ammo:** walk over dropped weapons to pick up ammo (up to your carry limit).
  Standing on a weapon you don't have shows **TAKE** to swap for it.

## Build locally

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk

# Render real 3D frames (needs a display; Linux: apt install xvfb libgles2 libegl1)
SCREENSHOTS=1 xvfb-run -a ./gradlew :app:testDebugUnitTest --tests '*Render3DTest*'
SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
# frames: build/screenshots/*.png
```
