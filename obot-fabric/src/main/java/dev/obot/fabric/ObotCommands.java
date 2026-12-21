package dev.obot.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** The /obot command tree. */
final class ObotCommands {

    private static final SuggestionProvider<CommandSourceStack> KITS =
            (context, builder) -> suggest(ObotState.INSTANCE.kitIds(), builder);
    private static final SuggestionProvider<CommandSourceStack> DIFFICULTIES =
            (context, builder) -> suggest(ObotState.INSTANCE.difficultyIds(), builder);
    private static final SuggestionProvider<CommandSourceStack> ARENAS =
            (context, builder) -> suggest(ObotState.INSTANCE.arenaNames(), builder);

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggest(
            List<String> values, com.mojang.brigadier.suggestion.SuggestionsBuilder builder) {
        for (String value : values) {
            builder.suggest(value);
        }
        return builder.buildFuture();
    }

    private ObotCommands() {
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("obot")
                .executes(ObotCommands::help)
                .then(Commands.literal("help").executes(ObotCommands::help))
                .then(Commands.literal("list").executes(ObotCommands::list))
                .then(Commands.literal("stop").executes(ObotCommands::stop))
                .then(Commands.literal("stats").executes(ObotCommands::stats))
                .then(Commands.literal("top").executes(ObotCommands::top))
                .then(Commands.literal("reset").executes(ObotCommands::reset))
                .then(Commands.literal("reload").executes(ObotCommands::reload))
                .then(kitCommand())
                .then(arenaCommand())
                .then(Commands.literal("auto")
                        .then(Commands.argument("kit", StringArgumentType.word()).suggests(KITS)
                                .then(Commands.argument("difficulty", StringArgumentType.word()).suggests(DIFFICULTIES)
                                        .executes(context -> auto(context, null))
                                        .then(Commands.argument("arena", StringArgumentType.word()).suggests(ARENAS)
                                                .executes(context -> auto(context, StringArgumentType.getString(context, "arena")))))))
                .then(Commands.literal("summon")
                        .then(Commands.argument("kit", StringArgumentType.word()).suggests(KITS)
                                .then(Commands.argument("difficulty", StringArgumentType.word()).suggests(DIFFICULTIES)
                                        .executes(ObotCommands::summon))))
                .then(Commands.argument("duelkit", StringArgumentType.word()).suggests(KITS)
                        .then(Commands.argument("difficulty", StringArgumentType.word()).suggests(DIFFICULTIES)
                                .executes(context -> duel(context, null))
                                .then(Commands.argument("arena", StringArgumentType.word()).suggests(ARENAS)
                                        .executes(context -> duel(context, StringArgumentType.getString(context, "arena"))))));
        dispatcher.register(root);
    }

    // --- kit commands -------------------------------------------------------

    private static ArgumentBuilder<CommandSourceStack, ?> kitCommand() {
        return Commands.literal("kit")
                .then(Commands.literal("create")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(context -> kitCreate(context, null))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .executes(context -> kitCreate(context, StringArgumentType.getString(context, "name"))))))
                .then(Commands.literal("delete")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ObotCommands::kitDelete)))
                .then(Commands.argument("name", StringArgumentType.word()).suggests(KITS)
                        .executes(ObotCommands::kitInfo));
    }

    private static int kitInfo(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String id = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        Kit kit = id.equals("mirror") ? Kit.mirrorOf(source.getPlayerOrException()) : ObotState.INSTANCE.kit(id);
        if (kit == null) {
            source.sendFailure(Msg.of("&cUnknown kit &f" + id + "&c. Kits: &f"
                    + String.join(", ", ObotState.INSTANCE.kitIds())));
            return 0;
        }
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Kit " + kit.displayName() + " &7(&f" + kit.id() + "&7):"), false);
        for (String line : kit.summary()) {
            source.sendSuccess(() -> Msg.of(line), false);
        }
        for (String line : kit.rules()) {
            source.sendSuccess(() -> Msg.of(line), false);
        }
        return 1;
    }

    private static int kitCreate(CommandContext<CommandSourceStack> context, String display) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_-]{2,24}")) {
            source.sendFailure(Msg.of("&cUse 2 to 24 letters, numbers, '-' or '_' in the kit name."));
            return 0;
        }
        ObotState state = ObotState.INSTANCE;
        if (id.equals("mirror") || state.kit(id) != null) {
            source.sendFailure(Msg.of("&cKit &f" + id + "&c already exists."));
            return 0;
        }
        var inv = player.getInventory();
        ItemStack[] storage = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            storage[i] = inv.getItem(i).copy();
        }
        int selected = Math.max(0, Math.min(8, inv.getSelectedSlot()));
        if (selected != 0) {
            ItemStack swap = storage[0];
            storage[0] = storage[selected];
            storage[selected] = swap;
        }
        String encoded = CustomKits.encode(storage,
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET),
                player.getOffhandItem(), source.getServer().registryAccess());
        state.customKits.put(id, encoded);
        state.saveCustomKits();
        // Reload custom kits into the kit map.
        Kit parsed = CustomKits.decode(id, encoded, source.getServer().registryAccess());
        if (parsed != null) {
            state.kits.put(id, parsed);
        }
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aKit &f" + id + " &acreated from your inventory."), false);
        return 1;
    }

    private static int kitDelete(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ObotState state = ObotState.INSTANCE;
        String id = StringArgumentType.getString(context, "id").toLowerCase(Locale.ROOT);
        if (id.equals("mirror")) {
            source.sendFailure(Msg.of("&cThe mirror kit cannot be deleted."));
            return 0;
        }
        if (!state.customKits.containsKey(id)) {
            source.sendFailure(Msg.of("&cKit &f" + id + "&c is built in, or does not exist."));
            return 0;
        }
        state.customKits.remove(id);
        state.saveCustomKits();
        state.kits.remove(id);
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aKit &f" + id + " &adeleted."), false);
        return 1;
    }

    // --- arena commands -----------------------------------------------------

    private static ArgumentBuilder<CommandSourceStack, ?> arenaCommand() {
        return Commands.literal("arena")
                .then(Commands.literal("list").executes(ObotCommands::arenaList))
                .then(Commands.literal("set")
                        .then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("x1", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("y1", DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("z1", DoubleArgumentType.doubleArg())
                                                        .then(Commands.argument("x2", DoubleArgumentType.doubleArg())
                                                                .then(Commands.argument("y2", DoubleArgumentType.doubleArg())
                                                                        .then(Commands.argument("z2", DoubleArgumentType.doubleArg())
                                                                                .executes(ObotCommands::arenaSet)))))))))
                .then(Commands.literal("setspawn")
                        .then(Commands.argument("name", StringArgumentType.word()).suggests(ARENAS)
                                .executes(ObotCommands::arenaSetSpawnHere)
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                                        .then(Commands.argument("yaw", FloatArgumentType.floatArg())
                                                                .executes(ObotCommands::arenaSetSpawnCoords)))))))
                .then(Commands.literal("setbotspawn")
                        .then(Commands.argument("name", StringArgumentType.word()).suggests(ARENAS)
                                .executes(ObotCommands::arenaSetBotSpawnHere)
                                .then(Commands.literal("clear").executes(ObotCommands::arenaClearBotSpawn))
                                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                                        .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                                        .executes(ObotCommands::arenaSetBotSpawnCoords))))))
                .then(Commands.literal("tp")
                        .then(Commands.argument("name", StringArgumentType.word()).suggests(ARENAS)
                                .executes(ObotCommands::arenaTp)))
                .then(Commands.literal("delete")
                        .then(Commands.argument("name", StringArgumentType.word()).suggests(ARENAS)
                                .executes(ObotCommands::arenaDelete)));
    }

    private static int arenaList(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ObotState state = ObotState.INSTANCE;
        if (state.arenas.isEmpty()) {
            source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7No arenas yet. Stand at one corner and run:"), false);
            source.sendSuccess(() -> Msg.of("&f/obot arena set <name> <x1> <y1> <z1> <x2> <y2> <z2>"), false);
            source.sendSuccess(() -> Msg.of("&7Then set the player start with &f/obot arena setspawn <name>&7."), false);
            return 1;
        }
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Arenas (coordinates in their dimension):"), false);
        for (Arena arena : state.arenas.values()) {
            source.sendSuccess(() -> Msg.of("&f" + arena.name + " &7in &f" + arena.dimension
                    + " &7box &f" + fmt(arena.minX) + " " + fmt(arena.minY) + " " + fmt(arena.minZ)
                    + " &7to &f" + fmt(arena.maxX) + " " + fmt(arena.maxY) + " " + fmt(arena.maxZ)
                    + " &7spawn &f" + fmt(arena.spawnX) + " " + fmt(arena.spawnY) + " " + fmt(arena.spawnZ)
                    + (arena.hasBotSpawn ? " &7bot &f" + fmt(arena.botX) + " " + fmt(arena.botY) + " " + fmt(arena.botZ) : "")), false);
        }
        return 1;
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static int arenaSet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        String dimension = player.level().dimension().identifier().toString();
        Arena arena = ObotState.INSTANCE.createArena(name,
                DoubleArgumentType.getDouble(context, "x1"), DoubleArgumentType.getDouble(context, "y1"),
                DoubleArgumentType.getDouble(context, "z1"), DoubleArgumentType.getDouble(context, "x2"),
                DoubleArgumentType.getDouble(context, "y2"), DoubleArgumentType.getDouble(context, "z2"),
                dimension);
        // Start the player at the centre of the box, on the lowest corner's floor.
        arena.spawnX = (arena.minX + arena.maxX) / 2.0;
        arena.spawnY = arena.minY;
        arena.spawnZ = (arena.minZ + arena.maxZ) / 2.0;
        arena.spawnYaw = 0.0f;
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aArena &f" + arena.name + " &aset in &f" + dimension
                + "&a. Box &f" + fmt(arena.minX) + " " + fmt(arena.minY) + " " + fmt(arena.minZ)
                + " &ato &f" + fmt(arena.maxX) + " " + fmt(arena.maxY) + " " + fmt(arena.maxZ) + "&a."), false);
        source.sendSuccess(() -> Msg.of("&7Set where the fight starts with &f/obot arena setspawn "
                + arena.name + "&7, and the bot start with &f/obot arena setbotspawn " + arena.name + "&7."), false);
        return 1;
    }

    private static Arena requireArena(CommandContext<CommandSourceStack> context, String name) {
        Arena arena = ObotState.INSTANCE.arena(name);
        if (arena == null) {
            context.getSource().sendFailure(Msg.of("&cNo arena &f" + name + "&c. See &f/obot arena list&c."));
        }
        return arena;
    }

    private static int arenaSetSpawnHere(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(context, "name");
        Arena arena = requireArena(context, name);
        if (arena == null) {
            return 0;
        }
        if (!player.level().dimension().identifier().toString().equals(arena.dimension)) {
            source.sendFailure(Msg.of("&cArena &f" + arena.name + "&c is in &f" + arena.dimension
                    + "&c, not in your dimension."));
            return 0;
        }
        arena.spawnX = player.getX();
        arena.spawnY = player.getY();
        arena.spawnZ = player.getZ();
        arena.spawnYaw = player.getYRot();
        arena.spawnPitch = player.getXRot();
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aSpawn of &f" + arena.name + " &aset to your position &f"
                + fmt(arena.spawnX) + " " + fmt(arena.spawnY) + " " + fmt(arena.spawnZ) + "&a."), false);
        return 1;
    }

    private static int arenaSetSpawnCoords(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        Arena arena = requireArena(context, name);
        if (arena == null) {
            return 0;
        }
        arena.spawnX = DoubleArgumentType.getDouble(context, "x");
        arena.spawnY = DoubleArgumentType.getDouble(context, "y");
        arena.spawnZ = DoubleArgumentType.getDouble(context, "z");
        arena.spawnYaw = FloatArgumentType.getFloat(context, "yaw");
        arena.spawnPitch = 0.0f;
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aSpawn of &f" + arena.name + " &aset to &f"
                + fmt(arena.spawnX) + " " + fmt(arena.spawnY) + " " + fmt(arena.spawnZ) + "&a."), false);
        return 1;
    }

    private static int arenaSetBotSpawnHere(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String name = StringArgumentType.getString(context, "name");
        Arena arena = requireArena(context, name);
        if (arena == null) {
            return 0;
        }
        if (!player.level().dimension().identifier().toString().equals(arena.dimension)) {
            source.sendFailure(Msg.of("&cArena &f" + arena.name + "&c is in &f" + arena.dimension
                    + "&c, not in your dimension."));
            return 0;
        }
        arena.hasBotSpawn = true;
        arena.botX = player.getX();
        arena.botY = player.getY();
        arena.botZ = player.getZ();
        arena.botYaw = player.getYRot();
        arena.botPitch = 0.0f;
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aBot spawn of &f" + arena.name + " &aset to &f"
                + fmt(arena.botX) + " " + fmt(arena.botY) + " " + fmt(arena.botZ) + "&a."), false);
        return 1;
    }

    private static int arenaSetBotSpawnCoords(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        Arena arena = requireArena(context, name);
        if (arena == null) {
            return 0;
        }
        arena.hasBotSpawn = true;
        arena.botX = DoubleArgumentType.getDouble(context, "x");
        arena.botY = DoubleArgumentType.getDouble(context, "y");
        arena.botZ = DoubleArgumentType.getDouble(context, "z");
        arena.botYaw = 0.0f;
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &aBot spawn of &f" + arena.name + " &aset to &f"
                + fmt(arena.botX) + " " + fmt(arena.botY) + " " + fmt(arena.botZ) + "&a."), false);
        return 1;
    }

    private static int arenaClearBotSpawn(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Arena arena = requireArena(context, StringArgumentType.getString(context, "name"));
        if (arena == null) {
            return 0;
        }
        arena.hasBotSpawn = false;
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Bot spawn of &f" + arena.name + " &7removed."), false);
        return 1;
    }

    private static int arenaTp(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Arena arena = requireArena(context, StringArgumentType.getString(context, "name"));
        if (arena == null) {
            return 0;
        }
        var server = source.getServer();
        var serverLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION,
                net.minecraft.resources.Identifier.parse(arena.dimension)));
        if (serverLevel == null) {
            source.sendFailure(Msg.of("&cThe dimension &f" + arena.dimension + "&c is not loaded."));
            return 0;
        }
        player.teleportTo(serverLevel, arena.spawnX, arena.spawnY, arena.spawnZ, java.util.Set.of(),
                arena.spawnYaw, arena.spawnPitch, true);
        player.resetFallDistance();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7You are now at arena &f" + arena.name + "&7."), false);
        return 1;
    }

    private static int arenaDelete(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        Arena arena = requireArena(context, name);
        if (arena == null) {
            return 0;
        }
        for (Duel duel : ObotFabric.BOTS.running()) {
            if (duel.arenaId().equalsIgnoreCase(arena.name)) {
                source.sendFailure(Msg.of("&cA duel is running in &f" + arena.name + "&c. Use &f/obot stop&c first."));
                return 0;
            }
        }
        ObotState.INSTANCE.arenas.remove(arena.name.toLowerCase(Locale.ROOT));
        ObotState.INSTANCE.saveArenas();
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Arena &f" + arena.name + " &7deleted."), false);
        return 1;
    }

    // --- duel starts --------------------------------------------------------

    private static Kit resolveKit(ServerPlayer player, String raw) {
        String id = raw.toLowerCase(Locale.ROOT);
        if (id.equals("mirror")) {
            return Kit.mirrorOf(player);
        }
        return ObotState.INSTANCE.kit(id);
    }

    private static int duel(CommandContext<CommandSourceStack> context, String arenaName) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String kitId = StringArgumentType.getString(context, "duelkit");
        String difficultyId = StringArgumentType.getString(context, "difficulty");
        Kit kit = resolveKit(player, kitId);
        if (kit == null) {
            source.sendFailure(Msg.of("&cUnknown kit &f" + kitId + "&c. Kits: &f"
                    + String.join(", ", ObotState.INSTANCE.kitIds())));
            return 0;
        }
        Difficulty difficulty = ObotState.INSTANCE.difficulty(difficultyId);
        if (difficulty == null) {
            source.sendFailure(Msg.of("&cUnknown difficulty &f" + difficultyId + "&c. Difficulties: &f"
                    + String.join(", ", ObotState.INSTANCE.difficultyIds())));
            return 0;
        }
        if (arenaName != null) {
            Arena arena = ObotState.INSTANCE.arena(arenaName);
            if (arena == null) {
                source.sendFailure(Msg.of("&cNo arena &f" + arenaName + "&c. See &f/obot arena list&c."));
                return 0;
            }
            return ObotFabric.BOTS.start(ObotState.INSTANCE, player, kit, difficulty, arena) ? 1 : 0;
        }
        Arena arena = ObotState.INSTANCE.firstArena();
        if (arena == null) {
            // No arena defined yet: fight where the player stands.
            return ObotFabric.BOTS.startSummon(ObotState.INSTANCE, player, kit, difficulty) ? 1 : 0;
        }
        return ObotFabric.BOTS.start(ObotState.INSTANCE, player, kit, difficulty, arena) ? 1 : 0;
    }

    private static int summon(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String kitId = StringArgumentType.getString(context, "kit");
        String difficultyId = StringArgumentType.getString(context, "difficulty");
        Kit kit = resolveKit(player, kitId);
        if (kit == null) {
            source.sendFailure(Msg.of("&cUnknown kit &f" + kitId + "&c. Kits: &f"
                    + String.join(", ", ObotState.INSTANCE.kitIds())));
            return 0;
        }
        Difficulty difficulty = ObotState.INSTANCE.difficulty(difficultyId);
        if (difficulty == null) {
            source.sendFailure(Msg.of("&cUnknown difficulty &f" + difficultyId + "&c. Difficulties: &f"
                    + String.join(", ", ObotState.INSTANCE.difficultyIds())));
            return 0;
        }
        return ObotFabric.BOTS.startSummon(ObotState.INSTANCE, player, kit, difficulty) ? 1 : 0;
    }

    private static int auto(CommandContext<CommandSourceStack> context, String arenaName) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        String kitId = StringArgumentType.getString(context, "kit");
        String difficultyId = StringArgumentType.getString(context, "difficulty");
        Kit kit = resolveKit(player, kitId);
        if (kit == null) {
            source.sendFailure(Msg.of("&cUnknown kit &f" + kitId + "&c. Kits: &f"
                    + String.join(", ", ObotState.INSTANCE.kitIds())));
            return 0;
        }
        Difficulty difficulty = ObotState.INSTANCE.difficulty(difficultyId);
        if (difficulty == null) {
            source.sendFailure(Msg.of("&cUnknown difficulty &f" + difficultyId + "&c. Difficulties: &f"
                    + String.join(", ", ObotState.INSTANCE.difficultyIds())));
            return 0;
        }
        Arena arena = arenaName != null ? ObotState.INSTANCE.arena(arenaName) : ObotState.INSTANCE.firstArena();
        if (arenaName != null && arena == null) {
            source.sendFailure(Msg.of("&cNo arena &f" + arenaName + "&c. See &f/obot arena list&c."));
            return 0;
        }
        if (arena == null) {
            source.sendFailure(Msg.of("&cAuto-duel needs a coordinate arena. Make one with &f/obot arena set <name> <x1> <y1> <z1> <x2> <y2> <z2>&c."));
            return 0;
        }
        return ObotFabric.BOTS.startAuto(ObotState.INSTANCE, player, kit, difficulty, arena) ? 1 : 0;
    }

    // --- simple commands ----------------------------------------------------

    private static int help(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        List<String> lines = List.of(
                "&8[&cObot&8] &7Commands:",
                "&f/obot <kit> <difficulty> [arena] &7- duel the bot in a coordinate arena",
                "&f/obot auto <kit> <difficulty> [arena] &7- endless rounds; difficulty follows wins and losses",
                "&f/obot summon <kit> <difficulty> &7- fight the bot where you stand",
                "&f/obot stop &7- end a duel",
                "&f/obot list &7- kits, arenas and difficulties",
                "&f/obot kit <name> &7- gear and rules of one kit",
                "&f/obot kit create <id> [name] &7- make a kit from your current inventory",
                "&f/obot kit delete <id> &7- remove a custom kit",
                "&f/obot stats &7- what the bot learned about you",
                "&f/obot top &7- best players against the bot",
                "&f/obot reset &7- clear your learned profile",
                "&f/obot arena set <name> <x1> <y1> <z1> <x2> <y2> <z2> &7- make a coordinate arena at your position",
                "&f/obot arena setspawn <name> [x y z yaw] &7- where the player starts",
                "&f/obot arena setbotspawn <name> [x y z | clear] &7- where the bot starts",
                "&f/obot arena list | tp <name> | delete <name>",
                "&f/obot reload &7- reload settings and arenas",
                "&7The &fmirror &7kit copies your current inventory; you keep your items.");
        for (String line : lines) {
            source.sendSuccess(() -> Msg.of(line), false);
        }
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ObotState state = ObotState.INSTANCE;
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Kits: &f" + String.join(", ", state.kitIds())), false);
        source.sendSuccess(() -> Msg.of("&7Arenas: &f"
                + (state.arenas.isEmpty() ? "(none)" : String.join(", ", state.arenaNames()))), false);
        source.sendSuccess(() -> Msg.of("&7Difficulties: &f" + String.join(", ", state.difficultyIds())), false);
        source.sendSuccess(() -> Msg.of("&7Start a duel: &f/obot <kit> <difficulty> [arena]"), false);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        boolean auto = ObotFabric.BOTS.isAuto(player.getUUID());
        ObotFabric.BOTS.stop(player);
        if (auto) {
            source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Auto-duel stopped."), false);
        }
        return 1;
    }

    private static int stats(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Learner.Profile profile = ObotState.INSTANCE.learner.get(player.getUUID());
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Learned profile of &f" + player.getName().getString() + "&7:"), false);
        source.sendSuccess(() -> Msg.of("&7Points: &a" + profile.points), false);
        source.sendSuccess(() -> Msg.of("&7Duels: &f" + profile.duels + " &7(won &f" + profile.wins
                + "&7, lost &f" + profile.losses + "&7)"), false);
        if (profile.samples == 0) {
            source.sendSuccess(() -> Msg.of("&7No movement learned yet. Fight the bot to teach it."), false);
        } else {
            source.sendSuccess(() -> Msg.of("&7Strafes: &fleft " + pct(profile.strafeLeft)
                    + " &7/ &fright " + pct(profile.strafeRight)), false);
            source.sendSuccess(() -> Msg.of("&7Jumps: &f" + pct(profile.jumpRate)
                    + " &7Sprints: &f" + pct(profile.sprintRate)), false);
            source.sendSuccess(() -> Msg.of("&7Crits: &f" + pct(profile.critRate)
                    + " &7Bow hits: &f" + pct(profile.bowRate)), false);
            source.sendSuccess(() -> Msg.of("&7Average distance: &f" + String.format(Locale.ROOT, "%.2f", profile.avgDistance)
                    + " &7blocks, hit every &f" + String.format(Locale.ROOT, "%.1f", profile.avgHitInterval) + " &7ticks"), false);
            source.sendSuccess(() -> Msg.of("&7Samples: &f" + profile.samples), false);
        }
        return 1;
    }

    private static String pct(double value) {
        return String.format(Locale.ROOT, "%.0f%%", value * 100.0);
    }

    private static int top(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        List<Learner.Profile> best = ObotState.INSTANCE.learner.top(10);
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Best players against the bot:"), false);
        if (best.isEmpty()) {
            source.sendSuccess(() -> Msg.of("&7Nothing learned yet. Fight the bot to fill this list."), false);
            return 1;
        }
        int place = 1;
        for (Learner.Profile profile : best) {
            final int rank = place++;
            String name = profile.name == null || profile.name.isBlank() ? "unknown" : profile.name;
            source.sendSuccess(() -> Msg.of("&7" + rank + ". &f" + name + " &7- &a" + profile.points
                    + " &7pts, &a" + profile.wins + " &7won, &c" + profile.losses + " &7lost, &f"
                    + profile.duels + " &7duels"), false);
        }
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ObotState.INSTANCE.learner.reset(player.getUUID());
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Learned profile cleared."), false);
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ObotState state = ObotState.INSTANCE;
        state.ensureLoaded(source.getServer().registryAccess());
        source.sendSuccess(() -> Msg.of("&8[&cObot&8] &7Reloaded: &f" + state.kits.size() + " &7kits, &f"
                + state.difficulties.size() + " &7difficulties, &f" + state.arenas.size() + " &7arenas."), false);
        return 1;
    }
}
