# Siegeline on Google Play

## The file

**Siegeline-v74.aab**

| | |
|---|---|
| Package | `com.hishamhikami.siegeline` (permanent once uploaded) |
| Version code / name | 74 / 0.1.74 |
| Android | 8.0 (API 26) and up, targets Android 16 (API 36) |
| Signed with | your upload key (`upload.jks`, owner "Breach Line"; SHA-256 starts `F3:C3:A8:CD`) |
| Permissions | none (no internet, no storage, no location) |
| Missions | unlock by score, as in the finished game |

`Siegeline-v74-try.apk` is the same build, for trying on your phone first. It installs as a
new app next to the older "Breach Line" test builds (different package), so uninstall those
first if you like. Its signature differs from the Play version, so after you install from
Play later, uninstall this one first.

## 1. Create the app

Play Console → **Create app**.

- **App name:** Siegeline
- **Default language:** English (United States), or your own
- **App or game:** Game
- **Free or paid:** Free (this can't be changed to paid later; paid can become free)
- Tick the two declarations → **Create app**

## 2. Set up the app (Dashboard → "Set up your app")

Play lists these tasks on the dashboard. Answers for Siegeline:

| Task | Answer |
|---|---|
| **Privacy policy** | A public URL with the text below (see "Privacy policy page") |
| **App access** | All functionality is available without special access |
| **Ads** | No, my app does not contain ads |
| **Content rating** | Category **Game**. Violence: **Yes**, realistic, against humans, with blood (wounds and bleeding are shown). No sexual content, no swearing, no drugs, no gambling, no user interaction or sharing, no location, no purchases. Expect **PEGI 16 / ESRB Teen–Mature** |
| **Target audience** | **16–17** and **18 and over** only. The app isn't designed for children |
| **News app** | No |
| **Data safety** | "Does your app collect or share any of the required user data types?" **No**. Everything (settings, progress) stays on the phone. Encryption in transit: not applicable (nothing is sent). Account deletion: no accounts |
| **Government app** | No |
| **Financial features** | None |
| **Health** | None |

### Privacy policy page

The repository is private, so it can't host the page. The quickest free option is a public
**GitHub Gist** (gist.github.com → paste → "Create public gist") or a **Google Sites** page.
Then paste its link into Play. Text:

> **Siegeline: privacy policy**
>
> Siegeline does not collect, store, transmit or share any personal data. The game has no
> accounts, no ads, no analytics and no internet access. Your settings and mission progress
> are saved only on your device and are removed when you uninstall the game.
>
> Contact: (your email)

## 3. Store listing (Grow users → Store presence → Main store listing)

- **App name:** Siegeline
- **Short description** (80 max):
  `Top-down tactical squad shooter. Plan the breach, lead your team, get out alive.`
- **Full description:**

```
Siegeline is a top-down tactical shooter where every mission is a puzzle with more than one answer.

Lead a four-soldier squad through hand-built operations: a desert compound, a rain-soaked harbour at night, a mountain pass in a blizzard, and a secret facility buried four floors deep. Read the briefing, choose your way in, and decide how loud you want to be.

• Plan your approach: breach a wall, crawl through the storm drain, cut the power, or walk in disguised.
• Command your squad: mark targets for silent takedowns, call them to your side, or hold them back.
• A world that reacts: fire spreads, fuel burns, glass shatters, live water shocks and explosions bring walls down.
• Stealth or storm: suppressed weapons, darkness, cameras and radios. Kill the radio before they call for help.
• Build your loadout: assault rifles, SMGs, LMGs, sniper rifles and shotguns, with scopes, suppressors, lasers and bipods.
• Missions branch: how you finish one decides which side missions open next.
• Earn your way up: your mission scores unlock the next operations.

No ads. No accounts. Plays fully offline.
```

- **App icon:** `store/icon-512.png`
- **Feature graphic:** `store/feature-1024x500.png`
- **Phone screenshots:** all 8 of `store/phone-*.png` (in that order)
- **Category:** Game → **Action**
- **Tags:** Action, Shooter, Tactical, Strategy
- **Contact email:** your email (shown publicly)

## 4. First release: closed testing

New personal developer accounts must run a **closed test with at least 12 testers who stay
opted in for 14 days in a row** before Play unlocks Production.

1. **Test and release → Testing → Closed testing** → open the default track (often "Alpha")
   → **Create new release**.
2. **Play App Signing:** when asked, keep **"Let Google manage and protect your app signing
   key"**. Your upload key only proves that uploads come from you.
3. **App bundles → Upload** → `Siegeline-v74.aab`.
4. **Release name:** `0.1.74`. **Release notes:**
   ```
   <en-US>
   First test build: four campaign missions and two side missions. Missions unlock as you score.
   </en-US>
   ```
5. **Next** → fix anything flagged in red (warnings in yellow can stay) → **Save**.
6. **Countries / regions** tab of the track: add the countries your testers are in (or all).
7. **Testers** tab: **Create email list**, add at least 12 Gmail addresses → save.
   Copy the **"Join on the web"** link and send it to them.
8. **Publishing overview** → **Send changes for review**. The first review usually takes
   a few days.

Testers open the link, tap **Become a tester**, then install from the Play Store.

## 5. After 14 days: production

Dashboard → **Apply for production**. Answer the questions about your test, which come from
Play's form. Once approved: **Production → Create new release**, promote the tested build
(or upload a newer one), choose countries, **Send for review**.

## Every later update

- Each upload needs a **higher version code**. Ask for a new .aab and it comes with the next
  number.
- Always sign with the same upload key. Keep `upload.jks` and its passwords backed up somewhere
  safe. If they're lost: Play Console → **Test and release → App integrity → Request upload
  key reset**.
