package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Pit bots fill the pit up to 8 fighters. Bots use the normal difficulty list
 * from config.yml and get harder as the best player kill streak in the pit
 * grows. Some bots spawn as a random outlier difficulty.
 */
public final class PitBots implements Listener {

    private static final int MAX_BOTS = 8;
    /** How many bots the /cleaning-crew command sends into the pit. */
    private static final int CREW_SIZE = 30;
    /** Ticks with no player in the pit before the cleaning crew leaves. */
    private static final int CREW_IDLE_TICKS = 200;
    private static final double SPEED_SPRINT = 0.28;
    private static final double SPEED_WALK = 0.216;
    private static final double REACH = 3.0;
    private static final double KNOCKBACK = 0.4;
    private static final double PLAYER_EYE_HEIGHT = 1.62;
    private static final double PLAYER_HALF_WIDTH = 0.3;
    private static final double PLAYER_HEIGHT = 1.8;
    /** One difficulty step for every 3 kills on the best player streak. */
    private static final int STREAK_KILLS_PER_TIER = 3;
    /** At this best streak, bots get several pieces of gear and higher tiers. */
    private static final int EXTREME_STREAK = 24;
    /** Gear tiers from weakest to strongest: leather, chainmail, iron, diamond, netherite. */
    private static final Material[] HELMET_TIERS = {
            Material.LEATHER_HELMET, Material.CHAINMAIL_HELMET, Material.IRON_HELMET,
            Material.DIAMOND_HELMET, Material.NETHERITE_HELMET};
    private static final Material[] CHESTPLATE_TIERS = {
            Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE, Material.IRON_CHESTPLATE,
            Material.DIAMOND_CHESTPLATE, Material.NETHERITE_CHESTPLATE};
    private static final Material[] LEGGING_TIERS = {
            Material.LEATHER_LEGGINGS, Material.CHAINMAIL_LEGGINGS, Material.IRON_LEGGINGS,
            Material.DIAMOND_LEGGINGS, Material.NETHERITE_LEGGINGS};
    private static final Material[] BOOT_TIERS = {
            Material.LEATHER_BOOTS, Material.CHAINMAIL_BOOTS, Material.IRON_BOOTS,
            Material.DIAMOND_BOOTS, Material.NETHERITE_BOOTS};
    private static final Material[] SWORD_TIERS = {
            Material.WOODEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD,
            Material.DIAMOND_SWORD, Material.NETHERITE_SWORD};
    /** Real Minecraft sword damage for each tier: wood to netherite. */
    private static final double[] SWORD_DAMAGE = {4.0, 5.0, 6.0, 7.0, 8.0};
    /** A falling player deals 1.5 times melee damage with a critical hit. */
    private static final double CRIT_MULTIPLIER = 1.5;
    /** Chance that a new bot gets a random outlier difficulty. */
    private static final double OUTLIER_CHANCE = 0.2;
    /** Chance that a new normal bot is an elite with maxed netherite and high rep. */
    private static final double ELITE_CHANCE = 0.12;
    /** Reputation range for elite bots. */
    private static final long ELITE_REP_MIN = 1000L;
    private static final long ELITE_REP_MAX = 3000L;
    /** Reputation a bot gains for killing a player, plus per victim streak kill. */
    private static final long BOT_PLAYER_KILL_REP = 100L;
    private static final long BOT_PLAYER_KILL_REP_PER_STREAK = 25L;
    /** Reputation the supreme bot starts with. */
    private static final long SUPREME_START_REP = 5000L;
    /** Minimum time between supreme boss spawns after the first one. */
    private static final long SUPREME_MIN_INTERVAL_MILLIS = 5L * 60L * 1000L;
    private static final long SUPREME_RANDOM_INTERVAL_MILLIS = 5L * 60L * 1000L;
    /** Chance per tick to spawn a supreme once the timer is ready. */
    private static final double SUPREME_SPAWN_CHANCE = 0.0015;
    private static final long SPAWN_DELAY_MILLIS = 1000L;
    private static final int SWORD_COOLDOWN_TICKS = 13;
    private static final Difficulty FALLBACK_DIFFICULTY =
            new Difficulty("beginner", "&aBeginner", 12.0, 20, 26, 0.05, 0.0, 0.0, 0.0);

    private final ObotPlugin plugin;
    private final Map<UUID, PitBot> bots = new HashMap<>();
    private final Map<UUID, PitBot> crewBots = new HashMap<>();
    private int crewIdleTicks;
    private final Random random = new Random();
    private BlockCache blockCache;
    private World cachedEdgeWorld;
    private List<Location> cachedEdgeSpots;
    private World cachedPitWorld;
    private List<Location> cachedPitSpots;
    private long nextSpawnMillis;
    private long nextSupremeMillis;
    private boolean supremeFirstSpawn;
    private boolean hadPitPlayers;

    PitBots(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** Best kill streak of the players in the pit. */
    private int bestStreak(List<Player> players) {
        int bestStreak = 0;
        for (Player player : players) {
            bestStreak = Math.max(bestStreak, plugin.economy().killStreak(player.getUniqueId()));
        }
        return bestStreak;
    }

    /** Picks a config difficulty from the best streak, or a random outlier tier. */
    private Difficulty pickDifficulty(int bestStreak, boolean outlier) {
        List<String> order = plugin.settings().difficultyIds();
        if (order.isEmpty()) {
            return FALLBACK_DIFFICULTY;
        }
        int tier = Math.min(order.size() - 1, Math.max(0, bestStreak) / STREAK_KILLS_PER_TIER);
        int index = tier;
        if (outlier && order.size() > 1) {
            index = random.nextInt(order.size() - 1);
            if (index >= tier) {
                index++;
            }
        }
        Difficulty difficulty = plugin.settings().difficulties().get(order.get(index));
        return difficulty != null ? difficulty : FALLBACK_DIFFICULTY;
    }

    /**
     * Random gear for a new bot. Low streaks get one random armor piece and a
     * random sword. At a very high streak a bot gets 2 to 4 armor pieces and
     * higher tiers (diamond to netherite).
     */
    private Gear rollGear(int bestStreak) {
        int minTier;
        int maxTier;
        if (bestStreak >= EXTREME_STREAK) {
            minTier = 3;
            maxTier = 4;
        } else if (bestStreak >= 16) {
            minTier = 2;
            maxTier = 3;
        } else if (bestStreak >= 8) {
            minTier = 1;
            maxTier = 2;
        } else {
            minTier = 0;
            maxTier = 2;
        }
        int pieces;
        if (bestStreak >= EXTREME_STREAK) {
            pieces = 2 + random.nextInt(3);
        } else {
            int maxPieces = Math.min(4, 1 + Math.max(0, bestStreak) / 8);
            pieces = 1 + random.nextInt(Math.max(1, maxPieces));
        }
        List<Integer> slots = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(slots, random);
        Material helmet = null;
        Material chestplate = null;
        Material leggings = null;
        Material boots = null;
        for (int i = 0; i < pieces && i < slots.size(); i++) {
            int tier = randomTier(minTier, maxTier);
            switch (slots.get(i)) {
                case 0 -> helmet = HELMET_TIERS[tier];
                case 1 -> chestplate = CHESTPLATE_TIERS[tier];
                case 2 -> leggings = LEGGING_TIERS[tier];
                default -> boots = BOOT_TIERS[tier];
            }
        }
        int swordTier = randomTier(minTier, maxTier);
        return new Gear(helmet, chestplate, leggings, boots,
                SWORD_TIERS[swordTier], SWORD_DAMAGE[swordTier], false);
    }

    /** Elite gear: full netherite armour and sword, all maxed out. */
    private Gear eliteGear() {
        return new Gear(Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE,
                Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS,
                Material.NETHERITE_SWORD, 9.0, true);
    }

    private int randomTier(int minTier, int maxTier) {
        return minTier + random.nextInt(maxTier - minTier + 1);
    }

    /**
     * Spawns the cleaning crew: 30 unbeatable bots that drop into the pit and
     * fight only players. Normal pit bots stay off until the crew leaves.
     */
    public int startCleaningCrew() {
        // Remove the normal pit bots first so the crew has the pit to itself.
        for (PitBot bot : new ArrayList<>(bots.values())) {
            bot.cleanupBlocks();
            if (bot.entity.isValid()) {
                bot.entity.remove();
            }
            bots.remove(bot.entity.getUniqueId());
            crewBots.remove(bot.entity.getUniqueId());
        }
        World world = mainWorld();
        if (world == null) {
            return 0;
        }
        int spawned = 0;
        for (int i = 0; i < CREW_SIZE; i++) {
            if (spawnCrewBot(world) != null) {
                spawned++;
            }
        }
        crewIdleTicks = 0;
        return spawned;
    }

    private PitBot spawnCrewBot(World world) {
        Location spawn = findEdgeSpawn(world);
        boolean entering = spawn != null;
        if (spawn == null) {
            spawn = findPitSpawn(world);
        }
        if (spawn == null) {
            spawn = new Location(world, PitManager.pitCenterX(),
                    topSolid(world, (int) Math.floor(PitManager.pitCenterX()),
                            (int) Math.floor(PitManager.pitCenterZ()), 96) + 1.0,
                    PitManager.pitCenterZ());
        }
        Difficulty difficulty = plugin.settings().difficulties().get("unbeatable");
        if (difficulty == null) {
            difficulty = FALLBACK_DIFFICULTY;
        }
        Gear gear = new Gear(Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE,
                Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS,
                Material.NETHERITE_SWORD, 8.0, false);
        final Gear crewGear = gear;
        Mannequin mannequin;
        try {
            mannequin = spawn.getWorld().spawn(spawn, Mannequin.class,
                    m -> configure(m, crewGear));
        } catch (RuntimeException e) {
            return null;
        }
        if (mannequin == null) {
            return null;
        }
        BotSkins.apply(mannequin, true);
        double landY = topSolid(world,
                (int) Math.floor(PitManager.pitCenterX()),
                (int) Math.floor(PitManager.pitCenterZ()), 96) + 1.0;
        PitBot bot = new PitBot(mannequin, difficulty, false, gear.weaponDamage(),
                System.currentTimeMillis(), entering, PitManager.pitCenterX(),
                PitManager.pitCenterZ(), landY, true, false,
                2000L + random.nextInt(2001), false);
        mannequin.customName(Msg.of(bot.botName()));
        bots.put(mannequin.getUniqueId(), bot);
        crewBots.put(mannequin.getUniqueId(), bot);
        return bot;
    }

    private void tickCrew(List<Player> players) {
        if (players.isEmpty()) {
            crewIdleTicks += 2;
        } else {
            crewIdleTicks = 0;
        }
        List<PitBot> active = new ArrayList<>(crewBots.values());
        for (PitBot bot : active) {
            if (!bot.entity.isValid() || bot.entity.isDead()) {
                crewBots.remove(bot.entity.getUniqueId());
                bots.remove(bot.entity.getUniqueId());
                continue;
            }
            bot.tick(players, active);
        }
        if (crewIdleTicks >= CREW_IDLE_TICKS) {
            removeCrew();
        }
    }

    /** Removes every cleaning crew bot so normal pit bots can come back. */
    private void removeCrew() {
        for (PitBot bot : new ArrayList<>(crewBots.values())) {
            bot.cleanupBlocks();
            if (bot.entity.isValid()) {
                bot.entity.remove();
            }
            bots.remove(bot.entity.getUniqueId());
        }
        crewBots.clear();
        crewIdleTicks = 0;
    }

    /** Called every tick: keeps the bot count right and moves the bots. */
    public void tickAll() {
        List<Player> players = plugin.pit().pitPlayers();
        // The supreme boss spawns once when the server starts.
        if (!supremeFirstSpawn) {
            supremeFirstSpawn = true;
            if (spawnSupreme(mainWorld()) != null) {
                nextSupremeMillis = System.currentTimeMillis()
                        + SUPREME_MIN_INTERVAL_MILLIS + random.nextInt((int) SUPREME_RANDOM_INTERVAL_MILLIS);
            }
        }
        if (!crewBots.isEmpty()) {
            tickCrew(players);
            return;
        }
        // Bots can hurt each other while no player is there. When a player
        // enters, every bot starts the fight at full player health again.
        boolean hasPitPlayers = !players.isEmpty();
        if (hasPitPlayers && !hadPitPlayers) {
            for (PitBot bot : bots.values()) {
                if (bot.entity.isValid() && !bot.entity.isDead()) {
                    bot.entity.setHealth(bot.entity.getMaxHealth());
                    bot.entity.setAbsorptionAmount(0.0);
                }
            }
        }
        hadPitPlayers = hasPitPlayers;
        // Keep the pit full of bots even when no player is in it.
        int desired = MAX_BOTS;

        List<PitBot> active = new ArrayList<>(bots.values());
        // Remove extra bots if the bot limit was lowered. The supreme boss stays.
        for (int i = desired; i < active.size(); i++) {
            PitBot bot = active.get(i);
            if (bot.supreme) {
                continue;
            }
            bots.remove(bot.entity.getUniqueId());
            bot.cleanupBlocks();
            bot.entity.remove();
        }
        // Tick the bots that stay.
        int keep = Math.min(desired, active.size());
        for (int i = 0; i < keep; i++) {
            PitBot bot = active.get(i);
            if (!bot.entity.isValid() || bot.entity.isDead()) {
                bots.remove(bot.entity.getUniqueId());
                continue;
            }
            bot.tick(players, active);
        }
        // Spawn new bots up to the target.
        long now = System.currentTimeMillis();
        if (bots.size() < desired && now >= nextSpawnMillis) {
            if (spawnBot(players) != null) {
                nextSpawnMillis = now + SPAWN_DELAY_MILLIS;
            }
        }
        // Very rare supreme boss spawn when none is in the pit.
        if (now >= nextSupremeMillis && !hasSupreme()
                && random.nextDouble() < SUPREME_SPAWN_CHANCE) {
            if (spawnSupreme(mainWorld()) != null) {
                nextSupremeMillis = now + SUPREME_MIN_INTERVAL_MILLIS
                        + random.nextInt((int) SUPREME_RANDOM_INTERVAL_MILLIS);
            }
        }
    }

    /** True when the Supreme boss is alive in the pit. */
    public boolean hasSupreme() {
        for (PitBot bot : bots.values()) {
            if (bot.supreme) {
                return true;
            }
        }
        return false;
    }

    /** Summons the supreme boss into the pit on demand; false if one is already alive. */
    public boolean summonSupreme() {
        if (hasSupreme()) {
            return false;
        }
        return spawnSupreme(mainWorld()) != null;
    }

    /** Spawns the supreme boss: it cannot die to other bots and gains rep on kills. */
    private PitBot spawnSupreme(World world) {
        if (world == null) {
            return null;
        }
        Location spawn = findPitSpawn(world);
        if (spawn == null) {
            spawn = findEdgeSpawn(world);
        }
        if (spawn == null) {
            return null;
        }
        Difficulty difficulty = plugin.settings().difficulties().get("unbeatable");
        if (difficulty == null) {
            difficulty = FALLBACK_DIFFICULTY;
        }
        Gear gear = eliteGear();
        Mannequin mannequin;
        try {
            mannequin = spawn.getWorld().spawn(spawn, Mannequin.class, m -> configure(m, gear));
        } catch (RuntimeException e) {
            return null;
        }
        if (mannequin == null) {
            return null;
        }
        BotSkins.apply(mannequin, true);
        setBase(mannequin, Attribute.MAX_HEALTH, 40.0);
        mannequin.setHealth(40.0);
        double landY = topSolid(spawn.getWorld(),
                (int) Math.floor(PitManager.pitCenterX()),
                (int) Math.floor(PitManager.pitCenterZ()), 96) + 1.0;
        PitBot bot = new PitBot(mannequin, difficulty, false, 12.0,
                System.currentTimeMillis(), false, PitManager.pitCenterX(),
                PitManager.pitCenterZ(), landY, false, true, SUPREME_START_REP, true);
        mannequin.customName(Msg.of(bot.botName()));
        bots.put(mannequin.getUniqueId(), bot);
        return bot;
    }

    /** Removes every pit bot; called when the plugin turns off. */
    public void stopAll() {
        for (PitBot bot : new ArrayList<>(bots.values())) {
            bot.cleanupBlocks();
            if (bot.entity.isValid()) {
                bot.entity.remove();
            }
        }
        bots.clear();
        crewBots.clear();
    }

    private PitBot spawnBot(List<Player> players) {
        World world = players.isEmpty() ? mainWorld() : players.get(0).getWorld();
        if (world == null) {
            return null;
        }
        Player near = players.isEmpty() ? null : players.get(random.nextInt(players.size()));
        int streak = bestStreak(players);
        boolean outlier = random.nextDouble() < OUTLIER_CHANCE;
        boolean elite = random.nextDouble() < ELITE_CHANCE;
        Difficulty difficulty = pickDifficulty(streak, outlier);
        Gear gear = elite ? eliteGear() : rollGear(streak);
        long reputation;
        if (elite) {
            reputation = ELITE_REP_MIN + random.nextInt((int) (ELITE_REP_MAX - ELITE_REP_MIN + 1));
        } else {
            reputation = 25L + random.nextInt(75)
                    + plugin.settings().pointsFor(difficulty.id()) * 10L
                    + Math.max(0, streak) * 5L;
        }
        Location spawn = findEdgeSpawn(world);
        boolean entering = spawn != null;
        if (spawn == null && near != null) {
            spawn = findSpawn(near);
        }
        if (spawn == null) {
            spawn = findPitSpawn(world);
        }
        if (spawn == null) {
            return null;
        }
        Mannequin mannequin;
        try {
            mannequin = spawn.getWorld().spawn(spawn, Mannequin.class, m -> configure(m, gear));
        } catch (RuntimeException e) {
            return null;
        }
        if (mannequin == null) {
            return null;
        }
        BotSkins.apply(mannequin, unbeatable(difficulty));
        double landY = topSolid(spawn.getWorld(),
                (int) Math.floor(PitManager.pitCenterX()),
                (int) Math.floor(PitManager.pitCenterZ()), 96) + 1.0;
        PitBot bot = new PitBot(mannequin, difficulty, outlier, gear.weaponDamage(),
                System.currentTimeMillis(), entering, PitManager.pitCenterX(),
                PitManager.pitCenterZ(), landY, false, elite, reputation, false);
        mannequin.customName(Msg.of(bot.botName()));
        bots.put(mannequin.getUniqueId(), bot);
        return bot;
    }

    private static World mainWorld() {
        List<World> worlds = Bukkit.getWorlds();
        return worlds.isEmpty() ? null : worlds.get(0);
    }

    /** Finds a free spot on the top edge of the pit, next to the hole. */
    private Location findEdgeSpawn(World world) {
        if (cachedEdgeSpots == null || !world.equals(cachedEdgeWorld)) {
            cachedEdgeSpots = buildEdgeSpots(world);
            cachedEdgeWorld = world;
        }
        List<Location> free = new ArrayList<>();
        for (Location loc : cachedEdgeSpots) {
            if (!occupied(loc)) {
                free.add(loc);
            }
        }
        if (free.isEmpty()) {
            return null;
        }
        return free.get(random.nextInt(free.size())).clone();
    }

    private List<Location> buildEdgeSpots(World world) {
        int cx = (int) Math.floor(PitManager.pitCenterX());
        int cz = (int) Math.floor(PitManager.pitCenterZ());
        int floorY = topSolid(world, cx, cz, 96);
        List<Location> spots = new ArrayList<>();
        for (int x = cx - 9; x <= cx + 9; x++) {
            for (int z = cz - 9; z <= cz + 9; z++) {
                int top = topSolid(world, x, z, 96);
                if (top < floorY + 5) {
                    continue;
                }
                boolean edge = false;
                int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] step : around) {
                    if (topSolid(world, x + step[0], z + step[1], 96) <= floorY + 1) {
                        edge = true;
                        break;
                    }
                }
                if (!edge) {
                    continue;
                }
                Location loc = new Location(world, x + 0.5, top + 1.0, z + 0.5);
                if (!boxFree(world, loc.getX(), loc.getY(), loc.getZ())) {
                    continue;
                }
                double dx = PitManager.pitCenterX() - loc.getX();
                double dz = PitManager.pitCenterZ() - loc.getZ();
                loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
                spots.add(loc);
            }
        }
        return spots;
    }

    private boolean occupied(Location loc) {
        for (PitBot bot : bots.values()) {
            if (bot.entity != null && bot.entity.getLocation().distanceSquared(loc) < 2.25) {
                return true;
            }
        }
        return false;
    }

    /** Highest solid block in a column, or a low value when there is none. */
    private int topSolid(World world, int x, int z, int maxY) {
        int bottom = Math.max(55, world.getMinHeight());
        for (int y = Math.min(maxY, 100); y >= bottom; y--) {
            if (solid(world, x, y, z)) {
                return y;
            }
        }
        return bottom - 1;
    }

    private boolean solid(World world, int x, int y, int z) {
        if (y >= 55 && y <= 100 && x >= -56 && x <= -34 && z >= -11 && z <= 11) {
            if (blockCache == null || !world.equals(blockCache.world)) {
                blockCache = new BlockCache(world);
            }
            return blockCache.solid(x, y, z);
        }
        return world.getBlockAt(x, y, z).getType().isSolid();
    }

    /** Finds a free spot with ground inside the pit, a few blocks from a player. */
    private Location findSpawn(Player near) {
        World world = near.getWorld();
        for (int attempt = 0; attempt < 48; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = 2.5 + random.nextDouble() * 3.5;
            double x = near.getX() + Math.cos(angle) * distance;
            double z = near.getZ() + Math.sin(angle) * distance;
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            int startY = (int) Math.floor(near.getY());
            for (int by = startY + 2; by >= startY - 4; by--) {
                if (!world.getBlockAt(bx, by, bz).getType().isSolid()) {
                    continue;
                }
                Location loc = new Location(world, bx + 0.5, by + 1.0, bz + 0.5);
                if (plugin.pit().inPitZone(loc)
                        && boxFree(world, loc.getX(), loc.getY(), loc.getZ())) {
                    double dx = near.getX() - loc.getX();
                    double dz = near.getZ() - loc.getZ();
                    loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
                    return loc;
                }
                break;
            }
        }
        return null;
    }

    /** Finds a free spot inside the pit when no player is there to spawn near. */
    private Location findPitSpawn(World world) {
        if (cachedPitSpots == null || !world.equals(cachedPitWorld)) {
            cachedPitSpots = buildPitSpots(world);
            cachedPitWorld = world;
        }
        List<Location> free = new ArrayList<>();
        for (Location loc : cachedPitSpots) {
            if (!occupied(loc)) {
                free.add(loc);
            }
        }
        if (free.isEmpty()) {
            return null;
        }
        return free.get(random.nextInt(free.size())).clone();
    }

    private List<Location> buildPitSpots(World world) {
        int cx = (int) Math.floor(PitManager.pitCenterX());
        int cz = (int) Math.floor(PitManager.pitCenterZ());
        List<Location> spots = new ArrayList<>();
        for (int x = cx - 3; x <= cx + 3; x++) {
            for (int z = cz - 3; z <= cz + 3; z++) {
                int top = topSolid(world, x, z, 87);
                Location loc = new Location(world, x + 0.5, top + 1.0, z + 0.5);
                if (!plugin.pit().inPitZone(loc)
                        || !boxFree(world, loc.getX(), loc.getY(), loc.getZ())) {
                    continue;
                }
                double dx = PitManager.pitCenterX() - loc.getX();
                double dz = PitManager.pitCenterZ() - loc.getZ();
                loc.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
                spots.add(loc);
            }
        }
        return spots;
    }

    private void configure(Mannequin mannequin, Gear gear) {
        mannequin.setSilent(true);
        mannequin.setPersistent(true);
        mannequin.setRemoveWhenFarAway(false);
        mannequin.setCanPickupItems(false);
        mannequin.setGravity(false);
        mannequin.setImmovable(false);
        mannequin.setFireTicks(0);
        mannequin.setCustomNameVisible(true);
        mannequin.customName(Msg.of("&cPit Bot"));
        double maxHealth = Math.max(1.0, plugin.settings().botHealth());
        setBase(mannequin, Attribute.MAX_HEALTH, maxHealth);
        setBase(mannequin, Attribute.ARMOR, 0.0);
        setBase(mannequin, Attribute.ARMOR_TOUGHNESS, 0.0);
        setBase(mannequin, Attribute.KNOCKBACK_RESISTANCE, 0.0);
        setBase(mannequin, Attribute.ATTACK_DAMAGE, 1.0);
        setBase(mannequin, Attribute.ATTACK_SPEED, 4.0);
        setBase(mannequin, Attribute.MOVEMENT_SPEED, 0.1);
        setBase(mannequin, Attribute.STEP_HEIGHT, 0.6);
        setBase(mannequin, Attribute.FALL_DAMAGE_MULTIPLIER, 1.0);
        setBase(mannequin, Attribute.SAFE_FALL_DISTANCE, 3.0);
        setBase(mannequin, Attribute.ENTITY_INTERACTION_RANGE, REACH);
        setBase(mannequin, Attribute.BLOCK_INTERACTION_RANGE, 4.5);
        setBase(mannequin, Attribute.ATTACK_KNOCKBACK, 0.0);
        setBase(mannequin, Attribute.GRAVITY, 0.08);
        setBase(mannequin, Attribute.JUMP_STRENGTH, 0.42);
        mannequin.setHealth(maxHealth);
        mannequin.setAbsorptionAmount(0.0);
        EntityEquipment equipment = mannequin.getEquipment();
        if (equipment != null) {
            equipment.setHelmet(gear.helmet() == null ? null
                    : gear.maxed() ? maxedItem(gear.helmet(), 0, 4) : new ItemStack(gear.helmet()));
            equipment.setChestplate(gear.chestplate() == null ? null
                    : gear.maxed() ? maxedItem(gear.chestplate(), 1, 4) : new ItemStack(gear.chestplate()));
            equipment.setLeggings(gear.leggings() == null ? null
                    : gear.maxed() ? maxedItem(gear.leggings(), 2, 4) : new ItemStack(gear.leggings()));
            equipment.setBoots(gear.boots() == null ? null
                    : gear.maxed() ? maxedItem(gear.boots(), 3, 4) : new ItemStack(gear.boots()));
            equipment.setItemInOffHand(null);
            equipment.setItemInMainHand(gear.maxed()
                    ? maxedItem(gear.sword(), 4, 4) : new ItemStack(gear.sword()));
        }
        // Gear can change health attributes; keep the bot at full player health.
        mannequin.setHealth(maxHealth);
    }

    /** Gear for one bot, with null armor slots when that piece is not worn. */
    private record Gear(Material helmet, Material chestplate, Material leggings, Material boots,
                        Material sword, double weaponDamage, boolean maxed) {
    }

    /** Maxed-out netherite: protection, thorns, feather falling and the best sword enchants. */
    private static ItemStack maxedItem(Material material, int slot, int swordSlot) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        if (slot == swordSlot) {
            meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            meta.addEnchant(Enchantment.KNOCKBACK, 2, true);
            meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
            meta.addEnchant(Enchantment.SWEEPING_EDGE, 3, true);
            meta.addEnchant(Enchantment.LOOTING, 3, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
        } else {
            meta.addEnchant(Enchantment.PROTECTION, 4, true);
            meta.addEnchant(Enchantment.THORNS, 3, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            if (slot == 0) {
                meta.addEnchant(Enchantment.RESPIRATION, 3, true);
                meta.addEnchant(Enchantment.AQUA_AFFINITY, 1, true);
            } else if (slot == 3) {
                meta.addEnchant(Enchantment.FEATHER_FALLING, 4, true);
                meta.addEnchant(Enchantment.DEPTH_STRIDER, 3, true);
                meta.addEnchant(Enchantment.SOUL_SPEED, 3, true);
            }
        }
        stack.setItemMeta(meta);
        return stack;
    }

    private static String botName(Difficulty difficulty, boolean outlier, boolean elite, long reputation) {
        String base;
        if (outlier) {
            base = "&cPit Bot &8(&6Outlier: &r" + difficulty.displayName() + "&8)";
        } else {
            base = "&cPit Bot &8(&r" + difficulty.displayName() + "&8)";
        }
        if (elite) {
            base += " &6&lELITE";
        }
        return base + " &8[&e" + reputation + " rep&8]";
    }

    /** True for the strongest difficulty: combos, high ground and every item. */
    private static boolean unbeatable(Difficulty difficulty) {
        return "unbeatable".equalsIgnoreCase(difficulty.id()) || difficulty.prediction() >= 1.0;
    }

    private static void setBase(LivingEntity entity, Attribute attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    /** The supreme boss cannot be hurt by another bot. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSupremeHurt(EntityDamageByEntityEvent event) {
        PitBot victim = bots.get(event.getEntity().getUniqueId());
        if (victim == null || !victim.supreme) {
            return;
        }
        Entity damager = event.getDamager();
        if (damager instanceof Projectile shot && shot.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }
        PitBot attacker = bots.get(damager.getUniqueId());
        if (attacker != null && attacker != victim) {
            event.setCancelled(true);
        }
    }

    /** Knocks the bot back when a player hits it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBotHurt(EntityDamageByEntityEvent event) {
        PitBot bot = bots.get(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        Entity damager = event.getDamager();
        double dx;
        double dz;
        boolean sprinting = false;
        int knockbackLevel = 0;
        if (damager instanceof LivingEntity living) {
            dx = bot.entity.getX() - living.getX();
            dz = bot.entity.getZ() - living.getZ();
            if (living instanceof Player p) {
                sprinting = p.isSprinting();
                ItemStack weapon = p.getInventory().getItemInMainHand();
                knockbackLevel = weapon == null ? 0
                        : weapon.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.KNOCKBACK);
            }
        } else if (damager instanceof Projectile shot) {
            Vector velocity = shot.getVelocity();
            dx = velocity.getX();
            dz = velocity.getZ();
            if (shot.getShooter() instanceof Player shooter) {
                sprinting = shooter.isSprinting();
            }
        } else {
            return;
        }
        bot.knockback(dx, dz, sprinting, knockbackLevel);
    }

    /** A bot died: pay the killer and queue the next bot spawn. */
    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {
        PitBot bot = bots.remove(event.getEntity().getUniqueId());
        if (bot == null) {
            return;
        }
        bot.cleanupBlocks();
        event.getDrops().clear();
        event.setDroppedExp(0);
        if (bot.isCrew) {
            crewBots.remove(bot.entity.getUniqueId());
        }
        if (bot.supreme) {
            nextSupremeMillis = System.currentTimeMillis() + SUPREME_MIN_INTERVAL_MILLIS
                    + random.nextInt((int) SUPREME_RANDOM_INTERVAL_MILLIS);
        }
        // Another bot killed this bot: that bot heals and gains reputation.
        EntityDamageEvent lastCause = event.getEntity().getLastDamageCause();
        Entity damager = lastCause instanceof EntityDamageByEntityEvent hit
                ? hit.getDamager() : null;
        PitBot killerBot = damager == null ? null : bots.get(damager.getUniqueId());
        if (killerBot != null && killerBot != bot) {
            killerBot.healOnKill();
            killerBot.reputation += BOT_PLAYER_KILL_REP;
            killerBot.refreshName();
        }
        if (event.getEntity().getKiller() instanceof Player killer) {
            if (plugin.pit().inPit(killer.getUniqueId())) {
                if (bot.isCrew) {
                    plugin.pit().giveCrewKillReward(killer);
                } else {
                    plugin.pit().giveBotKillReward(killer);
                }
                // High-rep bots pay half of their reputation as an extra bonus.
                long botBonus = bot.reputation / 2;
                bot.reputation -= botBonus;
                if (botBonus > 0) {
                    killer.sendMessage(Msg.of("&8[&cPit&8] &7Bot reputation bonus: &e+"
                            + botBonus + " rep"));
                }
                long base = EconomyManager.BOT_KILL_BASE
                        * plugin.settings().pointsFor(bot.difficulty.id())
                        * (bot.isCrew ? 5 : 1) + botBonus;
                long gained = plugin.economy().recordBotKill(killer, base);
                plugin.pit().broadcastKillFeed(killer.getName(),
                        bot.isCrew ? "a Cleaning Crew bot"
                                : bot.supreme ? "the Supreme Pit Bot"
                                : bot.elite ? "an Elite Pit Bot"
                                : bot.outlier ? "an Outlier Pit Bot" : "a Pit Bot", gained);
            }
        }
        if (!bot.isCrew) {
            nextSpawnMillis = Math.max(nextSpawnMillis, System.currentTimeMillis() + SPAWN_DELAY_MILLIS);
        }
    }

    /** A pit bot killed a player: the bot gains reputation. */
    @EventHandler
    public void onPlayerDeathByBot(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        EntityDamageEvent cause = victim.getLastDamageCause();
        if (!(cause instanceof EntityDamageByEntityEvent hit)) {
            return;
        }
        PitBot bot = bots.get(hit.getDamager().getUniqueId());
        if (bot == null) {
            return;
        }
        int streak = plugin.economy().killStreak(victim.getUniqueId());
        long gained = BOT_PLAYER_KILL_REP + BOT_PLAYER_KILL_REP_PER_STREAK * Math.max(0, streak);
        bot.reputation += gained;
        bot.healOnKill();
        bot.refreshName();
    }

    private boolean boxFree(World world, double x, double y, double z) {
        double half = PLAYER_HALF_WIDTH - 0.001;
        int x0 = (int) Math.floor(x - half);
        int x1 = (int) Math.floor(x + half);
        int y0 = (int) Math.floor(y);
        int y1 = (int) Math.floor(y + PLAYER_HEIGHT - 0.001);
        int z0 = (int) Math.floor(z - half);
        int z1 = (int) Math.floor(z + half);
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    if (solid(world, bx, by, bz)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private double groundBelow(World world, double x, double y, double z) {
        double half = PLAYER_HALF_WIDTH - 0.001;
        int x0 = (int) Math.floor(x - half);
        int x1 = (int) Math.floor(x + half);
        int z0 = (int) Math.floor(z - half);
        int z1 = (int) Math.floor(z + half);
        int start = (int) Math.floor(y + 0.001);
        for (int by = start; by >= start - 4; by--) {
            for (int bx = x0; bx <= x1; bx++) {
                for (int bz = z0; bz <= z1; bz++) {
                    if (solid(world, bx, by, bz)) {
                        return by + 1.0;
                    }
                }
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** Cached solid blocks around the pit so physics checks do not read the world every tick. */
    private static final class BlockCache {
        final World world;
        private final boolean[] solid = new boolean[23 * 23 * 46];

        BlockCache(World world) {
            this.world = world;
            for (int x = -56; x <= -34; x++) {
                for (int z = -11; z <= 11; z++) {
                    for (int y = 55; y <= 100; y++) {
                        solid[index(x, y, z)] = world.getBlockAt(x, y, z).getType().isSolid();
                    }
                }
            }
        }

        boolean solid(int x, int y, int z) {
            return solid[index(x, y, z)];
        }

        private static int index(int x, int y, int z) {
            return ((x + 56) * 23 + (z + 11)) * 46 + (y - 55);
        }
    }

    private static float wrapDegrees(float degrees) {
        float value = degrees % 360.0f;
        if (value >= 180.0f) {
            value -= 360.0f;
        }
        if (value < -180.0f) {
            value += 360.0f;
        }
        return value;
    }

    /** One pit bot: a zombie without vanilla AI, moved by this class. */
    private final class PitBot {
        final Mannequin entity;
        final Difficulty difficulty;
        final boolean outlier;
        final boolean isCrew;
        final boolean elite;
        final boolean supreme;
        long reputation;
        final double weaponDamage;
        final long spawnMillis;
        private boolean entering;
        private final double enterX;
        private final double enterZ;
        private final double enterLandY;
        private int enterTicks;
        private int ageTicks;
        private boolean mattName;
        private int reactionTimer;
        private int attackCooldown;
        private int strafeTimer;
        private int jumpCooldown;
        private double strafeSide = 1;
        private double strafeAmount;
        private float aimYaw;
        private float aimPitch;
        private double velX;
        private double velY;
        private double velZ;
        private long lastPhysicsNanos;
        private boolean onGround = true;
        private double fallDistance;
        private int blocksLeft;
        private int pillarCooldown;
        /** Pause after the player blocks with a shield. */
        private int shieldWait;
        private int wanderTimer;
        private double wanderX;
        private double wanderZ;
        private final Map<Block, Material> placedBlocks = new HashMap<>();

        PitBot(Mannequin entity, Difficulty difficulty, boolean outlier, double weaponDamage,
                long spawnMillis, boolean entering, double enterX, double enterZ,
                double enterLandY, boolean isCrew, boolean elite, long reputation,
                boolean supreme) {
            this.entity = entity;
            this.difficulty = difficulty;
            this.outlier = outlier;
            this.isCrew = isCrew;
            this.elite = elite;
            this.supreme = supreme;
            this.reputation = reputation;
            this.weaponDamage = weaponDamage;
            this.spawnMillis = spawnMillis;
            this.entering = entering;
            this.enterX = enterX;
            this.enterZ = enterZ;
            this.enterLandY = enterLandY;
            this.aimYaw = entity.getLocation().getYaw();
            this.aimPitch = 0.0f;
            if (entering) {
                double dx = enterX - entity.getX();
                double dz = enterZ - entity.getZ();
                double len = Math.hypot(dx, dz);
                if (len > 1.0E-4) {
                    velX = dx / len * 0.32;
                    velZ = dz / len * 0.32;
                }
                velY = 0.42;
                onGround = false;
            }
        }

        void cleanupBlocks() {
            for (Map.Entry<Block, Material> entry : placedBlocks.entrySet()) {
                if (entry.getKey().getType() == Material.COBBLESTONE) {
                    entry.getKey().setType(entry.getValue(), false);
                }
            }
            placedBlocks.clear();
        }

        void tick(List<Player> players, List<PitBot> active) {
            if (!entity.isValid() || entity.isDead()) {
                return;
            }
            World world = entity.getWorld();
            if (entity.getLocation().getY() < world.getMinHeight() - 8) {
                cleanupBlocks();
                entity.remove();
                return;
            }
            ageTicks++;
            updateNameFlicker();
            if (attackCooldown > 0) {
                attackCooldown--;
            }
            if (jumpCooldown > 0) {
                jumpCooldown--;
            }
            if (shieldWait > 0) {
                shieldWait--;
            }
            if (entering) {
                tickEntering();
                return;
            }
            LivingEntity target = chooseTarget(players, active);
            if (target == null) {
                roam();
                return;
            }
            double dx = target.getX() - entity.getX();
            double dz = target.getZ() - entity.getZ();
            double distance = Math.hypot(dx, dz);
            updateAim(target);
            boolean guarded = target instanceof Player p && (p.isBlocking() || shieldWait > 0);
            // The cleaning crew backs off and waits while the player is in the air.
            boolean patient = isCrew && target instanceof Player p && !p.isOnGround();
            if (distance <= 40.0) {
                move(dx, dz, distance, guarded || patient);
            } else {
                roam();
            }
            if (!guarded && !patient && distance <= REACH + 0.5) {
                attack(target);
            }
        }

        /** Healing after a kill: the bot goes back to full health. */
        void healOnKill() {
            if (entity.isValid() && !entity.isDead()) {
                entity.setHealth(entity.getMaxHealth());
            }
        }

        /** Unbeatable bots flicker their name to "matt" a few times at the start. */
        private void updateNameFlicker() {
            if (isCrew || supreme || !unbeatable(difficulty)) {
                return;
            }
            boolean matt = ageTicks >= 10 && ageTicks < 62 && ((ageTicks - 10) % 20) < 6;
            if (matt != mattName) {
                mattName = matt;
                entity.customName(Msg.of(matt ? "&cmatt" : botName()));
            }
        }

        private String botName() {
            if (isCrew) {
                return "&cCleaning Crew &8[&e" + reputation + " rep&8]";
            }
            if (supreme) {
                return "&4&lSUPREME &cPit Bot &8[&e" + reputation + " rep&8]";
            }
            return PitBots.botName(difficulty, outlier, elite, reputation);
        }

        /** Updates the name so it shows the current reputation. */
        private void refreshName() {
            if (entity.isValid() && !mattName) {
                entity.customName(Msg.of(botName()));
            }
        }

        /** Walks to the edge and jumps down into the pit. */
        private void tickEntering() {
            Location loc = entity.getLocation();
            double dx = enterX - loc.getX();
            double dz = enterZ - loc.getZ();
            double len = Math.hypot(dx, dz);
            if (len > 0.05) {
                velX = dx / len * 0.30;
                velZ = dz / len * 0.30;
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                entity.setRotation(yaw, 0.0f);
            }
            if (onGround) {
                if (loc.getY() <= enterLandY + 0.5) {
                    entering = false;
                    velX = 0;
                    velZ = 0;
                    return;
                }
                velY = 0.42;
                onGround = false;
            }
            physics();
            enterTicks++;
            if (enterTicks > 120) {
                entering = false;
                entity.teleport(new Location(entity.getWorld(),
                        enterX + 0.5, enterLandY, enterZ + 0.5, entity.getYaw(), 0.0f));
                velX = 0;
                velZ = 0;
                onGround = true;
            }
        }

        /** Finds the nearest player or bot. */
        private LivingEntity chooseTarget(List<Player> players, List<PitBot> active) {
            LivingEntity best = null;
            double bestScore = Double.MAX_VALUE;
            Location loc = entity.getLocation();
            World world = entity.getWorld();
            for (Player player : players) {
                if (!player.isOnline() || player.isDead()
                        || !player.getWorld().equals(world)) {
                    continue;
                }
                double score = player.getLocation().distanceSquared(loc);
                if (score < bestScore) {
                    bestScore = score;
                    best = player;
                }
            }
            for (PitBot other : active) {
                if (other == this || other.isCrew || other.entity == null
                        || !other.entity.isValid() || other.entity.isDead()
                        || !other.entity.getWorld().equals(world)) {
                    continue;
                }
                double score = other.entity.getLocation().distanceSquared(loc);
                if (score < bestScore) {
                    bestScore = score;
                    best = other.entity;
                }
            }
            return best;
        }

        private void updateAim(LivingEntity player) {
            if (--reactionTimer <= 0) {
                reactionTimer = Math.max(1, difficulty.reactionTicks());
                double lead = 1.0 + 4.0 * difficulty.prediction();
                Vector target = player.getEyeLocation().toVector()
                        .add(player.getVelocity().clone().multiply(lead));
                Vector from = entity.getLocation().toVector()
                        .add(new Vector(0, PLAYER_EYE_HEIGHT, 0));
                Vector delta = target.subtract(from);
                double flat = Math.sqrt(delta.getX() * delta.getX() + delta.getZ() * delta.getZ());
                float yaw = (float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ()));
                float pitch = (float) Math.toDegrees(-Math.atan2(delta.getY(), flat));
                double error = (random.nextDouble() - 0.5) * 2.0 * difficulty.aimErrorDegrees();
                aimYaw = (float) (yaw + error);
                aimPitch = (float) Math.max(-90.0, Math.min(90.0, pitch + error * 0.5));
            }
            float smooth = difficulty.reactionTicks() <= 3 ? 0.85f : 0.5f;
            float maxTurn = 12.0f + 10.0f * (float) difficulty.prediction();
            float yawStep = Math.max(-maxTurn, Math.min(maxTurn,
                    wrapDegrees(aimYaw - entity.getYaw()) * smooth));
            float pitchStep = Math.max(-maxTurn, Math.min(maxTurn,
                    (aimPitch - entity.getPitch()) * smooth));
            entity.setRotation(entity.getYaw() + yawStep,
                    Math.max(-90.0f, Math.min(90.0f, entity.getPitch() + pitchStep)));
        }

        private void move(double dx, double dz, double distance, boolean backOff) {
            Vector direction = new Vector(dx, 0, dz);
            if (direction.lengthSquared() < 1.0E-4) {
                return;
            }
            direction.normalize();
            Vector right = new Vector(-direction.getZ(), 0, direction.getX());
            if (--strafeTimer <= 0) {
                strafeTimer = 15 + random.nextInt(20);
                strafeSide = random.nextBoolean() ? 1 : -1;
            }
            double strafeTarget = strafeSide * Math.max(0.4, difficulty.strafe()) * 0.8;
            strafeAmount += Math.max(-0.12, Math.min(0.12, strafeTarget - strafeAmount));
            if (Math.abs(strafeAmount) > 0.05
                    && dropAhead(right.clone().multiply(strafeSide))) {
                strafeSide = -strafeSide;
                strafeAmount = 0;
            }
            double desired = backOff ? 5.0 : 2.4;
            double forward;
            if (backOff) {
                // Wait out the shield: step back, never walk in.
                forward = distance < desired - 0.4
                        ? -Math.min(0.8, (desired - distance) * 0.9 + 0.2) : 0.0;
            } else if (distance > desired + 0.35) {
                forward = Math.min(1.0, (distance - desired) * 0.8 + 0.25);
            } else if (distance < desired - 0.4) {
                forward = -Math.min(0.8, (desired - distance) * 0.9 + 0.2);
            } else {
                forward = 0.0;
            }
            if (forward > 0.3 && dropAhead(direction)) {
                forward = 0.0;
            }
            Vector move = direction.clone().multiply(forward)
                    .add(right.clone().multiply(strafeAmount));
            if (move.lengthSquared() > 1.0) {
                move.normalize();
            }
            boolean sprinting = Math.abs(forward) > 0.6;
            double speed = sprinting ? SPEED_SPRINT : SPEED_WALK;
            if (!backOff && onGround && jumpCooldown == 0) {
                boolean close = distance < 3.5;
                double chance = difficulty.jumpChance() / 20.0;
                if (close && random.nextDouble() < chance) {
                    velY = 0.42;
                    onGround = false;
                    jumpCooldown = 14;
                }
            }
            accelerate(move.getX() * speed, move.getZ() * speed);
            physics();
        }

        private void accelerate(double targetVx, double targetVz) {
            double accel = onGround ? 0.07 : 0.025;
            double ax = targetVx - velX;
            double az = targetVz - velZ;
            double gap = Math.sqrt(ax * ax + az * az);
            if (gap <= accel) {
                velX = targetVx;
                velZ = targetVz;
            } else {
                velX += ax / gap * accel;
                velZ += az / gap * accel;
            }
        }

        /** Walks around the pit when there is no target to fight. */
        private void roam() {
            World world = entity.getWorld();
            Location loc = entity.getLocation();
            double dx = wanderX - loc.getX();
            double dz = wanderZ - loc.getZ();
            double distance = Math.hypot(dx, dz);
            if (wanderTimer > 0) {
                wanderTimer--;
            }
            if (wanderTimer <= 0 || distance < 0.4) {
                wanderTimer = 40 + random.nextInt(60);
                double cx = PitManager.pitCenterX();
                double cz = PitManager.pitCenterZ();
                double nx = cx + (random.nextDouble() * 2.0 - 1.0) * 3.5;
                double nz = cz + (random.nextDouble() * 2.0 - 1.0) * 3.5;
                if (groundBelow(world, nx, loc.getY(), nz) == Double.NEGATIVE_INFINITY) {
                    nx = cx;
                    nz = cz;
                }
                wanderX = nx;
                wanderZ = nz;
                dx = wanderX - loc.getX();
                dz = wanderZ - loc.getZ();
                distance = Math.hypot(dx, dz);
            }
            if (distance < 0.3) {
                accelerate(0, 0);
                physics();
                return;
            }
            Vector direction = new Vector(dx, 0, dz).normalize();
            if (dropAhead(direction)) {
                wanderTimer = 0;
                accelerate(0, 0);
                physics();
                return;
            }
            double speed = SPEED_WALK;
            accelerate(direction.getX() * speed * 0.85, direction.getZ() * speed * 0.85);
            if (onGround && jumpCooldown == 0 && random.nextDouble() < 0.03) {
                velY = 0.42;
                onGround = false;
                jumpCooldown = 14;
            }
            physics();
        }

        private boolean dropAhead(Vector direction) {
            Location base = entity.getLocation();
            double x = base.getX() + direction.getX() * 0.8;
            double z = base.getZ() + direction.getZ() * 0.8;
            return groundBelow(entity.getWorld(), x, base.getY(), z) == Double.NEGATIVE_INFINITY;
        }

        private void physics() {
            Location loc = entity.getLocation();
            World world = entity.getWorld();
            double x = loc.getX();
            double y = loc.getY();
            double z = loc.getZ();
            int steps = physicsSteps();
            for (int step = 0; step < steps; step++) {
                double nextX = x + velX;
                if (boxFree(world, nextX, y, z)) {
                    x = nextX;
                } else {
                    velX = 0;
                }
                double nextZ = z + velZ;
                if (boxFree(world, x, y, nextZ)) {
                    z = nextZ;
                } else {
                    velZ = 0;
                }
                if (!onGround) {
                    if (velY <= 0) {
                        double floor = groundBelow(world, x, y, z);
                        if (y + velY <= floor) {
                            y = floor;
                            velY = 0;
                            fallDistance = 0;
                            onGround = true;
                        } else {
                            y += velY;
                            onGround = false;
                            fallDistance += -velY;
                        }
                    } else {
                        double nextY = y + velY;
                        if (boxFree(world, x, nextY, z)) {
                            y = nextY;
                        } else {
                            velY = 0;
                        }
                        onGround = false;
                    }
                    if (!onGround) {
                        velY = (velY - 0.08) * 0.98;
                    }
                }
            }
            if (x != loc.getX() || y != loc.getY() || z != loc.getZ()) {
                entity.teleport(new Location(world, x, y, z, loc.getYaw(), loc.getPitch()));
            }
        }

        /** Runs extra physics steps after a slow server tick so falls keep real-time speed. */
        private int physicsSteps() {
            long now = System.nanoTime();
            int steps = 1;
            if (lastPhysicsNanos != 0) {
                long elapsed = now - lastPhysicsNanos;
                steps = (int) Math.max(1, Math.min(4, Math.round(elapsed / 50_000_000.0)));
            }
            lastPhysicsNanos = now;
            return steps;
        }

        private void attack(LivingEntity target) {
            if (attackCooldown > 0 || !withinReach(target)) {
                return;
            }
            boolean blocking = target instanceof Player p && p.isBlocking();
            if (blocking || shieldWait > 0) {
                // A raised shield blocks the hit: back off instead of chasing.
                shieldWait = 40;
                return;
            }
            if (!entity.hasLineOfSight(target)) {
                return;
            }
            entity.swingMainHand();
            boolean best = unbeatable(difficulty);
            double missChance = best ? 0.0
                    : Math.min(0.65, Math.max(0.0, difficulty.aimErrorDegrees() / 24.0));
            if (random.nextDouble() >= missChance) {
                // Player melee damage: sword damage, Strength, and a 1.5x
                // critical hit while falling. Unbeatable bots always crit,
                // the same as the unbeatable duel bot.
                boolean critical = best || (!onGround && velY < -0.05);
                double damage = weaponDamage;
                PotionEffect strength = entity.getPotionEffect(PotionEffectType.STRENGTH);
                if (strength != null) {
                    damage += 3.0 * (strength.getAmplifier() + 1);
                }
                if (critical) {
                    damage *= CRIT_MULTIPLIER;
                }
                target.damage(damage, entity);
                if (critical) {
                    target.getWorld().playSound(target.getLocation(),
                            Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.9f, 0.9f + random.nextFloat() * 0.2f);
                }
                if (best) {
                    pullIntoCombo(target);
                }
            }
            attackCooldown = best ? SWORD_COOLDOWN_TICKS
                    : Math.max(SWORD_COOLDOWN_TICKS, difficulty.attackCooldownTicks()) + random.nextInt(4);
        }

        /** Unbeatable combo hold: pull the target back in range after each hit. */
        private void pullIntoCombo(LivingEntity target) {
            Vector toward = entity.getLocation().toVector()
                    .subtract(target.getLocation().toVector()).setY(0);
            if (toward.lengthSquared() > 1.0E-4) {
                toward.normalize().multiply(0.35);
                Vector current = target.getVelocity();
                target.setVelocity(new Vector(current.getX() / 2.0 + toward.getX(),
                        Math.max(0.0, Math.min(current.getY(), 0.15)),
                        current.getZ() / 2.0 + toward.getZ()));
            }
        }

        private boolean withinReach(LivingEntity target) {
            Location eye = entity.getLocation().add(0, PLAYER_EYE_HEIGHT, 0);
            Location feet = target.getLocation();
            double dx = Math.max(0.0, Math.abs(eye.getX() - feet.getX()) - PLAYER_HALF_WIDTH);
            double dz = Math.max(0.0, Math.abs(eye.getZ() - feet.getZ()) - PLAYER_HALF_WIDTH);
            double dy;
            if (eye.getY() < feet.getY()) {
                dy = feet.getY() - eye.getY();
            } else if (eye.getY() > feet.getY() + PLAYER_HEIGHT) {
                dy = eye.getY() - (feet.getY() + PLAYER_HEIGHT);
            } else {
                dy = 0.0;
            }
            return dx * dx + dy * dy + dz * dz <= REACH * REACH;
        }

        void knockback(double dx, double dz, boolean sprinting, int knockbackLevel) {
            double length = Math.hypot(dx, dz);
            if (length < 1.0E-4) {
                dx = 0;
                dz = 1;
                length = 1;
            }
            dx /= length;
            dz /= length;
            double strength = KNOCKBACK + (sprinting ? KNOCKBACK : 0.0) + 0.5 * knockbackLevel;
            if (unbeatable(difficulty)) {
                // Unbeatable bots keep their high ground: very little knockback.
                strength *= 0.2;
            }
            double oldVelY = velY;
            velX = velX / 2.0 + dx * strength;
            velZ = velZ / 2.0 + dz * strength;
            if (onGround) {
                velY = Math.min(0.4, oldVelY / 2.0 + strength);
                onGround = false;
            }
        }
    }
}
