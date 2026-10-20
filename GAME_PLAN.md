# Game Plan: **BREACH LINE**

A small 2D top-down tactical shooter for Android. It is played in **portrait**
and built into an APK by GitHub Actions.

Status: **v0.3, playable.** Every push builds an APK (see README).

---

## 1. Core idea

**A small tactical playground: everything behaves the way it would for real.**

- **Campaign** of two missions, chosen on the title screen:
  1. **Operation Dust Gate** (`core/Campaign.kt`): a walled desert compound
     (64 × 56 m). Download the ledger in the HQ (stand at the laptop for
     4 s), optionally cut the radio in the comms shed, and extract north.
     While the radio works, a guard who spots you calls the alarm in after
     5 s unless he's stopped, and then more guards come looking.
  2. **Operation Glass Ledger**: the Kestrel Embassy. Take the intel from the
     top floor and return to the van.
- **The whole map is clear**, with everyone drawn where they really are.
  Nothing appears from nowhere.
- **Chemistry** (`core/Chem.kt`), on the tile grid:
  - Each tile has its own fuel (grass, desert scrub, wood floor, carpet,
    crates, doors), spilled fuel on top, and a fire level.
  - Fire spreads to neighbouring tiles that have something to burn: fast
    through spilled fuel and dry scrub, slowly across wood floors. It never
    spreads over sand, stone, asphalt or water, and it burns itself out.
    - Crates and doors burn away.
    - Scrub burns down to bare ground.
  - Standing in fire sets you alight. Burning soldiers run for water (if
    any is near) or just run. Water puts the fire out.
  - **Fuel drums** leak when shot. A hit can light them, and then they
    explode a couple of seconds later, spraying burning fuel.
  - **Gas cylinders** take off like rockets when shot, bounce off walls, hurt
    whoever they hit, and explode.
  - **Glass** shatters when shot or blasted: loud, and you can climb through.
  - **Crates and desks** break under gunfire. Marble counters don't.
  - **Smoke** blocks sight. **Decoys** fake gunfire to pull guards away.
  - **Incendiaries** splash burning fuel.
- **Physics:**
  - Blasts throw people, bodies, drums, boxes and cylinders, with friction
    and wall bounces.
  - Blasts set off other drums (chain reactions), smash glass and crates,
    and blow doors in.
  - Walking into a box pushes it.
- **Penetration** (`World.fireRay`, `penetrationCost`): each calibre has a
  penetration value (`AmmoType.penetration`) and each material a cost.
  - A round goes through a material while it has more punch left than the
    cost. Each time it loses that share of its punch and the same share of
    its damage.
  - Values: 9mm 0.3, .45 0.32, 5.56 0.75, 5.7 0.8, 7.62 1.05, .338 1.6,
    .50 3, shells 0.
  - Costs: hedge 0.15, door 0.35, crate 0.5, thin wall 0.8, van 0.9. Walls,
    pillars and marble counters stop everything.
  - Doors have 100 hp: a round that stops in one deals full damage to it, a
    round that goes through deals half.
- **Breaching:**
  - Thin walls (`%`, `Tile.THIN_WALL`) block like walls. A breaching charge,
    or a blast with over 60% of its force against one, turns it into
    `Tile.RUBBLE`, which you can walk through.
  - The charge (`World.plantCharge`) sticks to the nearest door or thin wall
    within 1.7 m in front of you and goes off after 2.5 s. Within 4.5 m on
    the far side it stuns for 1.2–3.5 s, throws and does up to 75 damage. On
    the near side it's a jolt.
  - A kicked door (sprinting into it) stuns whoever is within 1.3 m behind
    it for 1.5 s and throws them back.
- **Electricity** (`core/Power.kt`):
  - Fuse boxes (`F`) light the indoor tiles of their building: a search
    from all the boxes at once gives each indoor tile, up to 22 steps away,
    to the box that reaches it first. Outdoor tiles are never dark.
  - **Cutting:** standing within 1.1 m of a box for 1.2 s pulls the breaker
    (quiet). Shooting the box, or a blast near it, smashes it: off for good,
    with a loud clang.
  - **Guards:** those on that circuit show a **?**. The nearest guard within
    30 m who isn't fighting says "Who killed the lights?", walks to the box
    and restores it after 2.5 s (or finds it smashed and searches).
  - **Darkness:** a guard spots someone standing in a dark room only within
    7 m (his flashlight, in his field of view) and at half the usual rate.
    An unsuppressed muzzle flash lights you up. Your squad isn't affected.
    Dark rooms are drawn dimmed, not black, with guards' flashlight beams.
  - **Live cables** (`z`) belong to the nearest box. While it's live, the
    cable and any water touching it (spreading through connected water)
    shock anyone standing there: 45 damage a second and locked up. Those
    tiles count as hazards, so bots route round them.
  - The state of each box is kept in checkpoints.
- **Wounds** (`Damage.zone`, `HitZone`): where the round passes across the
  target decides the zone.
  - Near the middle: 20% head (×2 damage). Edges: arms or legs (×0.75).
    Otherwise torso, with some low hits to the legs.
  - Leg: speed ×0.65 (`World.LIMP`). Arm: +3° spread. Both last the mission
    and are kept in checkpoints.
- **Down, not dead** (your side only, `World.knockDown`): at 0 health a
  soldier goes down unless the hit took them past −60.
  - Downed soldiers can't be seen as targets, bullets pass over them, and they
    bleed out in 30 s. Any further damage (blasts, fire) kills them.
  - You go down only while at least one squadmate is up. If the last one
    falls, you die.
  - **Reviving:** stand within 1 m and stay still for 2.5 s; they're back
    with 35 health.
  - **Dragging:** moving while beside a downed mate drags them on a 0.75 m
    rope at 1.7 m/s. Sprinting lets go.
  - **Squad rescue** (`TeammateBrain.rescue`): the nearest squadmate who's up
    takes it (only for you if they're in a fight). If a guard can see the
    patient, he finds a hiding spot from that guard and drags them there,
    with a last tug until the patient is out of the line of fire too, then
    revives.
- **Surrender** (`World.checkSurrenders`, `SurrenderBrain`), checked twice a
  second, for a guard someone on your side is aiming at (within 15°) from
  6 m or less:
  - Chance per check: alone and caught off guard within 3.5 m 60%; alone
    and hurt (under 60% health, wounded or stunned) 45%; alone within 4 m
    12%; badly hurt with friends around 10%. "Alone" means no other guard
    within 10 m.
  - A guard who gives up stands with his hands up, no longer counts as a
    hostile, and can't raise the alarm.
  - Standing next to him for 1.5 s ties him: captured, for good.
  - If nobody on your side within 12 m can see him for 10 s, he recovers
    and comes looking.
- **Specialist hostiles** (markers `H`, `N`, `K`; `core/Specialists.kt`):
  - **Heavy** (`Role.HEAVY`):
    - 150 armour. A hit anywhere but the head lets `0.2 + 0.35 × penetration`
      of the damage through (shells 20%, 5.56 46%, 7.62 57%, .50 100%); the
      armour takes the rest. Blasts and blades let half through.
    - Moves at 0.8×, 40% of the flash stun and blast shove. Bursts of 6–10.
      Advances to 6 m while firing; never takes cover, flanks or
      surrenders.
  - **Sniper** (`SniperBrain`):
    - Stationary, crouched. Sweeps ±0.7 rad around the way in (towards the
      player's start). Sees 28 m in a ±20° cone, cut short by darkness and
      blocked by smoke.
    - Aim lock builds over 1.6 s while on target, then a 70-damage shot
      every 2.4 s. A noise or a hit makes him look that way.
    - His laser is drawn for every sniper wherever he is, and stops on the
      first person in its path.
  - **Dog** (`DogBrain`, spawned with each handler):
    - 45 health, small and fast (5.2 m/s). Scent: anyone on your side
      within 9 m with a clear line, or within 3.5 m regardless.
    - Points and barks (a 14 m shout that guards hear), sends the handler
      to look, and attacks after 2.5 s, or at once when close or once the
      handler's fighting or gone.
    - Bite: 22 damage, a short stun, a leg or arm wound. Otherwise stays
      at heel.
- **Sound:** splashing through water and crunching over broken glass carry
  much further than footsteps. Sounds from things you can't see show as
  rings: red for hostiles, blue for your squad.

## 2. Screen layout (portrait)

```
┌─────────────────────────┐
│ ◆ OBJECTIVE   HOSTILES 9│  status strip
│                         │
│      GAME VIEW (~66%)   │  camera looks ahead in the
│                         │  direction you face
│           (●)           │
│                         │
├─────────────────────────┤
│ [CROUCH] [HORNET MX 24/120] [RELOAD]
│                         │
│  ( MOVE )      ( AIM )  │  floating thumb sticks
│        [TAC 1 / 2]      │  aim stick: push past the ring = fire
└─────────────────────────┘
```

## 3. Weapons and loadout

The loadout screen (title → LOADOUT) has four slots:

- **Primary:**
  - assault rifles: KESTREL AR, TALON-7, ORCA 556 (bullpup), VALKYRIE 762;
  - SMGs: HORNET MX, WASP-45, SPECTER V, WARDEN PDW (50-round top magazine);
  - LMGs: ANVIL-60, BRUTE 249;
  - sniper rifles: HALCYON .338, WRAITH DMR (semi-auto), LANCE .50
    (smashes anything, and everyone hears it);
  - shotguns: BREAKER-12, MAUL-8, RAMPART AUTO (box magazine), COACH SxS
    (double barrel).
- **Secondary:** VIPER-9 and MAMBA .45 pistols, the RATTLER MP machine pistol,
  the FANG knife or the MACHETE. Blades kill silently, instantly if the target
  hasn't seen you.
- **Suppressors** make a shot audible only within 2.5 m. A kill stays
  unnoticed unless a guard sees it happen (he goes for you, or for the body)
  or finds the body later. Squad rifles are suppressed.
- **Pictures:**
  - The newer weapons and every attachment were generated as pictures with
    Higgsfield, scaled to 1400 px per metre.
  - The first weapons were rendered from generated 3D models.
  - Muzzle parts sit on the muzzle, found at barrel height so parts lower
    down are ignored. Optics sit on the rail. Underbarrel parts sit under
    the handguard, which is found at barrel height and never more than 7 cm
    below the bore. Magazines show on the customize page.
  - `AttachmentFitTest` renders every gun with parts fitted onto one sheet
    for checking.
- **Two tacticals**, two of each: frag, flash, smoke, decoy, incendiary or breaching charge.

Each weapon has a picture with **EQUIP** and **CUSTOMIZE**. Customizing fits
attachments one slot at a time:

| Slot | Attachments |
|------|-------------|
| Optic | red dot, 2.5× scope, 8× scope |
| Muzzle | suppressor (quiet), compensator, choke |
| Magazine | extended, fast |
| Underbarrel | grip, laser, bipod |

Every weapon keeps its own attachments.

Which attachments a gun takes is listed gun by gun (`Arsenal.kits`), not by class:

- Built-in parts can't be fitted again: both LMGs and the LANCE .50 have bipods,
  the HALCYON and LANCE have scopes, the ANVIL and WARDEN have sights, and the
  TALON-7 has an angled grip.
- Parts that don't exist for a gun are left out: no bigger box for belt-fed LMGs,
  no rail on the RATTLER, no fast mag for a tube-fed pump, and the wooden MAUL-8
  and the double-barrel COACH SxS take only a choke.
- A saved build loses any part that no longer fits.

- **Scopes:** aiming through one pulls the camera back and further ahead.
- **Fire modes:** AUTO, BURST and SINGLE, as the weapon allows. For single
  and burst, pull the aim stick back in before the next shot.
- **Damage** falls off with range (`core/Damage.kt`).

## 4. Teams, characters and voices

- **Blue team vs red team.** The player is on blue for now; later, in
  multiplayer, players could choose blue or red. Each soldier's uniform,
  vest, headgear, backpack and skin tone is **randomly mixed**. The team
  shows only as a coloured **armband** and a ring under the feet.
- **Voices:** no recorded words. Every line (contact, reloading, grenade, man
  down, "where did they go?" and so on) does two things:
  - It plays a burst of Sims-style babble synthesised in `Audio.kt`: a buzzing
    voice through vowel formants, with consonant bursts between syllables.
    The mood sets the pace and the rise and fall of the pitch, and each
    soldier has their own pitch.
  - It pops a bubble with an icon over the speaker.

  Squad babble comes over the radio. Hostile babble is heard from where they
  stand, so it gives away positions.
- **Bubbles:** a guard who hears something shows a yellow **?** and a guard
  who spots you a red **!**, with a ring pulsing out around them. Teammates
  who make contact and you (the first time you see each hostile) show a blue
  **!**.

## 5. Bots

- **Squad:** three AI teammates. You lead and they follow your orders
  (`core/Orders.kt`, given from the SQUAD button):
  - **Firing:** SILENT (hold fire until the enemy is alerted, you fire, or
    they're hit; move crouched) or LOUD.
  - **Movement:**
    - ON ME: tight formation, covering the flanks.
    - SPREAD: a wide formation, fighting from cover.
    - HOLD: stay at the spot where the order was given, fighting from cover.
    - PUSH: take point ahead of you and close in on whoever you're fighting.
  - **Fighting from cover:** they pick a spot within 4 m where something
    solid is between them and the enemy, with a place beside it that has a
    clear shot. They duck for about a second, then lean out to shoot for
    about two, and stay down while reloading. If the enemy moves round so the
    hiding spot no longer hides them, they pick new cover. Guards fight the
    same way.
- **Hostiles:** riflemen and shotgunners.
  - They stand guard or walk patrol routes.
  - They slowly notice you if they see you.
  - A loud noise sends only the **three nearest** guards to look. The others
    stay at their posts, alert and facing it, so the compound doesn't
    converge on one shot.
  - **Cover:** riflemen more than 3.5 m from you fight from cover the way the
    squad does (shotgunners still rush). Ducked, they can't see you, but they
    keep watching where you were for 6 s before coming to look.
  - **Suppressing fire:** leaning out with you out of sight, they keep firing
    at where you were seen for up to 3 s.
  - **Flanking** (`World.coordinateGuards`): guards fighting the same target
    act as a group. When none of them has a clean shot (you're dug in) or the
    fight passes 9 s, one rifleman of the two nearest you goes round the side
    to a reachable spot (at most 40 steps) with a shot at you. He shows a
    **FLANK** bubble and the others call out to keep you pinned. Only one
    flanks at a time, at most every 8 s per target. He stops flanking once he
    has a shot from a new angle, gets within 3.5 m, or after 12 s.
  - They throw frags at you behind cover, and run from live grenades and
    from drums or cylinders about to blow.
  - When on fire, they panic and run for water.

## 6. Mission flow

**Checkpoints** (`core/Save.kt`): each level lists four checkpoints, and taking
the intel adds one.
- A checkpoint saves when you reach it, once nobody hunting you is within
  30 m, you aren't burning or freshly hit, and nothing is about to explode.
- It saves who's alive and where, your ammo and tacticals, objectives,
  smashed and burnt tiles, doors and props, as text that survives closing
  the app.
- After dying: **RETRY FROM CHECKPOINT** or **RESTART**.
- On the home screen: **CONTINUE**.

1. Pick the mission and loadout, then deploy.
2. Reach the intel and download it (Dust Gate) or grab it (embassy). Cutting
   the radio is optional.
3. Get to the extraction zone. That calls the helicopter (`core/Exfil.kt`):
   - **Inbound:** it flies in from the nearest map edge at up to 16 m/s
     while you hold the LZ.
   - **Landing:** it descends over 2.2 s, with dust and the rotor wash
     pushing props.
   - **Boarding:** you and the surviving squad run to the side door (it
     waits up to 18 s for stragglers once you're in).
   - **Departure:** it climbs, turns round and flies off.

   The mission is won once it's gone. The camera follows it past the edge
   of the map, and the rotor sound pans with it.
4. The results screen shows:
   - time, kills, silent takedowns and kills by fire and blasts;
   - accuracy, times spotted, squad survivors and the radio;
   - up to 3 stars.

   From there, go on to the **next operation**, retry, or go back to the menu.

## 7. Technology

- Kotlin with the plain Android `Canvas`. No game engine. The map is painted
  once into a bitmap, and only the tiles that change (smashed crates,
  shattered glass, burnt scrub) are repainted. Sound effects are synthesised
  in code. Voice lines and the loadout's weapon pictures are files in
  `assets/`.
- `core/` holds the pure game logic: map, line of sight, A* pathfinding, AI,
  weapons. It's unit-tested on the JVM.
- GitHub Actions runs the tests, builds the signed APK, uploads it as a build
  artifact, and renders screenshots of real frames for review.

## 8. Future (not in this version)

- Online multiplayer: a small authoritative game server (for example on a
  DigitalOcean droplet). Phones would send their input and receive the world
  state. The `core/` logic is already separate from the Android drawing code,
  so it can move to the server.
- More missions, more chemistry (electricity, wind, oil lamps), and
  settings (sensitivity, left-handed layout).
