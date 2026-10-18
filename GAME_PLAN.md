# Game Plan: **BREACH LINE**

A small **first-person** tactical shooter for Android, played in **landscape**
and built into an APK by GitHub Actions.

Status: **v0.4: stealth first, with full 3D aiming; solo or with a squad.** Every push builds an APK (see README).

---

## 1. Core idea

- **Stealth first.** The game is built around getting in and out unseen:
  suppressed pistol, silent takedowns, guards who radio the alarm in. Going in
  loud still works; it's just harder and scores less.
- **Squad or solo.** Deploy with three bot teammates, or go in alone.
- One location (for now): the **Kestrel Embassy**. You start at the van on the street,
  cross the garden, then fight through the lobby, offices and corridors to the
  intel on the top floor, and get back to the van.
- **First person, real 3D:**
  - Soldiers are a realistic generated character (made with Higgsfield):
    textured, rigged with a 24-bone skeleton and animated with real motion
    clips (idle, sneaking walk, crouched walk, rifle run, falling backward or
    forward when killed), blended smoothly. Their arms are posed every frame so
    both hands hold the weapon, which aims up and down with them. Team
    armbands (blue / red) are on both upper arms, and each soldier's colours
    vary slightly.
  - Weapons are realistic generated 3D models (made with Higgsfield): every
    gun, the knife, grenades, the suppressor and scopes, in your hands, in
    soldiers' hands and lying on the floor. Aiming down sights looks through
    the gun's real sights or optic. See `tools/MODELS.md`.
  - Low-poly level with lighting baked in: ceiling lamps per room,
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

## 3. Stealth

- **Guards don't know you're there at the start.** They patrol or stand watch.
  A guard who sees you slowly becomes suspicious, faster up close and slower
  when you're crouched, prone or far away. A chevron on the ring around the
  crosshair points at every guard who is noticing you. It turns from white to
  yellow to orange as they get closer to spotting you, and red when they can
  see you.
- **The alarm.** A guard who spots you shouts, and nearby guards come running.
  He then takes **3 seconds to radio the alarm in**. Kill him before he
  finishes and nobody else finds out. Once the alarm is up, every guard is on
  edge for the rest of the mission and the ones nearby go to where you were
  seen. The top bar shows **HIDDEN / SUSPICIOUS / SPOTTED / ALARM**.
- **Bodies.** A guard who sees a body (or sees someone die) comes over to look
  and radios it in. Kill guards where others won't walk past.
- **Silent takedown.** Get within arm's reach of a guard who hasn't spotted you,
  is facing away, or is stunned by a flashbang, and a **TAKEDOWN** button
  appears. It's instant and almost silent.
- **Suppressors.** Any gun can take one in the loadout (the default loadout
  has a suppressed SMG and pistol). Guards only hear a suppressed shot within
  about 4–6 m (less through walls). Unsuppressed guns are heard 13 to 24 m away.
- **Knife, smoke and decoys** (see Loadout): silent kills, a cloud nobody can
  see through, and a noise that draws guards away.
- **Noise.** Running is loud, crouch-walking is quiet and crawling is near
  silent. Kicking a door open (sprinting into it) is heard 14 m away.
- **Your squad holds fire** while you're undetected: their rifles aren't
  suppressed. They copy your stance (crouch when you crouch) and don't run.
  They go weapons free when a guard is fighting any of you, when the alarm is
  up, or for 12 s after you fire an unsuppressed shot or throw a grenade.
- **Solo:** no squad, nobody else to give you away.

**Cover and mounting**
- **COVER** (appears next to a wall, pillar, the van, a desk, crate, hedge or
  window sill): put your back to it, like Splinter Cell. The camera moves out
  over your shoulder so you see yourself against the wall. If there's no room
  behind you, it moves off to the side along the cover.
  - The stick slides you along the wall, quietly, and stops you at its end.
    Pull away from the wall (or tap the button again) to leave cover.
  - Guards notice you half as fast while you're pressed against a wall.
  - Behind **low cover** you duck right down. A guard on the other side can't
    see you or shoot you unless he's close enough to look over it.
  - **AIM or FIRE peeks out** in first person with the weapon **mounted**:
    over low cover you stand up and rest on it; at the end of a wall you
    **lean out round the corner** (head and shoulders only, head tilted).
    Guards can only see and hit what's showing. Let go and you're back in
    cover; after firing you stay out for a moment.
- **Mounting without cover** (like Call of Duty): aim down sights with a desk,
  crate, hedge or sill right in front of you, or with a wall corner just to one
  side, and the weapon rests on it. At a corner you lean out past it.
- **Mounted:** recoil and bloom cut to about a third, spread nearly halved.
  The HUD shows **MOUNTED**.

## 4. Damage and score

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
| **KESTREL AR** | assault rifle | kill (33 beyond) | 13 | 8 | 9 | 10 m | 70% (18 m) | 18 m | 8 / 11 |
| **TALON-7** | assault rifle | kill (65 beyond) | 26 | 16 | 18 | 14 m | 80% (24 m) | 24 m | 4 / 5 |
| **HORNET MX** | smg | kill (53 beyond) | 21 | 13 | 15 | 8 m | 60% (17 m) | 17 m | 5 / 8 |
| **WASP-45** | smg | kill (68 beyond) | 27 | 16 | 19 | 7 m | 60% (15 m) | 15 m | 4 / 7 |
| **ANVIL-60** | lmg | kill (45 beyond) | 18 | 11 | 13 | 14 m | 75% (24 m) | 22 m | 6 / 8 |
| **HALCYON .338** | sniper rifle | kill (263 beyond) | 105 | 63 | 74 | 25 m | 85% (45 m) | 45 m | 1 / 2 |
| **BREAKER-12** | shotgun | kill (38 ×8 beyond) | 15 ×8 | 9 ×8 | 11 ×8 | 3 m | 30% (11 m) | 6 m | 1 / 3 |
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
| Silent takedown | +100 bonus |
| Killing a guard who didn't know you were there (shot) | +50 bonus |
| Headshot kill | +50 bonus |
| Grenade kill | +25 bonus |
| Assist (a squadmate kills someone you hurt in the last 5 s) | +40 |
| Intel secured | +250 |
| Extracted | +500, plus 1 per second under 10 minutes |
| Ghost: extracted without the alarm ever being raised | +400 |

On screen you see the score in the top bar, popups like "+100 KILL", and damage
numbers floating from each hit (red for the head, white for the body, grey for
arms and legs). The results screen breaks down score, damage dealt and hits per
body part.

## 5. Dropped weapons and ammo

- Every soldier who dies **drops their weapon** with the rounds left in it (a
  magazine plus some spares). A small glint shows dropped weapons on the floor.
- **Ammo is limited.** Each weapon has a most you can carry (its spare rounds
  in the loadout screen, e.g. VIPER-9 72, HORNET MX 150, HALCYON .338 30).
- **Walking over a dropped weapon takes its ammo** for any of your weapons
  that use the same round, up to that limit, starting with the gun in your
  hands. If you're already full, nothing is taken and the HUD says
  **AMMO FULL**; the rest stays on the floor for later.
- Ammo types: **9mm** (VIPER-9, HORNET MX; shared), **.45** (WASP-45),
  **5.56** (KESTREL AR), **7.62** (TALON-7, ANVIL-60; shared), **.338**
  (HALCYON .338), **12 gauge** (BREAKER-12, MAUL-8).
- Standing on a weapon you don't have shows a **TAKE** button to swap it for the
  one in your hands; yours is left on the floor.
- Bots never run out of ammo themselves, but what they drop is real and limited.
- Some hostile riflemen carry the HORNET MX, so 9mm turns up as well as 5.56.
- Bodies fall in four different ways (knocked back by the shot, sideways,
  dropping to the knees first, or twisting), in the direction of the shot.
  Explosions throw them further.

## 6. Loadout and weapons

Open **LOADOUT** on the title screen (bottom right; it shows what you carry).
It's saved on the phone and used for every mission. Four slots:

| Slot | Choices |
|------|---------|
| **Primary** | one weapon from five classes (below) |
| **Secondary** | the **VIPER-9** pistol or the **FANG KNIFE** |
| **Tactical 1** and **Tactical 2** | frag, flashbang, smoke or decoy; 2 of each |

Default (quiet): HORNET MX with red dot and suppressor, VIPER-9 with
suppressor, frag and flashbang. **DEFAULT** on the loadout screen goes back to it.

**Primary weapons** (more can be added to any class in `core/Weapons.kt`):

| Class | Weapon | Notes | Fire modes |
|-------|--------|-------|------------|
| Assault rifle | **KESTREL AR** | 30 × 5.56, steady all-rounder | auto / burst / single |
| Assault rifle | **TALON-7** | 20 × 7.62 battle rifle, hits hard, kicks | burst / single |
| SMG | **HORNET MX** | 30 × 9mm, very fast fire | auto / burst / single |
| SMG | **WASP-45** | 25 × .45, slower but heavier | auto / burst / single |
| LMG | **ANVIL-60** | 100-round box, 5 s reload, slow to move with | auto |
| Sniper rifle | **HALCYON .338** | bolt action, 5 rounds, one body shot kills to 25 m; wild from the hip, pin-point through the scope | single |
| Shotgun | **BREAKER-12** | 8 pellets, loads shell by shell | single |
| Shotgun | **MAUL-8** | 7 pellets, lighter | single |

**Secondary:**
- **VIPER-9** pistol: 12 × 9mm, accurate, quick to draw.
- **FANG KNIFE:** FIRE strikes. Anyone who hasn't seen you, is facing away or
  is stunned dies silently (a takedown); otherwise it's a hard hit (55, more
  to the head). No ammo, no reload, and you move faster with it.

**Attachments:** one per slot, and each fits only the weapons it makes sense
on. Each weapon has its own customize page (CUSTOMIZE beside EQUIP on the
loadout screen) with a picture of the gun that shows the parts fitted, and
every weapon keeps its own attachments. The screens show every stat bar (damage, fire rate, range,
accuracy, control, mobility, stealth) changing as you fit them, green for
better and red for worse, with a white tick at the weapon's own value.

| Slot | Attachment | Effect | Fits |
|------|-----------|--------|------|
| Optic | **Red dot** | steadier aim, slight zoom | all guns but the sniper |
| Optic | **2.5× scope** | zoom for medium range, steadier aim | SMG, assault rifle, LMG, sniper |
| Optic | **8× scope** | full-screen scope view, long-range zoom (the sniper rifle's built-in scope; it always aims through it, and the 2.5× setting just zooms less) | sniper |
| Muzzle | **Suppressor** | guards hear it only about 4–6 m away; slightly less range; no muzzle flash | all guns |
| Muzzle | **Compensator** | 30% less recoil | all but shotguns |
| Muzzle | **Choke** | tighter pellet spread, longer reach | shotguns |
| Magazine | **Extended mag** | 50% more rounds (+2 shells), 15% slower reload | all guns |
| Magazine | **Fast mag** | 30% faster reload | all but shotguns |
| Underbarrel | **Vertical grip** | 25% less recoil | SMG, assault rifle, LMG, shotgun |
| Underbarrel | **Laser** | 30% tighter hip fire | all guns |
| Underbarrel | **Bipod** | recoil cut to 40% when mounted, crouched or prone | LMG, sniper |

You can see every attachment on the weapon in your hands.

**Tacticals** (2 of each per slot; if both slots hold the same one you get 4):
- **Frag:** explodes after 2 s, deadly within about 2 m, hurts up to 5 m (you
  included); walls and crates protect.
- **Flashbang:** blinds and stuns everyone who sees it go off.
- **Smoke:** a thick cloud for 14 s that nobody can see through: not you,
  not the guards, not your squad. It only hisses, so it doesn't raise the alarm.
- **Decoy:** lands and beeps for 9 s. Guards within 10 m come over to look,
  which pulls them away from where you want to go.
- Frags and flashbangs are loud and put your squad weapons free; smoke and
  decoys don't.

**Fire modes depend on the weapon** (MODE button; each weapon remembers its
mode). Bots with automatic weapons pick a mode by range: single far away,
bursts at medium range, full auto up close.

**AIM** (aim down sights) zooms in by the optic's amount, steadies your aim and
slows you down.

Hostile riflemen carry a frag each and will throw it at you if you hide behind
cover. A flashing "!" on the ring shows any live frag near you. The bots use the
**KESTREL AR**, **HORNET MX** and **MAUL-8**; you can take theirs (no
attachments).

## 7. Teams, characters and voices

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

## 8. Bots (no real players yet)

- **Squad** (unless you go solo): three AI teammates with random names and
  genders. They follow you in formation, copy your stance, cover your flanks,
  and hold fire until the shooting starts (see Stealth). Then they call out
  contacts and shoot hostiles they can see.
- **Hostiles:** 12 bots, riflemen and shotgunners.
  - They patrol or stand guard.
  - They slowly notice you if they see you. Crouching and distance make this
    slower.
  - They investigate noises and bodies, shout to nearby hostiles when they
    spot you, and radio the alarm in.
  - In a fight they strafe, and shotgunners rush you.
  - A flashbang stuns them.

## 9. Mission flow

1. On the title screen choose **DEPLOY WITH SQUAD** or **GO SOLO** (also in
   Settings → Game). Deploy at the van.
2. Find and grab the intel on the top floor.
3. Get back to the EXFIL zone by the van.
4. The results screen shows score, time, kills, accuracy, times spotted,
   whether the alarm went off, takedowns, and squad survivors.
   Stars: ★ mission complete, ★ alarm never raised, ★ never spotted.
   Your style is rated **GHOST** (never spotted), **SHADOW** (spotted, but no
   alarm) or **ASSAULT**.

## 10. Technology

- Kotlin with OpenGL ES 3.0. No game engine. The level, soldiers, textures and
  sound effects are generated in code. The weapon models (`assets/models`,
  converted from GLB by `tools/glb2blm.py`), the animated soldier
  (`tools/glb2skin.py`, skinned on the GPU) and the voice lines
  (`assets/voice`) are files. The APK is about 13 MB (four animated soldier bodies are most of it).
- `core/` holds the game logic (map, line of sight, A* pathfinding, AI,
  weapons, hearing) and is unit-tested on the JVM.
- `gfx/` is the 3D renderer. It talks to OpenGL through a small interface, so
  tests render real frames on a desktop GPU emulator (Mesa) and save PNGs.
- The game runs on the render thread; the HUD and controls are a normal
  Android view drawn on top from a per-frame snapshot.
- GitHub Actions runs the tests, builds the signed APK, uploads it as a build
  artifact, and renders screenshots of real 3D frames for review.

## 11. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More named weapons in each class.
- The campaign below, whose maps become the multiplayer maps.

### Guards in a fight

Hostiles fight from cover rather than standing in the open: they pick a spot
near them that your bullets can't reach (each guard his own), duck behind it,
reload there, and come up (over low cover) or step out (at a wall) to fire in
bursts. Hit in the open, most dive for cover; under 45% health they fall back
to cover further away and call for help. They throw frags and flashbangs where
you hide or were last seen, and the bolder ones (each guard has a fixed
temperament) push forward cover to cover or go in behind a flash. Shotgunners
rush, often after a flashbang.

## 12. Campaign (draft for discussion)

A single-player campaign of missions, one location each, played in order.
**Built so far: 1 Dust Gate and 2 Glass Ledger** (pick either on the title
screen; winning one moves on to the next). Levels are data (`core/Campaign.kt`):
map rows, patrol routes, objectives, briefing and look (city or desert).
Each map is built so it can later be reused for multiplayer (several entry
points, loops instead of dead ends, two team spawn areas).

**Story:** *Ash Meridian* is a private network selling stolen weapons guidance
systems. The ledger taken from their desert courier compound (Dust Gate) points
to the Kestrel Embassy; the embassy's intel names the network, and each mission
after follows the trail one step further.

| # | Operation | Location | Main objective | New idea it brings |
|---|-----------|----------|----------------|--------------------|
| 1 | Dust Gate | Courier compound, desert (day) | Download the ledger in the HQ, extract by the back gate | (done) a big open compound: two ways in, patrol routes, an optional radio to cut so nobody can call the alarm in |
| 2 | Glass Ledger | Kestrel Embassy (day) | Steal the intel, extract | (done) the basics: stealth, alarm, takedowns |
| 3 | Night Tide | Harbour container yard (night) | Plant a tracker on a shipment, get out unseen | Darkness: shadows hide you, lights and flashlights don't; shoot out lights |
| 4 | Cold Archive | Mountain relay station (snow) | Copy a server, which takes 60 s while you hold the room | Hacking/holding a spot; footprints in snow; cameras |
| 5 | Velvet Room | Hotel gala, kitchens and rooftop | Find and photograph the buyer, then take him quietly | Civilians who panic and report you; carry and hide bodies |
| 6 | Undertow | Offshore platform in a storm | Rescue a captured agent and escort them to the boat | Escort; several floors; rain covers footsteps |
| 7 | Last Line | Ash Meridian's mountain estate | Capture the leader alive | Everything together; the leader runs if the alarm goes off |

**Across the campaign:**
- **Loadout screen** before each mission: pick a primary, a sidearm and
  gadgets (frags, flashbangs, and new ones such as a noise maker to distract
  guards). New weapons unlock with stars.
- **Squad or solo** on every mission, as now.
- **Each mission's score and stars are saved**; replay any finished mission.
- **Optional objectives** per mission (e.g. "no kills", "never spotted", find
  a hidden document) for extra stars.
- Short briefing text and voice lines before each mission.

**Order of work (suggested):** campaign menu + save, loadout screen, then one
new mission at a time (each with its new idea), then multiplayer on those
maps.
