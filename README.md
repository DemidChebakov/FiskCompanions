# Fisk Companions

[![Release](https://img.shields.io/github/v/release/DemidChebakov/FiskCompanions?include_prereleases&label=release)](https://github.com/DemidChebakov/FiskCompanions/releases/latest)
[![Minecraft 1.7.10](https://img.shields.io/badge/Minecraft-1.7.10-62b47a)](https://github.com/DemidChebakov/FiskCompanions#requirements)
[![Build](https://github.com/DemidChebakov/FiskCompanions/actions/workflows/build-and-test.yml/badge.svg)](https://github.com/DemidChebakov/FiskCompanions/actions/workflows/build-and-test.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

A Minecraft **1.7.10** add-on for [Fisk's Superheroes](https://www.curseforge.com/minecraft/mc-mods/fiskheroes).
It adds superhero and supervillain characters that walk, fly and fight on their own. Each one wears **any** suit
from Fisk's Heroes or from any heropack you have installed, and uses that suit's powers.

- **Hero**: your partner. It protects you, follows you and fights alongside you.
- **Villain**: an enemy. It attacks players, villagers, golems and animals.
- Heroes and villains fight each other on sight.

![Characters wearing SecretHeroes suits](docs/images/heroes-secretheroes.png)

> **Beta.** v0.4.0 is the current version (v0.1.0 was the first public one). See the [changelog](CHANGELOG.md). It has been tested in singleplayer; dedicated-server play is untested.

## Contents
- [Download](#download)
- [Requirements](#requirements)
- [Installation](#installation)
- [Usage](#usage)
- [What the characters do](#what-the-characters-do)
- [Troubleshooting](#troubleshooting)
- [Known limitations](#known-limitations)
- [Versioning and roadmap](#versioning-and-roadmap)
- [For developers](#for-developers)
- [Credits and license](#credits-and-license)

---

## Download
Get `fiskcompanions-v0.4.0.jar` from the **[latest release](https://github.com/DemidChebakov/FiskCompanions/releases/latest)**.

## Requirements
| Thing | Version |
|---|---|
| Minecraft | 1.7.10 |
| Forge | 10.13.4.1614 |
| Fisk's Superheroes | 2.4.0 ([Modrinth](https://modrinth.com/mod/fiskheroes) / [CurseForge](https://www.curseforge.com/minecraft/mc-mods/fiskheroes)) |
| Java | 8 (Prism Launcher sets this up for you) |
| Heropacks | optional, any number (e.g. SecretHeroes) |

## Installation
**Prism Launcher**
1. Select your **1.7.10 Forge** instance and click **Edit**.
2. Open the **Mods** page and click **Add file**. Add `FiskHeroes-1.7.10-2.4.0.jar` (if you don't have it yet) and
   `fiskcompanions-<version>.jar`.
3. *(Optional)* Heropacks are `.zip` files. Don't unzip them. In the same Edit window click **Open folder**
   (the `minecraft` folder) and drop the zip into the **`fiskheroes`** folder there. You can also add them in game
   under **Options → HeroPacks**.
4. Start the game. On the main menu, **Mods** should list **Fisk Companions**.

**Other launchers:** put both jars in `mods/` and heropack zips in `fiskheroes/`.

**Multiplayer:** install the same jars and heropacks on the **server and on every player's game**.

---

## Usage

### The Hero Configurator
The Hero Configurator (a gold star icon) is the only tool you need. Right-click with it to open the Hero Spawner menu,
or right-click a character with it to change that character.
- **Creative mode:** it's in the **Tools** tab.
- **Survival mode:** there's no crafting recipe yet. Use a command (cheats must be on):
  ```
  /give @p fiskcompanions:hero_configurator
  ```

### The Hero Spawner
Hold the Configurator and **right-click** into the air or at the ground. The **Hero Spawner** menu opens with three
tabs: **Spawn**, **Squads** and **Settings**. **X** or Esc closes it.

**Remove all** (top bar) removes your characters from the world. Click it, then click again within 3 seconds to confirm.
In singleplayer or Creative it removes every character; on a server it removes yours and unowned ones.

#### Spawn tab: one character, or several of the same
![Spawn tab](docs/images/spawner-spawn.png)

1. **Search box**: type part of a name, for example `hulk`, `iron` or `flash`.
2. **List**: scroll with the mouse wheel and **click a suit**. The grey word in front is the heropack it comes from.
   Names too long for the list move slowly to their end and back while selected or under the mouse.
3. **Preview** (left): the selected suit on a 3D figure, already transformed (Hulk green and big, Iron Man nanites
   on). **Hold the left mouse button on it and drag** to turn it. Very big suits (Big Wheel) are drawn smaller
   so they fit in the box.
4. **< Skin >** (under the preview): the body drawn under the suit. Heropacks are made for different bodies, so you
   choose what looks right for each character:
   - **Player** (default): your own skin, exactly like you'd look wearing the suit.
   - **Steve**: the classic Steve body.
   - **None**: no body, see-through. Best for robots and creatures (e.g. Ultron), whose suits have their own shape.
   - **Browse skins** (the button below): 834 more bodies, shown 3 x 3 on a Steve model. Pick a group on the left or
     type a name, scroll with the mouse wheel, then **double-click a skin** or press **Use skin**.

   The choice is used when you spawn, and it's saved with the character when you add it to a squad.
5. **Dice** (next to the search box): picks a random character of the chosen side: with Villain on you get a Joker or a
   Thanos, never Superman. Antiheroes such as Deadpool or Venom can come up on both sides. Press it again for somebody
   else. With a **Count** above 1, **Spawn** adds that many *different* random characters of the same side. Suits from
   a heropack the mod doesn't know are only picked if their name matches a known character.
6. **Hero / Villain**: which side the character is on.
7. **Count**: how many to spawn at once (1-10).
8. **Health**: max health (10-400 HP, Shift-click = 5 steps) for the characters you spawn with the Spawn button. They keep it
   even if the world's health setting changes later. The small **x** goes back to the Settings tab value for that side.
9. **Bind to me**: heroes you spawn belong to you (they follow and protect you). Villains are never bound.
10. **Spawn**: the characters appear in front of you.
11. **< Squad >**: the arrows choose which squad **Add to squad** puts the selected suit (with its side) into.
    If that character is already in the squad, a question appears: **Add** (add it again), **Remove** (take the
    existing one out) or **Cancel**.

#### Squads tab: spawn a whole team with one button
![Squads tab](docs/images/spawner-squads.png)

- Three squads are ready to use, all made of Fisk's Superheroes characters (no heropack needed):
  - **Avengers**: Iron Man, Captain America, Ant-Man, Black Panther, Vision, Falcon, Spider-Man, Doctor Strange
  - **Justice League**: Batman, Shazam, Martian Manhunter, The Flash, Black Canary, Green Arrow, The Atom
  - **Villains**: Reverse-Flash, Zoom, Deathstroke, Captain Cold, Doctor Octopus, Crossbones, Savitar
- Click a squad on the left, then **Spawn squad** spawns everyone in it at once.
- **New** makes an empty squad; **Delete** removes the selected one. Type in the box under the list to **rename** it.
- **Bind to me** decides whether the squad's heroes belong to you.
- Click a member on the right, then **Remove member**, **Hero / Villain** to switch its side, or **Skin** to switch
  its body (Player / Steve / None; for a skin from the browser, choose it before **Add to squad**). Each member shows its skin and side.
- To add members, go to the **Spawn** tab, pick a suit and side, and press **Add to squad**.
- Squads are saved on your computer (`config/fiskcompanions-squads.json`), so they work in every world. Members from
  a heropack you don't have installed are shown greyed out and skipped.

#### Settings tab: friendly fire, suit drops, detection range, health, theme
![Settings tab](docs/images/spawner-settings.png)

| Setting | OFF (default) | ON |
|---|---|---|
| **Characters fight back against players** | You can hit your heroes, but they never turn on you | A character you hit fights you for 30 seconds |
| **Friendly fire between characters** | Stray hits between characters on the same side (a missed web, a blast) do nothing | They hurt each other and fight back |

**Suit drop on death** decides whether characters drop their suit when they die: **Disabled** (default), **Random** (half
of them) or **Always**. The whole suit drops, each piece 10-40% worn. It counts for characters spawned from then on; those
already in the world don't change. **Remove all** never drops suits.

| Setting | Default | Range | What it does |
|---|---|---|---|
| **Hero / Villain detection range** | 32 blocks | 8–96 | How far heroes (or villains) notice enemies and pick a target. Bosses are still noticed from further away |
| **Hero / Villain max health** | 40 HP (20 hearts) | 10–400 | Max health of every hero (or villain) in the world. A wounded character keeps the same share of its health |

Click **-** / **+** to change a value, or Shift-click for 5 steps at once. Characters already in the world update
straight away, and squads use these values too. Only a character spawned with its own health (Spawn tab) keeps that health.

These settings are saved with the world. In singleplayer you can always change them; on a server only operators can.

**Appearance** (scroll down with the mouse wheel) changes the colors of the Hero Spawner and the Hero Configurator:
**Modern** (default), **Minecraft** (the game's own buttons), **Avengers: Doomsday**, **Stark Industries**, **X-Men**,
**Spider-Man**, **Invincible** or **Christmas**. Doomsday, Stark Industries,
Spider-Man and Christmas also decorate the menu with small themed items. The theme is yours, not the world's: it is saved on your computer
(`config/fiskcompanions-theme.txt`) and stays the same in every world and on every server.

### Change a character that's already there
Hold the Configurator and **right-click the character**. A smaller window opens where you pick a new suit, its skin
(Player / Steve / None, or **Browse skins**), switch Hero/Villain and bind it to you, then press **Apply**. Only the owner (or a player in
Creative) can change a character.

![Hero Configurator](docs/images/configurator.png)

It uses the theme chosen on the Settings tab, here Spider-Man:

![Hero Configurator, Spider-Man theme](docs/images/configurator-theme.png)

And Christmas:

![Hero Configurator, Christmas theme](docs/images/configurator-christmas.png)

### Give orders
| What | How |
|---|---|
| Stay here / follow me | **Sneak + right-click** your Hero with an **empty hand**. A chat message confirms it |
| Change suit or side | Right-click the character with the Configurator |
| Spawn characters or a squad | Right-click anywhere else with the Configurator |
| Get rid of one | Defeat it, or use **Remove all**. Characters never despawn on their own, and drop their suit only if spawned with **Suit drop on death** on |

---

## What the characters do

### Heroes and villains
**A Hero (your partner):**
| Situation | What it does |
|---|---|
| You are **not** wearing a suit | Stays close to you (bodyguard), attacks monsters within about 12 blocks of you and anything that hurts you |
| You **are** wearing a full suit | Follows you at a short distance and attacks whatever you attack. When you drop below 60% health it gives you Regeneration (at most once every 20 seconds) |
| You walk far away | Flies to you if its suit can fly, otherwise teleports to you when it's more than 24 blocks away |
| Always | Never attacks players, and fights every Villain it sees |

**A Villain (your enemy):**
- Attacks every player (suited or not), plus villagers, iron/snow golems and animals.
- Fights Heroes first when one is nearby.
- Does nothing on **Peaceful** difficulty. Players in Creative are never attacked.

### Powers
Characters use their suit's real powers: flight, blasts and beams, fireballs, ice, heat vision, shields, blades,
ground smash, Hulk's Thunderclap, and more. Suits that transform first (Hulk, Moon Knight, Iron Man Mk50 nanites)
transform by themselves. Strength, healing factor and resistances work just like on a player.

**Shields.** Characters raise their shield to defend: against a projectile flying at them, an opponent swinging at
them in reach, or whoever just hit them. They block in short bursts, so they still fight back. This covers suit
shields and protective fields (Iron Man Mk50/Mk85 nanite shields, Doctor Strange's shield, wide energy fields) and
Captain America's shield, which he raises like a player blocking. Blocks follow Fisk's rules: only hits from the
covered side are stopped, shields take damage and can break, and melee attackers are knocked back.

![Iron Man suits from Fisk's Heroes](docs/images/heroes-iron-man.png)

### Flying
Suits that can fly take off when their target or owner is far away or up in the air, and fly with Fisk's own flight
animations:
- they lean forward when moving;
- they lie flat and speed up when far away (boost);
- they hover about a block above the ground when close.

They don't take off just because you jump, and they turn smoothly instead of snapping. They land again once they're
near their target on the ground. Under a low ceiling (Nether caves, tunnels) they walk instead of flying into the
rock.

**Air fights.** When two flying characters fight, they stay around the height where the fight started, wherever that is:
they circle, close in, trade blows and break away, but don't climb. A strong hit can throw one of them up; it comes
back down. Against a walking enemy they come down and fight on the ground.

Each suit flies at **its own speed**, as fast as a player in the same suit: cruising and boost speeds come from the
suit's flight settings. The Atom is slow, Iron Man and Martian Manhunter are fast, and the Anti-Monitor is very fast.
Far away they boost at full speed; close in they slow down. Suits whose flight gets faster with the super-speed level
(for example Mark 40 "Shotgun" from Sind's Iron Man pack) raise their speed level when they fall behind, so they keep
up with you even at full boost.

![Flying heroes](docs/images/flight.png)

### The Nether and the End
- **Nether:** characters that get pushed into a wall move to the nearest free spot. Growing suits (Hulk, Hulkbuster)
  don't grow where there's no room.
- **End:** heroes fight the Ender Dragon. Melee hits near the head deal full damage. Blasts and beams hit the body
  for reduced damage, like a player's arrows.
- Characters with several ranged powers take turns with them.

### Speedsters
Characters with super speed (The Flash, Reverse-Flash, Zoom, Impulse, Godspeed, any heropack speedster) run at their
suit's top speed level when their target or owner is far away, leaving lightning trails in the suit's colours. They
slow down as they get close and fight at normal speed. Faster suits have more speed levels: in a 28-block race Zoom
arrives in about half a second, while a normal hero needs more than two seconds.

![Speedsters racing](docs/images/speedsters.png)

### Weapons and gadgets
| Character | What they use |
|---|---|
| Spider-Man (every version) | Web shooters: sticky, impact, ricochet and rapid webs. Swings between buildings to follow you or chase a target, zips into enemies and zips up to you on a roof |
| Batman | Batarangs, smoke pellets, freeze grenades |
| Deadpool | Desert Eagles at range (dual), katana up close |
| Captain America | Throws his shield at targets (it flies back to him), blocks with it, and uses it as a melee weapon |
| Green Arrow | Compound bow with trick arrows: normal, explosive, triple, boxing glove, fire charge |
| Any heropack suit | Its own gadgets and weapons, if it defines them |

They throw or shoot at targets a few blocks away and switch to melee weapons up close. Characters never run out of ammo.

---

## Troubleshooting
| Problem | Fix |
|---|---|
| "No Fisk's Heroes suits are loaded" | Fisk's Heroes isn't installed, or the game needs a restart |
| A heropack's heroes aren't in the list | The zip must be in the instance's `fiskheroes` folder (not `mods`), not unzipped; restart the game |
| "Only this character's owner can reconfigure it" | Someone else owns it. Ask them, or use Creative |
| My Hero doesn't follow | It's set to stay. Sneak + right-click it with an empty hand |
| A Villain ignores me | You're in Creative, or the difficulty is Peaceful |
| My heroes keep hurting each other | Turn **Friendly fire between characters** OFF on the Settings tab |
| The Settings buttons are grey | On a server only operators can change them |

Found a bug? [Open an issue](https://github.com/DemidChebakov/FiskCompanions/issues) with your heropack list and
the game log.

## Known limitations
- Some powers aren't used: tentacles, shape-shifting, and most spells (duplicates, whip, shockwave, swallowing by the
  earth): on a character they don't work properly or hit its own side.
- Transformations a heropack triggers **only** with its own scripted key (not Fisk's standard transformation) can't run
  on a mob. The character then stays in its untransformed look.
- Ground smash damages and knocks back but doesn't break blocks.
- A few heropack suits have scripts that only work on players (tested with 16 heropacks / 806 suits: one,
  `sind:tony`). The character keeps its looks and fights, but that suit's own per-tick effects are switched off; the
  game log names the suit once instead of crashing.
- Melee characters facing strong knockback powers (sonic scream, energy beams) may struggle to get close. That's the
  power doing its job.
- Dedicated-server play has not been tested yet.

## Versioning and roadmap
Versions follow [semantic versioning](https://semver.org) and come from git tags (`vMAJOR.MINOR.PATCH`); the build
reads the tag, so the jar name and the in-game version match it.
- **v0.1.0** is the first version, a beta. Earlier `v0.0.x` tags are development history.
- **v0.1.1** (hotfix): heroes no longer fight back against a player who hits them while "fight back" is off; nanite
  and transform-to-suit heroes (Iron Man Mk50/Mk85, pack suits like sind's Iron Spider 17A) suit up when spawned and
  in the menu preview, and suit up again after their nanite cooldown runs out. A player skin's hat layer (hair,
  headphones, …) no longer draws over the suit's helmet.
- **v0.2.0**: characters defend with shields: suit shields and protective fields (nanite shields, Doctor Strange)
  and Captain America's shield.
- **v0.2.1**: Nether and End fixes (no more getting stuck in walls, heroes really fight the Ender Dragon, powers
  rotate) and smooth flight (no take-off on every jump, no flickering pose).
- **v0.3.0**: web swinging, settings for detection range and health, faster flight and better air fights.
- **v0.4.0** (Holiday Update): new menus with 8 themes, a skin browser, calmer and smarter fights with new powers, and
  suit drops.
- Full list of changes: [CHANGELOG.md](CHANGELOG.md).
- New features bump the minor number (`0.2.0`), fixes bump the patch (`0.1.1`).
- **1.0.0** is planned once the mod has been tested on a dedicated server and the Hero Configurator has a crafting
  recipe.

---

## For developers

### Building from source
Requirements: JDK 17+ to run Gradle (point `JAVA_HOME` at it). The build downloads its own Java 8 toolchain.

```sh
# Fisk's Heroes is not redistributed; fetch it once into libs/
curl -L -o libs/FiskHeroes-1.7.10-2.4.0.jar \
  https://cdn.modrinth.com/data/eFDDpt8w/versions/DdwTKPte/FiskHeroes-1.7.10-2.4.0.jar

./gradlew spotlessApply build   # jar in build/libs/
./gradlew runClient             # dev client with Fisk's Heroes
./gradlew runServer             # dev dedicated server
```

Heropack zips for dev runs go in `run/client/fiskheroes/`.

### Self-test
```sh
tools/run-tests.sh                        # every suite but groups, 5 game windows side by side
tools/run-tests.sh dimensions roster      # only these, one window each
tools/run-tests.sh menus,air arena:1/2    # joined by commas: same window, each suite in its own world
```
Needs about 15 GB of free memory for all five windows. It prints a summary and exits with 1 if anything failed; logs and
reports are in `build/test-results/`. Keep only a couple of heropacks in `run/client/fiskheroes/` to stay within that time.

| Suite | Checks | Time |
| --- | --- | --- |
| `menus` | configurator, color themes, spawner menu (squad spawn, duplicate warning, Remove all), bow and shield throw, no dropped items, friendly-fire rules, shield blocks, creepers; logs a flight and a speedster race | 35 s |
| `dimensions` | flight probe (3 flight types; owner idle, 4 jumps, ground fight, owner flying) in all 3 dimensions; Nether tunnels, low ceilings, a ghast; the Ender Dragon with and without an owner | 145 s |
| `arena` | every loaded suit fights as a villain, plus a lone villain and a guard per round; `arena:1/2` and `arena:2/2` are its halves | 210 s |
| `roster` | character database, random picks, suit drops, drop selector, random groups | 15 s |
| `settings` | detection range, health, saving, health of the next spawn | 15 s |
| `air` | flier duels near the ground, 60 blocks up and over the void, flier against walker, following a fast owner | 75 s |
| `airlong` | one five-minute air fight: it must not climb | 300 s |
| `scenes` | drawing a bow, dodging, lightning, spikes, earthquake, spells, teleport, telekinesis; nothing stays on when the opponent disappears | 50 s |
| `web` | web swinging and zips | 25 s |
| `duels` | two suits fight each other: both keep attacking, no endless shielding, no attack spam, height, distance, movement on foot | 65 s |
| `senses` | what a character notices: its suit's abilities, arrows flying at it, the opponent's guard and beam charge | 25 s |
| `groups` | cost of battles with 10, 20 and 40 characters; run it alone, it measures time | 75 s |

Loading the game takes about 45 s per window on top. `./gradlew runClient -PfcSelftest` runs all suites in one window
(`-PfcSuites=menus,web` picks some), with these options:
- `-PfcGallery` also saves a screenshot gallery of every hero, five per image (`run/client/screenshots/`, index in
  `run/client/fiskcompanions-gallery.txt`). Slow with many heropacks.
- `-PfcOnly=iron_man_mk50,secretheroes:hulk` limits the run to heroes whose key contains one of those parts.
- `-PfcTrace=<hero key part>` logs that mob's AI state every second.

`FC_PACKS=<folder> tools/run-tests.sh roster duels` plays with the heropacks of another folder.

In any world, ops can also run `/fcselftest`, and `/fccombat debug on` to log what fighting characters see and remember,
once a second each (`off` to stop). Reaction times, pauses, guarding and randomness are
in `config/fiskcompanions-combat.cfg` on the server.

### How it works
[docs/fisk-internals.md](docs/fisk-internals.md) covers how a non-player entity becomes a Fisk hero and how each
power, gadget and weapon is driven on a mob.

### Releasing
Add the version to [CHANGELOG.md](CHANGELOG.md), then push a `vX.Y.Z` tag. The **Release tagged build** workflow
builds the jar and attaches it to the GitHub release.

---

## Credits and license
- [MIT License](LICENSE).
- Built from the GTNH ExampleMod 1.7.10 template (MIT).
- The skins in the skin browser come from the [CustomNPCs](http://tinyurl.com/customnpcs) mod by Noppes and its
  contributors ("SUPER Custom NPCs" 1.5.8 edition). They belong to their authors and are not covered by the MIT License.
- Fisk's Superheroes is by FiskFille. This add-on is not affiliated with or endorsed by Fisk's Superheroes, and it
  does not bundle Fisk's Heroes or its assets; you need to install Fisk's Heroes separately.
