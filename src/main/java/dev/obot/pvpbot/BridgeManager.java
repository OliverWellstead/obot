package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Bridge practice in its own arena world (parkour_bridge). The player gets
 * blocks and builds a bridge from the green platform to the gold platform.
 * The timer starts on the first placed block. Falling sends the player back
 * to the start and removes the bridge.
 */
public final class BridgeManager implements Listener {

    private static final String DEFAULT_ARENA = "parkour_bridge";
    private static final int TOP_Y = 70;
    private static final int BLOCKS_GIVEN = 64;
    private static final Material BLOCK = Material.COBBLESTONE;

    private final ObotPlugin plugin;
    private final Map<UUID, BridgeSession> sessions = new HashMap<>();
    private final Set<String> ticketed = new HashSet<>();
    private final File recordsFile;
    private final YamlConfiguration records;

    private static final class BridgeSession {
        final Player player;
        final Location origin;
        final ItemStack[] storage;
        final ItemStack[] armor;
        final ItemStack offhand;
        final GameMode gameMode;
        final String worldName;
        final Set<Block> placed = new HashSet<>();
        int ticks;
        int startTick = -1;
        int falls;
        int blocksPlaced;

        BridgeSession(Player player, Location origin, GameMode gameMode, String worldName) {
            this.player = player;
            this.origin = origin;
            this.gameMode = gameMode;
            this.worldName = worldName;
            PlayerInventory inv = player.getInventory();
            this.storage = copyAll(inv.getStorageContents());
            this.armor = copyAll(inv.getArmorContents());
            this.offhand = inv.getItemInOffHand() == null ? null : inv.getItemInOffHand().clone();
        }
    }

    BridgeManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.recordsFile = new File(plugin.getDataFolder(), "bridge-records.yml");
        this.records = YamlConfiguration.loadConfiguration(recordsFile);
    }

    public boolean hasSession(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    /** Loads (or makes) a bridge arena and puts an admin in it to edit the blocks. */
    public boolean edit(Player player, String arenaId) {
        if (sessions.containsKey(player.getUniqueId())) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cBridge practice is running. Use &f/obot stop&c first."));
            return false;
        }
        World world;
        try {
            world = loadWorld(arenaId);
        } catch (Exception e) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe bridge arena did not load: " + e.getMessage()));
            return false;
        }
        player.setGameMode(GameMode.CREATIVE);
        Location start = new Location(world, 0.5, TOP_Y, 0.5, -90.0f, 0.0f);
        player.teleport(start);
        player.setFallDistance(0.0f);
        player.sendMessage(Msg.of("&8[&cObot&8] &aYou are in bridge arena &f" + arenaId
                + " &ain creative mode. Change any blocks you like."));
        player.sendMessage(Msg.of("&7Save the changes with &f/obot arena unload " + arenaId + "&7."));
        return true;
    }

    public boolean start(Player player) {
        UUID id = player.getUniqueId();
        if (sessions.containsKey(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cBridge practice is already running. Use &f/obot stop&c."));
            return false;
        }
        if (plugin.bots().duelByPlayer(id) != null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.combo().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cCombo training is running. Use &f/obot stop&c first."));
            return false;
        }
        if (player.isDead()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are dead. Respawn first."));
            return false;
        }
        List<String> pool = plugin.arenas().pool("bridge");
        if (pool.isEmpty()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThere is no bridge arena. Add one with &f/obot arena create parkour_bridge&c."));
            return false;
        }
        String arenaId = pool.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(pool.size()));
        World world;
        try {
            world = loadWorld(arenaId);
        } catch (Exception e) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe bridge arena did not load: " + e.getMessage()));
            return false;
        }
        BridgeSession session = new BridgeSession(player, player.getLocation().clone(),
                player.getGameMode(), world.getName());
        sessions.put(id, session);
        preparePlayer(player, world);
        player.sendMessage(Msg.of("&8[&cObot&8] &7Bridge practice! Build from the green platform to the gold platform."));
        player.sendMessage(Msg.of("&8[&cObot&8] &7The timer starts when you place your first block. "
                + "&f/obot stop &7ends the run. Your own items come back."));
        return true;
    }

    private void preparePlayer(Player player, World world) {
        PlayerInventory inv = player.getInventory();
        inv.clear();
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        inv.addItem(new ItemStack(BLOCK, BLOCKS_GIVEN));
        Location start = new Location(world, 0.5, TOP_Y, 0.5, -90.0f, 0.0f);
        player.teleport(start);
        player.setFallDistance(0.0f);
    }

    private World loadWorld(String arenaId) throws Exception {
        World loaded = Bukkit.getWorld(arenaId);
        if (loaded == null) {
            if (!plugin.arenas().exists(arenaId)) {
                if (arenaId.equals(DEFAULT_ARENA)) {
                    plugin.arenas().createArena(arenaId, BridgeManager::buildWorld);
                } else {
                    throw new java.io.IOException("arena '" + arenaId + "' is not in the arena folder");
                }
            }
            loaded = plugin.arenas().load(arenaId);
        }
        if (ticketed.add(loaded.getName())) {
            for (int cx = -1; cx <= 1; cx++) {
                for (int cz = -1; cz <= 0; cz++) {
                    loaded.addPluginChunkTicket(cx, cz, plugin);
                    loaded.getChunkAt(cx, cz).load();
                }
            }
        }
        return loaded;
    }

    /** Start platform, goal platform and a small marker above each. */
    private static void buildWorld(World world) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                world.getBlockAt(x, TOP_Y - 1, z).setType(Material.LIME_CONCRETE, false);
                world.getBlockAt(x, TOP_Y - 2, z).setType(Material.STONE_BRICKS, false);
                world.getBlockAt(x, TOP_Y - 3, z).setType(Material.BEDROCK, false);
            }
        }
        for (int x = 11; x <= 13; x++) {
            for (int z = -1; z <= 1; z++) {
                world.getBlockAt(x, TOP_Y - 1, z).setType(Material.GOLD_BLOCK, false);
                world.getBlockAt(x, TOP_Y - 2, z).setType(Material.GOLD_BLOCK, false);
                world.getBlockAt(x, TOP_Y - 3, z).setType(Material.BEDROCK, false);
            }
        }
    }

    public void tickAll() {
        if (sessions.isEmpty()) {
            return;
        }
        for (BridgeSession session : new ArrayList<>(sessions.values())) {
            tickSession(session);
        }
    }

    private void tickSession(BridgeSession session) {
        Player player = session.player;
        if (!player.isOnline() || player.isDead()) {
            end(session);
            return;
        }
        Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().getName().equals(session.worldName)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &7Bridge practice stopped: you left the arena."));
            end(session);
            return;
        }
        session.ticks++;
        if (loc.getY() < TOP_Y - 3.5) {
            session.falls++;
            clearPlaced(session);
            session.startTick = -1;
            session.blocksPlaced = 0;
            Location start = new Location(player.getWorld(), 0.5, TOP_Y, 0.5, -90.0f, 0.0f);
            player.teleport(start);
            player.setFallDistance(0.0f);
            giveFreshBlocks(player);
            player.playSound(start, Sound.ENTITY_PLAYER_HURT, 0.6f, 1.0f);
            player.sendActionBar(Msg.of("&cYou fell! &7Back to start. Falls: &f" + session.falls));
            return;
        }
        if (session.startTick >= 0 && player.isOnGround()
                && Math.abs(loc.getY() - TOP_Y) <= 0.6
                && loc.getX() >= 11.0 && loc.getX() <= 14.0
                && loc.getZ() >= -1.6 && loc.getZ() <= 2.0) {
            double seconds = (session.ticks - session.startTick) / 20.0;
            boolean record = submitRecord(player.getName(), seconds);
            player.sendMessage(Msg.of("&8[&cObot&8] &aBridge finished in &f"
                    + String.format("%.2f", seconds) + "s &awith &f" + session.blocksPlaced
                    + " &ablocks and &f" + session.falls + " &afalls."
                    + (record ? " &6New bridge record!" : "")));
            player.playSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            end(session);
            return;
        }
        if (session.ticks % 10 == 0) {
            if (session.startTick < 0) {
                player.sendActionBar(Msg.of("&eBridge practice &8| &7Place your first block to start the timer"));
            } else {
                double time = (session.ticks - session.startTick) / 20.0;
                player.sendActionBar(Msg.of("&eBridge &8| &7Time: &f" + String.format("%.1f", time)
                        + "s &8| &7Blocks: &f" + session.blocksPlaced
                        + " &8| &7Falls: &f" + session.falls));
            }
        }
    }

    private boolean isBridgeWorld(String worldName) {
        return worldName.equalsIgnoreCase(DEFAULT_ARENA)
                || plugin.arenas().pool("bridge").contains(worldName);
    }

    /** Admins in creative mode may edit the bridge arena outside a run. */
    private static boolean canEdit(Player player) {
        return player.getGameMode() == GameMode.CREATIVE && player.hasPermission("obot.admin");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();
        String worldName = block.getWorld().getName();
        BridgeSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            if (isBridgeWorld(worldName) && !canEdit(player)) {
                event.setCancelled(true);
            }
            return;
        }
        if (!session.worldName.equals(worldName)) {
            return;
        }
        if (session.startTick < 0) {
            session.startTick = session.ticks;
            player.sendMessage(Msg.of("&8[&cObot&8] &aTimer started!"));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
        }
        session.placed.add(block);
        session.blocksPlaced++;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        String worldName = block.getWorld().getName();
        BridgeSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.worldName.equals(worldName)) {
            if (isBridgeWorld(worldName) && !canEdit(player)) {
                event.setCancelled(true);
            }
            return;
        }
        // The player may take back blocks they placed; the platforms stay.
        if (session.placed.remove(block)) {
            session.blocksPlaced = Math.max(0, session.blocksPlaced - 1);
            return;
        }
        event.setCancelled(true);
        player.sendActionBar(Msg.of("&cYou cannot break the bridge arena blocks."));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        BridgeSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null) {
            end(session);
        }
    }

    public boolean stop(Player player) {
        BridgeSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return false;
        }
        end(session);
        return true;
    }

    public void stopAll() {
        for (BridgeSession session : new ArrayList<>(sessions.values())) {
            end(session);
        }
    }

    private void giveFreshBlocks(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] != null && contents[i].getType() == BLOCK) {
                contents[i] = null;
            }
        }
        inv.setStorageContents(contents);
        inv.addItem(new ItemStack(BLOCK, BLOCKS_GIVEN));
    }

    private void clearPlaced(BridgeSession session) {
        for (Block block : session.placed) {
            if (block.getType() == BLOCK) {
                block.setType(Material.AIR, false);
            }
        }
        session.placed.clear();
    }

    private void end(BridgeSession session) {
        if (sessions.get(session.player.getUniqueId()) != session) {
            return;
        }
        sessions.remove(session.player.getUniqueId());
        clearPlaced(session);
        Player player = session.player;
        if (player.isOnline()) {
            PlayerInventory inv = player.getInventory();
            inv.setStorageContents(copyAll(session.storage));
            inv.setArmorContents(copyAll(session.armor));
            inv.setItemInOffHand(session.offhand == null ? null : session.offhand.clone());
            if (session.gameMode != null) {
                player.setGameMode(session.gameMode);
            }
            if (session.origin != null && session.origin.getWorld() != null) {
                player.teleport(session.origin);
                player.setFallDistance(0.0f);
            }
        }
    }

    private boolean submitRecord(String playerName, double seconds) {
        String path = "players." + playerName + ".";
        double old = records.getDouble(path + "best-time", -1.0);
        if (old >= 0 && seconds >= old) {
            return false;
        }
        records.set(path + "best-time", seconds);
        records.set(path + "name", playerName);
        try {
            if (!plugin.getDataFolder().isDirectory()) {
                plugin.getDataFolder().mkdirs();
            }
            records.save(recordsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save bridge-records.yml: " + e.getMessage());
        }
        return true;
    }

    /** A player's best bridge time, or -1 when they have none. */
    public double bestTime(Player player) {
        return records.getDouble("players." + player.getName() + ".best-time", -1.0);
    }

    /** Best bridge times, fastest first. */
    public List<String> topLines() {
        List<String> lines = new ArrayList<>();
        ConfigurationSection players = records.getConfigurationSection("players");
        if (players == null) {
            return lines;
        }
        List<String> keys = new ArrayList<>(players.getKeys(false));
        keys.sort((a, b) -> Double.compare(
                players.getDouble(a + ".best-time", 9999.0),
                players.getDouble(b + ".best-time", 9999.0)));
        int place = 1;
        for (String key : keys) {
            if (place > 10) {
                break;
            }
            lines.add("&7" + place + ". &f" + players.getString(key + ".name", key)
                    + " &7- &a" + String.format("%.2f", players.getDouble(key + ".best-time", 0.0))
                    + "s");
            place++;
        }
        return lines;
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }
}
