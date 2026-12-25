# Changelog

All notable changes to Fisk Companions. Versions follow [semantic versioning](https://semver.org); every version is
a beta until 1.0.0. Downloads are on the [releases page](https://github.com/DemidChebakov/FiskCompanions/releases).

## [0.4.0] - 2026-12-25
The Holiday Update: new menus with themes, a skin browser, a new way of fighting and suit drops.

### Added
- **New look for both menus.** The Hero Spawner and the Hero Configurator share one design, with the selected suit,
  side, count, health and Bind to me in view at once (the gear menu is gone).
- **Themes:** Settings tab, Appearance: Modern, Minecraft, Avengers: Doomsday, Stark Industries, X-Men, Spider-Man,
  Invincible, Christmas. One theme for both menus, saved on your computer, so it stays when you change worlds.
- **Decorated themes:** Christmas (fairy lights, snow, a Santa hat, holly, trees, gifts, candy canes), Avengers: Doomsday
  (Doom's mask and cloak, castles, green fire, a clock), Stark Industries (helmet, arc reactor, circuits, gauntlets) and
  Spider-Man (mask, webs, a hanging spider, city skyline, camera, pumpkin bombs).
- **Notes on the Settings tab** say who the character settings count for: everyone in the world, squads included.
- **Skin browser:** Browse skins, under the preview of both menus, shows 834 bodies to wear under a suit in a 3 x 3
  grid, with groups and search. The skins come from the CustomNPCs mod.
- **Long names** scroll slowly, in the hero list (selected or under the mouse) and under the preview.
- **Big characters** (Big Wheel) are drawn smaller in the preview, so they stay inside the box.
- **Suit drops:** Suit drop on death (Settings tab) makes characters drop their suit when they die: Disabled (default),
  Random (half of them) or Always. The whole suit drops, each piece 10-40% worn. Each character keeps the
  setting it was spawned with; characters already in the world are not affected.
- **Random groups:** Random hero / villain with a count above 1 spawns that many different characters.

### Changed
- **Random hero / Random villain** now knows who is who. A built-in list of 241 characters (Fisk's own suits and 16
  heropacks) gives each a side: hero, villain or both. Every character is equally likely, however many suits it has,
  and gadgets (Infinity Stones, Omnitrix, backpacks) are never picked. Before, it picked any suit with a helmet.
- **Fights** are calmer and less mechanical. A character does one thing at a time: it weighs what its suit can do at that
  moment, picks one of the best options, and needs a short pause afterwards. Punches come in combos of one to three.
  It avoids repeating itself and loses interest in attacks that do nothing (bullets against a bulletproof suit).
- **Shields** go up only against an attack the character has noticed, after a human reaction time, and come down for a
  counterattack. Some attacks are missed.
- **Movement on foot** in a fight looks more human. Between attacks characters circle, change side, step back or stand
  still for a moment, always facing the enemy. Suits with ranged attacks keep more distance and move in when nobody has
  hurt them for a while; under fire, characters zigzag towards the shooter. Archers also shoot at close range.
- **Dodging:** characters step aside from shots, charges and beams they have noticed, go round a raised shield, and
  strike back after a good dodge or block.
- **Bows are drawn** before the shot, for everyone to see: about a second of aiming, bow raised, arrow on the string.
- **New powers in use:** lightning, earthquake, spike burst, teleport, telekinesis (lift and throw) and two spells
  (blindness and drones). They don't hurt their own side.
- **Air fights** stay at the height where they started. Fliers circle, close in and break away around that height, and
  land to deal with somebody on the ground.
- A character that is hit again before it has recovered is thrown back less (same damage), so nobody can be kept in
  the air by one attack. `braceTicks = 0` in the config turns this off.
- Pacing, reactions and distances can be changed in `config/fiskcompanions-combat.cfg` on the server.

### Fixed
- Characters no longer hop up and down in front of each other instead of closing in.
- **Flying characters** no longer climb higher and higher while they fight.
- **Two characters with shields** no longer hide from each other endlessly instead of fighting.
- Killing a character with a Looting weapon could drop single suit pieces or its weapon.
- **Web zips from far away** (more than about 12 blocks) stopped short of the enemy or flew over it. Now the web pulls
  until the hit. A web that misses is dropped, and the hero tries again sooner.

## [0.3.0] - 2026-12-19
Web swinging, settings for range and health, spawn options, faster flight and better air fights.

### Added
- **Web swinging:** characters with Fisk's web swinging (every Spider-Man, and heropack heroes with the power) swing
  from buildings to reach a far target or to catch up with their owner. They pick a block above and ahead, swing
  through the bottom of the arc, let go with a boost and fire the next web before they land. Where there is nothing
  to swing from, they run as before.
- **Web zip:**
  - In a fight, they sometimes zip straight into a target 6 or more blocks away and hit it with a collision hit (the
    suit's impact damage applies).
  - When the owner stands on a roof or ledge well above them, they zip up to the edge and land next to the owner.
- **Settings tab:** detection range (8–96 blocks, default 32) and max health (10–400 HP, default 40), each set
  separately for heroes and villains. They are saved with the world, and characters already in it update straight
  away, keeping the same share of their health.
- **Spawn options (gear button next to Spawn):** Bind to me moved here, plus a health for the next spawn
  (10-400 HP) that overrides the world setting for those characters only, and is saved with them.
- Characters don't take fall damage from landing after a swing.

### Changed
- **Flight speed:** characters fly as fast as a player in the same suit. Cruising is 11x the suit's `speed` and
  boosting 20x its `boostSpeed`, as in Fisk's own flight. Before, every suit flew at about half a block per tick.
  Suits whose flight entries depend on the super-speed level (Mark 40 "Shotgun") raise the level in flight when
  they fall behind. Following, they also match the owner's speed. Measured with Mark 40: before, it fell 400+ blocks
  behind an owner flying 3 blocks a tick; now it holds a steady ~19 blocks behind one flying 6 blocks a tick.

### Fixed
- **Random hero** always said "Random hero": it now reads "Random villain" when the Villain side is selected.
- **Air fights went up into the sky:** two flying characters punching each other were lifted by every hit and
  followed each other up (40 blocks in 30 seconds). Now fights between flying characters stay within 10 blocks of
  the ground and use attack runs: dive in, fight up close for about 1.5 seconds, break away 9-13 blocks to one side
  (ranged powers fire on the way), then dive again. A hero that can swing doesn't teleport to its owner
  while it can still swing there.

## [0.2.1] - 2026-11-03
Fixes for the Nether, the End and flight. Includes everything from 0.2.0.

### Fixed
- **Ender Dragon:** characters now really fight it. Before, it took no damage from them (vanilla only lets players
  and explosions hurt it), and heroes rarely picked it as a target.
  - Melee hits land. A hero close to the head hits the head for full damage; elsewhere it's a body hit.
  - Blasts and beams count as body hits (a quarter of the damage + 1), the same as a player's arrow.
  - Unowned heroes target the dragon and ghasts, and look for bosses up to 96 blocks away.
  - A hero follows its owner's attack even when the owner hits a dragon part.
- **One power over and over:** characters with several ranged powers now rotate them, firing the one used longest
  ago. Before, Hulkbuster fired only its repulsors.
- **Stuck in walls (Nether):**
  - Characters that end up inside blocks move to the nearest free spot after half a second, or to their owner.
  - Teleporting to the owner checks that the character's full (scaled) size fits.
  - Growing characters (Hulk, Hulkbuster, Ant-Man) don't grow when there's no room.
  - Fliers don't take off under a low ceiling. They land and walk when flight keeps hitting walls, or when the owner
    can be reached on foot through a tunnel.
- **Flight animation:**
  - Fliers no longer take off and land again every time the owner jumps.
  - They take off only when they need to: the owner is flying, or is really high up or far away.
  - Their pose no longer flickers between flying and standing.
  - The boost pose has a dead zone, so it doesn't switch on and off.
  - Turning and pitch are smoothed, and hovering is steady about a block above the ground.

### Developers
- New self-tests in the Nether and the End, and a flight probe in all three dimensions. `-PfcDimOnly` runs only those.

## [0.2.0] - 2026-11-02
### Added
- **Characters defend with shields.** They raise their shield when:
  - a projectile flies at them;
  - an opponent swings at them up close;
  - someone has just hit them.

  They block in short bursts and turn to face the threat, so they still fight back. They don't attack while the shield
  is up.
  - Suit shields and protective fields: Iron Man Mk50/Mk85 nanite shields, Doctor Strange's shield, wide energy
    fields, and any heropack suit with a shield power.
  - Captain America's shield, held like a player blocks: right arm across the chest, shield over the body.
  - Fisk's rules apply: only hits from the covered side are stopped, shields take damage and can break, and melee
    attackers are knocked back.

### Fixed
- Heroes now attack creepers and ghasts. A vanilla rule for ordinary mobs had made them ignore them.

## [0.1.1] - 2026-11-02
### Fixed
- A hero no longer attacks a player who hits it while **"fight back players"** is off, including its owner.
- Nanite and transform-to-suit heroes (Iron Man Mk50/Mk85, sind's Iron Spider 17A) suit up when spawned. They also
  suit up again once their nanite cooldown recharges.
- Nanite suits show fully built in the Hero Spawner and Configurator preview.
- A player skin's hat layer (hair, headphones) no longer draws over the suit's helmet.

## [0.1.0] - 2026-11-02
First public version.
- Hero and villain characters that wear any Fisk's Heroes or heropack suit and use its powers.
- The Hero Spawner menu: search, 3D preview, Hero/Villain choice, spawn up to 10 at once, a random hero button and
  Remove all.
- Squads: Avengers, Justice League and Villains come built in, and you can save your own.
- Choose the body under the suit: your skin, Steve or none.
- Friendly-fire settings, saved per world.
- Flight with Fisk's animations at each suit's own speed. Speedsters leave lightning trails.
- Gadgets and weapons: web shooters, batarangs, grenades, Deadpool's guns and katana, Captain America's shield throw,
  Green Arrow's trick arrows.

[0.4.0]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.4.0
[0.3.0]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.3.0
[0.2.1]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.2.1
[0.2.0]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.2.0
[0.1.1]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.1.1
[0.1.0]: https://github.com/DemidChebakov/FiskCompanions/releases/tag/v0.1.0
