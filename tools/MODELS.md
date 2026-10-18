> **Note:** the game is drawn from above again, so it no longer uses these models in play. The weapon
> models (now in `art/models`) are kept to render the loadout pictures (see "Weapon pictures" below);
> the animated soldiers were removed from the app (they're in the git history, commit e8d0ba2).

# Generated weapon models

The weapons, grenades, suppressor and scopes in `app/src/main/assets/models` were generated with
Higgsfield (Meshy 6 text-to-3D, "standard" model type, textured) and converted with
`tools/glb2blm.py`. Positions of the grip, rail, bore and fore-end on each model are in
`app/src/main/java/com/breachline/game/gfx/GunModels.kt`.

To replace a model: generate a GLB, then convert it so the muzzle points along -Z (check the
`--preview` image: in the side view the muzzle is on the left), at its real length:

    python3 tools/glb2blm.py gun.glb app/src/main/assets/models/<name>.blm --rot 0,-90,0 --length 0.84 --preview side.png

| File | Weapon | Prompt (abridged) | --rot | --length | --tex |
|------|--------|-------------------|-------|----------|-------|
| hornet_mx | HORNET MX | compact 9mm SMG, black, straight 30-round mag, folding stock, top rail | 0,90,0 | 0.6 | 512 |
| kestrel_ar | KESTREL AR | 5.56 assault rifle, M4 style, black, curved mag, collapsible stock | 0,-90,0 | 0.84 | 512 |
| talon_7 | TALON-7 | 7.62 battle rifle, SCAR-H style, tan polymer, 20-round mag | 0,-90,0 | 0.95 | 512 |
| wasp_45 | WASP-45 | .45 SMG, UMP style, black polymer, 25-round mag | 0,-90,0 | 0.68 | 512 |
| anvil_60 | ANVIL-60 | belt-fed LMG, heavy barrel, ammo box, bipod, carry handle | 0,-90,0 | 1.04 | 512 |
| halcyon_338 | HALCYON .338 | bolt-action sniper, olive chassis, fluted barrel (came with a scope) | 0,-90,0 | 1.2 | 512 |
| breaker_12 | BREAKER-12 | pump 12 gauge, black synthetic stock and pump | 0,-90,0 | 1.0 | 512 |
| maul_8 | MAUL-8 | compact combat shotgun, wooden stock and fore-end | 0,-90,0 | 0.9 | 512 |
| viper_9 | VIPER-9 | 9mm pistol, Glock style, black | 0,-90,0 | 0.19 | 512 |
| fang | FANG KNIFE | tactical combat knife, black blade, rubber grip | 0,-90,0 | 0.3 | 256 |
| frag | frag grenade | olive fragmentation grenade with spoon and pin | 0,0,0 | 0.11 | 256 |
| canister | flash / smoke / decoy | grey stun grenade canister with spoon and pin | 0,0,0 | 0.13 | 256 |
| suppressor | suppressor | black rifle suppressor | 0,-90,0 | 0.17 | 256 |
| scope_2x | 2.5× scope | ACOG-style compact scope | 0,-90,0 | 0.16 | 256 |
| scope_8x | 8× scope | long sniper scope with rings | 0,-90,0 | 0.32 | 256 |

The red dot, compensator, choke, grip, laser and extended/fast mags are still drawn from simple shapes.

## The soldier (test character)

`assets/models/soldier.bls` is a generated, rigged and animated character:

1. Meshy 6 text-to-3D with rigging (24-bone humanoid, 1.8 m, A-pose): "realistic modern special forces
   soldier, tactical helmet, plate carrier vest with magazine pouches, multicam combat uniform, gloves,
   combat boots, empty hands" (it came with a rifle slung on the chest).
2. Its animation was stripped to leave the A-pose (`soldier_apose.glb`), uploaded, and re-rigged once per
   animation clip with Meshy rigging, so every clip shares the same rest pose:
   walk = Sneaky_Walk_inplace (671), idle = Idle (0), crouch = Cautious_Crouch_Walk_Forward_inplace (616),
   run = Rifle_Charge_inplace (654), death_back = Shot_and_Fall_Backward (183),
   death_fwd = Shot_and_Fall_Forward (184).
3. Converted with `tools/glb2skin.py`, which bakes every clip at 30 fps and retargets it onto the first
   skeleton through world-space bone rotations:

       python3 tools/glb2skin.py soldier.glb app/src/main/assets/models/soldier.bls \
           --clip walk=c_walk.glb --clip idle=c_idle.glb --clip crouch=c_crouch.glb \
           --clip run=c_run.glb --clip death_back=c_dback.glb --clip death_fwd=c_dfwd.glb

**More bodies.** Each extra soldier is one text-to-3D generation with rigging (25 credits); the clips above
are reused, retargeted onto its skeleton by the same converter:

    python3 tools/glb2skin.py operator.glb app/src/main/assets/models/operator.bls \
        --clip walk=c_walk.glb --clip idle=c_idle.glb --clip run=c_run.glb \
        --clip death_back=c_dback.glb --clip death_fwd=c_dfwd.glb

| File | Side | Prompt (all end "empty hands with no weapon and no rifle, standing in A-pose, game-ready character") |
|------|------|------|
| soldier.bls | squad | special forces soldier, tactical helmet, plate carrier, multicam uniform |
| operator.bls | squad | special forces operator, full beard, ballistic helmet with headset, ranger green uniform, coyote plate carrier, knee pads |
| mercenary.bls | hostile | one single mercenary soldier, human head with black balaclava and olive military cap, olive drab jacket, black trousers, black chest rig |
| guard.bls | hostile | armed compound guard, urban grey camouflage, black beanie, sunglasses, short beard, olive chest rig |

All-black outfits came out badly (two fused people, then no distinct head); say "one single" and keep
some contrast. The converter also turns each bone to the clips' rest direction first, so bodies that rest
with their arms at another angle still animate correctly.

Renderer3D.CHARACTERS lists which bodies each side uses; every soldier keeps the same one all mission.

In game the clip follows what the soldier is doing (cross-faded over 0.2 s). The generated crouch clip
hunched over too far, so it isn't used: crouching takes the idle or walk pose and lowers the hips with
leg IK (feet stay planted, knees forward, back nearly upright; `Anim.crouch`). Both arms are bent with
two-bone IK so the palms hold the weapon model; team armbands are drawn on the upper arms. If the file is
missing the game falls back to the built-in rounded soldiers.

## Weapon pictures

The loadout and customize screens show side-on pictures of the weapon models, rendered by

    python3 tools/gunshots.py app/src/main/assets/models app/src/main/assets/weapons

(muzzle to the right, transparent background, all at the same scale). Re-run it after changing a model.
The suppressor and scope pictures are placed on the gun pictures by WeaponPictures.kt, which finds the
muzzle, bore and rail on the picture itself; the other parts are drawn as simple shapes.
