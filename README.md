# Obot - PvP bot for Paper 26.4

A bot you can duel. It has five difficulty levels, it learns from the players it
fights, it wears 21 PvP kits, and it teleports you to arena worlds that live in a
folder.

## Project layout

This repo holds three parts:

| Folder | What it is |
| --- | --- |
| `src/` (root) | Paper plugin source, built with `./build.sh` or Maven (`pom.xml`) |
| `obot-fabric/` | Fabric mod version for singleplayer and LAN, built with `./gradlew build` |
| `dataminer/` | Python tool that turns video and text into bot training data (see `dataminer/README.md`) |

`DATA-FORMAT.md` describes the learned player profile files that the plugin, the mod and dataminer share.

## Build

```bash
./build.sh            # no Maven needed, uses a JDK 25
# or
mvn package
```

The jar is `build/Obot-1.0.0.jar` (Maven: `target/Obot-1.0.0.jar`). Put it in
`plugins/` on a Paper 26.4 server.

## Commands

```
/obot <kit> <difficulty> [arena] [player]
/obot list
/obot kit <name>
/obot kit create <id> [display name]
/obot kit edit <kit>
/obot kit save <kit>
/obot kit cancel
/obot kit set <kit> <field> <value>
/obot kit delete <kit>
/obot stop [player]
/obot stats [player]
/obot top [duels|combo|bridge]
/obot reset [player]
/obot reload
/obot arena create <name>
/obot arena save <name> [world]
/obot arena setspawn <name>
/obot arena setbotspawn <name> [x y z | clear]
/obot arena tp <name>
/obot arena list
/obot arena load <name>
/obot arena unload <name>
/obot arena delete <name> confirm
/obot data list
/obot data export [player]
/obot data import <file> [player]
/obot say <player|all> <message>
/obot auto <kit> <difficulty> [arena]
/obot summon <kit> <difficulty> [player]
/obot bridge [player]
/obot bridge top
/obot combo [seconds] [player]
/obot combo top
/obot train
```

Example: `/obot crystal unbeatable duel_plains`

Permissions: `obot.use` (default on), `obot.admin` (default op).

`/obot top [duels|combo|bridge]` shows the players with the most wins against
the bot.

Players inside the spawn area of the main world are in adventure mode, so they
cannot break or place blocks there. Their old game mode comes back when they
leave the area. The area is a circle around the world spawn point; the radius is
`spawn-area.radius` in `config.yml` (default 64 blocks), and
`spawn-area.adventure: false` turns it off. Duels, bridge, combo practice and kit
editing keep their own game mode while they run.

The spawn world has an NPC named **Obot Commands** at `0 89 8`. Right-click it
to open a menu with buttons for every command: duel, auto duel, summon, bridge,
combo, stop, stats, leaderboards and help. Operators also get an admin
menu with reload, arena list and data files.

`/obot auto <kit> <difficulty> [arena]` starts an auto-duel. It plays like a
normal duel, but when a round ends a new round with the same kit and arena
starts by itself after a few seconds (or when you respawn after a loss). Win 2
rounds in a row and the bot moves one difficulty step up (beginner, intermediate,
advanced, pro, unbeatable); lose 2 in a row and it moves one step down. Chat
shows each difficulty change. `/obot stop` ends auto-duel. The difficulty you
pick is the starting step; the arena is optional.

`/obot summon <kit> <difficulty>` summons a bot in your own world, in front of
you, without loading an arena. You keep your own gear. The bot uses the kit and
difficulty you pick, and `/obot stop` ends the fight. Blocks the bot places are
put back when the fight ends, and the bot does not remove items in your world.

In duels, bots also jump small gaps toward you when the gap has ground on the
other side, and use blocks only when the gap is too wide.

`/obot bridge [player]` starts bridge practice in its own arena world
`parkour_bridge`. You get 64 cobblestone and stand on the green platform. Build a
bridge to the gold platform. The timer starts when you place your first block.
Falling sends you back to the start and removes the bridge; the game mode and
your own items come back after. Best times are saved in `bridge-records.yml` and
shown with `/obot bridge top`.

`/obot combo [seconds] [player]` starts combo training: a moving training dummy
appears in front of you and you use your own weapon on it. The action bar shows
hits, CPS (clicks per second), critical hit percent, your current combo and the
time left. A combo grows when you hit again within about one second. A hit while
you fall is a critical hit. The dummy never dies. Best combo and best CPS are
saved in `combo-records.yml` and shown with `/obot combo top`. `/obot stop` ends
it early.

`/obot train` lists all trainer modes in one place.

`/obot say <player|all> <message>`
sends a chat message from the plugin, for example from the server console:
`/obot say all Try the mace kit now.`

Every player chat message is also written to `plugins/Obot/chat.log` and to the
server log, so someone watching the console can read what players say in game
and answer with `/obot say`. Each finished duel writes a short report (kit,
arena, difficulty, result, time, hits, health left) to `plugins/Obot/battles.log`
and to the server log.

## Arenas

An arena is a world folder inside `arenas/` in the server root:

```
server/
  arenas/
    duel_plains/
      level.dat        (optional, one is added when it is missing)
      region/
      data/
```

Four ways to make one:

1. **Let the plugin build it.** `/obot arena create duel_plains` makes a flat
   stone arena (49 by 49 blocks) in `arenas/duel_plains` and loads it. Then
   `/obot arena tp duel_plains`, build on it, and run
   `/obot arena setspawn duel_plains` where the fight should start.
2. **Use a downloaded or copied world.** Put the world folder in `arenas/`. Both
   a full level folder and a single dimension folder work.
3. **Save the world you are in.** Stand where the fight should start and run
   `/obot arena save duel_plains`. The plugin copies your current world into
   `arenas/duel_plains`.
4. **Move the spawn.** `/obot arena tp duel_plains`, walk to the spot you want,
   then `/obot arena setspawn duel_plains`.
5. **Set the bot spawn.** Walk to the opposite side of the arena and run
   `/obot arena setbotspawn duel_plains`. Duel bots spawn there and face the
   player spawn. From the console use
   `/obot arena setbotspawn duel_plains <x> <y> <z>`; add `clear` to remove the
   stored point. Without a stored bot spawn, the bot starts across the arena
   when the path is open, or near the player spawn when it is not.

`/obot arena load` and `/obot arena unload` open and close an arena for building.
`arena unload` writes those building changes back to `arenas/duel_plains`.
`/obot arena delete <name> confirm` removes the folder for good.

Each duel makes a new temporary copy of the arena world before the fight. When
the duel ends, the plugin unloads that copy and deletes it. The arena folder is
never changed by a duel, so broken blocks, placed blocks, crystals, anchors and
items from one fight never stay for the next fight. There is nothing to reset.

### How loading works on Paper 26

Paper 26 keeps every world inside the main level folder
(`world/dimensions/minecraft/<name>`), and it imports a plain world folder that
sits in the server root and has a `level.dat`. The plugin uses that import:

1. It copies `arenas/<name>` to `<server root>/<name>` and adds a `level.dat`
   when the arena has none.
2. It loads the world, and Paper moves the data to
   `world/dimensions/minecraft/<name>` with the arena blocks intact.
3. For a duel the copy is temporary: when the fight ends, the world unloads and
   the plugin deletes the copy. For `/obot arena load`, on unload the world
   copies back to `arenas/<name>` and the working copies are removed, so the
   arena folder is the master and the server root stays clean.

Spawn points are kept in `plugins/Obot/arena-spawns.yml`, because a world folder
alone does not always keep its spawn.

The bridge arena (`parkour_bridge`) also lives in `arenas/`. The plugin makes it
on first use, builds the platform blocks into it and saves it. It stays loaded
while the server runs, so later runs start at once.

The player starts at the arena spawn. The bot spawns four blocks in front, where
the spawn point faces. When a duel ends, its temporary world unloads and the
copy is deleted. If a dead player is still in the world, the copy waits until
they respawn and leave, then it is deleted. A world with players in it is never
unloaded. Items that were in the arena before the duel stay; items the duel
drops are removed (`bot.clear-arena-items`).

When an arena loads, the plugin sets these game rules on its world: no mob
spawning (`spawn_mobs` off), keep inventory on death, fall damage on, and no
weather change. Hostile mobs already in the arena are removed when a duel
starts, so a slime or zombie cannot join the fight.

By default the player goes back to where they stood before the duel
(`bot.return-player`). Set it to `false` to leave players in the arena.

## Kits

Tier list kits: `sword`, `axe`, `netherite`, `diamondpot`, `ironpot`, `smp`,
`uhc`, `builduhc`, `sumo`, `boxing`, `classic`, `gapple`, `crystal`, `mace`,
`tntcart`, `skywars`, `bedfight`, `bridge`, `mlgrush`, `trident`, `soup`.

`mirror` copies your own armour and weapon, so any other kit works too.

Each kit is gear plus rules: shield guard, totems, healing potions, golden apples
(heal plus absorption), bow, crystals with obsidian, glowstone and respawn
anchors, TNT minecarts on rails, mace slams with wind charges, block placing
(bridge, tower, climb, break a fall), pickaxe mining, potion effects and a
fixed hit speed.
`/obot kit <name>` shows all of it. Change or add kits in `config.yml`.

Operators (`obot.admin`) also have a kit creator and editor in game:

- `/obot kit create <id> [display name]` makes a new kit from the gear you wear
  right now (armour, main hand, off hand and their enchantments).
- `/obot kit edit <kit>` puts that kit's gear on you; change it in your
  inventory, then `/obot kit save <kit>` keeps the new gear. `/obot kit cancel`
  undoes the edit. Your own items are saved while you edit and come back after.
- `/obot kit set <kit> <field> <value>` changes one rule, for example
  `totems 2`, `blocks true`, `block-material WOOL`, `tnt-carts 8`, `effects
  speed:2,strength:1`, or a gear item such as `main-hand NETHERITE_SWORD`.
- `/obot kit delete <kit>` removes a custom kit, or removes your changes to a
  kit from `config.yml` so the config version is back.

Kits made or changed in game are saved in `plugins/Obot/custom-kits.yml`, so
`config.yml` stays untouched. They override kits with the same name in
`config.yml` and stay after a restart.

The `mace` kit is a full mace kit: netherite armour, a mace with Density 4,
Breach 3 and Wind Burst 2, 16 wind charges, golden apples, a healing potion and
a totem. The bot throws a wind charge under itself to jump about 4 blocks up,
then slams you on the way down. Breach ignores part of your armour, Density
adds damage per block fallen, and Wind Burst throws the bot up again after a
slam.

The `crystal` kit has end crystals, obsidian, glowstone and respawn anchors.
The bot places obsidian next to you and puts a crystal on it, or places a
respawn anchor next to you and charges it with glowstone (the anchor fills up
with charges, sound and particles). It backs away while the crystal or anchor
is lit, then blows it up, and places the next one about two seconds later. You
get the same blocks in your inventory.

The `tntcart` kit has TNT minecarts and rails. The bot places a rail next to
you, puts a TNT minecart on it, lights it and backs away. After about one
second the minecart explodes with the power of TNT. You get the same minecarts
and rails in your inventory. Explosions do not break arena blocks.

Both you and the bot wear the kit. When the duel starts, your own items and game
mode are saved, then you get the same armour, weapon and kit items (potions,
golden apples, blocks, crystals, arrows, totems) in survival mode. After the
duel your own items and game mode come back. The `mirror` kit is different: the
bot copies your gear and you keep it. Set `bot.player-kit: false` to fight with
your own gear instead.

Material names follow Minecraft 26. `WOOL` and `PLANKS` are accepted as short
names and become their white or oak version. A name the server does not know is
logged as a warning and skipped, so a typo never breaks a duel.

Build kits (`builduhc`, `mlgrush`, `bridge`, `bedfight`, `skywars`) place blocks
to bridge over a gap, tower up to a player who is above, climb out of a hole
and break a fall. They also carry a pickaxe and mine the block in front when
they get stuck, for example when you wall them off. The bot hops a one-block
step; if it stays stuck, it keeps mining the block until it breaks, then walks
on. If it cannot mine the block, it pillars up. The bot has a limited number of
blocks (`block-count`, default 64), the same as you get in the kit.

What is **not** simulated: water buckets, ender pearls, ladders and lit TNT
blocks. (The `tntcart` kit does have TNT minecarts.)

## Stats

Every bot has the same stats as a real player on every difficulty:

- Health: 20, even when low on the bar only because of the kit.
- Armour: only the kit gear gives armour. The zombie's own 2 armour points
  are removed, so hits on the bot match hits on a player with the same gear.
- Damage: the real weapon damage plus sharpness (for example a diamond sword
  with Sharpness 3 deals 9.0), critical hits deal 1.5 times damage, the mace
  smash attack adds damage from the fall, plus Density per block fallen. The
  mace's Breach enchant ignores 15 percent of your armour per level. Wind Burst
  throws the bot up again after a smash hit.
- Attack speed: from the main hand item (sword 1.6, axe 0.8 to 1.0, trident 1.1,
  mace 0.6). A difficulty can click slower, but never faster than the weapon allows.
- Reach: 3.0 blocks from player eye height 1.62, the same as a player. Block
  placing and mining use the vanilla 4.5 block reach. The bot uses its own
  player-size box (0.6 x 1.8) for movement and falls.
- Speed: always vanilla player speed: walk 4.3 blocks per second, sprint 5.6
  blocks per second, jump 0.42. Potion effects such as Speed and Slowness
  change it the same way as for a player. Drinking a potion or eating an apple
  slows the bot and stops sprinting, and it cannot hit for the 32-tick use time.
  Holding a shield guard also slows it, like a player using a shield.
- Knockback: vanilla 0.4, plus 0.4 when sprinting, with armour knockback resistance.
- Fall damage: vanilla 1 damage per block over 3, reduced by Protection and
  Feather Falling. The bot loses the duel if a fall kills it.
- Bow: full draw takes 20 ticks, arrows fly at 3.0 blocks per tick with the
  vanilla bow spread and about 9 damage. The aim error of the difficulty also
  applies to arrows, so a weak level misses more shots.
- Food and heal items: a strong healing potion heals 8 health, a golden apple
  heals 4 health and adds 4 absorption.

The bot receives damage with the normal vanilla rules: your weapon, critical
hits, armour, protection and resistance all work as usual.

## Difficulties

`beginner`, `intermediate`, `advanced`, `pro`, `unbeatable`.

| Setting | Aim error | Reaction | Click every | Strafe | Jump chance |
| --- | --- | --- | --- | --- | --- |
| beginner | 12.0 deg | 20 ticks | 26 ticks | 0.05 | 0.00 |
| intermediate | 7.0 deg | 10 ticks | 16 ticks | 0.30 | 0.06 |
| advanced | 3.5 deg | 6 ticks | 13 ticks | 0.55 | 0.14 |
| pro | 1.5 deg | 3 ticks | 13 ticks | 0.78 | 0.24 |
| unbeatable | 0.6 deg | 2 ticks | 13 ticks | 0.92 | 0.35 |

What each level plays like:

- `beginner`: a new player. Slow reactions, missing swings and arrows, almost no
  strafing, no jump-crits and slow clicks.
- `intermediate`: an average player. Decent aim, a little strafing, some
  jump-crits and clicks a little slower than the weapon allows.
- `advanced`: a good player. Full weapon click speed, good aim, strafes and
  jump-crits often, uses a shield guard.
- `pro`: a very good player. Quick aim and reactions, strong strafing, frequent
  crits and good prediction.
- `unbeatable`: the strongest setting. Near-perfect aim and reaction; its stats
  are still the same as a player's.

Click every is capped by the weapon attack speed, so pro and unbeatable do not
hit faster than a player with the same sword. Every value is in `config.yml`:
aim error, reaction, click speed, strafing, jump chance, learning and prediction.

The aim error is the only aim allowance: a swing hits when the bot looks within
8 degrees of the player. A weak level with a large aim error therefore misses
swings and arrows for real.

## What the bot does

- Moves, strafes, keeps distance, jumps for critical hits, and times its hits with
  a cooldown per difficulty.
- Aims at where you will be, with an aim error and reaction time per difficulty.
- Steps sideways when an arrow flies at it, and never strafes off the edge of
  the arena. It loses the duel when it falls out of the world.
- Backs off while it drinks a potion or eats an apple, and guards with a shield
  only when you are close and its next swing is not ready.
- Bow kits keep their distance and shoot from range; they use melee only when
  you close in.
- High levels switch their strafe direction at once after they take a hit.
- Uses its kit: shield guard, totems, potions, golden apples, arrows, end
  crystals on obsidian, charged respawn anchors, TNT minecarts on rails, mace
  slams with wind charges, blocks to bridge and tower, a pickaxe to mine,
  potion effects.
- Backs away from its own lit crystal or respawn anchor before it explodes.
- Shows a scoreboard with both health bars, the kit and your hit count
  (`bot.scoreboard`), and the bot health in the action bar (`bot.action-bar`).
- Learns from each duel how you strafe, jump, sprint, use a bow, land critical
  hits, the distance you like, and how fast you hit. On higher difficulties it
  counter-strafes your current movement, closes in, jumps with you, dodges more
  when you draw a bow, leads its aim further when you sprint, and matches your
  hit speed.
- Can load a profile from a file, so you can fight a copy of a player from another
  server. See [DATA-FORMAT.md](DATA-FORMAT.md). `/obot data list` shows the files
  in `plugins/Obot/data/`, and a `sample.yml` is written there on first start.

## Limits you should know

- **The bot cannot watch YouTube or any video.** A plugin has no way to read or
  understand video. It learns from duels on your server and from profile files
  you give it.
- **No bot wins against the best PvP players for sure.** The bot is a zombie driven
  by plugin code, not a real client, so it cannot combo, blockhit-cancel or
  crystal the way a top player does. `unbeatable` is the strongest setting, but
  the name is a label, not a promise.
- **The shield guard is not a raised shield.** Minecraft gives no plugin a way to
  make a mob block, so the guard is a damage reduction between the bot's own
  hits, with a shield block sound when you hit it.
- **The crystal kit is simplified.** The bot places obsidian or a respawn
  anchor next to you, lights it and backs away, one every two seconds or so.
  It does not chain crystals or jump-crystal like a top player. Explosions do
  not break arena blocks.
- **The TNT cart kit is simplified.** The bot places a rail and a TNT minecart
  next to you, lights it and backs away. It does not roll the cart at you like
  a player on a rail line. Explosions do not break arena blocks.
- **A duel needs a real player.** The bot does not fight on its own, so it needs
  someone to join the server.
- Damage from the bot to you goes through the normal armour and protection rules.
  Damage from you to the bot is normal mob damage, so your weapon works as usual.
