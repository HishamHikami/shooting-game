# Breach Line

A portrait, top-down 2D tactical shooter for Android. You only see what your
soldier sees, so enemies in rooms you haven't looked into stay hidden. See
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

- **Left thumb:** move. Push the stick all the way to sprint. Sprinting into
  a door kicks it open, which is loud.
- **Right thumb:** aim. Push past the dashed ring to fire.
- **CROUCH:** move slowly and quietly, with tighter aim.
- **RELOAD**, **FLASH** (flashbang), **FRAG** (grenade), and tap the weapon name to switch weapons.

## Build locally

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk

SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
# rendered frames: build/screenshots/*.png
```
