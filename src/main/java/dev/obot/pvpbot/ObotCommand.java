package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Registry;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

/** /obot &lt;kit&gt; &lt;arena&gt; &lt;difficulty&gt; and the helper sub commands. */
public final class ObotCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUB_COMMANDS = List.of(
            "list", "kit", "kiteditor", "stop", "auto", "summon",
            "bridge", "combo", "aim", "train", "stats", "top", "reset", "reload", "arena",
            "data", "say", "enchant", "give", "help");
    private static final List<String> ARENA_SUB = List.of(
            "list", "create", "load", "unload", "tp", "edit", "setspawn", "setbotspawn", "save", "delete", "pool");
    private static final List<String> KIT_EDITOR_SUB = List.of(
            "create", "edit", "save", "cancel", "set", "delete");
    private static final List<String> KIT_FIELDS = List.of(
            "display-name", "icon", "helmet", "chestplate", "leggings", "boots", "main-hand", "off-hand",
            "shield", "totems", "heal-potions", "golden-apples", "ranged", "crystals", "mace",
            "blocks", "block-material", "block-count", "wind-charges", "pickaxe", "obsidian",
            "glowstone", "anchors", "tnt-carts", "rails", "hit-cooldown-ticks", "effects");

    private final ObotPlugin plugin;
    /** Players who are editing a kit; their own items wait here until save or cancel. */
    private final Map<UUID, EditSession> edits = new HashMap<>();

    private static final class EditSession {
        final String kitId;
        final ItemStack[] storage;
        final ItemStack[] armor;
        final ItemStack offhand;
        final GameMode gameMode;

        EditSession(String kitId, ItemStack[] storage, ItemStack[] armor, ItemStack offhand,
                GameMode gameMode) {
            this.kitId = kitId;
            this.storage = storage;
            this.armor = armor;
            this.offhand = offhand;
            this.gameMode = gameMode;
        }
    }

    ObotCommand(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        return switch (first) {
            case "help" -> {
                help(sender);
                yield true;
            }
            case "list" -> {
                list(sender);
                yield true;
            }
            case "kit" -> kit(sender, args);
            case "kiteditor" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can open the kit editor GUI."));
                } else if (!sender.hasPermission("obot.admin")) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for kit editing."));
                } else {
                    plugin.npc().openKitEditor(player);
                }
                yield true;
            }
            case "stop" -> stop(sender, args);
            case "auto" -> auto(sender, args);
            case "summon" -> summon(sender, args);
            case "bridge" -> bridge(sender, args);
            case "combo" -> combo(sender, args);
            case "aim" -> aim(sender, args);
            case "train" -> {
                train(sender);
                yield true;
            }
            case "stats" -> stats(sender, args);
            case "top" -> top(sender, args);
            case "reset" -> reset(sender, args);
            case "reload" -> reload(sender);
            case "arena" -> arena(sender, args);
            case "data" -> data(sender, args);
            case "say" -> say(sender, args);
            case "enchant" -> enchant(sender, args);
            case "give" -> give(sender, args);
            default -> start(sender, args);
        };
    }

    // --- duel -------------------------------------------------------------

    private boolean start(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return true;
        }
        Player target;
        if (args.length >= 4) {
            target = Bukkit.getPlayerExact(args[3]);
            if (target == null) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[3] + "&c is online."));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe console must name a player: /obot <kit> <difficulty> [arena] <player>"));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return true;
        }
        if (!target.equals(sender) && !sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only start a duel for yourself."));
            return true;
        }

        String kitId = args[0].toLowerCase(Locale.ROOT);
        String difficultyId = args[1].toLowerCase(Locale.ROOT);

        Kit kit = plugin.settings().kits().get(kitId);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[0] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }

        Difficulty difficulty = plugin.settings().difficulties().get(difficultyId);
        if (difficulty == null || difficultyLocked(sender, target, difficulty)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown difficulty &f" + args[1]
                    + "&c. Difficulties: &f" + String.join(", ", visibleDifficultyIds(sender))));
            return true;
        }

        String resolvedArena = pickArena(sender, args.length >= 3 ? args[2] : null);
        if (resolvedArena == null) {
            return true;
        }

        plugin.bots().start(target, kit, difficulty, resolvedArena);
        return true;
    }

    /** /obot auto <kit> <difficulty> [arena] [player]: endless rounds with a moving difficulty. */
    private boolean auto(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot auto <kit> <difficulty> [arena] [player]"));
            return true;
        }
        Player target;
        if (args.length >= 5) {
            target = Bukkit.getPlayerExact(args[4]);
            if (target == null) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[4] + "&c is online."));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe console must name a player: /obot auto <kit> <difficulty> [arena] <player>"));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return true;
        }
        if (!target.equals(sender) && !sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only start a duel for yourself."));
            return true;
        }
        String kitId = args[1].toLowerCase(Locale.ROOT);
        Kit kit = plugin.settings().kits().get(kitId);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[1] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        String difficultyId = args[2].toLowerCase(Locale.ROOT);
        Difficulty difficulty = plugin.settings().difficulties().get(difficultyId);
        if (difficulty == null || difficultyLocked(sender, target, difficulty)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown difficulty &f" + args[2]
                    + "&c. Difficulties: &f" + String.join(", ", visibleDifficultyIds(sender))));
            return true;
        }
        String resolvedArena = pickArena(sender, args.length >= 4 ? args[3] : null);
        if (resolvedArena == null) {
            return true;
        }
        plugin.bots().startAuto(target, kit, difficulty, resolvedArena);
        return true;
    }

    /** True when the difficulty is the unbeatable bot and the player has not unlocked it. */
    private boolean difficultyLocked(CommandSender sender, Player target, Difficulty difficulty) {
        String top = plugin.settings().unbeatableId();
        if (top == null || !top.equalsIgnoreCase(difficulty.id())) {
            return false;
        }
        return !sender.hasPermission("obot.admin")
                && !plugin.unlocks().isUnlocked(target.getUniqueId());
    }

    /** Difficulty names a sender can see: the unbeatable bot stays hidden until unlocked. */
    private List<String> visibleDifficultyIds(CommandSender sender) {
        String top = plugin.settings().unbeatableId();
        UUID playerId = sender instanceof Player player ? player.getUniqueId() : null;
        boolean unlocked = sender.hasPermission("obot.admin")
                || (playerId != null && plugin.unlocks().isUnlocked(playerId));
        List<String> ids = new ArrayList<>();
        for (String id : plugin.settings().difficultyIds()) {
            if (top != null && id.equalsIgnoreCase(top) && !unlocked) {
                continue;
            }
            ids.add(id);
        }
        return ids;
    }

    /** Finds an arena by name, or the first duel arena when no name is given. */
    private String pickArena(CommandSender sender, String name) {
        if (name != null) {
            String resolved = resolveArena(name);
            if (resolved != null) {
                return resolved;
            }
            List<String> arenas = plugin.arenas().list();
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo arena &f" + name + "&c in &f"
                    + plugin.arenas().folder().getAbsolutePath() + "&c."));
            sender.sendMessage(Msg.of("&7Arenas found: &f"
                    + (arenas.isEmpty() ? "(none - add a world folder)" : String.join(", ", arenas))));
            return null;
        }
        for (String candidate : plugin.arenas().pool("duel")) {
            String resolved = resolveArena(candidate);
            if (resolved != null) {
                return resolved;
            }
        }
        List<String> arenas = plugin.arenas().list();
        if (!arenas.isEmpty()) {
            return arenas.get(0);
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &cNo arenas found in &f"
                + plugin.arenas().folder().getAbsolutePath() + "&c."));
        sender.sendMessage(Msg.of("&7Arenas found: &f(none - add a world folder)"));
        return null;
    }

    /** /obot summon <kit> <difficulty> [player]: a bot in your own world, no arena. */
    private boolean summon(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot summon <kit> <difficulty> [player]"));
            return true;
        }
        Player target;
        if (args.length >= 4) {
            target = Bukkit.getPlayerExact(args[3]);
            if (target == null) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[3] + "&c is online."));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe console must name a player: /obot summon <kit> <difficulty> <player>"));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return true;
        }
        if (!target.equals(sender) && !sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only summon a bot for yourself."));
            return true;
        }
        String kitId = args[1].toLowerCase(Locale.ROOT);
        Kit kit = plugin.settings().kits().get(kitId);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[1] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        Difficulty difficulty = plugin.settings().difficulties().get(args[2].toLowerCase(Locale.ROOT));
        if (difficulty == null || difficultyLocked(sender, target, difficulty)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown difficulty &f" + args[2]
                    + "&c. Difficulties: &f" + String.join(", ", visibleDifficultyIds(sender))));
            return true;
        }
        plugin.bots().startSummon(target, kit, difficulty);
        return true;
    }

    /** /obot bridge [player] | /obot bridge top: bridge practice in its own arena. */
    private boolean bridge(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use bridge practice."));
            return true;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("top")) {
            List<String> lines = plugin.bridge().topLines();
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Best bridge times:"));
            if (lines.isEmpty()) {
                sender.sendMessage(Msg.of("&7No bridge times yet. Run &f/obot bridge&7."));
            } else {
                for (String line : lines) {
                    sender.sendMessage(Msg.of(line));
                }
            }
            return true;
        }
        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[1] + "&c is online."));
                return true;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe console must name a player: /obot bridge <player>"));
            return true;
        }
        if (!target.equals(sender) && !sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only start bridge practice for yourself."));
            return true;
        }
        plugin.bridge().start(target);
        return true;
    }

    /** /obot combo [seconds] [player] | /obot combo top: hit a moving dummy to train combos. */
    private boolean combo(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use combo training."));
            return true;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("top")) {
            List<String> lines = plugin.combo().topLines();
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Best combo training scores:"));
            if (lines.isEmpty()) {
                sender.sendMessage(Msg.of("&7No scores yet. Run &f/obot combo&7."));
            } else {
                for (String line : lines) {
                    sender.sendMessage(Msg.of(line));
                }
            }
            return true;
        }
        Player target = null;
        int seconds = 30;
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            if (arg.matches("\\d+") && target == null) {
                seconds = Math.max(5, Math.min(600, Integer.parseInt(arg)));
            } else if (target == null) {
                target = Bukkit.getPlayerExact(arg);
                if (target == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + arg + "&c is online."));
                    return true;
                }
            } else {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot combo [seconds] [player]"));
                return true;
            }
        }
        if (target == null) {
            if (sender instanceof Player player) {
                target = player;
            } else {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cThe console must name a player: /obot combo [seconds] <player>"));
                return true;
            }
        }
        if (!target.equals(sender) && !sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only start combo training for yourself."));
            return true;
        }
        plugin.combo().start(target, seconds);
        return true;
    }

    /** /obot aim [seconds]: shoot a moving target in an aim arena. */
    private boolean aim(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use aim training."));
            return true;
        }
        if (!(sender instanceof Player target)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can use aim training."));
            return true;
        }
        int seconds = 30;
        if (args.length >= 2) {
            try {
                seconds = Math.max(5, Math.min(300, Integer.parseInt(args[1])));
            } catch (NumberFormatException e) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot aim [seconds]"));
                return true;
            }
        }
        plugin.aim().start(target, seconds);
        return true;
    }

    /** /obot train: all training modes in one list. */
    private void train(CommandSender sender) {
        sender.sendMessage(Msg.of("&8[&cObot&8] &7PvP trainer modes:"));
        sender.sendMessage(Msg.of("&f/obot <kit> <difficulty> [arena] &7- duel the bot with a kit"));
        sender.sendMessage(Msg.of("&f/obot auto <kit> <difficulty> [arena] &7- endless rounds; level moves with your results"));
        sender.sendMessage(Msg.of("&f/obot summon <kit> <difficulty> &7- fight the bot in your own world"));
        sender.sendMessage(Msg.of("&f/obot combo [seconds] &7- combo, click speed and critical hits on a dummy"));
        sender.sendMessage(Msg.of("&f/obot bridge &7- timed bridge practice in its own arena"));
        sender.sendMessage(Msg.of("&f/obot aim [seconds] &7- shoot a moving target in an aim arena"));
        sender.sendMessage(Msg.of("&7Records: &f/obot combo top&7, &f/obot aim top&7, &f/obot bridge top"));
        sender.sendMessage(Msg.of("&7Kits cover sword, axe, crystal, mace, TNT cart, bow, bridge and more: &f/obot list"));
    }

    private String resolveArena(String name) {
        for (String arena : plugin.arenas().list()) {
            if (arena.equals(name) || arena.equalsIgnoreCase(name)) {
                return arena;
            }
        }
        return null;
    }

    // --- kit details -------------------------------------------------------

    private boolean kit(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit <name>"));
            sender.sendMessage(Msg.of("&7Kits: &f" + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        switch (id) {
            case "create" -> { return kitCreate(sender, args); }
            case "edit" -> { return kitEdit(sender, args); }
            case "save" -> { return kitSave(sender, args); }
            case "cancel" -> { return kitCancel(sender); }
            case "set" -> { return kitSet(sender, args); }
            case "delete" -> { return kitDelete(sender, args); }
            default -> { }
        }
        Kit kit = plugin.settings().kits().get(id);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[1] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Kit " + kit.displayName() + " &7(&f" + kit.id() + "&7):"));
        for (String line : kit.summary()) {
            sender.sendMessage(Msg.of(line));
        }
        for (String line : kit.rules()) {
            sender.sendMessage(Msg.of(line));
        }
        return true;
    }

    // --- kit creator and editor (operators) -------------------------------

    private boolean kitEditorAllowed(CommandSender sender) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for kit editing."));
            return false;
        }
        return true;
    }

    /** /obot kit create <id> [display name]: a new kit from the operator's gear. */
    private boolean kitCreate(CommandSender sender, String[] args) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can create a kit from their gear. "
                    + "Use /obot kit set <kit> <field> <value> from the console."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit create <id> [display name]"));
            return true;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_-]{2,24}")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUse 2 to 24 letters, numbers, '-' or '_' in the kit name."));
            return true;
        }
        if (id.equals("mirror") || plugin.settings().kits().containsKey(id)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cKit &f" + id + "&c already exists. "
                    + "Edit it with /obot kit edit " + id));
            return true;
        }
        String display = args.length >= 4 ? String.join(" ", List.of(args).subList(3, args.length)) : id;
        YamlConfiguration yml = loadCustomKits();
        String path = "kits." + id + ".";
        yml.set(path + "display-name", display);
        yml.set(path + "icon", "");
        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = savedStorage(inv);
        writeGear(yml, path, inv.getHelmet(), inv.getChestplate(), inv.getLeggings(),
                inv.getBoots(), storage[0], inv.getItemInOffHand());
        writeInventory(yml, path, storage);
        yml.set(path + "shield", false);
        yml.set(path + "totems", 0);
        yml.set(path + "heal-potions", 0);
        yml.set(path + "golden-apples", 0);
        yml.set(path + "ranged", false);
        yml.set(path + "crystals", false);
        yml.set(path + "mace", false);
        yml.set(path + "blocks", false);
        yml.set(path + "block-material", Material.COBBLESTONE.name());
        yml.set(path + "block-count", 64);
        yml.set(path + "wind-charges", 0);
        yml.set(path + "pickaxe", "");
        yml.set(path + "obsidian", 0);
        yml.set(path + "glowstone", 0);
        yml.set(path + "anchors", 0);
        yml.set(path + "tnt-carts", 0);
        yml.set(path + "rails", 0);
        yml.set(path + "hit-cooldown-ticks", 0);
        yml.set(path + "effects", null);
        if (!saveCustomKits(yml)) {
            return true;
        }
        plugin.reloadSettings();
        sender.sendMessage(Msg.of("&8[&cObot&8] &aKit &f" + id + " &acreated from your gear."));
        sender.sendMessage(Msg.of("&7Change gear with &f/obot kit edit " + id
                + "&7, and rules with &f/obot kit set " + id + " <field> <value>&7."));
        return true;
    }

    /** /obot kit edit <id>: puts the kit gear on the operator to change it. */
    private boolean kitEdit(CommandSender sender, String[] args) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can use the gear editor."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit edit <kit>"));
            return true;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        if (id.equals("mirror")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe mirror kit is made from the player's gear and cannot be edited."));
            return true;
        }
        Kit kit = plugin.settings().kits().get(id);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[2] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        EditSession old = edits.remove(player.getUniqueId());
        if (old != null) {
            restoreInventory(player, old);
        }
        PlayerInventory inv = player.getInventory();
        EditSession session = new EditSession(id,
                copyAll(inv.getStorageContents()), copyAll(inv.getArmorContents()),
                inv.getItemInOffHand() == null ? null : inv.getItemInOffHand().clone(),
                player.getGameMode());
        edits.put(player.getUniqueId(), session);
        inv.clear();
        player.setGameMode(GameMode.SURVIVAL);
        if (kit.hasItems()) {
            inv.setStorageContents(kit.items());
            inv.setHeldItemSlot(0);
        } else {
            inv.setItemInMainHand(orAir(kit.mainHand()));
        }
        inv.setHelmet(orAir(kit.helmet()));
        inv.setChestplate(orAir(kit.chestplate()));
        inv.setLeggings(orAir(kit.leggings()));
        inv.setBoots(orAir(kit.boots()));
        inv.setItemInOffHand(orAir(kit.offHand()));
        sender.sendMessage(Msg.of("&8[&cObot&8] &eEditing kit &f" + kit.id()
                + "&e. Change your armour, hotbar and inventory."));
        sender.sendMessage(Msg.of("&7Then run &f/obot kit save " + kit.id()
                + " &7to keep it, or &f/obot kit cancel &7to undo. Your own items come back."));
        return true;
    }

    /** /obot kit save <id>: keeps the gear the operator changed. */
    private boolean kitSave(CommandSender sender, String[] args) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can use the gear editor."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit save <kit>"));
            return true;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        EditSession session = edits.get(player.getUniqueId());
        if (session == null || !session.kitId.equals(id)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not editing kit &f" + id
                    + "&c. Start with /obot kit edit " + id));
            return true;
        }
        Kit kit = plugin.settings().kits().get(id);
        if (kit == null) {
            restoreInventory(player, edits.remove(player.getUniqueId()));
            sender.sendMessage(Msg.of("&8[&cObot&8] &cKit &f" + id + " &cno longer exists."));
            return true;
        }
        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = savedStorage(inv);
        YamlConfiguration yml = loadCustomKits();
        writeKit(yml, kit);
        String path = "kits." + id + ".";
        writeGear(yml, path, inv.getHelmet(), inv.getChestplate(), inv.getLeggings(),
                inv.getBoots(), storage[0], inv.getItemInOffHand());
        writeInventory(yml, path, storage);
        if (!saveCustomKits(yml)) {
            return true;
        }
        edits.remove(player.getUniqueId());
        restoreInventory(player, session);
        plugin.reloadSettings();
        sender.sendMessage(Msg.of("&8[&cObot&8] &aKit &f" + id + " &asaved. Your own items are back."));
        return true;
    }

    /** /obot kit cancel: puts the operator's own items back. */
    private boolean kitCancel(CommandSender sender) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can use the gear editor."));
            return true;
        }
        EditSession session = edits.remove(player.getUniqueId());
        if (session == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7You are not editing a kit."));
            return true;
        }
        restoreInventory(player, session);
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Kit edit cancelled. Your own items are back."));
        return true;
    }

    /** /obot kit set <kit> <field> <value>: changes one kit rule or gear item. */
    private boolean kitSet(CommandSender sender, String[] args) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (args.length < 5) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit set <kit> <field> <value>"));
            sender.sendMessage(Msg.of("&7Fields: &f" + String.join(", ", KIT_FIELDS)));
            return true;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        if (id.equals("mirror")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe mirror kit cannot be edited."));
            return true;
        }
        Kit kit = plugin.settings().kits().get(id);
        if (kit == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[2] + "&c. Kits: &f"
                    + String.join(", ", plugin.settings().kitIds())));
            return true;
        }
        String field = args[3].toLowerCase(Locale.ROOT);
        String value = String.join(" ", List.of(args).subList(4, args.length)).trim();
        YamlConfiguration yml = loadCustomKits();
        writeKit(yml, kit);
        String path = "kits." + id + ".";
        switch (field) {
            case "display-name" -> yml.set(path + "display-name", value);
            case "shield", "ranged", "crystals", "mace", "blocks" -> {
                Boolean bool = parseBoolean(value);
                if (bool == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cUse true or false for &f" + field + "&c."));
                    return true;
                }
                yml.set(path + field, bool);
            }
            case "totems", "heal-potions", "golden-apples", "block-count", "wind-charges",
                    "obsidian", "glowstone", "anchors", "tnt-carts", "rails",
                    "hit-cooldown-ticks" -> {
                Integer number = parseNonNegative(value);
                if (number == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cUse a number of 0 or more for &f" + field + "&c."));
                    return true;
                }
                yml.set(path + field, number);
            }
            case "block-material" -> {
                Material material = Kit.materialOf(value);
                if (material == null || !material.isBlock()) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown block &f" + value + "&c."));
                    return true;
                }
                yml.set(path + field, material.name());
            }
            case "pickaxe", "icon" -> {
                if (value.isEmpty() || value.equalsIgnoreCase("none") || value.equalsIgnoreCase("air")) {
                    yml.set(path + field, "");
                } else {
                    Material material = Kit.materialOf(value);
                    if (material == null) {
                        sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown item &f" + value + "&c."));
                        return true;
                    }
                    yml.set(path + field, material.name());
                }
            }
            case "helmet", "chestplate", "leggings", "boots", "main-hand", "off-hand" -> {
                if (value.isEmpty() || value.equalsIgnoreCase("none") || value.equalsIgnoreCase("air")) {
                    yml.set(path + field, "");
                } else {
                    Material material = Kit.materialOf(value);
                    if (material == null) {
                        sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown item &f" + value + "&c."));
                        return true;
                    }
                    yml.set(path + field, material.name());
                }
            }
            case "effects" -> {
                if (value.isEmpty() || value.equalsIgnoreCase("none")) {
                    yml.set(path + "effects", null);
                } else {
                    yml.set(path + "effects", null);
                    for (String part : value.split(",")) {
                        String[] bits = part.trim().split("\\s*:\\s*|\\s+");
                        if (bits.length == 0 || bits[0].isBlank()) {
                            continue;
                        }
                        if (Kit.potionType(bits[0]) == null) {
                            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown effect &f" + bits[0]
                                    + "&c. Example: &fspeed:2,strength:1"));
                            return true;
                        }
                        int level = 1;
                        if (bits.length > 1) {
                            Integer parsed = parseNonNegative(bits[1]);
                            if (parsed == null || parsed < 1 || parsed > 3) {
                                sender.sendMessage(Msg.of("&8[&cObot&8] &cEffect level must be 1, 2 or 3."));
                                return true;
                            }
                            level = parsed;
                        }
                        yml.set(path + "effects." + bits[0].toLowerCase(Locale.ROOT), level);
                    }
                }
            }
            default -> {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown field &f" + field + "&c. Fields: &f"
                        + String.join(", ", KIT_FIELDS)));
                return true;
            }
        }
        if (!saveCustomKits(yml)) {
            return true;
        }
        plugin.reloadSettings();
        sender.sendMessage(Msg.of("&8[&cObot&8] &aKit &f" + id + " &aupdated: &f" + field + " = " + value));
        return true;
    }

    /** /obot kit delete <kit>: removes a custom kit or an operator's changes to a kit. */
    private boolean kitDelete(CommandSender sender, String[] args) {
        if (!kitEditorAllowed(sender)) {
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot kit delete <kit>"));
            return true;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        if (id.equals("mirror")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThe mirror kit cannot be deleted."));
            return true;
        }
        if (!plugin.settings().kits().containsKey(id)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown kit &f" + args[2] + "&c."));
            return true;
        }
        YamlConfiguration yml = loadCustomKits();
        if (yml.get("kits." + id) == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Kit &f" + id
                    + " &7comes from config.yml and has no changes from the kit editor. "
                    + "Edit config.yml to remove it."));
            return true;
        }
        yml.set("kits." + id, null);
        if (!saveCustomKits(yml)) {
            return true;
        }
        plugin.reloadSettings();
        if (plugin.settings().kits().containsKey(id)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Kit editor changes for &f" + id
                    + " &7removed. The config.yml version is back."));
        } else {
            sender.sendMessage(Msg.of("&8[&cObot&8] &aKit &f" + id + " &adeleted."));
        }
        return true;
    }

    /** Puts a player's own items back after a kit edit. */
    private void restoreInventory(Player player, EditSession session) {
        if (session == null || !player.isOnline()) {
            return;
        }
        PlayerInventory inv = player.getInventory();
        inv.setStorageContents(session.storage);
        inv.setArmorContents(session.armor);
        inv.setItemInOffHand(session.offhand);
        if (session.gameMode != null) {
            player.setGameMode(session.gameMode);
        }
    }

    /** Called when an operator leaves the server while editing a kit. */
    public void restoreEdit(Player player) {
        restoreInventory(player, edits.remove(player.getUniqueId()));
    }

    /** True while the player is in a kit edit session. */
    public boolean isEditing(UUID playerId) {
        return edits.containsKey(playerId);
    }

    private YamlConfiguration loadCustomKits() {
        File file = plugin.customKitsFile();
        if (!file.getParentFile().isDirectory()) {
            file.getParentFile().mkdirs();
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    private boolean saveCustomKits(YamlConfiguration yml) {
        try {
            yml.save(plugin.customKitsFile());
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save custom-kits.yml: " + e.getMessage());
            return false;
        }
    }

    /** Writes all rules and gear of a kit into custom-kits.yml. */
    private static void writeKit(YamlConfiguration yml, Kit kit) {
        String path = "kits." + kit.id() + ".";
        yml.set(path + "display-name", kit.displayName());
        yml.set(path + "icon", kit.icon() == null ? "" : kit.icon().name());
        writeGear(yml, path, kit.helmet(), kit.chestplate(), kit.leggings(), kit.boots(),
                kit.mainHand(), kit.offHand());
        writeInventory(yml, path, kit.items());
        yml.set(path + "shield", kit.shield());
        yml.set(path + "totems", kit.totems());
        yml.set(path + "heal-potions", kit.healPotions());
        yml.set(path + "golden-apples", kit.goldenApples());
        yml.set(path + "ranged", kit.ranged());
        yml.set(path + "crystals", kit.crystals());
        yml.set(path + "mace", kit.mace());
        yml.set(path + "blocks", kit.blocks());
        yml.set(path + "block-material", kit.blockMaterial().name());
        yml.set(path + "block-count", kit.blockCount());
        yml.set(path + "wind-charges", kit.windCharges());
        yml.set(path + "pickaxe", materialName(kit.pickaxe()));
        yml.set(path + "obsidian", kit.obsidian());
        yml.set(path + "glowstone", kit.glowstone());
        yml.set(path + "anchors", kit.anchors());
        yml.set(path + "tnt-carts", kit.tntCarts());
        yml.set(path + "rails", kit.rails());
        yml.set(path + "hit-cooldown-ticks", kit.hitCooldownTicks());
        yml.set(path + "effects", null);
        for (Map.Entry<String, Integer> entry : kit.effects().entrySet()) {
            yml.set(path + "effects." + entry.getKey(), entry.getValue() + 1);
        }
    }

    /** Writes the six gear items and their enchantments. */
    private static void writeGear(YamlConfiguration yml, String path, ItemStack helmet,
            ItemStack chestplate, ItemStack leggings, ItemStack boots, ItemStack mainHand,
            ItemStack offHand) {
        yml.set(path + "helmet", materialName(helmet));
        yml.set(path + "chestplate", materialName(chestplate));
        yml.set(path + "leggings", materialName(leggings));
        yml.set(path + "boots", materialName(boots));
        yml.set(path + "main-hand", materialName(mainHand));
        yml.set(path + "off-hand", materialName(offHand));
        yml.set(path + "enchants", null);
        writeEnchants(yml, path, helmet);
        writeEnchants(yml, path, chestplate);
        writeEnchants(yml, path, leggings);
        writeEnchants(yml, path, boots);
        writeEnchants(yml, path, mainHand);
        writeEnchants(yml, path, offHand);
    }

    private static void writeEnchants(YamlConfiguration yml, String path, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        String base = path + "enchants." + stack.getType().name() + ".";
        for (Map.Entry<Enchantment, Integer> entry : meta.getEnchants().entrySet()) {
            yml.set(base + entry.getKey().getKey().getKey(), entry.getValue());
        }
    }

    /** Copies the player's 36 storage slots and moves the held item to slot 0. */
    private static ItemStack[] savedStorage(PlayerInventory inv) {
        ItemStack[] storage = copyAll(inv.getStorageContents());
        int held = inv.getHeldItemSlot();
        if (held > 0 && held < storage.length) {
            ItemStack swap = storage[0];
            storage[0] = storage[held];
            storage[held] = swap;
        }
        return storage;
    }

    /** Writes the full inventory of a kit into custom-kits.yml. */
    private static void writeInventory(YamlConfiguration yml, String path, ItemStack[] storage) {
        yml.set(path + "inventory", Kit.encodeItems(storage));
    }

    private static String materialName(ItemStack stack) {
        return stack == null || stack.getType().isAir() ? "" : stack.getType().name();
    }

    private static ItemStack orAir(ItemStack stack) {
        return stack == null ? new ItemStack(Material.AIR) : stack;
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }

    private static Boolean parseBoolean(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on", "1" -> Boolean.TRUE;
            case "false", "no", "off", "0" -> Boolean.FALSE;
            default -> null;
        };
    }

    private static Integer parseNonNegative(String value) {
        try {
            int number = Integer.parseInt(value.trim());
            return number < 0 ? null : number;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** /obot give <player> <godmace|godblade|godbow|godarmor>: gives OP shop gear for free. */
    private boolean give(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin to give OP items."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot give <player> <godmace|godblade|godbow|godarmor>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[1] + "&c is online."));
            return true;
        }
        String item = args[2].toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        List<ItemStack> items = switch (item) {
            case "godmace" -> List.of(EconomyManager.godMace());
            case "godblade", "godsword" -> List.of(EconomyManager.godSword());
            case "godbow" -> List.of(EconomyManager.godBow());
            case "godarmor", "godarmorset" -> EconomyManager.godArmorSet();
            default -> null;
        };
        if (items == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown item &f" + args[2]
                    + "&c. Use godmace, godblade, godbow or godarmor."));
            return true;
        }
        Map<Integer, ItemStack> leftover = target.getInventory()
                .addItem(items.stream().map(ItemStack::clone).toArray(ItemStack[]::new));
        for (ItemStack extra : leftover.values()) {
            target.getWorld().dropItemNaturally(target.getLocation(), extra);
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &aGave &f" + args[2] + " &ato &f" + target.getName() + "&a."));
        if (!(sender instanceof Player p && p.getUniqueId().equals(target.getUniqueId()))) {
            target.sendMessage(Msg.of("&8[&cObot&8] &aYou received &f" + args[2]
                    + (leftover.isEmpty() ? "&a." : " &a(dropped at your feet because your inventory was full).")));
        }
        return true;
    }

    /** /obot enchant remove <player> <enchantment>: takes one enchant off every armor piece. */
    private boolean enchant(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin to change enchants."));
            return true;
        }
        if (args.length < 4 || !args[1].equalsIgnoreCase("remove")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot enchant remove <player> <enchantment>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[2] + "&c is online."));
            return true;
        }
        String wanted = args[3].toLowerCase(Locale.ROOT).replace(' ', '_');
        Enchantment ench = null;
        for (Enchantment candidate : Registry.ENCHANTMENT) {
            if (candidate != null && candidate.getKey().getKey().equalsIgnoreCase(wanted)) {
                ench = candidate;
                break;
            }
        }
        if (ench == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cUnknown enchantment &f" + args[3] + "&c."));
            return true;
        }
        int removed = 0;
        PlayerInventory inv = target.getInventory();
        ItemStack[] armor = inv.getArmorContents();
        for (ItemStack piece : armor) {
            removed += stripEnchant(piece, ench);
        }
        inv.setArmorContents(armor);
        ItemStack[] storage = inv.getStorageContents();
        boolean storageChanged = false;
        for (ItemStack stack : storage) {
            if (stack == null || stack.getType().isAir() || !isArmorPiece(stack.getType())) {
                continue;
            }
            if (stripEnchant(stack, ench) > 0) {
                removed++;
                storageChanged = true;
            }
        }
        if (storageChanged) {
            inv.setStorageContents(storage);
        }
        ItemStack off = inv.getItemInOffHand();
        if (stripEnchant(off, ench) > 0) {
            removed++;
            inv.setItemInOffHand(off);
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &aRemoved &f" + ench.getKey().getKey()
                + " &afrom &f" + removed + " &aarmor piece(s) of &f" + target.getName() + "&a."));
        if (!(sender instanceof Player p && p.getUniqueId().equals(target.getUniqueId()))) {
            target.sendMessage(Msg.of("&8[&cObot&8] &7Enchantment &f" + ench.getKey().getKey()
                    + " &7was removed from your armor."));
        }
        return true;
    }

    private static boolean isArmorPiece(Material material) {
        String name = material.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS");
    }

    private static int stripEnchant(ItemStack stack, Enchantment ench) {
        if (stack == null || stack.getType().isAir()) {
            return 0;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasEnchant(ench)) {
            return 0;
        }
        meta.removeEnchant(ench);
        stack.setItemMeta(meta);
        return 1;
    }

    // --- simple sub commands ----------------------------------------------

    private boolean stop(CommandSender sender, String[] args) {
        Player target = targetOf(sender, args);
        if (target == null) {
            return true;
        }
        boolean auto = plugin.bots().isAuto(target.getUniqueId());
        if (plugin.bots().duelByPlayer(target.getUniqueId()) == null && !auto) {
            if (plugin.bridge().stop(target)) {
                if (!target.equals(sender)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &7Bridge practice of &f" + target.getName() + " &7stopped."));
                }
                return true;
            }
            if (plugin.combo().stop(target)) {
                if (!target.equals(sender)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &7Combo training of &f" + target.getName() + " &7stopped."));
                }
                return true;
            }
            if (plugin.aim().stop(target)) {
                if (!target.equals(sender)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &7Aim training of &f" + target.getName() + " &7stopped."));
                }
                return true;
            }
            sender.sendMessage(Msg.of("&8[&cObot&8] &7" + target.getName() + " is not fighting the bot."));
            return true;
        }
        plugin.bots().stop(target.getUniqueId());
        if (auto) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel stopped for &f" + target.getName() + "&7."));
        } else if (!target.equals(sender)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Duel of &f" + target.getName() + " &7stopped."));
        }
        return true;
    }

    /** /obot top [duels|combo|bridge]: best players by category. */
    private boolean top(CommandSender sender, String[] args) {
        String category = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "duels";
        switch (category) {
            case "duels" -> {
                List<Learner.Profile> best = plugin.learner().top(10);
                if (best.isEmpty()) {
                    showTop(sender, "Best players against the bot:", List.of(),
                            "&7Nothing learned yet. Fight the bot to fill this list.");
                    return true;
                }
                List<String> lines = new ArrayList<>();
                int place = 1;
                for (Learner.Profile profile : best) {
                    String name = profile.name == null || profile.name.isBlank()
                            ? "unknown" : profile.name;
                    lines.add("&7" + place + ". &f" + name + " &7- &a" + profile.points
                            + " &7pts, &a" + profile.wins
                            + " &7won, &c" + profile.losses + " &7lost, &f"
                            + profile.duels + " &7duels");
                    place++;
                }
                showTop(sender, "Best players against the bot:", lines, "");
            }
            case "combo" -> showTop(sender, "Best combo scores:", plugin.combo().topLines(),
                    "&7No combo scores yet. Run &f/obot combo&7.");
            case "aim" -> showTop(sender, "Best aim scores:", plugin.aim().topLines(),
                    "&7No aim scores yet. Run &f/obot aim&7.");
            case "bridge" -> showTop(sender, "Best bridge times:", plugin.bridge().topLines(),
                    "&7No bridge times yet. Run &f/obot bridge&7.");
            default -> sender.sendMessage(Msg.of(
                    "&8[&cObot&8] &7Usage: &f/obot top [duels|combo|aim|bridge]"));
        }
        return true;
    }

    private void showTop(CommandSender sender, String header, List<String> lines, String empty) {
        sender.sendMessage(Msg.of("&8[&cObot&8] &7" + header));
        if (lines.isEmpty()) {
            if (!empty.isEmpty()) {
                sender.sendMessage(Msg.of(empty));
            }
            return;
        }
        for (String line : lines) {
            sender.sendMessage(Msg.of(line));
        }
    }

    private boolean stats(CommandSender sender, String[] args) {
        Player target = targetOf(sender, args);
        if (target == null) {
            return true;
        }
        Learner.Profile profile = plugin.learner().get(target.getUniqueId());
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Learned profile of &f" + target.getName() + "&7:"));
        sender.sendMessage(Msg.of("&7Points: &a" + profile.points));
        sender.sendMessage(Msg.of("&7Duels: &f" + profile.duels + " &7(won &f" + profile.wins
                + "&7, lost &f" + profile.losses + "&7)"));
        if (profile.samples == 0) {
            sender.sendMessage(Msg.of("&7No movement learned yet. Fight the bot or import data."));
        } else {
            sender.sendMessage(Msg.of("&7Strafes: &fleft " + pct(profile.strafeLeft)
                    + " &7/ &fright " + pct(profile.strafeRight)));
            sender.sendMessage(Msg.of("&7Jumps: &f" + pct(profile.jumpRate)
                    + " &7Sprints: &f" + pct(profile.sprintRate)));
            sender.sendMessage(Msg.of("&7Crits: &f" + pct(profile.critRate)
                    + " &7Bow hits: &f" + pct(profile.bowRate)));
            sender.sendMessage(Msg.of("&7Average distance: &f" + String.format("%.2f", profile.avgDistance)
                    + " &7blocks, hit every &f" + String.format("%.1f", profile.avgHitInterval) + " &7ticks"));
            sender.sendMessage(Msg.of("&7Samples: &f" + profile.samples));
        }
        UUID playerId = target.getUniqueId();
        sender.sendMessage(Msg.of("&7Training records:"));
        int comboBest = plugin.combo().bestCombo(playerId);
        int comboCps = plugin.combo().bestCps(playerId);
        sender.sendMessage(Msg.of("&7Combo: " + (comboBest == 0 && comboCps == 0
                ? "&7none yet"
                : "best combo &f" + comboBest + "&7, best CPS &f" + comboCps)));
        double bridgeBest = plugin.bridge().bestTime(target);
        sender.sendMessage(Msg.of("&7Bridge: " + (bridgeBest < 0
                ? "&7none yet"
                : "&f" + String.format("%.2f", bridgeBest) + "s")));
        return true;
    }

    private boolean reset(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            return true;
        }
        Player target = targetOf(sender, args);
        if (target == null) {
            return true;
        }
        plugin.learner().reset(target.getUniqueId());
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Learned profile of &f" + target.getName() + " &7cleared."));
        return true;
    }

    /** /obot say <player|all> <message>: a message from the plugin to a player or to everyone. */
    private boolean say(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot say <player|all> <message>"));
            return true;
        }
        String target = args[1];
        String message = String.join(" ", List.of(args).subList(2, args.length));
        var text = Msg.of("&8[&cObot&8] &e" + message);
        if (target.equalsIgnoreCase("all") || target.equalsIgnoreCase("@a")) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                online.sendMessage(text);
            }
            plugin.getLogger().info("Chat to all: " + message);
            if (!(sender instanceof Player)) {
                sender.sendMessage(Msg.of("&7Sent to all online players: &f" + message));
            }
            return true;
        }
        Player player = Bukkit.getPlayerExact(target);
        if (player == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + target + "&c is online."));
            return true;
        }
        player.sendMessage(text);
        plugin.getLogger().info("Chat to " + player.getName() + ": " + message);
        if (!sender.equals(player)) {
            sender.sendMessage(Msg.of("&7Sent to &f" + player.getName() + "&7: &f" + message));
        }
        return true;
    }

    private boolean reload(CommandSender sender) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            return true;
        }
        plugin.reloadSettings();
        sender.sendMessage(Msg.of("&8[&cObot&8] &7config.yml reloaded: &f"
                + plugin.settings().kits().size() + " &7kits, &f"
                + plugin.settings().difficulties().size() + " &7difficulties."));
        return true;
    }

    private void list(CommandSender sender) {
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Kits: &f" + String.join(", ", plugin.settings().kitIds())));
        List<String> arenas = plugin.arenas().list();
        sender.sendMessage(Msg.of("&7Arenas in &f" + plugin.arenas().folder().getName() + "&7: &f"
                + (arenas.isEmpty() ? "(none)" : String.join(", ", arenas))));
        sender.sendMessage(Msg.of("&7Difficulties: &f"
                + String.join(", ", visibleDifficultyIds(sender))));
        sender.sendMessage(Msg.of("&7Start a duel: &f/obot <kit> <difficulty> [arena]"));
        sender.sendMessage(Msg.of("&7Auto rounds: &f/obot auto <kit> <difficulty> [arena]"));
        sender.sendMessage(Msg.of("&7Training modes: &f/obot train &7(combo, aim, bridge)"));
    }

    private void usage(CommandSender sender) {
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot <kit> <difficulty> [arena] [player]"));
        sender.sendMessage(Msg.of("&7See &f/obot list &7for the kit, arena and difficulty names."));
    }

    private void help(CommandSender sender) {
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Commands:"));
        sender.sendMessage(Msg.of("&f/obot help &7- show this command list"));
        sender.sendMessage(Msg.of("&f/obot <kit> <difficulty> [arena] &7- teleport to an arena and fight"));
        sender.sendMessage(Msg.of("&f/obot list &7- kits, arenas and difficulties"));
        sender.sendMessage(Msg.of("&f/obot kit <name> &7- gear and rules of one kit"));
        sender.sendMessage(Msg.of("&f/obot kiteditor &7- (op) open the kit editor GUI"));
        sender.sendMessage(Msg.of("&f/obot kit create <id> [name] &7- (op) make a kit from your gear"));
        sender.sendMessage(Msg.of("&f/obot kit edit <kit> &7- (op) put kit gear on to change it"));
        sender.sendMessage(Msg.of("&f/obot kit save <kit> | cancel &7- (op) keep or undo a gear edit"));
        sender.sendMessage(Msg.of("&f/obot kit set <kit> <field> <value> &7- (op) change one kit rule or item"));
        sender.sendMessage(Msg.of("&f/obot kit delete <kit> &7- (op) remove a custom kit or edit"));
        sender.sendMessage(Msg.of("&f/obot stop [player] &7- end a duel"));
        sender.sendMessage(Msg.of("&f/obot auto <kit> <difficulty> [arena] &7- endless rounds; difficulty follows wins and losses"));
        sender.sendMessage(Msg.of("&f/obot summon <kit> <difficulty> &7- summon a bot in your own world"));
        sender.sendMessage(Msg.of("&f/obot bridge [player] &7- timed bridge practice in its own arena"));
        sender.sendMessage(Msg.of("&f/obot bridge top &7- best bridge times"));
        sender.sendMessage(Msg.of("&f/obot combo [seconds] [player] &7- combo training on a moving dummy"));
        sender.sendMessage(Msg.of("&f/obot aim [seconds] &7- aim training on a moving target"));
        sender.sendMessage(Msg.of("&f/obot combo top &7- best combo training scores"));
        sender.sendMessage(Msg.of("&f/obot train &7- list all trainer modes"));
        sender.sendMessage(Msg.of("&f/obot stats [player] &7- what the bot learned and training records"));
        sender.sendMessage(Msg.of("&f/obot top [duels|combo|aim|bridge] &7- leaderboards"));
        sender.sendMessage(Msg.of("&f/obot reset [player] &7- clear a learned profile"));
        sender.sendMessage(Msg.of("&f/rep [player|top] &7- reputation, kill streak and top list"));
        sender.sendMessage(Msg.of("&f/shop &7- buy items with reputation, or sell pit items at the Pit Trader NPC"));
        sender.sendMessage(Msg.of("&f/return &7- leave combat and go to the pit entrance"));
        sender.sendMessage(Msg.of("&f/obot say <player|all> <message> &7- send a chat message from the plugin"));
        sender.sendMessage(Msg.of("&f/obot reload &7- reload config.yml"));
        sender.sendMessage(Msg.of("&f/obot arena create <name> &7- make a new flat arena world"));
        sender.sendMessage(Msg.of("&f/obot arena save <name> [world] &7- copy a world into the arena folder"));
        sender.sendMessage(Msg.of("&f/obot arena setspawn <name> &7- set the arena spawn to your position"));
        sender.sendMessage(Msg.of("&f/obot arena setbotspawn <name> [x y z | clear] &7- set where the bot starts"));
        sender.sendMessage(Msg.of("&f/obot arena tp <name> &7- go to an arena"));
        sender.sendMessage(Msg.of("&f/obot arena edit <name> &7- go to an arena in creative mode to edit it"));
        sender.sendMessage(Msg.of("&f/obot arena pool <arena> <duel|combo|aim|bridge|none> &7- pick an arena pool"));
        sender.sendMessage(Msg.of("&f/obot arena list|load|unload|delete &7- manage arena worlds"));
        sender.sendMessage(Msg.of("&f/obot data list &7- profile files you can import"));
        sender.sendMessage(Msg.of("&f/obot data export [player] &7- write a profile file"));
        sender.sendMessage(Msg.of("&f/obot data import <file> [player] &7- load a profile file"));
    }

    // --- arenas -----------------------------------------------------------

    private boolean arena(CommandSender sender, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            return true;
        }
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            List<String> arenas = plugin.arenas().list();
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Arenas in &f"
                    + plugin.arenas().folder().getAbsolutePath() + "&7: &f"
                    + (arenas.isEmpty() ? "(none)" : String.join(", ", arenas))));
            return true;
        }
        String option = args[1].toLowerCase(Locale.ROOT);
        if (args.length < 3) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot arena <create|load|unload|tp|setspawn|setbotspawn|save|delete> <arena>"));
            return true;
        }
        String name = args[2];

        if (option.equals("save")) {
            return saveArena(sender, name, args);
        }
        if (option.equals("delete")) {
            return deleteArena(sender, name, args);
        }
        if (option.equals("create")) {
            return createArena(sender, name);
        }
        if (option.equals("edit")) {
            return editArena(sender, name);
        }
        if (option.equals("pool")) {
            if (args.length < 4) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot arena pool <arena> <duel|combo|aim|bridge|none>"));
                return true;
            }
            String pool = args[3].toLowerCase(Locale.ROOT);
            if (!plugin.arenas().setPool(name, pool)) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cUse an existing arena and a pool: &fduel, combo, aim, bridge, none"));
                return true;
            }
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Arena &f" + name + " &7pool is now &f" + pool + "&7."));
            return true;
        }

        String arenaId = resolveArena(name);
        if (arenaId == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo arena &f" + name + "&c in "
                    + plugin.arenas().folder().getAbsolutePath()));
            return true;
        }
        switch (option) {
            case "load" -> {
                try {
                    World world = plugin.arenas().load(arenaId);
                    Location spawn = plugin.arenas().spawn(arenaId, world);
                    sender.sendMessage(Msg.of("&8[&cObot&8] &aArena &f" + arenaId
                            + " &aloaded. Spawn: &f" + spawn.getBlockX() + " "
                            + spawn.getBlockY() + " " + spawn.getBlockZ()));
                } catch (Exception e) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not load &f" + arenaId + "&c: " + e.getMessage()));
                }
                return true;
            }
            case "unload" -> {
                if (arenaInUse(arenaId)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cA duel is running in &f" + arenaId
                            + "&c. Use &f/obot stop&c first."));
                    return true;
                }
                plugin.arenas().release(arenaId);
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Arena &f" + arenaId + " &7unloaded."));
                return true;
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can teleport into an arena."));
                    return true;
                }
                try {
                    World world = plugin.arenas().load(arenaId);
                    Location spawn = plugin.arenas().spawn(arenaId, world);
                    spawn.setX(spawn.getBlockX() + 0.5);
                    spawn.setZ(spawn.getBlockZ() + 0.5);
                    player.teleport(spawn);
                    player.sendMessage(Msg.of("&8[&cObot&8] &7You are now in arena &f" + arenaId + "&7."));
                } catch (Exception e) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not load &f" + arenaId + "&c: " + e.getMessage()));
                }
                return true;
            }
            case "setspawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can set an arena spawn."));
                    return true;
                }
                if (!player.getWorld().getName().equalsIgnoreCase(arenaId)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not in arena &f" + arenaId
                            + "&c. Use &f/obot arena tp " + arenaId + "&c first."));
                    return true;
                }
                if (!plugin.arenas().setSpawn(arenaId, player.getLocation())) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cArena &f" + arenaId + "&c is not loaded."));
                    return true;
                }
                sender.sendMessage(Msg.of("&8[&cObot&8] &aSpawn of &f" + arenaId + " &aset to your position."));
                return true;
            }
            case "setbotspawn" -> {
                return setBotSpawn(sender, arenaId, args);
            }
            default -> {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot arena <create|load|unload|tp|setspawn|setbotspawn|save|delete> <arena>"));
                return true;
            }
        }
    }

    /** /obot arena edit <arena>: load an arena and let an admin change its blocks in creative. */
    private boolean editArena(CommandSender sender, String name) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can edit an arena."));
            return true;
        }
        String arenaId = resolveArena(name);
        boolean bridgeArena = arenaId != null && plugin.arenas().pool("bridge").contains(arenaId);
        if (arenaId == null && name.equalsIgnoreCase("parkour_bridge")) {
            arenaId = "parkour_bridge";
            bridgeArena = true;
        }
        if (arenaId == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo arena &f" + name + "&c in "
                    + plugin.arenas().folder().getAbsolutePath()));
            return true;
        }
        if (bridgeArena) {
            plugin.bridge().edit(player, arenaId);
            return true;
        }
        try {
            World world = plugin.arenas().load(arenaId);
            Location spawn = plugin.arenas().spawn(arenaId, world);
            spawn.setX(spawn.getBlockX() + 0.5);
            spawn.setZ(spawn.getBlockZ() + 0.5);
            player.teleport(spawn);
            player.setGameMode(GameMode.CREATIVE);
            player.sendMessage(Msg.of("&8[&cObot&8] &aYou are in arena &f" + arenaId
                    + " &ain creative mode. Save the changes with &f/obot arena unload " + arenaId + "&7."));
        } catch (Exception e) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not load &f" + arenaId + "&c: " + e.getMessage()));
        }
        return true;
    }

    /** /obot arena setbotspawn <arena> [x y z [yaw] [pitch] | clear]: where duels spawn the bot. */
    private boolean setBotSpawn(CommandSender sender, String arenaId, String[] args) {
        if (args.length >= 4 && args[3].equalsIgnoreCase("clear")) {
            if (plugin.arenas().clearBotSpawn(arenaId)) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Bot spawn of &f" + arenaId + " &7removed."));
            } else {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Arena &f" + arenaId + " &7has no stored bot spawn."));
            }
            return true;
        }
        if (args.length >= 6) {
            try {
                double x = Double.parseDouble(args[3]);
                double y = Double.parseDouble(args[4]);
                double z = Double.parseDouble(args[5]);
                float yaw = args.length >= 7 ? Float.parseFloat(args[6]) : 0.0f;
                float pitch = args.length >= 8 ? Float.parseFloat(args[7]) : 0.0f;
                World world = Bukkit.getWorld(arenaId.toLowerCase(Locale.ROOT));
                if (world == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cLoad the arena first: &f/obot arena load " + arenaId));
                    return true;
                }
                plugin.arenas().setBotSpawn(arenaId, new Location(world, x, y, z, yaw, pitch));
                sender.sendMessage(Msg.of("&8[&cObot&8] &aBot spawn of &f" + arenaId
                        + " &aset to &f" + String.format("%.1f %.1f %.1f", x, y, z) + "&a."));
            } catch (NumberFormatException e) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cUse numbers: /obot arena setbotspawn "
                        + arenaId + " <x> <y> <z> [yaw] [pitch]"));
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can set the bot spawn at their position. "
                    + "From the console use: /obot arena setbotspawn " + arenaId + " <x> <y> <z>"));
            return true;
        }
        if (!player.getWorld().getName().equalsIgnoreCase(arenaId)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not in arena &f" + arenaId
                    + "&c. Use &f/obot arena tp " + arenaId + "&c first."));
            return true;
        }
        if (!plugin.arenas().setBotSpawn(arenaId, player.getLocation())) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cArena &f" + arenaId + "&c is not loaded."));
            return true;
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &aBot spawn of &f" + arenaId
                + " &aset to your position. Duel bots spawn there now."));
        return true;
    }

    /** /obot arena create <name>: a flat world in the arena folder, ready to fight in. */
    private boolean createArena(CommandSender sender, String name) {
        try {
            String id = plugin.arenas().createArena(name);
            sender.sendMessage(Msg.of("&8[&cObot&8] &aArena &f" + id
                    + " &awas created in &f" + plugin.arenas().folder().getAbsolutePath()));
            sender.sendMessage(Msg.of("&7Change it with &f/obot arena tp " + id
                    + "&7, build, then &f/obot arena setspawn " + id + "&7."));
        } catch (Exception e) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not create the arena: " + e.getMessage()));
        }
        return true;
    }

    private boolean saveArena(CommandSender sender, String name, String[] args) {
        World world;
        if (args.length >= 4) {
            world = Bukkit.getWorld(args[3]);
        } else if (sender instanceof Player player) {
            world = player.getWorld();
        } else {
            world = null;
        }
        if (world == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cName a loaded world: &f/obot arena save "
                    + name + " <world>"));
            return true;
        }
        try {
            plugin.arenas().saveArena(name, world);
            sender.sendMessage(Msg.of("&8[&cObot&8] &aArena &f" + name + " &asaved to &f"
                    + plugin.arenas().folder().getAbsolutePath()));
        } catch (Exception e) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not save the arena: " + e.getMessage()));
        }
        return true;
    }

    private boolean deleteArena(CommandSender sender, String name, String[] args) {
        if (args.length < 4 || !args[3].equalsIgnoreCase("confirm")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cThis deletes the arena folder. Use &f/obot arena delete "
                    + name + " confirm &cto do it."));
            return true;
        }
        String arenaId = resolveArena(name);
        if (arenaId == null) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cNo arena &f" + name + "&c."));
            return true;
        }
        if (arenaInUse(arenaId)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cA duel is running in &f" + arenaId
                    + "&c. Use &f/obot stop&c first."));
            return true;
        }
        try {
            plugin.arenas().deleteArena(arenaId);
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Arena &f" + arenaId + " &7deleted."));
        } catch (Exception e) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not delete the arena: " + e.getMessage()));
        }
        return true;
    }

    // --- learned data -----------------------------------------------------

    private boolean data(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot data <list|export|import> <file|player> [player]"));
            return true;
        }
        String option = args[1].toLowerCase(Locale.ROOT);
        switch (option) {
            case "list" -> {
                File[] files = plugin.learner().dataFolder()
                        .listFiles((dir, name) -> name.endsWith(".yml"));
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Profile files in &f"
                        + plugin.learner().dataFolder().getAbsolutePath()));
                if (files == null || files.length == 0) {
                    sender.sendMessage(Msg.of("&7None yet. &f/obot data export <player> &7writes one."));
                } else {
                    for (File file : files) {
                        sender.sendMessage(Msg.of("&f" + file.getName() + " &7("
                                + file.length() + " bytes)"));
                    }
                }
                return true;
            }
            case "export" -> {
                Player target = args.length >= 3
                        ? Bukkit.getPlayerExact(args[2])
                        : sender instanceof Player p ? p : null;
                if (target == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cName an online player: /obot data export <player>"));
                    return true;
                }
                if (!sender.hasPermission("obot.admin") && !target.equals(sender)) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cYou may only export your own profile."));
                    return true;
                }
                try {
                    File file = plugin.learner().exportProfile(target.getName(),
                            plugin.learner().get(target.getUniqueId()));
                    sender.sendMessage(Msg.of("&8[&cObot&8] &aProfile written to &f" + file.getAbsolutePath()));
                } catch (Exception e) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not write the file: " + e.getMessage()));
                }
                return true;
            }
            case "import" -> {
                if (!sender.hasPermission("obot.admin")) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot data import <file> [player]"));
                    return true;
                }
                File folder = plugin.learner().dataFolder();
                File file = new File(folder, args[2].toLowerCase(Locale.ROOT).endsWith(".yml")
                        ? args[2] : args[2] + ".yml");
                Learner.Profile imported;
                try {
                    imported = plugin.learner().readProfile(file);
                } catch (Exception e) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &cCould not read &f" + file.getName()
                            + "&c: " + e.getMessage()));
                    return true;
                }
                Player target = args.length >= 4 ? Bukkit.getPlayerExact(args[3]) : sender instanceof Player p ? p : null;
                if (target == null) {
                    sender.sendMessage(Msg.of("&8[&cObot&8] &7The file is valid (&f" + imported.samples
                            + " samples&7), but you must name a player: &f/obot data import "
                            + args[2] + " <player>"));
                    return true;
                }
                plugin.learner().importInto(target.getUniqueId(), target.getName(), imported);
                sender.sendMessage(Msg.of("&8[&cObot&8] &aProfile &f" + file.getName() + " &aloaded for &f"
                        + target.getName() + " &a(" + imported.samples + " samples)."));
                return true;
            }
            default -> {
                sender.sendMessage(Msg.of("&8[&cObot&8] &7Usage: &f/obot data <list|export|import> <file|player> [player]"));
                return true;
            }
        }
    }

    private Player targetOf(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Msg.of("&8[&cObot&8] &cNo player named &f" + args[1] + "&c is online."));
            }
            return target;
        }
        if (sender instanceof Player player) {
            return player;
        }
        sender.sendMessage(Msg.of("&8[&cObot&8] &cName a player when you run this from the console."));
        return null;
    }

    /** @return true when a running duel uses this arena */
    private boolean arenaInUse(String arenaId) {
        for (Duel duel : plugin.bots().running()) {
            if (duel.arenaId().equalsIgnoreCase(arenaId)) {
                return true;
            }
        }
        return false;
    }

    private static String pct(double value) {
        return String.format("%.0f%%", value * 100.0);
    }

    // --- tab completion ---------------------------------------------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String sub : SUB_COMMANDS) {
                if (sub.startsWith(prefix)) {
                    out.add(sub);
                }
            }
            for (String kit : plugin.settings().kitIds()) {
                if (kit.startsWith(prefix)) {
                    out.add(kit);
                }
            }
            return out;
        }
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if (args[0].equalsIgnoreCase("stop") || args[0].equalsIgnoreCase("stats")
                    || args[0].equalsIgnoreCase("reset")) {
                return playerNames(prefix);
            }
            if (args[0].equalsIgnoreCase("top")) {
                for (String category : List.of("duels", "combo", "aim", "bridge")) {
                    if (category.startsWith(prefix)) {
                        out.add(category);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("arena")) {
                for (String option : ARENA_SUB) {
                    if (option.startsWith(prefix)) {
                        out.add(option);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("data")) {
                for (String option : List.of("list", "export", "import")) {
                    if (option.startsWith(prefix)) {
                        out.add(option);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("kit")) {
                for (String kit : plugin.settings().kitIds()) {
                    if (kit.startsWith(prefix)) {
                        out.add(kit);
                    }
                }
                if (sender.hasPermission("obot.admin")) {
                    for (String sub : KIT_EDITOR_SUB) {
                        if (sub.startsWith(prefix)) {
                            out.add(sub);
                        }
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("say")) {
                if ("all".startsWith(prefix)) {
                    out.add("all");
                }
                out.addAll(playerNames(prefix));
                return out;
            }
            if (args[0].equalsIgnoreCase("auto") || args[0].equalsIgnoreCase("summon")) {
                for (String kit : plugin.settings().kitIds()) {
                    if (kit.startsWith(prefix)) {
                        out.add(kit);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("bridge") || args[0].equalsIgnoreCase("combo")) {
                if ("top".startsWith(prefix)) {
                    out.add("top");
                }
                out.addAll(playerNames(prefix));
                return out;
            }
            for (String difficulty : visibleDifficultyIds(sender)) {
                if (difficulty.startsWith(prefix)) {
                    out.add(difficulty);
                }
            }
            return out;
        }
        if (args.length == 3) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            if (args[0].equalsIgnoreCase("kit")) {
                String action = args[1].toLowerCase(Locale.ROOT);
                if (action.equals("edit") || action.equals("save") || action.equals("set")
                        || action.equals("delete")) {
                    for (String kit : plugin.settings().kitIds()) {
                        if (kit.startsWith(prefix)) {
                            out.add(kit);
                        }
                    }
                    return out;
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("auto") || args[0].equalsIgnoreCase("summon")) {
                for (String difficulty : visibleDifficultyIds(sender)) {
                    if (difficulty.startsWith(prefix)) {
                        out.add(difficulty);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("combo")) {
                return playerNames(args[2]);
            }
            if (args[0].equalsIgnoreCase("arena")) {
                if (args[1].equalsIgnoreCase("save")) {
                    for (World world : Bukkit.getWorlds()) {
                        if (world.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            out.add(world.getName());
                        }
                    }
                    return out;
                }
                if (args[1].equalsIgnoreCase("create")) {
                    return out;
                }
                if (args[1].equalsIgnoreCase("setbotspawn")) {
                    if ("clear".startsWith(prefix)) {
                        out.add("clear");
                    }
                    return out;
                }
                for (String arena : plugin.arenas().list()) {
                    if (arena.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        out.add(arena);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("data")) {
                File[] files = plugin.learner().dataFolder().listFiles((dir, name) -> name.endsWith(".yml"));
                if (files != null) {
                    for (File file : files) {
                        String fileName = file.getName().replace(".yml", "");
                        if (fileName.startsWith(prefix)) {
                            out.add(fileName);
                        }
                    }
                }
                return out;
            }
            for (String arena : plugin.arenas().list()) {
                if (arena.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(arena);
                }
            }
            return out;
        }
        if (args.length == 4) {
            if (args[0].equalsIgnoreCase("summon")) {
                return playerNames(args[3]);
            }
            if (args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")) {
                String prefix = args[3].toLowerCase(Locale.ROOT);
                for (String field : KIT_FIELDS) {
                    if (field.startsWith(prefix)) {
                        out.add(field);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("auto")) {
                String prefix = args[3].toLowerCase(Locale.ROOT);
                for (String arena : plugin.arenas().list()) {
                    if (arena.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        out.add(arena);
                    }
                }
                return out;
            }
            if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("delete")) {
                return List.of("confirm");
            }
            if (args[0].equalsIgnoreCase("arena") && args[1].equalsIgnoreCase("save")) {
                List<String> worlds = new ArrayList<>();
                for (World world : Bukkit.getWorlds()) {
                    if (world.getName().toLowerCase(Locale.ROOT)
                            .startsWith(args[3].toLowerCase(Locale.ROOT))) {
                        worlds.add(world.getName());
                    }
                }
                return worlds;
            }
            return playerNames(args[3]);
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("auto")) {
            return playerNames(args[4]);
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("kit") && args[1].equalsIgnoreCase("set")) {
            String prefix = args[4].toLowerCase(Locale.ROOT);
            String field = args[3].toLowerCase(Locale.ROOT);
            if (field.equals("shield") || field.equals("ranged") || field.equals("crystals")
                    || field.equals("mace") || field.equals("blocks")) {
                for (String option : List.of("true", "false")) {
                    if (option.startsWith(prefix)) {
                        out.add(option);
                    }
                }
            } else if (field.equals("block-material") || field.equals("pickaxe")) {
                if ("none".startsWith(prefix)) {
                    out.add("none");
                }
            }
            return out;
        }
        return out;
    }

    private static List<String> playerNames(String prefix) {
        List<String> names = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                names.add(online.getName());
            }
        }
        return names;
    }
}
