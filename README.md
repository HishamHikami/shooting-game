# Siegeline

A landscape, top-down 2D tactical shooter (held in both hands, like a console game) for Android and iPhone: a small sandbox where
fire, fuel, water, glass and explosions all behave the way you'd expect. See
[GAME_PLAN.md](GAME_PLAN.md) for the full design, and [IOS.md](IOS.md) for building,
signing and uploading the iPhone app to TestFlight.

## What's in it

- **Campaign start** (`IntroPanel`, `Game.startCareer`): every time the game opens, the intro plays first
  (a map table, the radio coming on, the name stamped down, then LOADING with where the career picks up;
  sound effects only, a tap skips it). Then the last career played picks up:
  - **New career:** pick the squad (NEXT: LOADOUT), then the loadout (every gun and part is open), then
    DEPLOY goes straight into chapter 1, Op Dust Gate. Back on the loadout goes back to the squad.
  - **Mid-mission in chapter 1:** straight back to the last checkpoint.
  - **Chapter 1 won:** the Base opens (`Campaign.BASE_AFTER`). Until then it's locked: THE BASE on the menu
    is stamped LOCKED, CONTINUE reads DEPLOY, and the end screen's button says MENU. Winning it puts
    THE BASE IS OPEN · GO HOME on the end screen, and from then on the game opens at the Base.
- **Careers (the master save)**: three slots, each a whole game of its own (the
  campaign, the squad and the fallen, the Base and everyone's trust, the mission checkpoint, the service
  record). Options and the loadout are shared. A save from before slots becomes career 1. ERASE wipes a
  career after a second tap. CAREERS on the menu opens them; picking one picks it up the same way (a new one
  starts with the squad).
- **The Base**, where all twelve soldiers live between operations, and where you (Command) get to know them:
  - **Places:** ops room, your quarters, the fortress (everyone's own room), barracks, mess hall, armory, gym, range, garage, med bay, rooftop, and in town a bar, the
    market and the riverbank. Each is open at some times of day (day, evening, night). Each part of the day
    holds three things done (a talk, a game of pool, the event, a request, a go on the range: the pips by the
    time of day); after three it moves on, and after night's three it's lights out and the next operation.
  - **Nobody is fixed to a place.** Each one has tastes, friends pull friends along, couples go off
    together, the last operation sets the mood (Bishop cooks after a bad one, people go up to the roof or
    into the bar), and some are away. A third of them move each time you go somewhere.
  - **Walking in on people** plays what they're saying to each other. **Tap someone** to talk: you pick
    Command's reply, and Command speaks it. What's said shows in a small bubble over whoever says it (tap
    anywhere to go on); your replies are buttons at the bottom right. Everyone in a talk stops where they are
    and faces whoever they're talking to; walk off (a few metres, or out of the room you overheard it in) and
    it ends. Trust grows from operations won together, a word once a visit,
    and the talks; at 3 and 7 points a soldier opens up, and the truth they've kept from Command comes out.
  - **Romance with Command** (a man): only with the women, one at a time, never two of the same sex; it
    fades to black.
  - **Couples in the squad are never scripted.** Each career rolls its own chemistry (a few man-woman pairs
    who could fall for each other); a pair with it becomes a couple once they've been through enough
    together (missions, saving each other). So it's different for every player. Hawk and Echo's love story
    (the Instagram content's) plays only in a career where they happen to have it.
  - **Love lines for any couple:** each of the twelve has their own way of noticing someone, asking them out,
    being together, being teased, a partner hit or killed, a walk at the Base, and asking Command for advice
    (Command answers "ask her (him) to dinner" or "take your time"). None names the other, so they fit
    whoever the career pairs up. Echo, now free, has her own romance with Command.
  - **"I owe you a night":** when one of a couple saves the other in a fight (a revive, shooting someone
    close to them, or an enemy grenade between them that they both live through), a few seconds after the shooting stops she says something about it (Vega, Sable, Echo
    and Wren, three ways each), and he answers. Couples only, Command and the woman he's with included;
    once a mission, never during HUSH. Suggestive, never explicit.
  - **You walk the Base** (`core/BaseLevel.kt`), seen from above like an operation's map, every room
    furnished in detail: the ops room (map table, screens, radio), **your quarters** (bed, wardrobe, desk,
    armchairs, a washroom with a shower), the mess hall (kitchen, long tables, the card table), the barracks
    (ten bunks and lockers), the armory (racks, the cleaning bench), the rooftop, the med bay, the gym (the
    ring, weights, bags), the garage (trucks, hoist, Drake's project), the range, the parade ground and the
    gate; and through the gate the town: the bar (pool table, booths, jukebox), the market and the riverbank.
    Move with the stick on the left, or tap where to go (tap someone to walk over and talk to them). The
    roof comes off the building you're in. The squad walks from place to place by themselves (out of the
    gate when they're away), their names over them; whoever wants a word has a green light.
  - **The fortress** at the back of the compound (`BaseLevel.fortress`): thick walls, a tower at each corner,
    a gatehouse, and a great hall with a room off it for each of the twelve, plus an entrance hall and a
    common room (chessboard, sofa, washroom). No two rooms are alike: each has its own floor, colours and
    layout, the flag of home, and what that soldier is about (Knox's inspection-ready bed and row of boots,
    Vega's medals and rifle, Rook's TV, cooler and laundry, Nova's mat and bonsai, Hawk's telescope and
    mountain photos, Sable's hammock and heavy bag, Drake's workbench and half-built project, Wren's
    candles and books, Bishop's hotplate, guitar and family photos, Echo's bookcases and radio). The squad
    go to their rooms, mostly at night, and a friend may be round at theirs; the screen says whose room
    you're in.
  - **The button bottom right** does what's at hand: TALK to whoever's beside you, OPERATIONS at the map
    table (the operation, SQUAD, DEPLOY; after an operation, BASE on the end screen goes home), SLEEP in
    your bed (on to the next part of the day), CHANGE CLOTHES at your wardrobe (fatigues, off duty, dress
    uniform; the career remembers), SQUAD FILES at your desk, LOADOUT at the armory's racks, PLAY POOL at
    the bar, SHOOT at the range.
  - **Events and requests** (`core/BaseEvents.kt`, the sheet `voice/base/events.txt`, generated into
    `core/EventLines.kt` by `voice/tools/events_kt.py`): each visit has one headline event picked from what just
    happened (someone fell: the memorial at the flagpole, Bishop holding it if it was Knox; a prisoner taken:
    the interrogation; a loss: a fight in the mess or an injury hidden; a win: the supply drop; otherwise a power
    cut, a sandstorm or the boy at the gate). A green line at the top says where it is; walking there starts it.
    Two or three soldiers have something to ask ("!" over their head): yes is an errand (shown under the time of
    day: walk the wall to the helipad with Knox, beat Vega's 8 of 10 at 40 m on the range, sign Rook's form at
    your desk, fetch Nova's kit from the garage truck, the roof with Hawk in the evening, the flagpole for
    Sable, Drake's workbench, Wren's letter in the barracks, Bishop's table in the evening, settle it with Rook
    and Echo together); done, a tick over their head, and going back to them finishes it. No costs trust. Each
    event and request comes up at most once a chapter, and only with everyone in it alive and at the Base.
  - **What the next operation carries** (shown on the map table under FROM THE BASE; `World.fromBase`):
    steady soldiers (tighter aim, quicker to react) or shaken ones, an edge (the first shot of each fight
    steadier), a grudge (that pair won't cover each other; making up settles it) and intel (one guard on the
    map from the start). The operation spends it all.
  - **The pool table**: drag anywhere on the cloth to turn the cue round the white (a touch never swings it
    to your finger); the FINE wheel on the left turns it a hair at a time. Pull the cue on the right down and
    let go to shoot: the further back, the harder. The aim line shows where the white meets a ball, where that
    ball goes and where the white glances off. QUIT against someone asks first (KEEP PLAYING / CONCEDE):
    conceding hands them the game, and it counts.
  - **The firing range** (`core/Range.kt`, `RangePanel`): SHOOT at the range's middle lane takes you onto a
    range of its own, with the same controls, guns, recoil, scopes, damage and penetration as an operation
    and nobody shooting back. Targets at 5, 10, 15, 20, 30, 40 and 55 m (the far ones need VIEW, or a gun
    that opens the view out), an armoured one, one walking back and forth, and three behind cover (a door,
    a crate, a thin wall) to see which rounds go through what. A dropped target stands up again; ammo and
    grenades never run out. What each hit did rises off the target (head hits gold, armour soaking blue, a
    drop red), and a tally down the left lists the last hits (distance, where, damage, what armour took)
    with your shots and how many landed. **GUN RACK** (the range waits while it's open): every gun in the
    game by kind, plus the blades, each with what it is, its picture with the parts on, its real numbers
    (damage, rounds a minute, full damage out to and lowest by, hip and aimed spread, kick, magazine,
    reloads, how far it's heard, move speed), and how many body and head hits drop a man at each distance.
    Every part it takes, slot by slot: tap one to fit it and read how it works and exactly what it changes
    on that gun (green better, red worse). The grenades (pick both slots and throw them on the line) and
    the basics (hip and aim, holding still, recoil, range, where it hits, cover, noise, fire modes). TRY IT
    puts the gun in your hands on the line; USE ON OPERATIONS makes it your loadout. Nothing on the range
    touches your checkpoint.
  - **MAP** shows the whole Base: every place (shut ones dimmed), how many are in each, who's away; tap a
    place and Command walks there. Evening warms the light; at night it's dark but for the lamps and the
    room you're in.
  - The words are on approved sheets in `voice/base`, all recorded: the squad in the room with you (no
    radio), and Command in his own voice (Damyen, deep and gravelly, slow).
- **You are Command, and you speak** (Damyen's voice): every order and ask, in a whisper while the squad's
  SILENT and unseen, your answers when they tell you how they are, the alarm, man down, the ledger and the
  way out in Dust Gate, and a word for each of them by name if they're killed. The squad answers after you.
- **Home screen** in an old arcade/console style (amber CRT text, scanlines, a
  framed menu of numbered orders, and a dispatch ticker):
  1. **CONTINUE** goes back to the last checkpoint.
  2. **THE BASE** (above). Its ops room opens the **briefing** for the selected mission (only if
     it's unlocked, see below):
     - the orders (optional ones marked OPT) and the intel;
     - a satellite map with roofs on and no guards. It marks the insertion
       point and the LZ exactly. Rough dashed circles show where the ledger,
       the radio, ways in, the sniper, the heavy gunner and the dog patrols
       probably are.
     - **BACK**, **LOADOUT** and **DEPLOY**.
  3. **PLAY ONLINE** is a placeholder for online 1 vs 1, where each player
     commands a squad. It's greyed out and stamped SOON; tapping it only shows a
     "coming soon" notice.
  4. **SELECT MISSION** shows each mission with its briefing, stars and best score.
  5. **LOADOUT**.
  6. **SERVICE RECORD** shows your totals.
  7. **FIELD MANUAL** explains the controls and how things work.
  8. **OPTIONS** turns sound, voices and vibration on or off, and can reset
     progress.
- **Exfil by helicopter:** reach the extraction zone with the intel and a
  helicopter is called in.
  1. It flies in from the nearest map edge while you hold the landing zone; the
     objective counts down the seconds.
  2. It comes down. The rotor wash kicks up dust and pushes loose drums and
     boxes away.
  3. You and every surviving teammate run to the open side door and climb in.
  4. It lifts off, turns, and flies away, the camera following it out, and
     then the mission is complete.
- **Score: you're scored as a leader, not a gunman.** The job, the squad and
  how you did it count far more than kills, and some things cost points.
  - **Mission:** ledger 1,000; extracted 1,000; radio cut 300; power cut 100.
  - **Leadership:** each squadmate brought home 300; a squadmate you revive
    250 (120 if the squad does it); each order 15 (up to 10); squad kills 40.
  - **Tactics:** never spotted 800; hostile captured 300; silent takedown
    120; breach 60; fire or blast kill 80; headshot 30; a kill only 40.
  - **Penalties:** killing a prisoner −800; squadmate killed −500; squadmate
    down −60; you down −150; hurting your own squad −150. Playing loud costs
    nothing: no penalty for the alarm or for being seen (staying unseen
    still earns its own bonus).
  - Points pop up on screen as you earn or lose them. The end screen breaks
    the score down.
  - **Medals:** one star for finishing, two at 2,800, three at 4,000. The best
    score per mission is kept.
- **Checkpoints:** each mission has four along the way, plus one when you take
  the intel. One is saved when you reach it, as soon as nobody is shooting at
  you. Die and you can retry from it; close the app and CONTINUE picks up there.

- **Campaign:** two missions, picked on the title screen with ‹ ›.
  1. **Operation Dust Gate:** a walled desert compound (140 × 120 m) with a
     dry riverbed to the west and a small town outside its south-east corner.
     - **Inside the walls:** the HQ (ledger in the commander's office), barracks,
       mess hall, comms shed (radio), warehouse, motor pool and garage,
       gatehouse, a water tower and the parade ground.
     - **Outside the walls:** rock outcrops, scrub, ruined buildings, shepherd
       huts, burnt-out vehicles, a sandbagged checkpoint on the south road
       and a mortar pit by the helipad.
     - **On the parade ground:** shipping containers, sandbag positions,
       tents, a fuel depot, a vehicle shed, a latrine block and supply
       stacks: cover everywhere, so crossing it is a choice of routes.
     - Rocks block you and bullets, but you can see over them. Sandbags are
       the same, and soak up almost every round.
     - **The main south gate** is watched from the gate tower.
     - **Other ways in:**
       - a collapsed stretch of the west wall hidden in thick scrub;
       - the storm drain from the riverbed (its water is live until you pull
         the breaker in the pump house);
       - a breaching charge through the mud brick: the barracks' back wall,
         the east wall from the town, the HQ's east offices, or the north
         wall by the motor pool (a quick way out to the helipad).
     - Download the ledger, optionally cut the radio, and extract at the
       helipad north of the walls.
  2. **Operation Night Tide:** Port Harrow, a container harbour, at night, in
     the rain (150 × 110 m). The broker who ships the cell's guns is loading a
     shipment onto a freighter, and his men are holding a journalist.
     - **Two jobs, in any order, and a bonus:**
       - **Free the hostage** in the warehouse office: stand by her for 2 s.
         She then follows close behind you, ducks when you do or when there's
         shooting, and waits while you're down. She can be hit and go down
         like your squad (revive or drag her). If she dies, the mission fails.
       - **Take the broker alive (bonus, +800).** You can leave without him,
         so the checklist never waits on him. He walks between the harbour office and
         the ship with two bodyguards, and isn't marked until you've had a
         good look at him through your sights. With his guards gone or far
         off, at gunpoint within 7 m, he gives up; tie him and he comes along.
         If it goes loud he runs for the ship, and once aboard he's gone
         (−500). Killing him still earns +200; capturing him earns +800.
       - **Blow the shipment:** set a charge on each of the three weapons
         containers in the crane yard (stand at each for 3 s). Once all three
         are set and you're 15 m clear of every one, a **DETONATE** button
         appears. The containers become burnt-out wrecks you can climb through.
     - **Night:** it's dark outdoors except under lamp posts, in the two
       searchlight beams, by fires and in rooms with the power on. In the dark
       a guard sees you only at 9 m. A one-time NIGHT tip explains this when the
       mission starts. Guards carry flashlights, so you see
       where they're looking. Cut the substation and the yard lamps go out.
     - **Weapon light (LIGHT button, centre of the controls above FRAG; works in
       every mission):**
       - It switches your light and your squad's together.
       - On, you see in the dark, but any guard looking your way sees you
         as far as he would by day.
       - Off, in the dark (night outdoors, or a room whose fuse box is cut) a
         guard has to be within 9 m (7 m in a dark room) to make you out.
         You only see a little round you.
       - It starts on at night and off by day. Muzzle flash still gives you
         away.
     - **Searchlights** sweep the yards. Get caught in a beam and the nearest
       guards are sent to look. Shoot the lamp out (+100) or cut its power.
     - **Rain** muffles footsteps outdoors to about half.
     - **Exfil by boat:** once the hostage is free and the shipment's gone,
       stand on the end of the east jetty. A boat noses in; everyone, the
       hostage and a captured broker climb aboard at the bow. It never leaves
       without the hostage.
     - The ship's manifest on the bridge is an optional bonus (+300).
     - **Keeping the hostage safe** (any mission with a hostage): once she's
       free, the SQUAD panel shows a **HOSTAGE** chip.
       - **GUARD HER SOMEWHERE SAFE** hands her to a squadmate (the medic if
         there is one). They pick a spot within 12 m: out of the guards'
         sight, out of the light, under a roof if there's one, against a
         wall. They lead her there and hold it, crouched, fighting from
         cover.
       - **BRING HER TO ME** has them bring her back.
       - If her guard goes down, she stays hidden where she is until you
         reach her.
       - When the boat comes, they both run for it.
     - **What becomes of the broker matters:**
       - captured and brought out on the boat: nothing more to do;
       - killed: earns the side mission **Ash Trail**;
       - escaped: earns the side mission **Riptide**.
     - Tiles: water (`W`), shipping containers (`n`, a different colour per
       box), steel deck (`m`), chain-link fence (`l`, see and shoot through).
     - 28 hostiles plus the broker, a sniper on the bridge wing, two heavies
       and a dog handler. Six checkpoints.
- **Side missions** (a **SIDE MISSIONS** row on the home screen): separate
  from the campaign, each earned by how a main mission ended. They only
  appear once main mission 3 is done; until then they don't show at all.
  Ones you haven't earned are stamped CLASSIFIED. While we develop, they're
  all visible and open (`Campaign.ALL_OPEN`).
  - **Ash Trail** (the broker was killed): his lieutenant's hillside villa,
    by day.
    - Open the safe in the study (6 s) and take the drive.
    - Once the alarm goes out they start burning it: 75 s to get there, or
      the mission is lost. Cut the radio in the guard house first and the
      alarm never goes out.
    - Ways in: the front gate, a gap in the north-west wall, a guarded
      service gate in the east wall, or a charge through a thin wall.
    - Optional: take the lieutenant alive (if it goes loud he runs for his
      car in the garage).
    - Out by helicopter from the pad on the ridge.
  - **Riptide** (the broker got away): his freighter at anchor in a storm.
    - Come up the stern ladder and take him from the owner's suite, alive
      or dead.
    - If it goes loud he runs for the lifeboat. If he reaches it, he's gone
      and the mission is lost.
    - Crouch to crawl the air duct from the south deck straight into his
      suite.
    - Optional: the ship's radio and the cargo manifest in the forecastle.
    - The boat comes alongside the bow, through a gap in the rail.
  - **Cold Trail** (the Whiteout commander got away): over the pass on foot,
    at night, in a blizzard, for a snowmobile at a hut over the border.
    - He's a little way ahead and walking, resting now and then. His boot
      prints show in your torch beam; they fill in after a few minutes, faster
      in a whiteout. The objective line says how far he is from the border.
    - His rearguard is strung out along the trail: a dog handler, a sniper on
      the ridge above the footbridge (a fallen log further south is another
      way over the gorge), and the border gate's searchlight. Crouch to crawl
      the culvert under the wire south of the gate, out of its light.
    - If it goes loud near him he runs. At the hut the snowmobile takes him
      25 s to start (half that if he ran): stop him, or he's gone and the
      mission is lost. Taking him alive is a bonus; so is the hut's radio.
    - Out by helicopter from the clearing south of the hut.
    - Catch him and **Safe House** opens; kill him and **Dead Drop** does.
  - **Safe House** (the commander taken alive, at Whiteout or Cold Trail): he
    gave up Ash Meridian's safe house in Kerem, the town below the pass. A
    night raid for the trigger paperwork in the office at the back.
    - The streets have townspeople in them. If they see you armed they scream
      and run, and guards nearby come to look. Point a gun at one up close and
      they freeze. Killing one costs 600 points.
    - Once the alarm's up they burn the paperwork: 80 s to get it.
    - Old damage in the compound's east wall: a charge opens it, loudly.
    - A sniper in the church tower, a heavy in the courtyard. Optional: the
      safe-house radio. Out by helicopter from the field east of town.
  - **Dead Drop** (the commander killed, at Whiteout or Cold Trail): his
    codebook names a dead drop in an old railway yard, at dawn.
    - Cross the tracks between the boxcars to the station; the message is in
      the parcels office, where a courier waits with two guards. A charge
      through its thin back wall gets you in from behind the station, loudly.
    - Snipers in the water tower and the signal box, a dog handler, a heavy at
      the east gate. If it goes loud the courier runs for his car there:
      taking him alive is a bonus, losing him costs points but not the
      mission. Optional: the yard's radio in the shed.
    - Out by helicopter from the north-east corner of the yard.
- **Unlocking missions by score:** a mission opens once your **career
  points** (your best score on every mission, added up) reach its threshold,
  not when you finish the one before. Night Tide needs 2,000. A locked
  mission shows a LOCKED stamp with the points needed, and the end screen
  says how far off the next one is. While missions are still being built,
  every mission is open (`Campaign.ALL_OPEN = true`); set it to false for
  release.
- **Level 3:**
  3. **Operation Whiteout:** Kerem Pass, a mountain pass at dawn in a
     snowstorm (150 × 120 m). A three-truck convoy carries a stolen warhead
     trigger through the pass: a lead truck, the armoured truck with the
     trigger and the convoy's commander, and a rear truck.
     - **The convoy** sets off 4 minutes in (45 s after the alarm, if that's
       sooner, and you're told when it's been warned) and drives the road from
       the west edge to the east edge. If it gets through, the mission is lost.
       Cut the relay radio first and nobody can raise the alarm to warn it.
     - **Stop it any way you like:**
       - lay a mine on one of three marked road spots (3 s each);
       - set a charge under the bridge and blow it with DETONATE;
       - shoot the fuel drums on the avalanche shelf, which buries the road
         in snow;
       - shoot up the lead truck's engine.
     - Anything under the avalanche or on the falling bridge is wrecked. If
       the armoured truck is destroyed before you have the trigger, the
       mission is lost.
     - With the bridge down you can still cross the gorge on foot: two narrow
       footbridges span it, one far north and one far south.
     - **Once it stops**, every crew climbs out and comes for you, including
       the commander. Capturing him alive is optional, and he runs for the
       far end of the road.
     - **Cut into the armoured truck's back doors** (5 s) for the trigger.
     - **Then hold for 90 s** until the helicopter reaches the frozen lake,
       while reinforcements come up the road from both ends in three waves.
       Cut the relay station's radio on the ridge first, and only two smaller
       waves come, later.
     - **Snow:**
       - you and your squad leave footprints, and a patrolling guard who sees
         fresh ones follows the trail;
       - every 75 s a whiteout rolls through for 25 s, and nobody, on either
         side, sees more than about 8 m in it.
     - Stopped trucks are solid, so routes go round them.
     - Finishing Whiteout is what reveals the side missions.
- **Loadout** (title screen), with a picture of every weapon and part (the
  newer ones generated with Higgsfield) and **EQUIP** and **CUSTOMIZE**:
  - **Primary:**
    - assault rifles: KESTREL AR, TALON-7, ORCA 556, VALKYRIE 762;
    - SMGs: HORNET MX, WASP-45, SPECTER V, WARDEN PDW;
    - LMGs: ANVIL-60, BRUTE 249;
    - sniper rifles: HALCYON .338, WRAITH DMR, LANCE .50;
    - shotguns: BREAKER-12, MAUL-8, RAMPART AUTO, COACH SxS.
  - **Secondary:** VIPER-9, MAMBA .45, RATTLER MP, FANG knife, MACHETE.
  - **Two tacticals:** frag, flash, smoke, decoy, incendiary or breaching charge.
  - Customizing fits optics, muzzles, magazines and underbarrel parts, each
    with its own picture.
  - It sounds like an armoury:
    - picking a weapon rattles it and equipping racks the bolt;
    - optics slide onto the rail and clamp, muzzle parts screw on,
      magazines seat, and grips, lasers and bipods clamp;
    - taking a part off unclips it, and tacticals jingle.
  - Every menu button blips like an old console: a click, a lower blip for
    back, and a rising chime for deploy and continue.
- **The alarm:** in every mission with a radio (all but Night Tide), a guard who
  spots you takes 5 s to call it in, and you hear him on the radio: squelch and
  garbled talk. Stop him in time and nothing happens. Once the alarm's up, a
  siren wails softly over the whole area, ring after ring, until you destroy the
  radio. The guards keep searching either way.
- **Silent kills:** a suppressed shot carries only 2.5 m. Only a guard who
  sees his mate drop, or later finds the body, reacts; nobody else hears a
  thing. Your squad's rifles are suppressed too.
  - A suppressed gun sounds suppressed: a dull cough and the clack of the
    action, not a crack. Rifles and shotguns cough deeper than pistols and SMGs.
- **Bubbles and voices:** when anyone notices something or speaks, a small
  speech bubble pops up over their head, outlined in their team colour:
  - **!** they've spotted someone, with a ring pulsing out around them;
  - **?** they heard or saw something;
  - **…** chatter;
  - a grenade, a man down, or a ✓.

  Everyone speaks with a real recorded voice (3,592 lines; see
  [voice/README.md](voice/README.md)). Each squadmate has their own voice,
  mixing English with their own language, and comes over the radio one at a
  time with a subtitle. Each answers your orders with lines of their own and
  chats in quiet moments. The enemies have 13 voices in several accents and
  languages, are heard from where they stand, and mutter on patrol. You
  don't speak. Options → Voices switches to the old made-up Sims-style
  babble, or off.
- **Your squad (the roster):** twelve soldiers, each with a name, a country, a role
  and a look: KNOX, SABLE and ECHO (pointmen), VEGA and HAWK (snipers), NOVA and
  WREN (medics), ROOK, BISHOP and JUNO (gunners), DRAKE and FLINT (breachers).
  FLINT (Faisal Al-Harbi, Saudi Arabia) is a combat engineer who speaks Saudi
  Arabic, so he can translate for Dust Gate's guards; JUNO (Isabel Reyes, the
  Philippines) is a machine gunner who talks in English, Tagalog and Cebuano. Pick **3** on
  the **SQUAD** screen (from the menu or the briefing) to go in with you.
  - Roles matter: medics revive twice as fast, snipers see furthest, the
    pointman takes flanks, the gunner holds corridors, and the breacher leads
    every BREACH and brings two extra flashbangs.
  - **A squadmate who dies is gone for good.** It's saved the moment it
    happens: retrying, a checkpoint or quitting doesn't bring them back. With
    fewer than three left you go in with who you have, and alone with none.
  - The fallen stay on the squad screen stamped KIA, and are listed in the
    Service Record. **OPTIONS → RESET CAMPAIGN** wipes everything and brings
    them all back.
  - Bringing everyone home is worth +500 ("No one left behind"); each one lost
    costs 500. The debrief shows who came home.
  - Everyone is drawn short, chunky and a little blocky, with idle breathing
    and blinking on the squad screens.
- **Squad orders:** you lead. Tap **SQUAD** (bottom right of the view) and pick
  an order. It shows in a bubble over your head and the squad answers with a ✓:
  - **SILENT:** hold fire unless the enemy already knows you're there or you
    open up, and move crouched. **LOUD:** fire at will.
  - **ON ME:** stay close. **SPREAD:** fan out wide, and fight from cover.
  - **HOLD:** stay where you are and defend from cover (duck behind
    something, lean out to shoot). **PUSH:** take point ahead of you and close
    in on the enemy.
  - **COVER ME:** stop where you are and shoot anything that shows itself,
    while you move up. **GO THERE:** go to the spot you're looking at (up to
    25 m, short of the first wall) and hold it. **REGROUP:** the ones with you
    drop everything and run back to you, then stay close; anyone off on a job of
    their own (round the other door, out ahead, watching a way, after a marked
    man, guarding the hostage) keeps at it. **REGROUP ALL**, beside it:
    everyone, wherever they are, back to you (the hostage too). It's greyed out
    ("NONE AWAY") unless the squad's split.
  - **SUPPRESS** (beside PUSH): those it's for put rounds down where you're
    looking for 8 s; anyone within 4 m of where they land keeps his head down
    and shoots wild.
  - **BOUND** (beside SPREAD): leapfrog up the way you're looking. Two groups
    (two fire teams, or the squad in halves): one moves 8 m up ("Moving!")
    while the other covers ("Covering!"), then they swap, to the far end, where
    they hold.
  - **ON MY MARK** (beside HOLD): what you set up from now waits for your GO:
    a breach stacks up and holds at the door, and MARK lines a man up for one of
    them (up to three), who gets a clean shot and holds it ("Ready"). Then
    **GO** (the same chip, or the orange GO under MARK): every breach goes in and
    every lined-up man is taken at once. Two teams on two doors, one GO.
  - **FLANK DOOR:** near a building with two ways in, a squadmate (the pointman
    if he's up) goes round to the other one and waits there; when you go in,
    open fire, or they spot you inside, he goes in from his side. A door with a
    live cable (or its electrified water, or fire) outside it is never the other
    way in, and he never waits on one: cut the power and the door counts again.
  - **BREACH:** at a closed door, the squad stacks up either side of it; one
    kicks it open and throws a flashbang in (the squad carries two), then they
    go in. Out of flashbangs, they go in straight after the kick.

  FLANK DOOR and BREACH are greyed out, with what they need, when there's no
  door for them.

  The SQUAD button always shows the standing orders, for example
  "SPREAD · SILENT" (with the team, "BRAVO · HOLD · LOUD", when you've picked one).
- **Fire teams:** split the squad into up to three teams: **ALPHA** (with you),
  **BRAVO** and **CHARLIE**.
  - In the ops room, each picked soldier's card has a team badge; tap it to move
    them on (A → B → C). **SPLIT FOR ME** splits them by role (the pointman or
    breacher leads BRAVO, the sniper and medic stay with you); **ONE TEAM** puts
    them all back. The plan is saved with the career.
  - In the field, the same badge sits on each picture in the SQUAD panel: tap it
    and you tell them ("You're Bravo"), they answer. So a squad that went in as
    one can still be split when the plan changes.
  - Once split, tabs left of the pictures pick who your orders go to: **ALL**,
    **ALPHA**, **BRAVO**, **CHARLIE** (each with how many are in it). You say the
    team's name first ("Bravo,"), then the order.
  - Each team has a leader (the pointman, else the breacher, gunner, medic,
    sniper), shown on the map as "BRAVO LEAD", with a ring in the team's colour
    round each one sent off. Leaders give orders of their own: "On me, move"
    when you send them somewhere, "In position" when they're there, "Get down,
    find cover!" when they're caught on the way (the team stops and fights from
    cover, then goes on once it's quiet), "Hold here" after. Far from you, a
    leader passes your order on ("You heard him"). A soldier going for a downed
    mate under fire calls "Cover me!" and the nearest one does. One team seeing
    a hostile heading for another calls it ("Heads up, one coming your way") and
    that team turns to face him.
  - **OTHER WAY** (right of GO THERE, for BRAVO or CHARLIE; greyed "PICK A TEAM"
    otherwise): the team goes the long way round, by another way in. On its way
    somewhere, it keeps the spot and takes another route; otherwise it goes to
    the spot you're looking at. The route avoids the direct one (another door of
    the building there, or out round the side; never by a door with a live cable
    or fire outside it, nor through a point on one); the point it goes round by shows
    on the map ("BRAVO · THIS WAY") until it's past. No other way there: it says so.
    Command says it ("Bravo, go the other way round", whispered while silent) and
    the team answers, each in their own voice.
  - The team tabs sit under the pictures, between the two columns of orders (just
    the letter and how many, "B 2", on a narrow screen).
  - A team you sent off counts as away: REGROUP (to everyone) leaves it be;
    REGROUP with that team picked brings it back; REGROUP ALL brings everyone.
- **Talk to one of them:** with SQUAD open, each squadmate's picture shows
  along the top. Tap one:
  - **GO AHEAD:** they creep out the way you're facing: not just to the spot
    you're looking at (often the nearest wall), but round whatever's in between
    and on out that way, as far as 30 m. There they have a slow look round that
    way, tell you what's there ("one, facing away", "clear"), and the
    guards they saw show on your screen for 15 s. Spotted, they run back.
  - **WATCH THERE:** they stay put watching the way you face, until the next
    squad order.
  - **YOU OKAY?:** an honest answer: fine, hurt, grieving, or pleased.
  - **HOLD DOOR:** they go to the nearest door (within 8 m), stand a step back
    on your side of it and watch it, until the next squad order.
  - **HIDE BODY:** they drag the nearest body nobody's found yet (within 15 m)
    to a tucked-away corner 3 to 12 m off, out of every guard's sight, then
    come back to you.
  - **HUSH**, beside the pictures: the whole squad stops chatting (each nods;
    no remarks or reactions either), and the button shows **HUSHED · FOR NOW**.
    Nobody says "talk freely": it lifts by itself once the reason's gone, after
    two minutes, once you've moved on 35 m from where you said it or left the
    building you were in, or when a fight breaks out (a guard searching about
    doesn't lift it). Tap it again to start it over from where you are. They
    still answer you, report back, call contacts and mourn a fallen mate.
- **The squad talks among themselves:** in quiet moments (no fight, no
  guard close), two of them chat: about each other, a joke, where they are
  (snow, sand, the dark, the rain), or the story between some of them, which
  moves on as the pair goes through more together (missions won side by side,
  picking each other up; saved). They react to what just happened (a revive,
  a close shot, a breach), and when one dies for good, the one closest to
  them says something. Until these lines are recorded they play as babble
  with subtitles.
- **Ammo and guns off the dead:** walk over a body and you take its spare
  rounds, but only if they fit a gun you carry (a shotgunner's shells only if
  you have a shotgun). Standing over a body with a gun you don't have, tap
  **TAKE GUN** (bottom left, beside LIGHT, clear of the view) to swap it for the gun in your hands; yours stays on the body,
  so you can swap back.
- **No footstep sounds.** Guards still hear your steps (louder in water and on
  broken glass), but you don't.
- **Chemistry and physics:**
  - Grass, desert scrub, wood floors, carpet, crates, doors and spilled fuel
    burn, and fire spreads between them. Sand, stone and water never burn.
  - Water puts out fire and anyone who's burning; burning soldiers run for it.
  - Shot fuel drums leak, can catch fire and then explode. Explosions set off
    other drums nearby.
  - Gas cylinders fly off like rockets when the valve is shot, then explode.
  - Blasts throw people, bodies, boxes and drums around, smash glass and
    crates, and blow doors in. Fire burns doors and crates away.
  - Glass shatters when it's shot (loud, and you can climb through after).
    Crates break under fire.
  - Walking into boxes pushes them.
  - **Penetration:** rounds go through doors, crates, hedges, car bodies and
    thin walls if they have the punch, losing damage each time. Pistol rounds
    stop at a door. Rifle rounds go through doors, crates and hedges. 7.62 and
    up get through car bodies and thin walls. The .50 goes through all of it.
    Pellets stop at the first thing they hit. Real walls stop everything.
  - **Thin walls** (office partitions, mud brick) look lighter than real
    walls. A breaching charge or a grenade right against one blows a hole
    you can walk through.
  - **Doors** can be shot apart; a close shotgun blast takes one off.
  - **Breaching charge:** stand at a door or thin wall and use it. It goes off
    after 2.5 s, so step to the side. Everyone in the room beyond is thrown,
    stunned and hurt; on your side it's only a jolt.
  - **Electricity:** each building's lights run off a fuse box on the wall.
    Stand at one for about a second to pull the breaker quietly; the rooms
    on its circuit go dark. In the dark, guards see only about 7 m, by
    flashlight (you can see their beams), and are slower to make you out,
    unless you fire an unsuppressed gun. They notice the lights going out,
    and the nearest one walks over to switch them back on. Shoot the box
    instead and it's smashed: dark for good, but loud. Your squad has night
    vision.
  - **Live cables** lying on the floor shock anyone who touches them, and
    any water they're lying in too, until their fuse box is cut. Guards and
    your squad walk round them.
  - Guards hear footsteps in water and on broken glass from further away.
- **Squad roles:** each squadmate has a job and the suppressed gun for it,
  shown next to their name.
  - **Sniper** (scoped WRAITH DMR): hangs back, sees 26 m, fires precise
    single shots.
  - **Pointman** (SPECTER SMG): does the knife work.
  - **Medic** (KESTREL): patches people up 1.7× faster and goes to the downed
    first.
  - **Gunner** (BRUTE LMG): long bursts.
  - The squad is sniper, pointman and medic. Bring a sniper rifle yourself
    and the gunner replaces the sniper.
- **Aiming:** drag the right stick to aim, and the shot goes when you lift your
  thumb (single and burst; a knife stabs). Automatic guns fire while the stick is
  pushed past the dashed ring. A quick tap on the stick snaps onto the nearest
  hostile you can see and fires.
  - **Fine aim:** small, slow thumb moves turn you by less than half as much, for
    small corrections. A quick swing points you straight where your thumb is.
    Turning slows further while the aim is on a hostile (sticky aim).
  - **The aim cone** shows where your shots can land. Holding still for half a
    second tightens it by more than half, and crouching tightens it more. Moving
    and each shot open it up again. It turns red when a hostile you can see is
    inside it.
  - **Aim assist:** with Assist on High (the default), the aim settles onto a
    hostile you can see within about 6 degrees. Low pulls it part of the way.
    Off leaves it alone.
  - **Hit marks:** where your shot lands, a white mark shows a hit, gold a
    headshot, and a red cross a kill, each with its own tick.
  - **Options:** FIRE (lift thumb / push out, the old way), AIM SPEED (slow /
    normal / fast) and AIM ASSIST (off / low / high).
- **Mark a target:** look towards a hostile (within 40 m, about 40° either side
  of the way you face) and tap **MARK** (bottom left). He needn't be in plain
  sight: behind a wall, a barrel, a truck or round a building's corner is fine,
  as long as you know he's there: you saw him in the last 20 s, a scout showed
  him to you, or one of the squad can see him. (One in plain sight you can
  just shoot.) A red reticle marks him, and the squadmate best placed takes him down
  silently:
  - if he hasn't noticed you, nobody shoots him from where they stand. The
    pointman (or whoever has the shortest way round) leaves his spot, creeps
    up crouched, gets round behind him and takes him down by hand. He
    switches to his gun only if the target spots him on the way in.
  - only a guard who's already fighting is shot straight away, by whoever
    has a clean line (the sniper first). Behind cover with nobody having a
    line on him, whoever can get to one quickest goes and finds it.
  - **Sneaking in:** if any guard is looking his way, he doesn't push on.
    He gets behind the nearest cover from that guard (or freezes, crouched),
    shows **WAIT**, and holds until the guard looks elsewhere, then carries
    on. He gives up after 30 s of waiting.
  - The rest of the squad leaves a marked target to the one sent for him.
  - The mate answers "On it"; the button shows who's on it. The kill earns
    150 leadership points.
- **Roofs:** buildings are roofed over. You can't see inside one, or who's
  in it, until you step in, and then its roof comes off.
  - **You can still see the ways in from above:**
    - doors, blown holes and broken windows in the outside wall are cut out
      of the roof, so the real tile shows, with a step in front of each
      door;
    - intact windows show as a glass strip along the roof's edge;
    - thin (breachable) walls show as a cracked, patched strip.
  - When a room's power is on, warm light spills out of its doors and
    windows onto the ground. That shows best at night, and it goes dark
    when you cut the fuse box. Squadmates inside
  other buildings show as blue dots on the roof, and a hostile firing at you
  from under one shows as a red pip.
- **Takedown from behind:** get within about a metre of an unaware guard from
  behind and a **TAKEDOWN** button appears, whatever you're holding. It's a
  quiet kill that only someone right next to it would hear.
- **Wounds:** where a round lands matters. Head hits do double damage. Leg
  hits make you limp (65% speed) and arm hits shake your aim, for the rest of
  the mission. Wounded soldiers show a bloodied dressing.
- **Down, not dead:** you and your squad go down instead of dying (unless it's
  overkill, like a blast right on top of you). A downed soldier has 30 s
  before bleeding out, and any further hit finishes them.
  - **Reviving:** stop next to a downed mate to patch them up (2.5 s, back up
    with 35 health). Keep moving and you drag them along, so you can pull
    them into cover first, like in Battlefield. Sprint to let go.
  - **Your squad does the same:** the nearest one comes for the downed. If any
    guard can see the spot, they drag them behind cover and then patch them
    up. In a fight they only drop everything for you.
  - **If you're down,** the squad comes for you. You're only lost if there's
    nobody left on their feet.
- **Surrender:** a guard on his own who's hurt, or caught off guard at a few
  metres, may give up when you have him at gunpoint (aimed at him, within
  6 m). He puts his hands up (white-flag bubble). Walk up to him to tie him;
  that counts as captured. Or leave him to the squad: with nobody to fight, the
  nearest free squadmate (within 14 m, or 5 m of a spot he was told to hold;
  not the one on a flank or a breach, or the hostage's guard) walks over and
  ties him, the same 1.5 s as you ("KNOX tied him up"). Leave him unwatched for 10 s and he picks his gun
  back up. Your squad doesn't shoot guards who've given up.
  - **What's said:** you (Command) order "Hands up! Now!" (whispered while SILENT) and he shouts he gives up.
    A few seconds on, a frightened man pleads ("I got a family, man! Two kids!"); an old hand threatens
    instead ("You won't get far"). Tying him, you tell him "Don't move. It's over." and he complains; a
    squadmate who ties him says so ("He's secure."). Left alone, he mutters just before he goes for his
    gun: a last warning if you're close enough to hear.
  - **Answering him:** if you have him covered yourself (within 10 m), you answer a plea ("Then do as
    you're told, and you'll see them again."). Calmed, he stays put three times as long unwatched, and a
    frightened man may tell you where his mates are: you ask "Who else is out there? Talk." and he
    answers ("Two more! Over that way! That's all I know, I swear!"); up to two within 40 m go on your
    map for good.
  - **Fakes:** now and then an old hand only pretends (never a heavy). He waits until one of you comes
    within 3 m, or looks away within 7 m, mutters, and goes for his gun 0.7 s later.
  - A guard down wounded calls for help now and then ("I'm hit! Get me outta here!"), the mate who comes
    for him shouts "I got you!", and a man who breaks and runs yells it ("I ain't dyin' here!").
- **Guards sound like where they are:** each mission has its own mix of enemy
  voices (`Level.enemyVoices` in `core/Tongues.kt`). Dust Gate's guards are
  mostly Iraqis speaking Arabic, with a few English-speaking hired guns; the
  villa's are Spanish-speaking; the mountain, the silo and the railway are
  mostly Russian. Each guard keeps one voice for the whole mission.
- **Translators:** a squadmate who speaks a guard's language (Echo: Arabic,
  Hawk: Hindi, Vega and Bishop: Spanish, Sable: French) and is within 20 m
  tells you in English what he just said (heard something, coming for you,
  flanking, giving up, reaching for his gun). With her near a calmed
  prisoner, Command asks her to question him, she asks in his language, and
  his answer is relayed. Menus stay in English.
- **Who to take:** the squad screen, opened for a mission, marks the
  squadmates suggested for it (★) and says why: someone who speaks the
  guards' language, then the roles the ground needs (`Level.squadTips`). It
  warns when nobody standing speaks it. The briefing lists them next to
  GOING IN, green when already picked.
- **New hostiles:**
  - **Heavy:** bigger, in plate armour with a visor, carrying an ANVIL-60.
    His armour soaks most of a body hit until it's shot off, and heavier
    rounds get more through (pellets barely scratch it; the .50 ignores
    it). Head shots ignore it. He walks at you firing long bursts, doesn't
    hide or flank, shrugs off most of a flashbang and blasts, and never
    surrenders.
  - **Sniper:** holds an overwatch spot and sweeps a narrow arc. He sees
    28 m (less in the dark), much further than other guards, and the red
    laser on his rifle shows exactly where he's looking. Once he's on you
    the laser steadies and brightens for 1.6 s before he fires, so move.
    Smoke blinds him like anyone else.
  - **Dog handler:** a rifleman with a dog at heel. The dog doesn't need to
    see you: it smells anyone within 9 m, in the dark, through smoke,
    behind it. It barks and points, which brings the handler and anyone
    who hears; then it runs you down and bites (leg or arm wounds).
  - **Dust Gate's guards are different every time.** Each group guards
    something (the ledger, the HQ hall and doors, the radio, the motor pool,
    the barracks, the gates, the town), and each run picks how many and which
    of their spots, facing what they guard. A few of the patrol rounds are
    walked each time, either way round, from anywhere along them; the dog
    handlers take two of three dog rounds. Pairs stand chatting, and if one
    goes missing the other notices after a few seconds and goes to look.
    While nobody knows you're there, the shift changes: an off-duty man walks
    out to take over a post and the one he relieves goes back to bed. The
    heavies always hold the HQ hall and the motor pool (not always the same
    corner), and the snipers the two towers (not always facing the same way). At Night Tide a heavy
    holds the quay and another the warehouse door, a handler walks the fuel
    tanks and the sniper watches the quay from the bridge wing.
- **No two guards alike.** Every guard rolls his own hidden abilities at the
  start of a mission (`core/Traits.kt`): how straight he shoots, how fast he
  reacts, how much he takes (80 to 125 health, and whether a hit sends him to
  ground), his nerve under fire, how careful he is, and how far he sees and
  hears. Nothing on him shows it: a green recruit and a veteran look the same
  until the shooting starts. Later chapters have more veterans and fewer
  green ones; a VIP's bodyguards are picked men. Snipers are steady and
  patient, shotgunners quick and reckless, heavies tough and hard to rattle.
  Some wear a soft vest under the shirt (never shown) that takes a fifth off
  a body hit.
- **Guards look after themselves in a fight** (`EnemyBrain`):
  - They fight from cover, and prefer a wall or a truck to a crate or a table
    that rounds go through. They lean out from more than one spot (a careful
    man moves his peek after you've shot at him) and for longer or shorter
    looks depending on the man. Nobody fights from a doorway.
  - **Rounds cracking past** (or smacking into their cover) put heads down for
    a moment, longer for shaky ones, who also shoot wild or, too scared to
    lean out, **fire blind** round the edge.
  - **Cover to cover:** a bold man works up closer, one dash at a time, while
    his mates keep firing; a careful one keeps his distance. Reloading, a
    guard calls it and the man next to him leans out to cover him.
  - **Hurt badly,** a man with sense pulls back (asking for cover), somewhere
    hidden further back, patches himself up and comes back into it. The
    reckless (and heavies and shotgunners) fight on.
  - **Shot down, not always dead:** hit badly but not cleanly (not the head, not
    a blast, not a knife), a guard may go down wounded, out of the fight and
    bleeding out for 35 s. One of his mates with the nerve for it asks for
    cover, runs out, drags him behind cover and patches him up (5 s), and he's
    back on his feet with a third of his health. Shoot the one dragging him, or
    finish the wounded man from close (within 6 m; rounds go over a man on the
    ground further off). If he bleeds out, the kill is whoever put him down.
  - **Indoors,** a careful guard who hears trouble doesn't wander out to it: he
    sets up in a corner with his gun on the door. Having lost you, the careful
    hold their angle while a bolder mate goes to look.
  - **Morale:** when half of a group is down (two at least), the green and the
    shaky break: they give up if you're right there, otherwise run for it. The
    old hands dig in and get more careful.
- **Your squad fights the same way:** with you in a fight they get behind the
  nearest cover (within 5 m of you) instead of standing in the open, lean out
  from different spots, duck back behind it to reload ("Reloading! Cover me!",
  and the nearest of them covers), and, badly hurt (a third of their health or
  less), pull back to cover a few metres away asking for cover, and stay low
  there for a few seconds (or till they're patched up) before coming back.
- **Zoom out with the right gun:** the **VIEW** button (left of the weapon
  name) steps the view out and back, and pinching on the map zooms smoothly.
  - **How far each gun goes** (metres across; normal is 26):
    - pistols, SMGs and shotguns: 26 (no zoom);
    - rifles and LMGs: 29;
    - any gun with a 2.5× scope: 32;
    - an 8× scope: 36;
    - the HALCYON .338: 38;
    - the LANCE .50: 40.
  - The extra view reaches ahead of you, like looking down a scope, so your
    sides stay close.
  - **While zoomed out:** you walk at half speed and can't sprint, and the
    aim sways more unless you crouch. Aim assist helps more on small, far
    targets.
  - Pushing the stick into a run, or switching weapons, snaps the view back.
  - **Aiming steadily:** pushing the aim stick out to fire no longer drags
    the aim. Below the fire line the stick aims; past it, thumb drift under
    10° is ignored. Single shots, and any shot while zoomed out, wait until
    you're within 1.5° of the aim.
  - Bullets reach at least as far as you can see with that kind of gun
    (pistols 25 m, SMGs 30 m, rifles and LMGs 40 m); damage still falls off.
- **Knowing where the threat is:** the view shows 26 m across, pulling back to
  30 m while someone's onto you.
  - Every hostile off screen who matters gets a marker on the edge of the
    screen, pointing at him, with his distance.
    - **Red** means he can see you and is fighting (or it's a dog on your
      trail, or a sniper on you). It grows and flashes as he fires.
    - **Yellow** means he's getting suspicious, or your squad can see him.
  - Turn towards the marker to bring him on screen, instead of firing blind.
  - Nobody can see, smell or shoot you where a mission starts. Snipers watch
    the longest open view from their post, not the start.
- **Enemies:** everyone is always drawn where they really are, so nobody
  appears out of thin air. A loud noise sends only the three nearest guards
  to look; the rest stay at their posts, alert. Patrols walk set routes.
  - In a fight, riflemen duck behind cover and lean out to shoot, and keep
    firing at where they last saw you.
  - If you're dug in, one guard goes round the side (a **FLANK** bubble over
    his head) while the others keep you pinned. Watch your sides.

## Get the APK

1. Open the repository's **Actions** tab and click the latest **Build APK** run.
2. Under **Artifacts**, download **Siegeline-apk**. It's a zip file that
   contains the `.apk`.
3. Copy the APK to your phone and open it. You may need to allow "Install
   unknown apps" for your file manager or browser.

Every build is signed with the same development key in `keystore/`, so a new
build installs over the old one. This key is for testing only, not for
publishing on the Play Store.

To get a GitHub Release with the APK attached, push a tag such as `v0.1.0`.

## Controls

- **Left thumb:** move. Push the stick all the way to sprint. Sprinting into
  a door kicks it open, which is loud and knocks down whoever is right
  behind it.
- **Right thumb:** aim. Push past the dashed ring to fire.
- **CROUCH:** move slowly and quietly, with tighter aim.
- **RELOAD**, the two tactical buttons (what you picked in the loadout), and
  tap the weapon name to switch between primary and secondary.
- **AUTO / BURST / SINGLE:** fire mode. For single and burst fire, pull the
  aim stick back in before the next shot.
- Stand at the intel to download it, and at the radio to cut it (or shoot it).

## Build locally

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk

SCREENSHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
# rendered frames: build/screenshots/*.png
```

## Mission 4: Deep Well

Site 9, a Cold War missile silo under Vorsk Ridge, at night. It's a 220 × 170 m
map on four floors: the snowy surface, and under the mountain Level 1 (security),
Level 2 (labs and power) and Level 3 (the hangar, where the warhead sits by the
silo). Lifts and stairwells (yellow-and-black plates) join the floors. Stand still
on one for a moment to ride it, and the squadmates near you come along. Anyone
left behind finds their own way by the lifts. Floors are walled off by rock: you
don't hear or see what happens on another one. There are three ways in from the
surface: the main tunnel, the cargo tunnel and the air intake on the ridge (crouch
to climb in).

- **Keycards:**
  - The checkpoint guard carries the green card (the tunnel lift, the security
    room).
  - The security chief carries the amber card (the lift and stairs down to Level 2).
  - The red card (the hangar lift) lies on the director's desk.
  - A card holder you've spotted shows the card on his belt. Take it off him once
    he's dead, down or tied up.
  - The cards you hold are shown under the objectives.
- **Lockdown:** when the alarm goes up, blast doors slam down across the Level 1
  and Level 2 corridors and the hangar doorway. Crawl round them through the air
  ducts. You can only enter a duct crouched, and nobody outside can see you in one.
- **The power plant:**
  - Cut or smash the main breaker and Level 2 goes dark and every blast door fails
    open.
  - The backup generator brings the power back after 60 s, unless you wreck it too.
  - Card readers on doors fail open while the power's out.
- **Disguise:**
  - Next to a dead, downed or tied-up guard, a TAKE UNIFORM button appears.
    Hold still 2.5 s and you're in his uniform, and your squad holds where it is.
  - Guards take no notice of you at a distance. Within 4 m they grow suspicious
    slowly.
  - Running, crouching, aiming, firing or having a squadmate near you gives you
    away as fast as ever.
  - Once a guard goes alert on you, the disguise is blown.
- **Cameras:** cameras on Levels 1 to 3 sweep a narrow cone. Under a second of
  you, a squadmate or a body in view raises the alarm. Shoot them out, or pass in
  uniform. Nobody sees into the ducts.
- **The security room (Level 1):** be in it with nobody hostile left standing
  there. Every camera goes off, and the feeds show you every guard on whatever
  floor you're on, on the edge-of-screen markers.
- **Scientists (Level 2):** they don't fight. One who sees you runs for the nearest
  red alarm panel and raises the alarm by holding it. Shoot the panels first, or
  get close with your gun on him and he gives up. Killing one costs you 400.

- **Briefing:** the satellite only sees the surface. A line under the map names
  the floors below.

### The warhead and the way out

- **The countdown:** step into the hangar and the director starts arming the
  warhead. You have 3:00.
- **The panels:** four access panels on the warhead must be opened in the right
  order, 4 s standing at each.
  - The security chief's papers (Level 1) give panels 1 and 2.
  - The lead scientist's notes, or Dr. Voss himself tied up, give 3 and 4.
  - The panels show their numbers once you know them.
  - A wrong panel costs 30 s. If the clock runs out, the mission is lost.
  - The last 30 seconds beep, twice a second for the final ten.
- **The core:** disarmed, you carry its core: sidearm only, no running, no
  swapping weapons.
- **The purge:** the facility goes on alarm and lockdown, and gas creeps out from
  the warhead across the hangar and hurts anyone in it. The silo ladder opens:
  climb it to the hatch on the surface.
- **On the surface:** reinforcements come up the road unless you disabled three
  of the five trucks in the motor pool (stand by each a moment).
- **The helicopter:** with the radar's power out, it can land right at the silo
  hatch. Otherwise it's the LZ in the east valley.
- **The director:** he sits in launch control. Taking him alive is optional.

## Google Play bundle

`./gradlew :app:bundleRelease` builds `app/build/outputs/bundle/release/app-release.aab`
(targets API 36). It's signed with the Play upload key when one is available, either
`keystore/upload.properties` (storeFile, storePassword, keyAlias, keyPassword) beside its
`.jks`, or the same four as `UPLOAD_STORE_FILE`, `UPLOAD_STORE_PASSWORD`, `UPLOAD_KEY_ALIAS`
and `UPLOAD_KEY_PASSWORD` environment variables. Neither is ever committed. Set
`GITHUB_RUN_NUMBER` for the version code, which must go up with every upload.
