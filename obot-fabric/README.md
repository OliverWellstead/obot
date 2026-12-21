# Obot Fabric

Client-side Fabric mod version of the Obot PvP bot for Minecraft 26.4.1.
It brings the 1v1 bot features of the Paper plugin into singleplayer and LAN worlds.
The bot is a temporary vanilla mannequin entity. No NPC plugin, no world copy, no gamemode change.

## Build

Needs Java 25.

```
./gradlew build
```

The mod jar is `build/libs/obot-fabric-1.0.0.jar`.

## Install

1. Install Fabric Loader 0.20.1 or newer for Minecraft 26.4.1.
2. Put Fabric API 0.170.0+26.4.1 and `obot-fabric-1.0.0.jar` in `.minecraft/mods`.
3. Start the game and open a world.

The mod runs the bot logic on the integrated server. For a dedicated server, put the same jar on the server too.

## Arenas (coordinates)

Arenas are coordinate boxes, not worlds. They are stored in `config/obot/arenas.json`.

1. Stand in the arena and run:
   `/obot arena set <name> <x1> <y1> <z1> <x2> <y2> <z2>`
   This sets the box in your current dimension.
2. Stand where the player should start and run:
   `/obot arena setspawn <name>`
   Or use coordinates: `/obot arena setspawn <name> <x> <y> <z> <yaw>`
3. Optional, stand where the bot should start and run:
   `/obot arena setbotspawn <name>`
   Or: `/obot arena setbotspawn <name> <x> <y> <z>`, or `/obot arena setbotspawn <name> clear`.
4. Check with `/obot arena list`. Move to an arena with `/obot arena tp <name>`. Remove one with `/obot arena delete <name>`.

The first arena in the list is the default. If no arena exists, `/obot <kit> <difficulty>` fights where you stand.

## Commands

- `/obot <kit> <difficulty> [arena]` - start a duel in an arena.
- `/obot auto <kit> <difficulty> [arena]` - endless rounds. Two wins in a row move the difficulty up; two losses move it down. The next round starts after 3 seconds.
- `/obot summon <kit> <difficulty>` - fight the bot where you stand.
- `/obot stop` - end the duel or auto-duel.
- `/obot list` - list kits, arenas and difficulties.
- `/obot kit <name>` - show the gear and rules of a kit.
- `/obot kit create <id> [name]` - save your current inventory (all 36 slots, armor, off hand) as a custom kit. The selected hotbar slot becomes slot 1.
- `/obot kit delete <id>` - delete a custom kit.
- `/obot stats` - show what the bot learned about you.
- `/obot top` - show the best players against the bot.
- `/obot reset` - clear your learned profile.
- `/obot reload` - reload config, custom kits and arenas.
- `/obot help` - show the command list.

## Kits and difficulties

- Built-in kits: sword, axe, netherite, diamondpot, ironpot, smp, uhc, builduhc, sumo, boxing, classic, gapple, crystal, mace, tntcart, skywars, bedfight, bridge, mlgrush, trident, soup.
- `mirror` - the bot copies your current inventory at the start of each duel (inventory, armor, off hand). Its rules are inferred from the items: shield, bow, mace, apples, potions, totems, arrows, crystals, obsidian, glowstone, anchors, TNT carts, blocks, pickaxe and axe.
- Difficulties: beginner, intermediate, advanced, pro, unbeatable.
- Learned profiles are saved in `config/obot/learned.json`.

## Survival friendly

- No gamemode change. Your items are saved before the duel and restored after it.
- Your death in a duel is cancelled and counts as a bot loss for you (bot wins).
- Blocks the bot places or mines are put back at the end of the duel.
- The bot drops no items and is removed after the duel.
- You go to the arena spawn at duel start and back to your old position at duel end.
- Leaving the arena box or the world ends the duel.
- The `mirror` kit does not take your items. You fight with a copy of them.

## Limits

Nothing in this mod was run in a live game. It only passed the Gradle compile and build.
Bot combat, kits, commands and arena handling may need fixes when tested in game.
