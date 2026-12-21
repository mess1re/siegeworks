# Changelog

## 0.1.0-beta.12

Requires [Axiomata 0.1.0-beta.12](https://github.com/mess1re/axiomata/releases/tag/0.1.0-beta.12). Update both mods together. Siegeworks beta.11 needs Axiomata beta.10. Check [existing loads](https://github.com/mess1re/siegeworks/wiki/Updating) before opening an old world.

### Added

- French translation by [FireWolff273](https://github.com/FireWolff273) ([#6](https://github.com/mess1re/siegeworks/issues/6)).
- [Powder flasks and a wheellock spanner](https://github.com/mess1re/siegeworks/wiki/Handheld-Firearms).
- Ramrod storage on the arquebus.
- Ricochets for cannonballs and heavy bolts.
- Load limits and overload damage for siege engines.
- Villager Recruits can use firearms, refill powder flasks and follow strategic fire orders.
- RTS map orders on NeoForge 1.21.1. Both Forge and NeoForge now require RTS Command 0.1.0-beta.5 or newer for map orders.
- Optional dynamic lighting for gunfire, rockets and fuses with LambDynamicLights or Sodium Dynamic Lights.
- Optional knockdowns from heavy impacts with Visceral or Sable Ragdolls.
- Client and server options to hide structural cracks through Axiomata ([#5](https://github.com/mess1re/siegeworks/issues/5)).
- Per-engine deployment switches and a blueprint blacklist.
- Data pack support for materials on individual machine parts.
- API for protection, alliances, siege events and projectile impacts ([#8](https://github.com/mess1re/siegeworks/issues/8)).

### Changed

- The arquebus now uses a wheellock instead of a lit match.
- The Hand Cannon and Arquebus now require a powder flask.
- Reworked firearm models, loading animations and sounds.
- Reworked shield blocking and projectile penetration ([#9](https://github.com/mess1re/siegeworks/issues/9)).
- Reworked muzzle smoke, hwacha volleys, impact dust, debris and ricochet effects.
- Heavy impacts now push nearby creatures.
- Reduced the size of the battering ram.
- Updated draft harnesses and towing.
- Redesigned the drawing table and the Siege Engineer's Manual.
- Updated item textures and the drawing table model.
- New server configs default to `RESPECT_PROTECTION` for block damage.
- Improved performance when moving and towing siege engines.

### Fixed

- Startup crash with models that lack a root part ([#4](https://github.com/mess1re/siegeworks/issues/4)).
- Incorrect crafting recipe categories ([#7](https://github.com/mess1re/siegeworks/issues/7)).
- Return command crash and recruit pathfinding on NeoForge.
- Riders could fire a siege engine before capturing it.
- Recruits getting stuck while boarding, climbing ladders or following march orders.
- Missing walking animations for hitched animals with Sable installed.
- Siegeworks advancements failing to load on Minecraft 1.21.1.

## 0.1.0-beta.11

### Added

- Fabric builds for Minecraft 1.20.1 and 1.21.1.
- [Hand Cannon and Arquebus](https://github.com/mess1re/siegeworks/wiki/Handheld-Firearms).
- A casting table and calibre-specific iron ammunition, plus stone cannonballs.
- The Siege Engineer's Manual and advancements.
- Banners for the trebuchet.
- Epic Fight support for handheld firearms, the forked pole and siege ladders; Better Combat support for firearms.

### Changed

- Reworked projectile impacts, secondary fragments and damage to siege engines.
- Ammunition size and stack limits now depend on calibre.
- Updated smoke animations and bolt recipes.
- Requires Axiomata 0.1.0-beta.10. Custom physics profiles need conversion to format 3; see [Updating](https://github.com/mess1re/siegeworks/wiki/Updating).

### Fixed

- Compatibility issues on Mohist and Arclight hybrid servers.
- Ladder climbing and exiting on servers, including Epic Fight compatibility.
- Towing, movement on supporting structures, aiming, camera behaviour and model collisions.
- Construction labels and HUD rendering.

## 0.1.0-beta.10

### Added

- Engine profiles set `burnRate`, the share of health a fire takes each second.
- Engines left under the open sky weather after 20 in-game days, sooner in the rain: their wood fades and they lose 35% of their health, never dropping below 1. A repair of at least that much makes them fresh again. The pace and the loss are in the server config under `rules.weathering`.
- Honeycomb waxes cannons, bolt throwers and the hwacha a few at a time; a waxed engine never weathers and takes on a richer finish. Profiles set how many with `waxHoneycomb`.
- Copper ingots give the culverin and serpentine a bronze barrel, for its looks only. Profiles set how many with `bronzeCopper`.
- The maintenance screen shows whether an engine is fresh, weathered or waxed, and its wax and copper so far.
- Resource packs can set the maintenance screen's text colours.
- Siege engines, from their blueprints or deployment items, can be placed on other machines and structures using Axiomata collision geometry, which carry them as they move. Arcballistas and tower crossbows respect the supporting surface when aiming down.
- A forked pole, a slow long-reaching weapon, pushes a siege ladder off a wall: look at its top from the wall and hold use. The ladder is eased off the wall while you brace and goes over at the end; let go early and it falls back. Long weapons from other mods do the same, by the `siegeworks:ladder_pushers` tag or enough extra reach. Steeper ladders and ladders with climbers on them take longer; the times are in the server config under `rules.ladderPushing`.
- The forked pole works with Better Combat as a spear.
- Gunners of the culverin and serpentine, who stand beside the barrel, can hold V to sight along it from over the breech.
- The client config sets free look and the barrel sight to switch on and off with a press instead of while held, under `aiming`.

### Changed

- Machine movement, loading and crew settings are in `siegeworks-engines.toml`, using blocks/second, degrees/second and seconds, with acceleration and braking expressed as times. Existing settings migrate automatically to a file beside the old server config, including `mangonel` to `onager`; explicit settings in the new file take priority and original files are backed up. Shared rules remain in `siegeworks-server.toml`.
- Requires Axiomata 0.1.0-beta.9.
- Every engine is retextured in one set of woods, irons and ropes, with weathered and waxed variants. Mons Meg's barrel is shaped with chamfers, and the cannons' rings are slimmer.
- Construction sections have names that say what they build, such as `trail`, `cradle` and `barrel`. Datapack blueprints that replace a bundled one use the new names; sites already under way keep their progress.
- A siege ladder falls as one rigid pole: faster, coming to rest against what it meets without its foot flying up, and drawn without sinking into blocks on the way.
- The default incendiary pot fuse is ten seconds instead of seven.
- The mangonel is now the onager, as the torsion engine it is. Onagers, their deployment items, drawn blueprints and unfinished sites in existing worlds carry over. Server config values set under `mangonel` move to `onager` automatically. Datapacks that override `siege_engines/mangonel`, the `mangonel_*` projectile physics, the `mangonel_passenger_loading_items` tag or the `catapult` blueprint use the `onager` names now.
- Rope is Axiomata's now: rope in existing worlds becomes `axiomata:rope`, and blueprints and recipes take any rope in `#c:ropes`.
- Siege ladders are crafted to length instead of built with the construction hammer: the ladder recipe with a ladder in place of the bottom middle stick adds a section, up to four. Repairs and dismantling cost what the crafts took.
- Unfinished engines can be walked on and climbed where they are already built. Only a player holding a construction hammer sees the stages still to come.
- Trebuchet, onager and siege tower ropes appear once both of their ends are built.
- An engine is as sturdy as it is built: its health follows the construction work done, from a tenth for a bare site. Only the owner's side can build or take apart a site.
- A destroyed engine leaves a quarter of what it is made of; a destroyed site leaves a quarter of its built stages and half of what was paid for the stage under way.
- Wooden engines burn until rain, water or a bucket of water puts the fire out, losing 1.5% of their health a second; cannon carriages burn at half that.

### Fixed

- Recruits keep their ladder approach under follow, formation and repeated movement orders. Queues advance within their lanes instead of swapping everyone sideways. Climbers keep body-sized spacing and leave only onto clear, supported landings.
- Automated ladder traversal checks the full body along each transition, not just the landing or separate movement axes, so a diagonal exit cannot be routed through a corner. A blocked passage waits, then returns its stream to the entrance instead of releasing climbers into walls or mid-air.
- Siege ladders retain their saved lean from older worlds and use the actual solid geometry when resting against other structures, including rotated parts.

## 0.1.0-beta.9

### Added

- Enabled Recruits integration on NeoForge 1.21.1. Compatibility with unofficial ports is not guaranteed.
- Battering ram beam mass, contact width/height and damage spread can be set in its engine profile, under `ramImpact`.

### Changed

- Requires Axiomata 0.1.0-beta.8.
- Increased construction work for siege engines, with most of the additional hits on frames and mechanisms.
- Uses Axiomata for ballistics, block damage, particles and loading. Existing projectile profiles and saved block damage remain compatible.
- Reduced repeated server-side crew-state checks from the siege command menu.
- Battering ram block damage uses beam mass, swing speed and material resistance, with weaker damage to neighbouring blocks on the wall surface.
- Blueprint quality no longer changes the number of wheels or gun barrels needed to build an engine. Add other fixed-count parts to `axiomata:quality_cost_exempt`.

### Fixed

- Players loaded into a mangonel keep their payload seat when another player boards, and the flight carrier no longer hits its own passenger.
- Siege tower crew orders fill the driver and push bars before interior seats, including when several siege engineers are selected.
- Recruits' strategic fire command works without an RTS fire zone. A new point order replaces the previous zone.
- Placed ammunition can be picked up one at a time by right-clicking with an empty hand.
- Battering ram wheels keep their rotation when an attack starts.

## 0.1.0-beta.8

### Notes

- Requires Axiomata 0.1.0-beta.7.
- Siege ladders are no longer drawn: craft a ladder base and build it up with the construction hammer. Drawn ladder blueprints from earlier versions can no longer be used.

### Added

- Incendiary pots: craft a clay pot, fill it by hand, seal it with a wick and light it before the throw; nearby fire and explosions set pots off. See the [Ammunition Guide](https://github.com/mess1re/siegeworks/wiki/Ammunition-Guide#incendiary-pot).
- Siege ladders can be carried in both hands, and a ladder build can be finished after any section. See [Siege Ladder](https://github.com/mess1re/siegeworks/wiki/Siege-Ladder).

### Changed

- Engines are built and repaired with any logs and planks; dismantling gives back oak.
- Engines roll to a stop when nothing drives them.
- Any player riding one of a team's mounts holds the reins.
- Siege engines no longer freeze, drown or take potion effects; cannon balls and grapeshot are mined with a pickaxe.
- Datapacks override Siegeworks files on every loader. Pot ingredients are set by a datapack profile; see the [Data Pack Reference](https://github.com/mess1re/siegeworks/wiki/Data-Pack-Reference).

### Fixed

- Hammer blows count only on the highlighted section of an engine being built.
- Ammunition blocks are shown properly in hands and item frames.

## 0.1.0-beta.7

### Added

- Added a “Return to tower” order to the Recruits command screen.

### Changed

- Unavailable siege commands are disabled and show the reason in both the Recruits screen and the RTS map.
- Taking control of a draft mount now requires standing near the animal.
- Requires Axiomata 0.1.0-beta.6 or newer.
- Optional Recruits RTS Command integration now requires 0.1.0-beta.2 or newer.

### Fixed

- Bolts appear aligned with their flight direction instead of rotating into place after firing.
- Fixed migration of old singijeon item IDs in Forge saves.
- RTS fire-zone orders now reach distant siege crews.
- The Recruits “Leave” order now also applies to siege tower passengers.
- Recruits ordered across a tower’s bridge stay aboard if there is no surface to disembark onto.
- Fixed startup crashes with OptiFine.

## 0.1.0-beta.6

### Added

- Siege engine ownership, team and alliance access, capture of unmanned enemy machines, and release of abandoned machines.
- Datapack rules for block material strength, penetration resistance and fracture energy.
- A clickable update notice, shown once per game launch. Disable it with `updates.showNotice` in the client config.

### Changed

- Projectile flight now uses gravity, air resistance and rocket thrust. Aiming calculations use the same flight model.
- Penetration and crater damage use projectile mass, diameter, speed and the material struck. Block cracks are saved with the world and remain until the block is removed or its state changes.
- Tower Crossbow bolts launch at 120 m/s; Arcballista bolts at 140 m/s.
- Cannon launch speeds are 300 m/s for Culverin, 330 m/s for Serpentine and 315 m/s for Mons Meg.
- Renamed Hwacha ammunition to So-singijeon and Jung-singijeon. Existing stacks of `singijeon` and `explosive_singijeon` load as `so_singijeon` and `jung_singijeon`, keeping their count and item data.
- Tower Crossbow bolts stack to 16.
- Projectile profiles are synchronized from the server on joining and after reload. Invalid overrides report their source and do not replace a working catalog during reload.
- Requires Axiomata 0.1.0-beta.5 or newer.

### Configuration and datapacks

- Client and server configs now include `configVersion = 1`. Missing settings are added while valid existing values are kept; deleting the configs is not needed.
- New `rules.ownership` settings control access, capture conditions and duration, and release of abandoned machines. `abandonAfterDays` defaults to 14; set it to 0 to keep ownership indefinitely.
- `rules.terrain.blockDamage` selects `EVERYWHERE` (default), `RESPECT_PROTECTION` or `NEVER`. Fire and falling debris also respect this setting.
- `rules.terrain.stoneFractureEnergy` adjusts the energy needed to fracture stone (default: 50,000 J/m³). It affects craters and accumulated cracks, not projectile flight, penetration resistance or entity damage. Material profiles can override it for specific blocks.
- Engine, projectile and block material JSON profiles use `formatVersion: 2`. Engine `projectileSpeed` is replaced by `muzzleVelocity` in m/s. Projectile profiles replace `drag` with `dragCoefficient` and `diameter`, and group impact effects under `entity`, `shock`, `blast` and `fire`; rocket thrust and burn time are under `motor`.
- Bundled profiles update with the mod jar. Custom datapacks using beta.5 fields need manual conversion; old and unknown fields are rejected. See the [datapack reference](https://github.com/mess1re/siegeworks/wiki/Data-Pack-Reference).

### Fixed

- Recruits return to siege towers along open drawbridges. The bridge no longer raises automatically while recruits are still on it.
- Siege engineers keep their firing target and turn the machine to aim. Move, attack and hold orders no longer compete with stale driving targets; recruits resume following after a siege task.
- Recruit operators can be selected through the machine to open their inventory.
- Fixed a crash when opening siege commands with no selected engine type.
- Rams follow attack and stand orders instead of attacking by default.
- Supply containers and dismantling check access permissions. Commanders can recall their crew from foreign machines, and carried ladders can be set up by the owner's side.
- Enemy siege engines only appear on the RTS map when scouted.
- Smoother aim and driving synchronization, including the local operator's predicted controls.
- Draft mounts collide with terrain during towing and follow ground height at their hitch position.
- Mangonel release timing follows the throwing arm. Incendiary pots render correctly when loaded and in flight.
- Restored staged construction for Mangonel and Trebuchet.
- Corrected operator hand positions and upper-body leaning poses.
- Shots continue through loaded chunks outside simulation distance instead of hanging in the air. Flight visuals follow the server's unclipped launch velocity.

## 0.1.0-beta.5

### Added

- Siege controls can now be issued by machine type from the Recruits command menu without looking at a machine.

### Fixed

- The crew command no longer sends every recruit in the selected groups to the same machine.
- Fixed a client crash with mods that replace living entity renderers.

## 0.1.0-beta.4

### Fixed

- Siege projectiles can now hit multipart targets such as the Ender Dragon.
- Bolts no longer stop in mid-air after killing a target they can penetrate.
- Bolts embedded in living targets now stay attached to the part they hit.

## 0.1.0-beta.3

### Changed

- Updated the required Axiomata version to 0.1.0-beta.2.

## 0.1.0-beta.2

### Changed

- Replaced the procedural maintenance panel with a Minecraft-style GUI.
- Returned Mons Meg to one centered draft mount and restored its previous towing distance.

## 0.1.0-beta.1

### Added

- Initial public beta.
