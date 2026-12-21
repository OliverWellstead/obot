package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Loads arena worlds from the configured folder (default: &lt;server root&gt;/arenas).
 *
 * Minecraft 26 keeps every world inside the main level folder, at
 * {@code <level>/dimensions/minecraft/<name>}. The plugin links (or copies, when
 * a link is not allowed) the arena folder to that place before it loads the
 * world, so the arena folder stays the master copy.
 *
 * Arena spawn points live in arena-spawns.yml, because a world folder on its own
 * does not always keep its spawn.
 */
public final class ArenaManager {

    private final ObotPlugin plugin;
    private File folder;
    /** Arenas that the plugin copied into the level folder, so it can copy them back. */
    private final Set<String> copied = new HashSet<>();
    private final Map<String, Integer> useCount = new HashMap<>();
    /** Temporary duel worlds: world name -> arena folder name. */
    private final Map<String, String> duelWorlds = new HashMap<>();
    /** Temporary duel worlds that still hold a player (a dead player waiting to respawn). */
    private final Set<String> pendingDelete = new HashSet<>();
    private int copyCounter;
    private final File spawnsFile;
    private YamlConfiguration spawns;

    ArenaManager(ObotPlugin plugin, File folder) {
        this.plugin = plugin;
        this.spawnsFile = new File(plugin.getDataFolder(), "arena-spawns.yml");
        this.spawns = YamlConfiguration.loadConfiguration(spawnsFile);
        setFolder(folder);
    }

    public File folder() {
        return folder;
    }

    /** /obot reload can point the manager at another folder. */
    public void setFolder(File newFolder) {
        this.folder = newFolder;
        if (!folder.exists()) {
            folder.mkdirs();
        }
    }

    /** Arena ids are the folder names that hold world data. */
    public List<String> list() {
        List<String> ids = new ArrayList<>();
        File[] children = folder.listFiles(File::isDirectory);
        if (children != null) {
            for (File child : children) {
                if (isArena(child)) {
                    ids.add(child.getName());
                }
            }
        }
        ids.sort(Comparator.naturalOrder());
        return ids;
    }

    public boolean exists(String id) {
        return list().contains(id);
    }

    /**
     * Arenas for one pool: "duel", "combo", "aim" or "bridge". The lists in
     * config.yml come first; an empty list uses one arena made for that pool.
     */
    public List<String> pool(String pool) {
        String key = pool.toLowerCase(Locale.ROOT);
        List<String> configured = new ArrayList<>();
        for (String name : plugin.getConfig().getStringList("arena-pools." + key)) {
            if (name != null && !name.isBlank() && exists(name)) {
                configured.add(name);
            }
        }
        if (!configured.isEmpty()) {
            return configured;
        }
        return switch (key) {
            case "bridge" -> List.of("parkour_bridge");
            case "combo" -> List.of("combo_arena");
            case "aim" -> List.of("aim_arena");
            default -> {
                List<String> all = list();
                all.removeAll(Set.of("parkour_bridge", "combo_arena", "aim_arena"));
                yield all;
            }
        };
    }

    /** Puts one arena in a pool and takes it out of the other pools. */
    public boolean setPool(String arenaId, String pool) {
        if (!exists(arenaId)) {
            return false;
        }
        String key = pool.toLowerCase(Locale.ROOT);
        if (!key.equals("none") && !List.of("duel", "combo", "aim", "bridge").contains(key)) {
            return false;
        }
        for (String p : List.of("duel", "combo", "aim", "bridge")) {
            List<String> names = new ArrayList<>(plugin.getConfig().getStringList("arena-pools." + p));
            names.remove(arenaId);
            if (p.equals(key) && !key.equals("none")) {
                names.add(arenaId);
            }
            plugin.getConfig().set("arena-pools." + p, names);
        }
        plugin.saveConfig();
        return true;
    }

    /** A folder is an arena when it holds a region folder, a level.dat or dimensions. */
    private static boolean isArena(File child) {
        return isArena(child, 3);
    }

    /**
     * Also accepts a world that sits in a subfolder, for example
     * {@code arena4/factions/level.dat} or {@code arena3/PVP-Arena-120x120/region}.
     */
    private static boolean isArena(File dir, int depth) {
        if (!dir.isDirectory()) {
            return false;
        }
        if (new File(dir, "region").isDirectory()
                || new File(dir, "level.dat").isFile()
                || new File(dir, "dimensions/minecraft").isDirectory()) {
            return true;
        }
        if (depth <= 0) {
            return false;
        }
        File[] children = dir.listFiles(File::isDirectory);
        if (children == null) {
            return false;
        }
        for (File child : children) {
            if (isArena(child, depth - 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The folder inside an arena folder that holds the world data.
     * A plain world folder works, a copy of a whole level folder works, and so
     * does a world in a subfolder such as {@code arena4/factions} or
     * {@code arena3/PVP-Arena-120x120}.
     */
    public File worldData(String id) {
        File root = new File(folder, id);
        if (new File(root, "region").isDirectory()) {
            return root;
        }
        File dimensions = new File(root, "dimensions/minecraft");
        if (new File(dimensions, "overworld/region").isDirectory()) {
            return new File(dimensions, "overworld");
        }
        File[] dimChildren = dimensions.listFiles(File::isDirectory);
        if (dimChildren != null && dimChildren.length == 1
                && new File(dimChildren[0], "region").isDirectory()) {
            return dimChildren[0];
        }
        File nested = findWorldData(root, 3);
        return nested == null ? root : nested;
    }

    private static File findWorldData(File dir, int depth) {
        if (new File(dir, "region").isDirectory() || new File(dir, "level.dat").isFile()) {
            return dir;
        }
        if (depth <= 0) {
            return null;
        }
        File[] children = dir.listFiles(File::isDirectory);
        if (children == null) {
            return null;
        }
        java.util.Arrays.sort(children, Comparator.comparing(File::getName));
        for (File child : children) {
            File found = findWorldData(child, depth - 1);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * Places Paper imports a world from: the server asks for a world folder in
     * the world container and then converts it to the dimension layout.
     */
    private static File importFolder(String name) {
        return new File(Bukkit.getWorldContainer(), name);
    }

    /**
     * The main level folder, which holds level.dat. A world folder in this
     * version can be the overworld dimension folder, so walk up to level.dat.
     */
    private static File levelRoot() {
        File parent = Bukkit.getWorlds().isEmpty()
                ? Bukkit.getWorldContainer()
                : Bukkit.getWorlds().get(0).getWorldFolder();
        while (parent != null && !new File(parent, "level.dat").isFile()) {
            parent = parent.getParentFile();
        }
        return parent == null ? Bukkit.getWorldContainer() : parent;
    }

    /** Where the converted world data lives after the import. */
    private static File dimensionFolder(String name) {
        return new File(new File(levelRoot(), "dimensions/minecraft"), name);
    }

    public synchronized World load(String id) throws IOException {
        String name = id.toLowerCase(Locale.ROOT);
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) {
            useCount.merge(name, 1, Integer::sum);
            return loaded;
        }
        if (name.equals(levelRoot().getName().toLowerCase(Locale.ROOT))) {
            throw new IOException("'" + name + "' is the name of the main world; pick another arena name");
        }
        if (!isArena(new File(folder, id))) {
            throw new IOException("no world data in " + new File(folder, id).getAbsolutePath());
        }
        // Paper 26 reads a world folder that sits in the world container and has
        // a level.dat: it converts it to world/dimensions/minecraft/<name> and
        // keeps the region data. Any older copy is removed first, so the arena
        // folder is always the master copy.
        File root = importFolder(name);
        File migrated = dimensionFolder(name);
        try {
            if (root.exists()) {
                deleteTree(root.toPath());
            }
            if (migrated.exists()) {
                deleteTree(migrated.toPath());
            }
        } catch (IOException e) {
            throw new IOException("could not clear the old files of arena '" + name
                    + "': " + e.getMessage());
        }
        copyTree(worldData(id).toPath(), root.toPath());
        File levelDat = new File(root, "level.dat");
        if (!levelDat.isFile()) {
            File template = new File(levelRoot(), "level.dat");
            if (!template.isFile()) {
                throw new IOException("the server has no level.dat to start the arena from");
            }
            Files.copy(template.toPath(), levelDat.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        clearWorldIdentity(root);
        copied.add(name);

        World world = new WorldCreator(name).createWorld();
        if (world == null) {
            removeWorkingFiles(name);
            throw new IOException("the server refused to load world '" + name + "'");
        }
        // A duel arena should be safe: no spawning mobs, no destroyed items.
        world.setDifficulty(org.bukkit.Difficulty.NORMAL);
        world.setPVP(true);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        world.setGameRule(GameRules.FALL_DAMAGE, true);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        applyStoredSpawn(name, world);
        useCount.merge(name, 1, Integer::sum);
        Location spawn = spawn(name, world);
        plugin.getLogger().info("Arena '" + name + "' is loaded at " + spawn.getBlockX()
                + " " + spawn.getBlockY() + " " + spawn.getBlockZ() + ".");
        // Chunks arrive a moment after the world, so read the ground one second later.
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            world.getChunkAt(spawn).load();
            String ground = world.getBlockAt(spawn.getBlockX(), spawn.getBlockY() - 1,
                    spawn.getBlockZ()).getType().name().toLowerCase(Locale.ROOT);
            plugin.getLogger().info("Arena '" + name
                    + "' is ready; the block under the spawn is " + ground + ".");
        }, 20L);
        return world;
    }

    /**
     * Makes a new temporary copy of arena id for one duel. Each copy has its own
     * world name, so a fight never shares blocks with another fight or with an
     * arena that is open for building. The arena folder stays the master copy.
     */
    public synchronized World loadForDuel(String id) throws IOException {
        String base = id.toLowerCase(Locale.ROOT);
        if (!isArena(new File(folder, id))) {
            throw new IOException("no world data in " + new File(folder, id).getAbsolutePath());
        }
        String name;
        do {
            copyCounter++;
            name = base + "_obot_" + copyCounter;
        } while (Bukkit.getWorld(name) != null || importFolder(name).exists()
                || dimensionFolder(name).exists() || new File(folder, name).exists());
        if (name.equals(levelRoot().getName().toLowerCase(Locale.ROOT))) {
            throw new IOException("'" + name + "' is the name of the main world; pick another arena name");
        }
        File root = importFolder(name);
        File migrated = dimensionFolder(name);
        try {
            if (root.exists()) {
                deleteTree(root.toPath());
            }
            if (migrated.exists()) {
                deleteTree(migrated.toPath());
            }
        } catch (IOException e) {
            throw new IOException("could not clear the files of arena copy '" + name
                    + "': " + e.getMessage());
        }
        copyTree(worldData(id).toPath(), root.toPath());
        File levelDat = new File(root, "level.dat");
        if (!levelDat.isFile()) {
            File template = new File(levelRoot(), "level.dat");
            if (!template.isFile()) {
                throw new IOException("the server has no level.dat to start the arena from");
            }
            Files.copy(template.toPath(), levelDat.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        clearWorldIdentity(root);
        World world = new WorldCreator(name).createWorld();
        if (world == null) {
            removeWorkingFiles(name);
            throw new IOException("the server refused to load arena copy '" + name + "'");
        }
        duelWorlds.put(name, id);
        // Imported maps can be on Peaceful, which removes the bot zombie at once.
        world.setDifficulty(org.bukkit.Difficulty.NORMAL);
        world.setPVP(true);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        world.setGameRule(GameRules.FALL_DAMAGE, true);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        applyStoredSpawn(id, world);
        Location spawn = spawn(id, world);
        final String copyName = name;
        plugin.getLogger().info("Duel copy '" + copyName + "' of arena '" + id + "' is loaded at "
                + spawn.getBlockX() + " " + spawn.getBlockY() + " " + spawn.getBlockZ() + ".");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getWorld(copyName) == null) {
                return;
            }
            world.getChunkAt(spawn).load();
            String ground = world.getBlockAt(spawn.getBlockX(), spawn.getBlockY() - 1,
                    spawn.getBlockZ()).getType().name().toLowerCase(Locale.ROOT);
            plugin.getLogger().info("Duel copy '" + copyName
                    + "' is ready; the block under the spawn is " + ground + ".");
        }, 20L);
        return world;
    }

    /**
     * Each loaded world needs its own Paper world ID. A copied arena folder
     * keeps the ID of the master, and Paper refuses to load a second world
     * with the same ID. Removing these files makes Paper make a new ID.
     */
    private static void clearWorldIdentity(File root) throws IOException {
        Files.deleteIfExists(new File(root, "data/paper/metadata.dat").toPath());
        Files.deleteIfExists(new File(root, "uid.dat").toPath());
    }

    /** Removes the working copies of a world that failed to load. */
    private void removeWorkingFiles(String name) {
        try {
            File root = importFolder(name);
            if (root.exists()) {
                deleteTree(root.toPath());
            }
            File migrated = dimensionFolder(name);
            if (migrated.exists()) {
                deleteTree(migrated.toPath());
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not clean up the failed world '"
                    + name + "': " + e.getMessage());
        }
    }

    /** Removes the temporary world of a finished duel. */
    public synchronized void releaseDuel(String worldName) {
        if (!duelWorlds.containsKey(worldName)) {
            return;
        }
        World world = Bukkit.getWorld(worldName);
        if (world != null && !world.getPlayers().isEmpty()) {
            // A dead player stays in the arena until they respawn.
            pendingDelete.add(worldName);
            return;
        }
        removeDuelCopy(worldName);
    }

    /** Removes temporary duel copies that were waiting for their last player to leave. */
    public synchronized void sweep() {
        if (pendingDelete.isEmpty()) {
            return;
        }
        for (String worldName : new ArrayList<>(pendingDelete)) {
            World world = Bukkit.getWorld(worldName);
            if (world != null && !world.getPlayers().isEmpty()) {
                continue;
            }
            removeDuelCopy(worldName);
        }
    }

    private void removeDuelCopy(String worldName) {
        pendingDelete.remove(worldName);
        World world = Bukkit.getWorld(worldName);
        if (world != null) {
            boolean unloaded = Bukkit.unloadWorld(worldName, false);
            if (!unloaded && Bukkit.getWorld(worldName) != null) {
                pendingDelete.add(worldName);
                return;
            }
        }
        duelWorlds.remove(worldName);
        File root = importFolder(worldName);
        File migrated = dimensionFolder(worldName);
        try {
            if (root.exists()) {
                deleteTree(root.toPath());
            }
            if (migrated.exists()) {
                deleteTree(migrated.toPath());
            }
            plugin.getLogger().info("Temporary arena copy '" + worldName + "' was deleted.");
        } catch (IOException e) {
            plugin.getLogger().warning("Could not delete the temporary arena copy '"
                    + worldName + "': " + e.getMessage());
        }
    }

    public synchronized void release(String id) {
        String name = id.toLowerCase(Locale.ROOT);
        int left = useCount.getOrDefault(name, 1) - 1;
        if (left > 0) {
            useCount.put(name, left);
            return;
        }
        World world = Bukkit.getWorld(name);
        if (world != null && !world.getPlayers().isEmpty()) {
            // Never pull the ground away from a player.
            plugin.getLogger().warning("Arena '" + name + "' still has players, so it stays loaded.");
            useCount.put(name, 1);
            return;
        }
        useCount.remove(name);
        Bukkit.unloadWorld(name, true);
        copyBack(name);
    }

    public synchronized void unloadAll() {
        for (String worldName : new ArrayList<>(duelWorlds.keySet())) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                Bukkit.unloadWorld(worldName, false);
            }
            duelWorlds.remove(worldName);
            pendingDelete.remove(worldName);
            try {
                File root = importFolder(worldName);
                if (root.exists()) {
                    deleteTree(root.toPath());
                }
                File migrated = dimensionFolder(worldName);
                if (migrated.exists()) {
                    deleteTree(migrated.toPath());
                }
            } catch (IOException e) {
                plugin.getLogger().warning("Could not delete the temporary arena copy '"
                        + worldName + "': " + e.getMessage());
            }
        }
        pendingDelete.clear();
        List<String> names = new ArrayList<>(useCount.keySet());
        for (String name : names) {
            useCount.remove(name);
            Bukkit.unloadWorld(name, true);
            copyBack(name);
        }
    }

    /** Saves the loaded arena back to the arena folder and removes the copies. */
    private void copyBack(String name) {
        if (!copied.remove(name)) {
            return;
        }
        File from = dimensionFolder(name);
        if (!from.isDirectory()) {
            from = importFolder(name);
        }
        File arenaFolder = worldData(name);
        try {
            if (from.isDirectory()) {
                copyTree(from.toPath(), arenaFolder.toPath());
            }
            File root = importFolder(name);
            if (root.exists()) {
                deleteTree(root.toPath());
            }
            File migrated = dimensionFolder(name);
            if (migrated.exists()) {
                deleteTree(migrated.toPath());
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save arena '" + name + "' back to "
                    + arenaFolder.getAbsolutePath() + ": " + e.getMessage());
        }
    }

    /** Stores the arena spawn point and sets it on the loaded world. */
    public boolean setSpawn(String id, Location location) {
        World world = Bukkit.getWorld(id.toLowerCase(Locale.ROOT));
        if (world == null) {
            return false;
        }
        world.setSpawnLocation(location.getBlockX(), location.getBlockY(), location.getBlockZ(),
                location.getYaw());
        String path = id.toLowerCase(Locale.ROOT) + ".";
        spawns.set(path + "world", world.getName());
        spawns.set(path + "x", location.getX());
        spawns.set(path + "y", location.getY());
        spawns.set(path + "z", location.getZ());
        spawns.set(path + "yaw", (double) location.getYaw());
        spawns.set(path + "pitch", (double) location.getPitch());
        saveSpawns();
        world.save();
        return true;
    }

    /** Stores the bot spawn point of an arena. Duels spawn the bot there. */
    public boolean setBotSpawn(String id, Location location) {
        World world = Bukkit.getWorld(id.toLowerCase(Locale.ROOT));
        if (world == null) {
            return false;
        }
        String path = id.toLowerCase(Locale.ROOT) + ".";
        spawns.set(path + "bot-x", location.getX());
        spawns.set(path + "bot-y", location.getY());
        spawns.set(path + "bot-z", location.getZ());
        spawns.set(path + "bot-yaw", (double) location.getYaw());
        spawns.set(path + "bot-pitch", (double) location.getPitch());
        saveSpawns();
        return true;
    }

    /** Removes the stored bot spawn point of an arena. */
    public boolean clearBotSpawn(String id) {
        String path = id.toLowerCase(Locale.ROOT) + ".";
        if (!spawns.isSet(path + "bot-x")) {
            return false;
        }
        for (String key : List.of("bot-x", "bot-y", "bot-z", "bot-yaw", "bot-pitch")) {
            spawns.set(path + key, null);
        }
        saveSpawns();
        return true;
    }

    /** The stored bot spawn point of an arena, or null when none is set. */
    public Location botSpawn(String id, World world) {
        String path = id.toLowerCase(Locale.ROOT) + ".";
        if (!spawns.isSet(path + "bot-x")) {
            return null;
        }
        return safeSpawn(new Location(world,
                spawns.getDouble(path + "bot-x"),
                spawns.getDouble(path + "bot-y"),
                spawns.getDouble(path + "bot-z"),
                (float) spawns.getDouble(path + "bot-yaw"),
                (float) spawns.getDouble(path + "bot-pitch")));
    }

    /** The spawn point of an arena: the stored one, or the world spawn. */
    public Location spawn(String id, World world) {
        String path = id.toLowerCase(Locale.ROOT) + ".";
        String storedWorld = spawns.getString(path + "world", "");
        if (spawns.isSet(path + "x")
                && (storedWorld.equalsIgnoreCase(world.getName())
                    || storedWorld.equalsIgnoreCase(id))) {
            return safeSpawn(new Location(world,
                    spawns.getDouble(path + "x"),
                    spawns.getDouble(path + "y"),
                    spawns.getDouble(path + "z"),
                    (float) spawns.getDouble(path + "yaw"),
                    (float) spawns.getDouble(path + "pitch")));
        }
        return safeSpawn(world.getSpawnLocation());
    }

    /**
     * Some imported maps have a stale spawn point inside solid ground. Move it
     * up to the first free spot with ground below, so players and the bot do
     * not suffocate or fall. A good spawn point (air with ground under it) is
     * returned unchanged.
     */
    private static Location safeSpawn(Location loc) {
        World world = loc.getWorld();
        if (world == null) {
            return loc;
        }
        world.getChunkAt(loc).load();
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        int max = Math.min(world.getMaxHeight() - 2, loc.getBlockY() + 96);
        for (int y = loc.getBlockY(); y <= max; y++) {
            if (!world.getBlockAt(x, y, z).isEmpty() || !world.getBlockAt(x, y + 1, z).isEmpty()) {
                continue;
            }
            for (int d = 1; d <= 4; d++) {
                if (world.getBlockAt(x, y - d, z).getType().isSolid()) {
                    loc.setY(y);
                    return loc;
                }
            }
        }
        return loc;
    }

    private void applyStoredSpawn(String id, World world) {
        Location spawn = spawn(id, world);
        world.setSpawnLocation(spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ(), spawn.getYaw());
    }

    private void saveSpawns() {
        try {
            if (!plugin.getDataFolder().isDirectory() && !plugin.getDataFolder().mkdirs()) {
                return;
            }
            spawns.save(spawnsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save arena-spawns.yml: " + e.getMessage());
        }
    }

    /**
     * Makes a new flat arena world and keeps it in the arena folder.
     * The server builds the world in its own place, so this copies it and then
     * removes the built copy: the arena folder is the master.
     */
    public String createArena(String name) throws IOException {
        return createArena(name, null);
    }

    /**
     * Makes a new flat arena world and runs an optional builder on it before
     * the world is saved into the arena folder. Parkour uses this to save a
     * finished course inside its own world.
     */
    public String createArena(String name, java.util.function.Consumer<World> builder) throws IOException {
        String id = name.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{2,32}")) {
            throw new IOException("use 2 to 32 letters, numbers, '-' or '_' in the name");
        }
        if (id.equals(levelRoot().getName().toLowerCase(Locale.ROOT))) {
            throw new IOException("pick a name that is not the name of the main world");
        }
        if (new File(folder, id).exists()) {
            throw new IOException("arena '" + id + "' already exists");
        }
        if (Bukkit.getWorld(id) != null) {
            throw new IOException("world '" + id + "' is loaded, unload it first");
        }
        if (importFolder(id).exists() || dimensionFolder(id).exists()) {
            throw new IOException("the server already has world files for a world named '"
                    + id + "'");
        }

        World world = new WorldCreator(id)
                .type(WorldType.FLAT)
                .generateStructures(false)
                .createWorld();
        if (world == null) {
            throw new IOException("the server refused to create world '" + id + "'");
        }
        // The platform is built here, not by a generator: a built arena must have
        // real blocks before the world is saved, or it loads as an empty void.
        buildPlatform(world);
        if (builder != null) {
            builder.accept(world);
        }
        int spawnY = PLATFORM_Y + 1;
        world.setSpawnLocation(0, spawnY, 0);
        world.setPVP(true);
        world.setTime(6000L);
        world.setGameRule(GameRules.ADVANCE_TIME, false);
        world.setGameRule(GameRules.ADVANCE_WEATHER, false);
        world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.KEEP_INVENTORY, true);
        world.setGameRule(GameRules.FALL_DAMAGE, true);

        File built = world.getWorldFolder();
        plugin.getLogger().info("Building arena '" + id + "' in " + built.getAbsolutePath());
        // Unload first: that is when the server writes the region files.
        useCount.remove(id);
        if (!Bukkit.unloadWorld(world, true)) {
            throw new IOException("the server could not save the new world, so the arena is empty");
        }
        if (!new File(built, "region").isDirectory()) {
            throw new IOException("the server wrote no region files to " + built.getAbsolutePath());
        }
        copyTree(built.toPath(), new File(folder, id).toPath());
        try {
            deleteTree(built.toPath());
        } catch (IOException e) {
            plugin.getLogger().warning("Could not remove the temporary world folder "
                    + built.getAbsolutePath() + ": " + e.getMessage());
        }
        String path = id + ".";
        spawns.set(path + "world", id);
        spawns.set(path + "x", 0.5);
        spawns.set(path + "y", (double) spawnY);
        spawns.set(path + "z", 0.5);
        spawns.set(path + "yaw", 0.0);
        spawns.set(path + "pitch", 0.0);
        saveSpawns();
        plugin.getLogger().info("Arena '" + id + "' was created in " + folder.getAbsolutePath());
        return id;
    }

    /** Top block of the floor of a new arena. */
    private static final int PLATFORM_Y = 63;
    /** Half size of a new arena in blocks: 24 gives a 49 by 49 floor. */
    private static final int PLATFORM_HALF = 24;

    /** Builds the stone floor of a new arena. */
    private static void buildPlatform(World world) {
        for (int x = -PLATFORM_HALF; x <= PLATFORM_HALF; x++) {
            for (int z = -PLATFORM_HALF; z <= PLATFORM_HALF; z++) {
                world.getBlockAt(x, PLATFORM_Y, z).setType(Material.SMOOTH_STONE, false);
                world.getBlockAt(x, PLATFORM_Y - 1, z).setType(Material.SMOOTH_STONE, false);
                world.getBlockAt(x, PLATFORM_Y - 2, z).setType(Material.BEDROCK, false);
            }
        }
    }

    /** Copies a loaded world into the arena folder, so a built arena can be kept. */
    public void saveArena(String name, World world) throws IOException {
        String id = name.toLowerCase(Locale.ROOT);
        File destination = new File(folder, id);
        if (destination.exists()) {
            throw new IOException("arena '" + id + "' already exists");
        }
        File source = world.getWorldFolder();
        if (!source.isDirectory()) {
            throw new IOException("world folder not found: " + source.getAbsolutePath());
        }
        world.save();
        copyTree(source.toPath(), destination.toPath());
        if (!isArena(destination)) {
            throw new IOException("the copied folder has no world data");
        }
    }

    /** Deletes an arena folder from disk. */
    public void deleteArena(String name) throws IOException {
        File target = new File(folder, name);
        if (!target.isDirectory()) {
            throw new IOException("arena '" + name + "' not found");
        }
        if (Bukkit.getWorld(name.toLowerCase(Locale.ROOT)) != null) {
            throw new IOException("arena is loaded, unload it first");
        }
        deleteTree(target.toPath());
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void copyTree(Path source, Path destination) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(destination.resolve(source.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.copy(file, destination.resolve(source.relativize(file)),
                        StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
