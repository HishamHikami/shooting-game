# Siegeline on the iPhone: App Store guide

The iPhone app is the same game as on Android. You set things up once in Apple's websites
(about 20 minutes). After that, GitHub builds the app on a Mac, signs it and uploads it to
**TestFlight**, Apple's version of a closed test. You don't need a Mac.

- **Bundle ID:** `com.hishamhikami.siegeline` (the same as Android; copy-paste it, don't type it)
- **Device:** iPhone only, landscape
- **Minimum:** iOS 15
- **Privacy policy:** https://hishamhikami.github.io/siegeline-privacy-policy/
- **Built with:** Xcode 27.1 or later, on GitHub's `xcode-27` machines (see iPhone Duo below)

## iPhone Duo (the foldable)

- **Full screen on both displays.** Built with Xcode 27.1 the game fills the outer and the inner
  display; built with Xcode 26 it would sit in an ordinary iPhone-sized box in the middle.
- **Opened or closed mid-mission:** the mission waits (GAME PAUSED) with every finger let go, until a tap.
- **Half open:** the app reads where the fold is (iOS 27.1) and keeps the weapon card, its buttons and
  the tip and pause cards off it.
- **Shorter and squarer screens:** the bottom row fits between the thumbs, or moves above them when the
  phone's held upright (the inner display doesn't keep to landscape), and the view shows as far to the
  sides as on an ordinary phone.
- The build check takes its screenshots on the iPhone Duo simulator when there is one.

## Part 1: Accept Apple's agreements

1. Sign in at **developer.apple.com/account**. If there's a banner asking you to accept the
   **Apple Developer Program License Agreement**, review and accept it.
2. Sign in at **appstoreconnect.apple.com** → **Business** (or **Agreements, Tax, and
   Banking**). If anything says "Action needed", accept it.
   - For a **free** app, the Free Apps agreement is enough, so you don't need bank or tax
     details.
   - Only if you'll ever charge for the app, also fill in the **Paid Apps** agreement, bank
     and tax forms.

## Part 2: Register the app's ID

1. **developer.apple.com/account** → **Certificates, Identifiers & Profiles** →
   **Identifiers** → the blue **+**.
2. Choose **App IDs** → **Continue** → **App** → **Continue**.
3. **Description:** `Siegeline`
4. **Bundle ID:** choose **Explicit** and paste `com.hishamhikami.siegeline`
5. **Capabilities:** leave everything unticked → **Continue** → **Register**.

## Part 3: Create the app in App Store Connect

1. **appstoreconnect.apple.com** → **Apps** → **+** → **New App**:
   - **Platforms:** iOS
   - **Name:** `Siegeline`. If Apple says it's taken, try `Siegeline: Tactical Ops`. This is
     the name shown on the App Store.
   - **Primary language:** English (U.S.)
   - **Bundle ID:** pick **Siegeline – com.hishamhikami.siegeline** from the list
   - **SKU:** `SIEGELINE001` (private, any unique text)
   - **User Access:** Full Access
2. **Create**.

## Part 4: Make the API key GitHub will use

1. App Store Connect → **Users and Access** → **Integrations** tab → **App Store Connect
   API** → **Team Keys**.
   - On a new account you may first see **Request Access**. Click it, accept, and the page
     unlocks right away.
2. Click **+** (Generate API Key):
   - **Name:** `GitHub`
   - **Access:** **Admin**. It needs Admin to create the signing certificate for you.
   - **Generate**.
3. Note down three things from this page:
   - The **Issuer ID**, shown above the table (a long code with dashes).
   - The **Key ID** in the key's row (10 characters).
   - The key file itself: click **Download** to get `AuthKey_XXXXXXXXXX.p8`. **Apple lets
     you download it only once**, so keep it safe, like your Android upload key.

## Part 5: Find your Team ID

**developer.apple.com/account** → **Membership details** → **Team ID** (10 characters, like
`A1B2C3D4E5`).

## Part 6: Add four secrets on GitHub

Same place as the Android ones: the **shooting-game** repository → **Settings** → **Secrets
and variables** → **Actions** → **New repository secret**.

| Name | Value |
|---|---|
| `ASC_KEY_ID` | the Key ID |
| `ASC_ISSUER_ID` | the Issuer ID |
| `ASC_KEY_P8` | open the `.p8` file in Notepad and copy **everything**, including the `-----BEGIN PRIVATE KEY-----` and `-----END PRIVATE KEY-----` lines |
| `APPLE_TEAM_ID` | the Team ID |

Then go to **Actions** → **Build iPhone app** → **Run workflow**. With the secrets set, the
workflow:

- archives the app and signs it (Xcode creates the certificate and profile through the API
  key);
- keeps the `.ipa` under the run's **Artifacts** for a week;
- uploads it to **TestFlight**. The build number is the workflow's run number, so each build
  is newer than the last.

Without the secrets, it only checks that the app builds and runs on an iPhone simulator, and
saves screenshots of it.

## Part 7: TestFlight testers

About 10–30 minutes after a successful run, the build appears in **App Store Connect → your
app → TestFlight**, and Apple emails you. If it shows **Missing Compliance**, answer **None
of the algorithms mentioned above**; the game uses no encryption, and the app already
declares that.

There are two kinds of testers:

**Internal testers** (fastest, no review). Up to 100 people who are users on your App Store
Connect account.

1. **TestFlight** → **Internal Testing** → **+** to create a group, then add yourself.
2. Install the **TestFlight** app from the App Store on your iPhone and accept the email
   invite.

**External testers** (like Play's closed test). Up to 10,000 people by email or public link.

1. **TestFlight** → **External Testing** → **+** to create a group, then add the build.
2. Fill in the **Test Information** Apple asks for: a short description, a feedback email,
   and contact details for the reviewer.
3. **Submit for Review.** The first build gets a short **Beta App Review**, usually within a
   day.
4. Then add tester emails, or turn on the **public link** and share it.

Apple has **no 12-testers / 14-days rule**. You can submit to the App Store whenever you're
ready.

## Part 8: Publishing on the App Store

**App Store Connect → your app → App Store** tab → version **1.0**:

- **Screenshots:** iPhone with Dynamic Island (medium display), 2622 × 1206 landscape: all 8 of `store-listing/appstore/iphone-*.png`,
  in that order. (Made by `store-listing/make_store_shots.py` from frames the `StoreShots` test renders.)
- **Description and keywords:** reuse the Android text from [GOOGLE-PLAY.md](GOOGLE-PLAY.md).
- **Support URL:** for example `https://github.com/HishamHikami/siegeline-privacy-policy`
- **Privacy Policy URL:** `https://hishamhikami.github.io/siegeline-privacy-policy/`
- **App Privacy:** **Data Not Collected**
- **Age Rating:** answer the questionnaire. Realistic violence will likely mean 17+ / 18+.
- **Category:** Games → Action. **Price:** Free.
- **Build:** pick the TestFlight build → **Add for Review** → **Submit**.

## How it's built (for reference)

The shared Kotlin code (`shared/`) is drawn with Skia and hosted by `iosHost/` (Kotlin,
Compose Multiplatform). `iosApp/` is the Xcode shell, generated by XcodeGen. The workflow is
`.github/workflows/ios.yml`.

To build it yourself on a Mac (optional):

```
brew install xcodegen
cd iosApp && xcodegen generate && open Siegeline.xcodeproj
```

Pick your team under **Signing & Capabilities**, choose your iPhone, and press **Run**. The
first build compiles the Kotlin framework, so it takes a few minutes.
