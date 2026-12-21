package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundGroup;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * One bot, one player, one arena.
 *
 * The bot is a zombie with its vanilla AI turned off: this class decides where
 * it moves, what it looks at and when it hits. Damage towards the player is
 * calculated here, damage towards the bot runs through the normal game rules,
 * so the player's own weapon and armour work as usual.
 */
public final class Duel {

    public enum Outcome {
        PLAYER_WON, BOT_WON, ABORTED
    }

    /** Real vanilla player values. Every difficulty uses these same numbers. */
    private static final double SPEED_SPRINT = 0.28;
    private static final double SPEED_WALK = 0.216;
    private static final double REACH = 3.0;
    private static final double BLOCK_REACH = 4.5;
    private static final double KNOCKBACK = 0.4;
    private static final double PLAYER_EYE_HEIGHT = 1.62;
    private static final double PLAYER_HALF_WIDTH = 0.3;
    private static final double PLAYER_HEIGHT = 1.8;
    private static final int ACTION_BAR_INTERVAL = 10;

    private final ObotPlugin plugin;
    private final Player player;
    private final Kit kit;
    private final Difficulty difficulty;
    private final String arenaId;
    private final boolean summoned;
    private final Location returnLocation;
    private final Random random = new Random();

    private World world;
    private String worldName;
    private Mannequin bot;
    private UUID botId;

    private int ticks;
    private int attackCooldown;
    private int reactionTimer;
    private int wtapTicks;
    private int jumpCooldown;
    private int strafeTimer;
    private int idleTicks;
    private int stuckTicks;
    private int healCooldown;
    private int useTicks;
    private int useKind;
    private int crystalCooldown;
    private float aimYaw;
    private float aimPitch;
    private double strafeSide = 1;
    private double strafeAmount;
    private boolean sprinting;
    private boolean finished;
    private Vector lastPosition;
    private double velX;
    private double velY;
    private double velZ;
    private long lastPhysicsNanos;
    private boolean onGround;
    private double fallDistance;
    private ItemStack[] savedStorage;
    private ItemStack[] savedArmor;
    private ItemStack savedOffhand;
    private GameMode savedGameMode;
    private boolean applyingHit;

    private int totems;
    private int potions;
    private int apples;
    private int windCharges;
    private int windCooldown;
    private int bowDrawTicks;
    private int bowDrawGoal;
    /** Arrows left for the bow; taken only from the kit, never refilled. */
    private int arrows;
    /** Short pause after the player blocks with a shield, so the bot stops chasing. */
    private int shieldWait;
    private boolean drawingBow;
    private boolean bowShown;
    private boolean shieldRaised;
    private final List<Arrow> guidedArrows = new ArrayList<>();
    private int blocksLeft;
    private int pillarCooldown;
    private int bridgeCooldown;
    private int crystalsLeft;
    private int obsidianLeft;
    private int glowstoneLeft;
    private int anchorsLeft;
    private int tntCartsLeft;
    private int railsLeft;
    /** Unbeatable-only arsenal: the bot can use every item type. */
    private int pearls;
    private int lavaBuckets;
    private int cobwebs;
    private int rodUses;
    private int slownessPotions;
    private int strengthPotions;
    private int speedPotions;
    private int pearlCooldown;
    private int rodCooldown;
    private int trapCooldown;
    private int buffCooldown;
    /** Ticks left in a combo hold: the bot stays close and keeps swinging. */
    private int comboTicks;
    /** Cooldown between two item uses, so bots ration their items. */
    private int itemRation;
    /** True when the kit itself gives a bow or crossbow. */
    private boolean kitBow;
    private int cartCooldown;
    private ExplosiveMinecart fuseCart;
    private Location cartSpot;
    private int cartTicks;
    private int cartGrace;
    private boolean useAnchorNext = true;
    private Location fuseSpot;
    private Block fuseBlock;
    private int fuseTicks;
    private int fuseGrace;
    private int fuseCharges;
    private int fuseTotal;
    private boolean fuseAnchor;
    private EnderCrystal fuseCrystal;
    private int retreatTicks;
    private int arrowDodgeTicks;
    private int arrowDodgeCooldown;
    private int shieldDisabledTicks;
    private double arrowDodgeSide;
    private Block mineTarget;
    private int mineProgress;
    private boolean pickaxeShown;
    private boolean axeShown;
    private ItemStack botMainHand;
    /** Axe taken from the kit, used to disable the player's shield. */
    private ItemStack botAxe;
    private final Map<Block, Material> placedBlocks = new HashMap<>();
    private final Map<Block, Material> minedBlocks = new HashMap<>();
    /** Items that were already in the arena; the cleanup keeps them. */
    private final Set<UUID> originalItems = new HashSet<>();
    private Scoreboard scoreboard;
    private Objective objective;
    private final Map<Integer, String> scoreLines = new HashMap<>();

    private int samples;
    private int leftSamples;
    private int rightSamples;
    private int jumpSamples;
    private int sprintSamples;
    private int playerHits;
    private int botHits;
    private int totalHits;
    private int meleeHits;
    private int bowHits;
    private int critHits;
    private int lastHitTick;
    private int hitIntervalSum;
    private double distanceSum;

    Duel(ObotPlugin plugin, Player player, Kit kit, Difficulty difficulty, String arenaId) {
        this(plugin, player, kit, difficulty, arenaId, false);
    }

    /** A summoned duel runs in the player's own world; no arena world is loaded. */
    Duel(ObotPlugin plugin, Player player, Kit kit, Difficulty difficulty, String arenaId,
            boolean summoned) {
        this.plugin = plugin;
        this.player = player;
        this.kit = kit;
        this.difficulty = difficulty;
        this.arenaId = arenaId;
        this.summoned = summoned;
        this.returnLocation = player.getLocation().clone();
        this.totems = kit.totems();
        this.potions = kit.healPotions();
        this.apples = kit.goldenApples();
        this.windCharges = kit.windCharges();
        this.blocksLeft = kit.blocks() ? kit.blockCount() : 0;
        this.crystalsLeft = kit.crystals() ? 16 : 0;
        this.obsidianLeft = kit.obsidian();
        this.glowstoneLeft = kit.glowstone();
        this.anchorsLeft = kit.anchors();
        this.tntCartsLeft = kit.tntCarts();
        this.railsLeft = kit.rails();
        // Bow, arrows and extra items come only from the kit inventory, never from nothing.
        ItemStack main = kit.mainHand();
        ItemStack off = kit.offHand();
        if ((main != null && (main.getType() == Material.BOW || main.getType() == Material.CROSSBOW))
                || (off != null && (off.getType() == Material.BOW || off.getType() == Material.CROSSBOW))) {
            this.kitBow = true;
        }
        for (ItemStack stack : kit.items()) {
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            Material type = stack.getType();
            int amount = stack.getAmount();
            switch (type) {
                case BOW, CROSSBOW -> kitBow = true;
                // Ration arrows: at most one stack from the kit.
                case ARROW, SPECTRAL_ARROW -> arrows = Math.min(64, arrows + amount);
                default -> { }
            }
            if (!unbeatable()) {
                continue;
            }
            switch (type) {
                // Ration caps: only a few uses per duel from the kit count.
                case ENDER_PEARL -> pearls = Math.min(2, amount);
                case LAVA_BUCKET -> lavaBuckets = Math.min(1, amount);
                case COBWEB -> cobwebs = Math.min(2, amount);
                case FISHING_ROD -> rodUses = Math.min(4, amount);
                case SPLASH_POTION, LINGERING_POTION -> slownessPotions = Math.min(2, amount);
                case POTION -> {
                    if (stack.getItemMeta() instanceof PotionMeta meta) {
                        PotionType base = meta.getBasePotionType();
                        if (base == PotionType.STRENGTH || base == PotionType.STRONG_STRENGTH
                                || base == PotionType.LONG_STRENGTH) {
                            strengthPotions = 1;
                        } else if (base == PotionType.SWIFTNESS || base == PotionType.STRONG_SWIFTNESS
                                || base == PotionType.LONG_SWIFTNESS) {
                            speedPotions = 1;
                        }
                    }
                }
                default -> { }
            }
        }
        // A ranged kit gives 64 arrows to the player, so the bot gets the same.
        if (kit.ranged()) {
            arrows = Math.max(arrows, 64);
        }
        // Shield breaker: the bot takes the best axe from its own kit.
        ItemStack bestAxe = null;
        if (main != null && isAxeItem(main.getType())) {
            bestAxe = main.clone();
        }
        for (ItemStack stack : kit.items()) {
            if (stack == null || !isAxeItem(stack.getType())) {
                continue;
            }
            if (bestAxe == null || Kit.weaponDamageOf(stack) > Kit.weaponDamageOf(bestAxe)) {
                bestAxe = stack.clone();
            }
        }
        this.botAxe = bestAxe;
    }

    public boolean start() {
        Location spawn;
        Location storedBotSpawn = null;
        if (summoned) {
            this.world = player.getWorld();
            this.worldName = null;
            spawn = player.getLocation().clone();
            this.world.getChunkAt(spawn).load();
        } else {
            World arenaWorld;
            try {
                arenaWorld = plugin.arenas().loadForDuel(arenaId);
            } catch (Exception e) {
                player.sendMessage(Msg.of("&8[&cObot&8] &cArena '&f" + arenaId + "&c' did not load: " + e.getMessage()));
                return false;
            }
            this.world = arenaWorld;
            this.worldName = arenaWorld.getName();

            spawn = plugin.arenas().spawn(arenaId, arenaWorld).clone();
            spawn.setX(spawn.getBlockX() + 0.5);
            spawn.setZ(spawn.getBlockZ() + 0.5);
            arenaWorld.getChunkAt(spawn).load();
            storedBotSpawn = plugin.arenas().botSpawn(arenaId, arenaWorld);
            // Hostile mobs that were already in the arena must not join the duel.
            for (Monster mob : arenaWorld.getEntitiesByClass(Monster.class)) {
                mob.remove();
            }
            player.teleport(spawn);
            player.setFallDistance(0.0f);
        }
        Vector facing = spawn.getDirection().setY(0);
        if (facing.lengthSquared() < 0.01) {
            facing = new Vector(0, 0, 1);
        }
        facing.normalize();

        Location botSpawn;
        if (storedBotSpawn != null) {
            botSpawn = storedBotSpawn.clone();
            world.getChunkAt(botSpawn).load();
        } else {
            botSpawn = findBotSpawn(world, spawn, facing);
        }
        botSpawn.setPitch(0.0f);
        Vector toPlayer = spawn.clone().toVector().subtract(botSpawn.toVector()).setY(0);
        if (toPlayer.lengthSquared() > 1.0E-4) {
            botSpawn.setYaw((float) Math.toDegrees(Math.atan2(-toPlayer.getX(), toPlayer.getZ())));
        } else {
            botSpawn.setYaw((float) (Math.toDegrees(Math.atan2(-facing.getX(), facing.getZ())) + 180.0f));
        }

        this.bot = world.spawn(botSpawn, Mannequin.class, this::configure);
        if (bot == null) {
            player.sendMessage(Msg.of(summoned
                    ? "&8[&cObot&8] &cThe bot could not spawn here."
                    : "&8[&cObot&8] &cThe bot could not spawn in this arena."));
            if (!summoned && player.isOnline() && !player.isDead()) {
                player.teleport(safeReturn());
            }
            if (worldName != null) {
                plugin.arenas().releaseDuel(worldName);
            }
            return false;
        }
        try {
            BotSkins.apply(bot, unbeatable());
            this.botId = bot.getUniqueId();
            this.botMainHand = bot.getEquipment() == null ? null
                    : bot.getEquipment().getItemInMainHand().clone();
            this.aimYaw = botSpawn.getYaw();
            this.aimPitch = 0.0f;
            this.onGround = true;
            if (!summoned) {
                giveKitToPlayer();
                for (Item item : world.getEntitiesByClass(Item.class)) {
                    originalItems.add(item.getUniqueId());
                }
            }
            createScoreboard();
        } catch (RuntimeException e) {
            // Never leave a half-started duel or a stray bot behind.
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Duel did not start", e);
            if (bot != null) {
                bot.remove();
            }
            restorePlayer();
            if (!summoned && player.isOnline() && !player.isDead()) {
                player.teleport(safeReturn());
            }
            if (worldName != null) {
                plugin.arenas().releaseDuel(worldName);
            }
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe duel could not start: " + e.getMessage()));
            return false;
        }

        if (summoned) {
            player.sendMessage(Msg.of("&8[&cObot&8] &7You summoned the &f" + difficulty.displayName()
                    + " &7bot with the &f" + kit.displayName() + " &7kit."));
        } else {
            player.sendMessage(Msg.of("&8[&cObot&8] &7You fight the &f" + difficulty.displayName()
                    + " &7bot with the &f" + kit.displayName() + " &7kit in &f" + arenaId + "&7."));
        }
        player.sendMessage(Msg.of("&8[&cObot&8] &7Say &f/obot stop &7to end the duel."));
        return true;
    }

    /**
     * Four blocks in front of the player is the normal bot spot. If that spot
     * has no ground under it (the edge of a map, for example), try closer
     * spots and other directions so the bot does not drop into the void.
     */
    private static Location findBotSpawn(World w, Location spawn, Vector facing) {
        // Prefer the far side of the arena when the path is open, so the bot
        // starts across from the player. If that fails, try close spots.
        Location far = findBotSpawn(w, spawn, facing,
                new double[]{24.0, 20.0, 16.0, 12.0, 8.0, 6.0, 4.0}, true);
        if (far != null) {
            return far;
        }
        Location near = findBotSpawn(w, spawn, facing,
                new double[]{4.0, 3.0, 2.0, 1.5}, false);
        return near != null ? near : spawn.clone();
    }

    private static Location findBotSpawn(World w, Location spawn, Vector facing,
            double[] distances, boolean needClearPath) {
        double[] turns = {0.0, 0.4, -0.4, 0.8, -0.8, 1.2, -1.2, 1.6, -1.6, 2.4, -2.4, 3.14159265};
        for (double distance : distances) {
            for (double turn : turns) {
                double cos = Math.cos(turn);
                double sin = Math.sin(turn);
                double dx = facing.getX() * cos - facing.getZ() * sin;
                double dz = facing.getX() * sin + facing.getZ() * cos;
                double x = spawn.getX() + dx * distance;
                double z = spawn.getZ() + dz * distance;
                Location probe = new Location(w, x, spawn.getY(), z);
                w.getChunkAt(probe).load();
                double floor = groundBelow(w, x, spawn.getY() + 0.5, z);
                if (floor == Double.NEGATIVE_INFINITY) {
                    continue;
                }
                // Stay near the player's level; do not pick a spot far above or below.
                if (Math.abs(floor - spawn.getY()) > 3.0) {
                    continue;
                }
                if (!boxFree(w, x, floor, z)) {
                    continue;
                }
                if (needClearPath && !clearPath(w, spawn, x, floor, z)) {
                    continue;
                }
                return new Location(w, x, floor, z);
            }
        }
        return null;
    }

    /** Checks that the straight walk line between two spots is open at head height. */
    private static boolean clearPath(World w, Location from, double toX, double toY, double toZ) {
        double dx = toX - from.getX();
        double dz = toZ - from.getZ();
        double dy = toY - from.getY();
        double length = Math.sqrt(dx * dx + dz * dz);
        int steps = (int) Math.ceil(length);
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            int bx = (int) Math.floor(from.getX() + dx * t);
            int bz = (int) Math.floor(from.getZ() + dz * t);
            int by = (int) Math.floor(from.getY() + dy * t);
            if (w.getBlockAt(bx, by + 1, bz).getType().isSolid()) {
                return false;
            }
        }
        return true;
    }

    private void configure(Mannequin mannequin) {
        // Mannequins have no AI: Duel moves the bot and adds gravity itself.
        mannequin.setSilent(true);
        mannequin.setPersistent(true);
        mannequin.setRemoveWhenFarAway(false);
        mannequin.setCanPickupItems(false);
        mannequin.setGravity(false);
        mannequin.setImmovable(false);
        mannequin.setFireTicks(0);
        mannequin.setCustomNameVisible(true);
        mannequin.customName(Msg.of(plugin.settings().botName()));
        // Player base stats: keep every stat at the vanilla player value.
        setBase(mannequin, Attribute.MAX_HEALTH, plugin.settings().botHealth());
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
        setBase(mannequin, Attribute.BLOCK_INTERACTION_RANGE, BLOCK_REACH);
        setBase(mannequin, Attribute.ATTACK_KNOCKBACK, 0.0);
        setBase(mannequin, Attribute.GRAVITY, 0.08);
        setBase(mannequin, Attribute.JUMP_STRENGTH, 0.42);
        mannequin.setHealth(mannequin.getMaxHealth());
        kit.applyTo(mannequin);
    }

    private static void setBase(LivingEntity entity, Attribute attribute, double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    /** The bot's eyes at player eye height (1.62), not the zombie eye height (1.74). */
    private Location botEye() {
        Location feet = bot.getLocation();
        return new Location(feet.getWorld(), feet.getX(), feet.getY() + PLAYER_EYE_HEIGHT,
                feet.getZ(), feet.getYaw(), feet.getPitch());
    }

    /** Gives the player the same kit gear for the duel; their own items are saved. */
    private void giveKitToPlayer() {
        if (!plugin.settings().playerKit() || kit.id().equals("mirror")) {
            return;
        }
        PlayerInventory inventory = player.getInventory();
        savedStorage = copyAll(inventory.getStorageContents());
        savedArmor = copyAll(inventory.getArmorContents());
        savedOffhand = inventory.getItemInOffHand() == null
                ? null : inventory.getItemInOffHand().clone();
        savedGameMode = player.getGameMode();

        inventory.clear();
        player.setGameMode(GameMode.SURVIVAL);
        player.setFireTicks(0);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        kit.applyTo(player);

        if (!kit.hasItems()) {
            if (kit.blocks() && kit.blockCount() > 0) {
            inventory.addItem(new ItemStack(kit.blockMaterial(), kit.blockCount()));
        }
        if (kit.windCharges() > 0) {
            inventory.addItem(new ItemStack(Material.WIND_CHARGE, kit.windCharges()));
        }
        if (kit.obsidian() > 0) {
            inventory.addItem(new ItemStack(Material.OBSIDIAN, kit.obsidian()));
        }
        if (kit.glowstone() > 0) {
            inventory.addItem(new ItemStack(Material.GLOWSTONE, kit.glowstone()));
        }
        if (kit.anchors() > 0) {
            inventory.addItem(new ItemStack(Material.RESPAWN_ANCHOR, kit.anchors()));
        }
        if (kit.pickaxe() != null) {
            inventory.addItem(kit.pickaxe());
        }
        if (kit.goldenApples() > 0) {
            inventory.addItem(new ItemStack(Material.GOLDEN_APPLE, kit.goldenApples()));
        }
        if (kit.healPotions() > 0) {
            ItemStack potion = new ItemStack(Material.POTION, kit.healPotions());
            if (potion.getItemMeta() instanceof PotionMeta meta) {
                meta.setBasePotionType(PotionType.STRONG_HEALING);
                potion.setItemMeta(meta);
            }
            inventory.addItem(potion);
        }
        if (kit.crystals()) {
            inventory.addItem(new ItemStack(Material.END_CRYSTAL, 16));
        }
        if (kit.tntCarts() > 0) {
            inventory.addItem(new ItemStack(Material.TNT_MINECART, kit.tntCarts()));
            inventory.addItem(new ItemStack(Material.RAIL, Math.max(kit.rails(), kit.tntCarts())));
        }
        if (kit.ranged()) {
            inventory.addItem(new ItemStack(Material.ARROW, 64));
        }
            if (kit.totems() > 0) {
                inventory.addItem(new ItemStack(Material.TOTEM_OF_UNDYING, kit.totems()));
            }
        }
        player.sendMessage(Msg.of("&8[&cObot&8] &7You wear the &f" + kit.displayName()
                + " &7kit too. Your own items come back after the duel."));
    }

    /** Puts the player's own items and game mode back. */
    private void restorePlayer() {
        if (savedStorage == null || !player.isOnline()) {
            return;
        }
        PlayerInventory inventory = player.getInventory();
        inventory.setStorageContents(savedStorage);
        inventory.setArmorContents(savedArmor);
        inventory.setItemInOffHand(savedOffhand);
        if (savedGameMode != null) {
            player.setGameMode(savedGameMode);
        }
        // Remove the potion effects the kit gave the player (sumo speed, for example).
        for (String name : kit.effects().keySet()) {
            PotionEffectType type = Kit.potionType(name);
            if (type != null) {
                player.removePotionEffect(type);
            }
        }
        player.setFireTicks(0);
        savedStorage = null;
        savedArmor = null;
        savedOffhand = null;
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }

    public void tick() {
        if (finished) {
            return;
        }
        if (bot == null || !bot.isValid() || bot.isDead()) {
            finish(Outcome.PLAYER_WON);
            return;
        }
        if (!player.isOnline() || player.isDead() || !player.getWorld().getUID().equals(world.getUID())) {
            finish(Outcome.ABORTED);
            return;
        }
        if (bot.getLocation().getY() < world.getMinHeight() - 8) {
            // Falling out of the arena is a loss, the same as for a player.
            player.sendMessage(Msg.of("&8[&cObot&8] &7The bot fell out of the arena."));
            finish(Outcome.PLAYER_WON);
            return;
        }
        ticks++;
        updateBotName();
        absorbExternalVelocity();
        if (shieldDisabledTicks > 0) {
            shieldDisabledTicks--;
        }
        double distance = horizontalDistance();
        updateAim();
        move(distance);
        if (finished) {
            return;
        }
        attack(distance);
        syncShield();
        guideArrows();
        if (ticks % 2 == 0) {
            sample(distance);
        }
        if (ticks % ACTION_BAR_INTERVAL == 0) {
            if (plugin.settings().actionBar()) {
                showStatus();
            }
            updateScoreboard();
        }
        idleTicks++;
        if (idleTicks > plugin.settings().idleTimeoutTicks()) {
            finish(Outcome.ABORTED);
        }
    }

    // --- aiming -----------------------------------------------------------

    private void updateAim() {
        if (unbeatable()) {
            // Unbeatable: look straight at the player's hitbox centre every tick,
            // with no delay, no error and no turn limit.
            facePlayerExactly();
            return;
        }
        if (--reactionTimer <= 0) {
            reactionTimer = Math.max(1, difficulty.reactionTicks());
            double lead = 1.0 + 4.0 * difficulty.prediction();
            Learner.Profile profile = profile();
            if (profile != null && profile.known() && difficulty.learning() > 0.0) {
                // A player who runs a lot needs a longer lead.
                lead += Math.min(2.0, profile.sprintRate * 2.0) * difficulty.learning();
            }
            Vector target = player.getEyeLocation().toVector()
                    .add(player.getVelocity().clone().multiply(lead));
            Vector delta = target.subtract(botEye().toVector());
            double flat = Math.sqrt(delta.getX() * delta.getX() + delta.getZ() * delta.getZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ()));
            float pitch = (float) Math.toDegrees(-Math.atan2(delta.getY(), flat));
            double error = perfectShots() ? 0.0
                    : (random.nextDouble() - 0.5) * 2.0 * difficulty.aimErrorDegrees();
            aimYaw = (float) (yaw + error);
            aimPitch = (float) Math.max(-90.0, Math.min(90.0, pitch + error * 0.5));
        }
        float smooth = difficulty.reactionTicks() <= 3 ? 0.85f : 0.5f;
        // A player cannot snap the view around; cap the turn each tick.
        float maxTurn = 10.0f + 12.0f * (float) difficulty.prediction();
        float yawStep = Math.max(-maxTurn, Math.min(maxTurn,
                wrapDegrees(aimYaw - bot.getYaw()) * smooth));
        float pitchStep = Math.max(-maxTurn, Math.min(maxTurn,
                (aimPitch - bot.getPitch()) * smooth));
        float yaw = bot.getYaw() + yawStep;
        float pitch = bot.getPitch() + pitchStep;
        bot.setRotation(yaw, Math.max(-90.0f, Math.min(90.0f, pitch)));
    }

    /** Points the bot's eyes at the centre of the player's hitbox, at once. */
    private void facePlayerExactly() {
        if (bot == null || !bot.isValid()) {
            return;
        }
        Vector target = boxCenter(player.getBoundingBox());
        Vector delta = target.subtract(botEye().toVector());
        double flat = Math.sqrt(delta.getX() * delta.getX() + delta.getZ() * delta.getZ());
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.getX(), delta.getZ()));
        float pitch = (float) Math.toDegrees(-Math.atan2(delta.getY(), flat));
        bot.setRotation(yaw, Math.max(-90.0f, Math.min(90.0f, pitch)));
    }

    private static Vector boxCenter(BoundingBox box) {
        return new Vector((box.getMinX() + box.getMaxX()) / 2.0,
                (box.getMinY() + box.getMaxY()) / 2.0,
                (box.getMinZ() + box.getMaxZ()) / 2.0);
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

    // --- movement ---------------------------------------------------------

    private void move(double distance) {
        Vector toPlayer = player.getLocation().toVector().subtract(bot.getLocation().toVector()).setY(0);
        if (toPlayer.lengthSquared() < 1.0E-4) {
            return;
        }
        Vector direction = toPlayer.normalize();
        Location danger = fuseSpot != null ? fuseSpot : cartSpot;
        boolean retreating = retreatTicks > 0 && danger != null;
        // A player backs off while drinking a potion or eating an apple.
        boolean drinking = useTicks > 0 && !retreating;
        if (retreating) {
            // Back away from a lit crystal, anchor or TNT minecart before it explodes.
            retreatTicks--;
            Vector away = bot.getLocation().toVector().subtract(danger.toVector()).setY(0);
            direction = away.lengthSquared() < 1.0E-4
                    ? direction.clone().multiply(-1) : away.normalize();
        } else if (drinking) {
            direction = direction.clone().multiply(-1);
        }
        if (comboTicks > 0) {
            comboTicks--;
        }
        Vector right = new Vector(-direction.getZ(), 0, direction.getX());
        boolean backing = retreating || drinking;
        if (arrowDodgeCooldown > 0) {
            arrowDodgeCooldown--;
        }
        if (arrowDodgeTicks > 0) {
            arrowDodgeTicks--;
        }
        // A player steps sideways when an arrow flies at them, and starts to
        // move when they see the other player draw a bow.
        if (arrowDodgeTicks == 0 && arrowDodgeCooldown == 0 && onGround) {
            Vector arrowSide = incomingArrowDodge();
            boolean threat = arrowSide != null;
            double drawDodgeChance = 0.06 + 0.12 * difficulty.prediction();
            Learner.Profile dodgeProfile = profile();
            if (dodgeProfile != null && dodgeProfile.known() && difficulty.learning() > 0.0) {
                drawDodgeChance += dodgeProfile.bowRate * 0.15 * difficulty.learning();
            }
            if (!threat && playerDrawingBow()
                    && random.nextDouble() < drawDodgeChance) {
                Vector toward = player.getLocation().toVector()
                        .subtract(bot.getLocation().toVector()).setY(0);
                if (toward.lengthSquared() > 1.0E-4) {
                    toward.normalize();
                    arrowSide = new Vector(-toward.getZ(), 0, toward.getX());
                    threat = true;
                }
            }
            if (threat && arrowSide != null) {
                double sideDot = arrowSide.dot(right);
                arrowDodgeSide = sideDot >= 0 ? 1 : -1;
                arrowDodgeTicks = 10;
                arrowDodgeCooldown = 16;
            }
        }

        if (!backing && --strafeTimer <= 0) {
            strafeTimer = 14 + random.nextInt(22);
            strafeSide = pickStrafeSide();
            if (random.nextDouble() < 0.25) {
                // Now and then a player stops strafing and just holds ground.
                strafeTimer = 8 + random.nextInt(10);
                strafeSide = 0;
            }
        }
        // Ease in and out of a strafe instead of flipping direction at once.
        double strafeTarget = backing ? 0 : strafeSide * difficulty.strafe();
        if (arrowDodgeTicks > 0 && !backing) {
            strafeTarget = arrowDodgeSide * Math.max(0.55, difficulty.strafe());
        }
        strafeAmount += Math.max(-0.12, Math.min(0.12, strafeTarget - strafeAmount));
        // Never strafe off the edge of the arena.
        if (!backing && arrowDodgeTicks == 0 && strafeSide != 0
                && Math.abs(strafeAmount) > 0.05
                && dropAhead(right.clone().multiply(strafeSide > 0 ? 1.0 : -1.0))) {
            strafeSide = -strafeSide;
            strafeAmount = 0;
        }

        double desired = desiredDistance();
        double forward;
        if (backing) {
            forward = 1.0;
        } else if (distance > desired + 0.35) {
            // Walk in, and slow down as the gap closes.
            forward = Math.min(1.0, (distance - desired) * 0.8 + 0.25);
        } else if (distance < desired - 0.5) {
            // Step back, and slow down as the gap opens.
            forward = -Math.min(0.8, (desired - distance) * 0.9 + 0.2);
        } else {
            forward = 0.0;
        }

        if (bridgeCooldown > 0) {
            bridgeCooldown--;
        }
        if (forward > 0.3 && dropAhead(direction)) {
            // Parkour: jump a small gap when there is ground on the other side,
            // like a player does. Build a bridge if the gap is too wide.
            boolean crossed = !backing && tryParkourJump(direction);
            if (!crossed) {
                crossed = !backing && kit.blocks() && blocksLeft > 0 && tryBridge(direction);
            }
            if (!crossed) {
                // Never walk off an edge: wait for the next block, or stay at the edge.
                forward = 0.0;
            }
        }

        Vector move = direction.clone().multiply(forward)
                .add(right.clone().multiply(strafeAmount));
        if (move.lengthSquared() > 1.0) {
            move.normalize();
        }
        if (wtapTicks > 0) {
            wtapTicks--;
            move.multiply(0.1);
        }
        if (jumpCooldown > 0) {
            jumpCooldown--;
        }

        // Real player movement: sprint only when moving forward, walk otherwise.
        // Using an item (potion, apple, shield) slows a player and stops sprinting.
        boolean blockSlow = guarding() && !unbeatable();
        boolean usingItem = useTicks > 0 || blockSlow || drawingBow;
        sprinting = !usingItem && forward > 0.6;
        double speed = sprinting ? SPEED_SPRINT : SPEED_WALK;
        if (useTicks > 0) {
            speed *= 0.35;
        } else if (drawingBow) {
            // Drawing a bow slows a player, like using an item.
            speed *= 0.35;
        } else if (blockSlow) {
            speed *= 0.3;
        }
        PotionEffect speedEffect = bot.getPotionEffect(PotionEffectType.SPEED);
        if (speedEffect != null) {
            speed *= 1.0 + 0.2 * (speedEffect.getAmplifier() + 1);
        }
        PotionEffect slowEffect = bot.getPotionEffect(PotionEffectType.SLOWNESS);
        if (slowEffect != null) {
            speed *= Math.max(0.0, 1.0 - 0.15 * (slowEffect.getAmplifier() + 1));
        }

        double jumpChance = difficulty.jumpChance() / 4.0;
        Learner.Profile prof = profile();
        if (prof != null && prof.known() && difficulty.learning() > 0.0) {
            // A player who jumps a lot gets jumped at. A player who lands many
            // critical hits teaches the bot to look for critical hits too.
            jumpChance += prof.jumpRate * 0.15 * difficulty.learning();
            jumpChance += prof.critRate * 0.04 * difficulty.learning();
        }
        // Jump for a critical hit when the next swing is nearly ready, so the
        // hit lands while the bot is falling.
        boolean wantJump = jumpCooldown == 0 && distance < 3.6 && attackCooldown <= 8
                && random.nextDouble() < jumpChance;
        if (wantJump && onGround) {
            // A normal player jump is 0.42 blocks per tick.
            velY = 0.42;
            onGround = false;
            jumpCooldown = 14;
        }

        // Build speed up and slow down over a few ticks, like a player with inertia.
        double targetVx = move.getX() * speed;
        double targetVz = move.getZ() * speed;
        double accel = onGround ? 0.07 : 0.025;
        double dx = targetVx - velX;
        double dz = targetVz - velZ;
        double gap = Math.sqrt(dx * dx + dz * dz);
        if (gap <= accel) {
            velX = targetVx;
            velZ = targetVz;
        } else {
            velX += dx / gap * accel;
            velZ += dz / gap * accel;
        }
        if (stuckTicks > 3 && onGround && jumpCooldown == 0) {
            // Hop over a one-block step. If hopping does not help, mining starts.
            velY = 0.42;
            onGround = false;
            jumpCooldown = 10;
        }
        physics();

        Vector now = bot.getLocation().toVector();
        if (lastPosition != null && now.distanceSquared(lastPosition) < 0.0025 && forward > 0.5) {
            if (mineTarget == null) {
                stuckTicks++;
            }
        } else if (mineTarget == null) {
            stuckTicks = 0;
        }
        lastPosition = now;
        useBlocks();
        if (stuckTicks > 4 || mineTarget != null) {
            mineAhead(direction, move);
        } else {
            stopMining();
        }
    }

    /** @return true when the player is holding a drawn bow or crossbow */
    private boolean playerDrawingBow() {
        if (!player.isHandRaised()) {
            return false;
        }
        Material main = player.getInventory().getItemInMainHand().getType();
        Material off = player.getInventory().getItemInOffHand().getType();
        return main == Material.BOW || main == Material.CROSSBOW
                || off == Material.BOW || off == Material.CROSSBOW;
    }

    /** -1 when the player currently strafes left, 1 right, 0 when not strafing. */
    private double livePlayerStrafe() {
        Vector velocity = player.getVelocity();
        Vector horizontal = new Vector(velocity.getX(), 0, velocity.getZ());
        if (horizontal.lengthSquared() < 0.0025) {
            return 0.0;
        }
        double dot = horizontal.normalize().dot(rightOf(player.getYaw()));
        if (dot > 0.25) {
            return 1.0;
        }
        if (dot < -0.25) {
            return -1.0;
        }
        return 0.0;
    }

    /** Takes over velocity set by the game (explosion knockback, wind and so on). */
    private void absorbExternalVelocity() {
        if (bot == null || !bot.isValid()) {
            return;
        }
        Vector velocity = bot.getVelocity();
        if (velocity.lengthSquared() < 1.0E-6) {
            return;
        }
        velX = velocity.getX();
        velY = velocity.getY();
        velZ = velocity.getZ();
        if (velY > 0.0) {
            onGround = false;
        }
        bot.setVelocity(new Vector(0, 0, 0));
    }

    /** Finds an arrow that flies at the bot and returns a sideways dodge direction. */
    private Vector incomingArrowDodge() {
        if (bot == null || !bot.isValid()) {
            return null;
        }
        Vector eye = botEye().toVector();
        for (Entity nearby : bot.getNearbyEntities(9.0, 5.0, 9.0)) {
            if (!(nearby instanceof Arrow arrow)) {
                continue;
            }
            if (arrow.getShooter() != null && arrow.getShooter().equals(bot)) {
                continue;
            }
            Vector velocity = arrow.getVelocity();
            if (velocity.lengthSquared() < 0.25) {
                continue;
            }
            Vector toBot = eye.clone().subtract(arrow.getLocation().toVector());
            double dist = toBot.length();
            if (dist < 1.2 || dist > 9.0) {
                continue;
            }
            double dot = toBot.clone().normalize().dot(velocity.clone().normalize());
            if (dot < 0.75) {
                continue;
            }
            Vector side = new Vector(-velocity.getZ(), 0, velocity.getX());
            if (side.lengthSquared() < 1.0E-4) {
                continue;
            }
            return side.normalize();
        }
        return null;
    }

    /**
     * Moves the bot by hand: a zombie with its AI off ignores velocity and
     * gravity. The bot keeps its own velocity, so hits and jumps work.
     */
    private void physics() {
        Location loc = bot.getLocation();
        World w = bot.getWorld();
        double x = loc.getX();
        double y = loc.getY();
        double z = loc.getZ();

        int steps = physicsSteps();
        for (int step = 0; step < steps; step++) {
            double nextX = x + velX;
            if (boxFree(w, nextX, y, z)) {
                x = nextX;
            } else {
                velX = 0;
            }
            double nextZ = z + velZ;
            if (boxFree(w, x, y, nextZ)) {
                z = nextZ;
            } else {
                velZ = 0;
            }

            if (!onGround) {
                // Move first, then apply gravity and drag, so a 0.42 jump reaches
                // the vanilla player jump height of about 1.25 blocks.
                if (velY <= 0) {
                    double floor = groundBelow(w, x, y, z);
                    if (y + velY <= floor) {
                        double fall = fallDistance;
                        y = floor;
                        velY = 0;
                        fallDistance = 0;
                        onGround = true;
                        if (fall > 3.0) {
                            applyFallDamage(fall, w);
                        }
                    } else {
                        y += velY;
                        onGround = false;
                        fallDistance += -velY;
                    }
                } else {
                    double nextY = y + velY;
                    if (boxFree(w, x, nextY, z)) {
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

        bot.teleport(new Location(w, x, y, z, loc.getYaw(), loc.getPitch()));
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

    /**
     * Fall damage like a player: 1 damage per block over 3, reduced by the
     * Protection and Feather Falling enchants on the bot's armour.
     */
    private void applyFallDamage(double fall, World w) {
        double damage = fall - 3.0;
        int epf = 0;
        if (bot.getEquipment() != null) {
            for (ItemStack piece : bot.getEquipment().getArmorContents()) {
                if (piece == null) {
                    continue;
                }
                epf += piece.getEnchantmentLevel(Enchantment.PROTECTION)
                        + 3 * piece.getEnchantmentLevel(Enchantment.FEATHER_FALLING);
            }
        }
        epf = Math.min(20, epf);
        damage *= 1.0 - Math.min(0.8, epf * 0.04);
        if (damage <= 0.0) {
            return;
        }
        double remaining = bot.getHealth() - damage;
        if (remaining <= 0.0) {
            if (useTotem()) {
                return;
            }
            finish(Outcome.PLAYER_WON);
            return;
        }
        bot.setHealth(remaining);
        w.playSound(bot.getLocation(), Sound.ENTITY_PLAYER_HURT, 0.8f, 1.0f);
    }

    /** @return true when the bot's box (player size 0.6 x 1.8) touches no solid block */
    private static boolean boxFree(World w, double x, double y, double z) {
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
                    if (w.getBlockAt(bx, by, bz).getType().isSolid()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Top of the highest solid block under the bot, or a very low value if there is none. */
    private static double groundBelow(World w, double x, double y, double z) {
        double half = PLAYER_HALF_WIDTH - 0.001;
        int x0 = (int) Math.floor(x - half);
        int x1 = (int) Math.floor(x + half);
        int z0 = (int) Math.floor(z - half);
        int z1 = (int) Math.floor(z + half);
        int start = (int) Math.floor(y + 0.001);
        for (int by = start; by >= start - 4; by--) {
            for (int bx = x0; bx <= x1; bx++) {
                for (int bz = z0; bz <= z1; bz++) {
                    if (w.getBlockAt(bx, by, bz).getType().isSolid()) {
                        return by + 1.0;
                    }
                }
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** Build kits: break a fall, tower up to the player, climb out of a hole, bridge a gap. */
    private void useBlocks() {
        if ((!kit.blocks() && !unbeatable()) || blocksLeft <= 0) {
            return;
        }
        if (fallDistance > 2.0 && velY < 0) {
            Block below = bot.getLocation().subtract(0, 1, 0).getBlock();
            if (placeBlock(below)) {
                fallDistance = 0;
                velY = 0;
            }
            return;
        }
        if (pillarCooldown > 0) {
            pillarCooldown--;
        }
        // Unbeatable bots tower up to fight from elevated ground: the player
        // below has to look up and cannot easily hit back.
        if (unbeatable() && onGround && pillarCooldown == 0 && blocksLeft > 0) {
            Location bl = bot.getLocation();
            double height = bl.getY() - player.getLocation().getY();
            if (height < 2.6 && horizontalDistance() < 5.0) {
                Block atFeet = bl.getBlock();
                if (placeBlock(atFeet)) {
                    bot.teleport(bl.clone().add(0, 1.0, 0));
                    velY = 0;
                    pillarCooldown = 4;
                    return;
                }
            }
        }
        Location bl = bot.getLocation();
        // Build up to a player who stands above the bot.
        if (onGround && pillarCooldown == 0
                && player.getLocation().getY() - bl.getY() > 1.4
                && horizontalDistance() < 4.0) {
            Block atFeet = bl.getBlock();
            if (placeBlock(atFeet)) {
                bot.teleport(bl.clone().add(0, 1.0, 0));
                velY = 0;
                pillarCooldown = 5;
                return;
            }
        }
        if (stuckTicks > 14 && pillarCooldown == 0 && (mineTarget == null || stuckTicks > 45)) {
            Block atFeet = bl.getBlock();
            if (placeBlock(atFeet)) {
                bot.teleport(bl.clone().add(0, 1.0, 0));
                stuckTicks = 0;
                pillarCooldown = 5;
            }
        }
    }

    /** Jumps a gap of 1 to 3 blocks toward the player, like a player doing parkour. */
    private boolean tryParkourJump(Vector direction) {
        if (!onGround || jumpCooldown > 0) {
            return false;
        }
        Location base = bot.getLocation();
        for (double distance = 2.0; distance <= 3.5; distance += 0.5) {
            double x = base.getX() + direction.getX() * distance;
            double z = base.getZ() + direction.getZ() * distance;
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            for (int up = 0; up <= 1; up++) {
                int by = base.getBlockY() - 1 + up;
                Block ground = world.getBlockAt(bx, by, bz);
                if (!ground.getType().isSolid()) {
                    continue;
                }
                if (world.getBlockAt(bx, by + 1, bz).isEmpty()
                        && world.getBlockAt(bx, by + 2, bz).isEmpty()) {
                    velY = 0.42;
                    onGround = false;
                    jumpCooldown = 12;
                    return true;
                }
            }
        }
        return false;
    }

    /** Places a block under the next step to cross a gap, like a player bridging. */
    private boolean tryBridge(Vector direction) {
        if (bridgeCooldown > 0) {
            return false;
        }
        Location bl = bot.getLocation();
        double ax = bl.getX() + direction.getX() * 0.9;
        double az = bl.getZ() + direction.getZ() * 0.9;
        int bx = (int) Math.floor(ax);
        int by = (int) Math.floor(bl.getY()) - 1;
        int bz = (int) Math.floor(az);
        if (bx == bl.getBlockX() && bz == bl.getBlockZ()) {
            return false;
        }
        Block target = world.getBlockAt(bx, by, bz);
        Block feet = world.getBlockAt(bx, by + 1, bz);
        if (!target.isEmpty() || !feet.isEmpty()) {
            return false;
        }
        if (world.getBlockAt(bx, by - 1, bz).getType().isSolid()) {
            return false;
        }
        if (placeBlock(target)) {
            bridgeCooldown = 2;
            return true;
        }
        return false;
    }

    /** Mines the block in the way when the bot cannot walk past it. */
    private void mineAhead(Vector direction, Vector move) {
        if (mineTarget != null) {
            if (mineTarget.getType().isAir() || !mineTarget.getType().isSolid()) {
                finishMining();
                return;
            }
        } else {
            Location base = bot.getLocation();
            double floor = groundBelow(world, base.getX(), base.getY(), base.getZ());
            int by = (int) Math.floor(Math.max(floor, base.getY() - 1.0));
            Vector look = move != null && move.lengthSquared() > 0.01 ? move.clone().setY(0) : direction.clone();
            if (look.lengthSquared() < 0.01) {
                look = direction.clone();
            }
            look.normalize();
            // Try the walking direction first, then a little to each side.
            double[] turns = {0.0, 0.6, -0.6};
            for (double turn : turns) {
                double cos = Math.cos(turn);
                double sin = Math.sin(turn);
                double dx = look.getX() * cos - look.getZ() * sin;
                double dz = look.getX() * sin + look.getZ() * cos;
                int bx = (int) Math.floor(base.getX() + dx * 0.85);
                int bz = (int) Math.floor(base.getZ() + dz * 0.85);
                for (int dy = 0; dy <= 1; dy++) {
                    Block b = world.getBlockAt(bx, by + dy, bz);
                    if (b.isEmpty() || !b.getType().isSolid() || b.getType().getHardness() < 0) {
                        continue;
                    }
                    if (b.equals(base.getBlock()) || !withinBlockReach(b)) {
                        continue;
                    }
                    mineTarget = b;
                    mineProgress = 0;
                    if (kit.pickaxe() != null) {
                        showPickaxe(true);
                    }
                    break;
                }
                if (mineTarget != null) {
                    break;
                }
            }
        }
        if (mineTarget == null) {
            stopMining();
            return;
        }
        Material type = mineTarget.getType();
        float hardness = type.getHardness();
        double toolSpeed = kit.pickaxe() != null ? 4.5 : 1.0;
        int need = Math.max(2, (int) Math.ceil(hardness * 20.0 / toolSpeed));
        mineProgress++;
        SoundGroup group = type.createBlockData().getSoundGroup();
        if (mineProgress % 4 == 0) {
            bot.swingMainHand();
            world.playSound(mineTarget.getLocation().add(0.5, 0.5, 0.5), group.getHitSound(),
                    0.5f, 0.8f + random.nextFloat() * 0.4f);
        }
        if (mineProgress >= need) {
            minedBlocks.put(mineTarget, type);
            Location center = mineTarget.getLocation().add(0.5, 0.5, 0.5);
            mineTarget.setType(Material.AIR, false);
            world.playSound(center, group.getBreakSound(), 0.8f, 0.9f);
            world.spawnParticle(Particle.BLOCK, center, 12, 0.25, 0.25, 0.25, 0.0, type.createBlockData());
            mineTarget = null;
            mineProgress = 0;
            stuckTicks = 0;
            stopMining();
        }
    }

    /** Stops mining when the block is gone or no longer in the way. */
    private void finishMining() {
        mineTarget = null;
        mineProgress = 0;
        stuckTicks = 0;
        stopMining();
    }

    private void stopMining() {
        mineTarget = null;
        mineProgress = 0;
        if (pickaxeShown) {
            showPickaxe(false);
        }
    }

    private void showPickaxe(boolean show) {
        if (bot == null || !bot.isValid() || bot.getEquipment() == null || kit.pickaxe() == null) {
            return;
        }
        if (show) {
            if (!pickaxeShown) {
                axeShown = false;
                bowShown = false;
                pickaxeShown = true;
                bot.getEquipment().setItemInMainHand(kit.pickaxe());
            }
        } else if (pickaxeShown) {
            pickaxeShown = false;
            if (botMainHand != null) {
                bot.getEquipment().setItemInMainHand(botMainHand.clone());
            }
        }
    }

    private boolean placeBlock(Block block) {
        if (block == null || !block.isEmpty()) {
            return false;
        }
        if (blocksLeft <= 0 || !withinBlockReach(block)) {
            return false;
        }
        placedBlocks.put(block, block.getType());
        block.setType(kit.blockMaterial(), false);
        blocksLeft--;
        world.playSound(block.getLocation().add(0.5, 0.5, 0.5),
                kit.blockMaterial().createBlockData().getSoundGroup().getPlaceSound(), 0.9f, 0.9f);
        bot.swingMainHand();
        return true;
    }

    private void restoreBlocks() {
        for (Map.Entry<Block, Material> entry : placedBlocks.entrySet()) {
            Material now = entry.getKey().getType();
            if (now == kit.blockMaterial() || now == Material.OBSIDIAN
                    || now == Material.RESPAWN_ANCHOR || now == Material.RAIL
                    || now == Material.LAVA || now == Material.COBWEB) {
                entry.getKey().setType(entry.getValue(), false);
            }
        }
        placedBlocks.clear();
        for (Map.Entry<Block, Material> entry : minedBlocks.entrySet()) {
            if (entry.getKey().getType().isAir()) {
                entry.getKey().setType(entry.getValue(), false);
            }
        }
        minedBlocks.clear();
    }

    private Learner.Profile profile() {
        if (!plugin.settings().learningEnabled()) {
            return null;
        }
        return plugin.learner().get(player.getUniqueId());
    }

    private double desiredDistance() {
        Learner.Profile profile = plugin.settings().learningEnabled()
                ? plugin.learner().get(player.getUniqueId())
                : null;
        // Close in with the axe when the player hides behind a shield.
        if (playerShieldBlocks() && hasAxe()) {
            return 2.2;
        }
        // Bow kits keep their distance and only fight in melee when cornered.
        if (unbeatable()) {
            // A raised shield stops the combo: back off and wait for it to drop.
            if (shieldWait > 0 || playerShieldBlocks()) {
                comboTicks = 0;
                return 4.5;
            }
            // Combo hold: stay right on top of the player so the next hit lands.
            return comboTicks > 0 ? 1.8 : 2.2;
        }
        if (kit.ranged()) {
            if (playerShieldBlocks() || shieldWait > 0) {
                return 5.5;
            }
            return 7.0;
        }
        double distance = REACH * 0.8;
        if (profile != null && profile.known() && difficulty.learning() > 0) {
            // Players who keep their distance get less room.
            distance += (3.0 - profile.avgDistance) * 0.25 * difficulty.learning();
        }
        // Step back from a player who is falling at the bot for a critical hit.
        if (!player.isOnGround() && player.getVelocity().getY() < -0.05
                && difficulty.prediction() >= 0.3) {
            distance += 0.5 * difficulty.prediction();
        }
        return Math.max(1.4, Math.min(3.4, distance));
    }

    private double pickStrafeSide() {
        Learner.Profile profile = plugin.settings().learningEnabled()
                ? plugin.learner().get(player.getUniqueId())
                : null;
        if (profile != null && profile.known() && difficulty.learning() > 0) {
            // Pick the side the player uses least, that is the hardest to follow.
            double bias = (profile.strafeRight - profile.strafeLeft) * difficulty.learning();
            if (bias > 0.15) {
                return -1;
            }
            if (bias < -0.15) {
                return 1;
            }
        }
        // Good players counter-strafe the player's current movement.
        if (difficulty.prediction() >= 0.5
                && random.nextDouble() < 0.5 * difficulty.prediction()) {
            double live = livePlayerStrafe();
            if (live != 0.0) {
                return -live;
            }
        }
        return random.nextBoolean() ? 1 : -1;
    }

    // --- attacking --------------------------------------------------------

    private void attack(double distance) {
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        if (healCooldown > 0) {
            healCooldown--;
        }
        if (windCooldown > 0) {
            windCooldown--;
        }
        if (itemRation > 0) {
            itemRation--;
        }
        if (shieldWait > 0) {
            shieldWait--;
        }

        if (kit.crystals() || unbeatable()) {
            if (crystalCooldown > 0) {
                crystalCooldown--;
            }
            tickFuse();
        }

        if (kit.tntCarts() > 0 || unbeatable()) {
            if (cartCooldown > 0) {
                cartCooldown--;
            }
            tickTntCart();
        }

        // Drinking a potion or eating an apple takes 32 ticks, as for a player.
        if (useTicks > 0) {
            useTicks--;
            if (useTicks == 0) {
                finishUse();
            }
            return;
        }

        // A raised shield is met with an axe from the kit, which breaks the shield.
        boolean shieldUp = playerShieldBlocks();
        if (shieldUp && hasAxe()) {
            if (drawingBow) {
                cancelBowDraw();
            }
            showAxe(true);
            swingMelee();
            return;
        }
        if (axeShown) {
            showAxe(false);
        }
        // Without an axe, wait out the shield and keep some space.
        if (shieldWait > 0 || shieldUp) {
            if (drawingBow) {
                cancelBowDraw();
            }
            return;
        }

        tryBuffs();
        if (useTicks > 0) {
            return;
        }
        tryHeal();
        if (useTicks > 0) {
            return;
        }
        tryItems(distance);
        tryWindCharge(distance);
        if (kit.crystals() || unbeatable()) {
            tryCrystal(distance);
        }
        if (kit.tntCarts() > 0 || unbeatable()) {
            tryTntCart(distance);
        }

        if (usesRanged()) {
            if (drawingBow) {
                if (distance < 2.2 && withinReach()) {
                    // Too close to finish the shot: stop drawing and use the sword.
                    cancelBowDraw();
                } else {
                    if (bowDrawTicks < 20) {
                        bowDrawTicks++;
                    }
                    // Release early when the player rushes in, like a player would.
                    boolean rushed = distance < 3.0 && bowDrawTicks >= 6;
                    if (bowDrawTicks >= bowDrawGoal || rushed) {
                        int draw = bowDrawTicks;
                        drawingBow = false;
                        showBow(false);
                        shoot(distance, draw);
                    }
                    return;
                }
            }
            if (attackCooldown == 0 && bot.hasLineOfSight(player)) {
                if (distance > 5.0) {
                    startBowDraw();
                } else if (withinReach()) {
                    // A bow is useless up close, so the bot uses its main hand item.
                    swingMelee();
                }
            }
            return;
        }
        swingMelee();
    }

    private void swingMelee() {
        if (attackCooldown > 0 || !withinReach()) {
            return;
        }
        if (unbeatable()) {
            // Aim again after moving, so the swing lands on the same tick the player enters reach.
            facePlayerExactly();
        }
        if (!bot.hasLineOfSight(player)) {
            return;
        }
        if (!aimedAtPlayer()) {
            // The bot swung past the player; a miss costs it time, as it does a player.
            bot.swingMainHand();
            attackCooldown = Math.max(5, hitCooldown() / 2);
            return;
        }
        double base = axeShown && botAxe != null ? Kit.weaponDamageOf(botAxe) : kit.weaponDamage();
        hit(base);
    }

    /** Vanilla melee range: 3.0 blocks from the bot's eye to the player's box. */
    private boolean withinReach() {
        return distanceSquaredToBox(botEye(), player.getBoundingBox()) <= REACH * REACH;
    }

    /** Squared Pythagorean distance from a point to the nearest point of a box. */
    private static double distanceSquaredToBox(Location point, BoundingBox box) {
        double x = Math.max(box.getMinX(), Math.min(box.getMaxX(), point.getX()));
        double y = Math.max(box.getMinY(), Math.min(box.getMaxY(), point.getY()));
        double z = Math.max(box.getMinZ(), Math.min(box.getMaxZ(), point.getZ()));
        double dx = point.getX() - x;
        double dy = point.getY() - y;
        double dz = point.getZ() - z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Vanilla block reach: 4.5 blocks from the bot's eye to the block box. */
    private boolean withinBlockReach(Block block) {
        return block != null
                && distanceSquaredToBox(botEye(), block.getBoundingBox()) <= BLOCK_REACH * BLOCK_REACH;
    }

    /** Mace kits launch themselves with a wind charge, then slam on the way down. */
    private void tryWindCharge(double distance) {
        if ((!kit.mace() && !unbeatable()) || windCharges <= 0 || windCooldown > 0 || !onGround) {
            return;
        }
        if (attackCooldown > 6 || fuseSpot != null || cartSpot != null) {
            return;
        }
        if (distance < 1.0 || distance > 7.0) {
            return;
        }
        windCharges--;
        windCooldown = 55;
        Vector toward = player.getLocation().toVector().subtract(bot.getLocation().toVector()).setY(0);
        if (toward.lengthSquared() > 1.0E-4) {
            toward.normalize();
            velX += toward.getX() * 0.3;
            velZ += toward.getZ() * 0.3;
        }
        // A wind charge under the feet lifts a player about 4 blocks up.
        velY = 0.9;
        onGround = false;
        world.playSound(bot.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.0f);
    }

    /** @return true when the bot's crosshair ray hits the player's hitbox */
    private boolean aimedAtPlayer() {
        Location eye = botEye();
        Vector origin = eye.toVector();
        Vector look = eye.getDirection();
        if (look.lengthSquared() < 1.0E-6) {
            return false;
        }
        look.normalize();
        BoundingBox box = player.getBoundingBox();
        if (box.contains(origin)) {
            return true;
        }
        RayTraceResult hit = box.clone().expand(1.0E-4).rayTrace(origin, look, REACH);
        return hit != null;
    }

    /** @return true when the next step forward has no ground under it */
    private boolean dropAhead(Vector direction) {
        Location next = bot.getLocation().clone().add(direction.clone().multiply(1.0));
        if (!next.getBlock().isEmpty()) {
            // A wall, not a hole.
            return false;
        }
        for (int below = 1; below <= 3; below++) {
            if (!next.clone().subtract(0, below, 0).getBlock().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private void hit(double baseDamage) {
        bot.swingMainHand();
        // A raised shield blocks the hit and its knockback. An axe disables the
        // player's shield for 5 seconds, like in vanilla.
        if (playerShieldBlocks()) {
            world.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
            if (botUsesAxe()) {
                player.setCooldown(Material.SHIELD, 100);
                world.playSound(player.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
                player.sendActionBar(Msg.of("&8[&cObot&8] &7Your shield is disabled for 5 seconds."));
                // The shield is now broken: keep attacking, do not back off.
                comboTicks = 0;
                attackCooldown = Math.max(minHitCooldown(), hitCooldown() + random.nextInt(3) - 1);
                idleTicks = 0;
                return;
            }
            comboTicks = 0;
            shieldWait = 40;
            attackCooldown = Math.max(minHitCooldown(), hitCooldown() + random.nextInt(3) - 1);
            idleTicks = 0;
            return;
        }
        botHits++;
        // Unbeatable bots always land a critical hit, even without jumping.
        boolean falling = unbeatable() || (!onGround && velY < -0.05);
        double damage = baseDamage;
        PotionEffect strength = bot.getPotionEffect(PotionEffectType.STRENGTH);
        if (strength != null) {
            damage += 3.0 * (strength.getAmplifier() + 1);
        }
        boolean smash = kit.mace() && !onGround && fallDistance > 1.5;
        if (smash) {
            // Mace smash attack: more damage the further the bot fell, plus Density.
            damage += smashBonus(fallDistance)
                    + 0.5 * kit.maceDensity() * Math.min(fallDistance, 40.0);
        } else if (falling) {
            // Critical hit: a falling player deals 1.5 times damage.
            damage *= 1.5;
        }

        double applied = damage;
        if (kit.maceBreach() > 0) {
            // Breach makes part of the player's armour useless.
            applied = applyBreach(damage, player, kit.maceBreach());
        }

        applyingHit = true;
        try {
            player.setNoDamageTicks(0);
            player.damage(applied, bot);
        } finally {
            applyingHit = false;
        }

        // Vanilla player knockback: strength 0.4, sprinting adds 0.4, the old
        // velocity is halved first. Armour knockback resistance counts too.
        Vector direction = player.getLocation().toVector().subtract(bot.getLocation().toVector()).setY(0);
        if (direction.lengthSquared() < 1.0E-4) {
            direction = new Vector(0, 0, 1);
        }
        direction.normalize();
        double knockback = KNOCKBACK + (sprinting ? KNOCKBACK : 0.0);
        if (unbeatable()) {
            // Combo hold: almost no knockback, so the player stays in reach.
            knockback *= 0.06;
        }
        AttributeInstance resistance = player.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            knockback *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        Vector current = player.getVelocity();
        double pushY = player.isOnGround()
                ? Math.min(0.4, current.getY() / 2.0 + knockback)
                : current.getY();
        player.setVelocity(new Vector(
                current.getX() / 2.0 + direction.getX() * knockback,
                pushY,
                current.getZ() / 2.0 + direction.getZ() * knockback));

        world.playSound(player.getLocation(),
                (falling || smash) ? Sound.ENTITY_PLAYER_ATTACK_CRIT : Sound.ENTITY_PLAYER_ATTACK_STRONG,
                0.9f, 0.9f + random.nextFloat() * 0.2f);
        if (falling && !smash) {
            world.spawnParticle(Particle.CRIT, player.getLocation().add(0, 1.0, 0),
                    12, 0.3, 0.4, 0.3, 0.3);
        }
        if (smash) {
            world.playSound(player.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1.0f, 1.0f);
            // Smash effect: crit particles and a smoke puff where the mace lands.
            Location impact = player.getLocation().add(0, 1.1, 0);
            world.spawnParticle(Particle.CRIT, impact, 24, 0.35, 0.45, 0.35, 0.35);
            world.spawnParticle(Particle.ENCHANTED_HIT, impact, 12, 0.3, 0.4, 0.3, 0.4);
            world.spawnParticle(Particle.CLOUD, impact, 8, 0.3, 0.2, 0.3, 0.02);
            if (kit.windBurst() > 0) {
                // Wind Burst throws the attacker up again after a smash hit.
                fallDistance = 0;
                velY = Math.min(1.1, 0.42 + 0.16 * kit.windBurst());
                onGround = false;
                world.playSound(bot.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.0f);
            }
        }

        if (unbeatable()) {
            // Hold the combo: swing again at the fastest weapon speed and stay close.
            attackCooldown = minHitCooldown();
            wtapTicks = 0;
            comboTicks = 30;
        } else {
            attackCooldown = Math.max(minHitCooldown(), hitCooldown() + random.nextInt(3) - 1);
            wtapTicks = 4;
        }
        idleTicks = 0;
    }

    /** Mace smash bonus damage for a fall, as in vanilla: 4, then 2, then 1 per block. */
    private static double smashBonus(double fall) {
        double blocks = Math.min(fall, 40.0);
        double bonus = 4.0 * Math.min(blocks, 3.0);
        if (blocks > 3.0) {
            bonus += 2.0 * Math.min(blocks - 3.0, 5.0);
        }
        if (blocks > 8.0) {
            bonus += 1.0 * Math.min(blocks - 8.0, 32.0);
        }
        return bonus;
    }

    /** Breach makes part of the target's armour useless; returns the damage the player should take. */
    private static double applyBreach(double damage, Player target, int level) {
        AttributeInstance armorAttr = target.getAttribute(Attribute.ARMOR);
        AttributeInstance toughAttr = target.getAttribute(Attribute.ARMOR_TOUGHNESS);
        double armor = armorAttr == null ? 0.0 : armorAttr.getValue();
        double toughness = toughAttr == null ? 0.0 : toughAttr.getValue();
        if (armor <= 0.0) {
            return damage;
        }
        double divisor = 2.0 + toughness / 4.0;
        double normal = 1.0 - Math.min(20.0, Math.max(armor / 5.0, armor - damage / divisor)) / 25.0;
        double reducedArmor = armor * Math.max(0.0, 1.0 - 0.15 * level);
        double breached = 1.0 - Math.min(20.0,
                Math.max(reducedArmor / 5.0, reducedArmor - damage / divisor)) / 25.0;
        if (normal <= 0.01) {
            return damage;
        }
        return damage * breached / normal;
    }

    /** Crystal PvP: place obsidian or a respawn anchor near the player, then blow it up. */
    private void tryCrystal(double distance) {
        if (crystalCooldown > 0 || fuseSpot != null) {
            return;
        }
        if (distance > 4.5 || distance < 0.5) {
            return;
        }
        if (!bot.hasLineOfSight(player)) {
            return;
        }
        Location center = null;
        Block placed;
        boolean anchor = false;
        if (useAnchorNext && anchorsLeft > 0 && glowstoneLeft > 0) {
            placed = findCrystalSpot(true);
            if (placed != null) {
                placedBlocks.put(placed, placed.getType());
                placed.setType(Material.RESPAWN_ANCHOR, false);
                setAnchorCharges(placed, 0);
                world.playSound(placed.getLocation().add(0.5, 0.5, 0.5),
                        Material.RESPAWN_ANCHOR.createBlockData().getSoundGroup().getPlaceSound(), 0.9f, 0.9f);
                bot.swingMainHand();
                center = placed.getLocation().add(0.5, 0.5, 0.5);
                anchorsLeft--;
                glowstoneLeft--;
                anchor = true;
                fuseBlock = placed;
            }
        }
        if (center == null && crystalsLeft > 0) {
            placed = findCrystalSpot(false);
            if (placed != null) {
                if (obsidianLeft > 0) {
                    placedBlocks.put(placed, placed.getType());
                    placed.setType(Material.OBSIDIAN, false);
                    obsidianLeft--;
                    world.playSound(placed.getLocation().add(0.5, 0.5, 0.5),
                            Material.OBSIDIAN.createBlockData().getSoundGroup().getPlaceSound(), 0.9f, 0.9f);
                    bot.swingMainHand();
                }
                center = placed.getLocation().add(0.5, 1.0, 0.5);
                fuseBlock = placed;
            } else {
                // No free spot beside the player: put the crystal under their feet.
                Block under = player.getLocation().subtract(0, 1, 0).getBlock();
                if (under.getType().isSolid() && under.getType().getHardness() >= 0) {
                    placedBlocks.put(under, under.getType());
                    under.setType(Material.OBSIDIAN, false);
                    obsidianLeft = Math.max(0, obsidianLeft - 1);
                    world.playSound(under.getLocation().add(0.5, 0.5, 0.5),
                            Material.OBSIDIAN.createBlockData().getSoundGroup().getPlaceSound(), 0.9f, 0.9f);
                    bot.swingMainHand();
                    center = under.getLocation().add(0.5, 1.0, 0.5);
                    fuseBlock = under;
                }
            }
            if (center != null) {
                EnderCrystal crystal = world.spawn(center, EnderCrystal.class);
                crystal.setShowingBottom(false);
                fuseCrystal = crystal;
                crystalsLeft--;
                world.playSound(center, Sound.BLOCK_END_PORTAL_SPAWN, 0.6f, 1.4f);
            }
        }
        if (center == null) {
            return;
        }
        if (anchor) {
            world.playSound(center, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.0f);
        }
        fuseSpot = center;
        fuseAnchor = anchor;
        fuseTicks = anchor ? 8 : 12;
        fuseTotal = fuseTicks;
        fuseGrace = 0;
        fuseCharges = 0;
        retreatTicks = fuseTicks + 18;
        itemRation = 20;
        crystalCooldown = 30 + random.nextInt(10);
        useAnchorNext = !useAnchorNext;
    }

    /** A ground block next to the player where the bot can place obsidian or an anchor. */
    private Block findCrystalSpot(boolean forAnchor) {
        Location pl = player.getLocation();
        int px = pl.getBlockX();
        int py = pl.getBlockY();
        int pz = pl.getBlockZ();
        int[][] offsets = {
                {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
                {2, 0}, {-2, 0}, {0, 2}, {0, -2},
                {2, 1}, {2, -1}, {-2, 1}, {-2, -1},
                {1, 2}, {-1, 2}, {1, -2}, {-1, -2}
        };
        int start = random.nextInt(offsets.length);
        Location botLoc = bot.getLocation();
        for (int i = 0; i < offsets.length; i++) {
            int[] off = offsets[(start + i) % offsets.length];
            int x = px + off[0];
            int z = pz + off[1];
            Block spot;
            Block centerBlock;
            if (forAnchor) {
                spot = world.getBlockAt(x, py, z);
                // An anchor goes on solid ground at the player's feet level.
                if (!spot.isEmpty() || !spot.getRelative(0, -1, 0).getType().isSolid()) {
                    continue;
                }
                if (!spot.getRelative(0, 1, 0).isEmpty()) {
                    continue;
                }
                centerBlock = spot;
            } else {
                spot = world.getBlockAt(x, py - 1, z);
                // Obsidian replaces the top ground block next to the player.
                if (!spot.getType().isSolid() || spot.getType().getHardness() < 0) {
                    continue;
                }
                if (!spot.getRelative(0, 1, 0).isEmpty() || !spot.getRelative(0, 2, 0).isEmpty()) {
                    continue;
                }
                centerBlock = spot.getRelative(0, 1, 0);
            }
            // Do not place inside the bot itself.
            if (centerBlock.equals(botLoc.getBlock())
                    || centerBlock.equals(botLoc.clone().add(0, 1, 0).getBlock())) {
                continue;
            }
            // Vanilla block reach is 4.5 blocks from the eyes to the block box.
            if (!withinBlockReach(spot)) {
                continue;
            }
            return spot;
        }
        return null;
    }

    /** Counts down a placed crystal or anchor, then blows it up when the bot is clear. */
    private void tickFuse() {
        if (fuseSpot == null) {
            return;
        }
        if (fuseTicks > 0) {
            fuseTicks--;
            if (fuseAnchor && fuseBlock != null && fuseBlock.getType() == Material.RESPAWN_ANCHOR) {
                int want = Math.min(4, (fuseTotal - fuseTicks) / 2);
                if (want > fuseCharges) {
                    fuseCharges = want;
                    setAnchorCharges(fuseBlock, fuseCharges);
                    world.playSound(fuseSpot, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE,
                            0.9f, 0.75f + 0.15f * fuseCharges);
                    world.spawnParticle(Particle.REVERSE_PORTAL, fuseSpot, 10, 0.25, 0.25, 0.25, 0.02);
                    bot.swingMainHand();
                }
            }
            if (fuseTicks > 0) {
                return;
            }
        }
        boolean playerNear = player.getLocation().distanceSquared(fuseSpot) <= 36.0
                && explosionExposure(fuseSpot, player) > 0.0;
        if (!playerNear && fuseGrace < 8) {
            fuseGrace++;
            fuseTicks = 1;
            return;
        }
        Location center = fuseSpot;
        Block block = fuseBlock;
        boolean anchor = fuseAnchor;
        EnderCrystal crystal = fuseCrystal;
        fuseSpot = null;
        fuseBlock = null;
        fuseCrystal = null;
        fuseGrace = 0;
        fuseCharges = 0;
        fuseTotal = 0;
        retreatTicks = 0;
        if (playerNear) {
            // End crystal power 6, respawn anchor power 5, as in vanilla. The
            // crystal is the explosion source, not the bot, so the blast can
            // hurt the bot too, just like a player who stays too close.
            world.createExplosion(center, anchor ? 5.0f : 6.0f, false, false, crystal);
            absorbExternalVelocity();
        }
        if (crystal != null && crystal.isValid()) {
            crystal.remove();
        }
        if (anchor && block != null) {
            block.setType(Material.AIR, false);
            world.playSound(center, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8f, 1.0f);
        }
    }

    /**
     * Vanilla explosion exposure: ray traces from the centre to points across
     * the entity box, legs included. Returns the share of points in view.
     */
    private static double explosionExposure(Location center, Entity entity) {
        World w = center.getWorld();
        if (w == null || entity == null) {
            return 0.0;
        }
        BoundingBox box = entity.getBoundingBox();
        double stepX = 1.0 / ((box.getMaxX() - box.getMinX()) * 2.0 + 1.0);
        double stepY = 1.0 / ((box.getMaxY() - box.getMinY()) * 2.0 + 1.0);
        double stepZ = 1.0 / ((box.getMaxZ() - box.getMinZ()) * 2.0 + 1.0);
        double offsetX = (1.0 - Math.floor(1.0 / stepX) * stepX) / 2.0;
        double offsetZ = (1.0 - Math.floor(1.0 / stepZ) * stepZ) / 2.0;
        if (stepX < 0.0 || stepY < 0.0 || stepZ < 0.0) {
            return 0.0;
        }
        Vector target = center.toVector();
        int seen = 0;
        int total = 0;
        for (double fx = 0.0; fx <= 1.0; fx += stepX) {
            for (double fy = 0.0; fy <= 1.0; fy += stepY) {
                for (double fz = 0.0; fz <= 1.0; fz += stepZ) {
                    double x = box.getMinX() + (box.getMaxX() - box.getMinX()) * fx + offsetX;
                    double y = box.getMinY() + (box.getMaxY() - box.getMinY()) * fy;
                    double z = box.getMinZ() + (box.getMaxZ() - box.getMinZ()) * fz + offsetZ;
                    Location point = new Location(w, x, y, z);
                    Vector direction = target.clone().subtract(point.toVector());
                    double length = direction.length();
                    if (length < 1.0E-6) {
                        seen++;
                    } else {
                        direction.multiply(1.0 / length);
                        if (w.rayTraceBlocks(point, direction, length, FluidCollisionMode.NEVER, true) == null) {
                            seen++;
                        }
                    }
                    total++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) seen / total;
    }

    /** TNT cart PvP: place a rail next to the player, light a TNT minecart and back away. */
    private void tryTntCart(double distance) {
        if (cartCooldown > 0 || fuseSpot != null || cartSpot != null) {
            return;
        }
        if (tntCartsLeft <= 0 || railsLeft <= 0) {
            return;
        }
        if (distance > 4.5 || distance < 0.5) {
            return;
        }
        if (!bot.hasLineOfSight(player)) {
            return;
        }
        Block spot = findCrystalSpot(true);
        if (spot == null) {
            return;
        }
        placedBlocks.put(spot, spot.getType());
        spot.setType(Material.RAIL, false);
        world.playSound(spot.getLocation().add(0.5, 0.5, 0.5),
                Material.RAIL.createBlockData().getSoundGroup().getPlaceSound(), 0.9f, 0.9f);
        bot.swingMainHand();
        Location spawnLoc = spot.getLocation().add(0.5, 0.0625, 0.5);
        Entity spawned = world.spawnEntity(spawnLoc, EntityType.TNT_MINECART);
        if (!(spawned instanceof ExplosiveMinecart cart)) {
            if (spawned != null) {
                spawned.remove();
            }
            spot.setType(Material.AIR, false);
            placedBlocks.remove(spot);
            return;
        }
        fuseCart = cart;
        cartSpot = spot.getLocation().add(0.5, 0.5, 0.5);
        cartTicks = 24;
        cartGrace = 0;
        railsLeft--;
        tntCartsLeft--;
        world.playSound(cartSpot, Sound.ENTITY_TNT_PRIMED, 1.0f, 1.0f);
        retreatTicks = cartTicks + 18;
        itemRation = 20;
        cartCooldown = 55 + random.nextInt(20);
    }

    /** Counts down a lit TNT minecart, then blows it up when the bot is clear. */
    private void tickTntCart() {
        if (cartSpot == null) {
            return;
        }
        if (fuseCart == null || !fuseCart.isValid()) {
            fuseCart = null;
            cartSpot = null;
            return;
        }
        if (cartTicks > 0) {
            cartTicks--;
            if (cartTicks % 3 == 0) {
                world.spawnParticle(Particle.SMOKE, cartSpot, 4, 0.2, 0.2, 0.2, 0.01);
            }
            if (cartTicks > 0) {
                return;
            }
        }
        Location center = fuseCart.getLocation().add(0, 0.5, 0);
        ExplosiveMinecart source = fuseCart;
        fuseCart = null;
        cartSpot = null;
        cartGrace = 0;
        retreatTicks = 0;
        // A lit TNT minecart explodes with the power of TNT. The cart is the
        // source, so the blast can hurt the bot too.
        world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.0f);
        world.createExplosion(center, 4.0f, false, false, source);
        if (source != null && source.isValid()) {
            source.remove();
        }
        absorbExternalVelocity();
    }

    /** Shows anchor charges as glowstone is used, like the block does in game. */
    private static void setAnchorCharges(Block block, int charges) {
        if (block.getType() == Material.RESPAWN_ANCHOR && block.getBlockData() instanceof RespawnAnchor data) {
            data.setCharges(Math.max(0, Math.min(data.getMaximumCharges(), charges)));
            block.setBlockData(data, false);
        }
    }

    /** Starts a bow draw, like a player holding the right button. */
    private void startBowDraw() {
        if (arrows <= 0) {
            return;
        }
        drawingBow = true;
        bowDrawTicks = 0;
        // Weaker levels release a little early; strong levels pull the bow full.
        int skill = (int) Math.round(difficulty.prediction() * 5.0);
        bowDrawGoal = Math.max(10, Math.min(20, 15 + skill + random.nextInt(2)));
        showBow(true);
    }

    private void cancelBowDraw() {
        drawingBow = false;
        bowDrawTicks = 0;
        showBow(false);
    }

    /** Shows a bow in the bot's main hand while it draws. */
    private void showBow(boolean show) {
        if (bot == null || !bot.isValid() || bot.getEquipment() == null) {
            return;
        }
        if (show) {
            if (!bowShown && !pickaxeShown) {
                axeShown = false;
                bowShown = true;
                bot.getEquipment().setItemInMainHand(new ItemStack(Material.BOW));
            }
        } else if (bowShown) {
            bowShown = false;
            if (botMainHand != null) {
                bot.getEquipment().setItemInMainHand(botMainHand.clone());
            }
        }
    }

    private void shoot(double distance, int drawTicks) {
        Location eye = botEye();
        // Vanilla bow power curve: a draw of t ticks (0..20) gives power
        // (t^2 + 2t) / 3, where t = drawTicks / 20. A full draw is power 1.0.
        double t = Math.max(0.05, Math.min(1.0, drawTicks / 20.0));
        double power = Math.max(0.1, Math.min(1.0, (t * t + 2.0 * t) / 3.0));
        double speed = 3.0 * power;
        // Lead the shot by how long the arrow takes to fly, matched to skill.
        double travelTicks = distance / Math.max(0.5, speed);
        boolean perfect = perfectShots();
        double lead = perfect ? travelTicks
                : travelTicks * (0.25 + 0.75 * difficulty.prediction());
        Learner.Profile profile = profile();
        if (!perfect && profile != null && profile.known() && difficulty.learning() > 0.0) {
            lead += Math.min(2.0, profile.sprintRate * 2.0) * difficulty.learning();
        }
        Vector target = player.getEyeLocation().toVector()
                .add(player.getVelocity().clone().multiply(lead));
        Vector aim = target.subtract(eye.toVector());
        if (aim.lengthSquared() < 1.0E-6) {
            return;
        }
        aim.normalize();
        // A player does not aim perfectly either; the aim error and the vanilla
        // bow spread make weak levels miss more arrows.
        double error = perfect ? 0.0 : difficulty.aimErrorDegrees();
        Vector right = aim.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1.0E-4) {
            right = new Vector(1, 0, 0);
        }
        right.normalize();
        Vector up = right.clone().crossProduct(aim).normalize();
        double yawError = Math.toRadians((random.nextDouble() - 0.5) * 2.0 * error);
        double pitchError = Math.toRadians((random.nextDouble() - 0.5) * error);
        aim.add(right.multiply(Math.tan(yawError)))
                .add(up.multiply(Math.tan(pitchError)))
                .normalize();
        // Gravity drop over the distance. A slow arrow needs more arc.
        double arc = 0.02 * (3.0 / Math.max(0.5, speed)) * (3.0 / Math.max(0.5, speed));
        aim.add(new Vector(0, distance * arc, 0));
        if (aim.lengthSquared() < 1.0E-6) {
            return;
        }
        aim.normalize();
        if (arrows <= 0) {
            return;
        }
        arrows--;
        // Minecraft multiplies arrow base damage by its speed. With base 3.0 a
        // full draw (speed 3.0) does about 9 damage before armor, like vanilla.
        // A shorter draw is slower and does less damage.
        Arrow arrow = world.spawnArrow(eye, aim, (float) speed, perfect ? 0.0f : 1.0f);
        arrow.setShooter(bot);
        arrow.setDamage(3.0);
        if (perfect) {
            guidedArrows.add(arrow);
        }
        world.playSound(eye, Sound.ENTITY_ARROW_SHOOT, 1.0f, 0.8f + 0.4f * (float) power);
        // After the shot, the bot waits a short time before the next draw;
        // lower levels wait longer.
        attackCooldown = Math.max(4, difficulty.attackCooldownTicks() / 2) + random.nextInt(4);
        idleTicks = 0;
    }

    /** True on the unbeatable setting: its shots have no error and do not miss. */
    private boolean perfectShots() {
        return unbeatable();
    }

    /** Unbeatable arrows steer onto the player until they hit. */
    private void guideArrows() {
        if (guidedArrows.isEmpty()) {
            return;
        }
        for (int i = guidedArrows.size() - 1; i >= 0; i--) {
            Arrow arrow = guidedArrows.get(i);
            if (arrow == null || !arrow.isValid() || arrow.isDead()
                    || !player.isOnline() || player.isDead()) {
                guidedArrows.remove(i);
                continue;
            }
            double speed = arrow.getVelocity().length();
            if (speed < 0.05) {
                guidedArrows.remove(i);
                continue;
            }
            Location loc = arrow.getLocation();
            Vector center = boxCenter(player.getBoundingBox());
            Vector to = center.clone().subtract(loc.toVector());
            double ticks = to.length() / Math.max(0.5, speed);
            Vector target = center.clone()
                    .add(player.getVelocity().clone().multiply(ticks));
            Vector aim = target.subtract(loc.toVector());
            if (aim.lengthSquared() > 1.0E-6) {
                arrow.setVelocity(aim.normalize().multiply(speed));
            }
        }
    }

    private void tryHeal() {
        if (useTicks > 0 || healCooldown > 0 || bot.getHealth() > bot.getMaxHealth() * 0.55) {
            return;
        }
        if (drawingBow) {
            cancelBowDraw();
        }
        if (potions > 0) {
            potions--;
            useTicks = 32;
            useKind = 1;
            world.playSound(bot.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.0f);
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot drinks a healing potion..."));
            return;
        }
        if (apples > 0) {
            apples--;
            useTicks = 32;
            useKind = 2;
            world.playSound(bot.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.0f, 1.0f);
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot eats a golden apple..."));
        }
    }

    /** The heal lands after the 32-tick use time, like a player using the item. */
    private void finishUse() {
        int kind = useKind;
        useKind = 0;
        if (kind == 1) {
            // A strong healing potion heals 8 health, like it does for a player.
            bot.setHealth(Math.min(bot.getMaxHealth(), bot.getHealth() + 8.0));
            healCooldown = 100;
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot drank a healing potion."));
        } else if (kind == 2) {
            // A golden apple heals 4 health and adds 4 absorption.
            bot.setHealth(Math.min(bot.getMaxHealth(), bot.getHealth() + 4.0));
            bot.setAbsorptionAmount(Math.min(8.0, bot.getAbsorptionAmount() + 4.0));
            healCooldown = 140;
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot ate a golden apple."));
        } else if (kind == 3) {
            bot.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 240, 1, true, true, true));
            buffCooldown = 100;
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot gained strength."));
        } else if (kind == 4) {
            bot.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 240, 1, true, true, true));
            buffCooldown = 100;
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot gained speed."));
        }
    }

    /** Unbeatable-only items: fishing rod pulls, cobwebs, lava, slowness, pearls. */
    private void tryItems(double distance) {
        if (!unbeatable() || itemRation > 0) {
            return;
        }
        if (pearlCooldown > 0) {
            pearlCooldown--;
        }
        if (rodCooldown > 0) {
            rodCooldown--;
        }
        if (trapCooldown > 0) {
            trapCooldown--;
        }
        // Ender pearl: only from the kit, and only to reach high ground.
        if (pearlCooldown == 0 && pearls > 0 && distance > 4.0) {
            Location spot = findHighSpot();
            if (spot != null) {
                Location from = bot.getLocation();
                bot.teleport(spot);
                velX = 0;
                velY = 0;
                velZ = 0;
                onGround = true;
                fallDistance = 0;
                pearls--;
                pearlCooldown = 120;
                itemRation = 30;
                world.spawnParticle(Particle.PORTAL, from.add(0, 1, 0), 24, 0.3, 0.5, 0.3, 0.2);
                world.spawnParticle(Particle.PORTAL, spot.clone().add(0, 1, 0), 24, 0.3, 0.5, 0.3, 0.2);
                world.playSound(spot, Sound.ENTITY_ENDER_PEARL_THROW, 0.9f, 1.0f);
            }
        }
        if (itemRation > 0) {
            return;
        }
        // Fishing rod: pull the player back into combo range.
        if (rodUses > 0 && rodCooldown == 0 && distance > 3.0 && distance < 8.0
                && bot.hasLineOfSight(player)) {
            Vector pull = bot.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0);
            if (pull.lengthSquared() > 1.0E-4) {
                pull.normalize().multiply(0.9);
                Vector current = player.getVelocity();
                player.setVelocity(new Vector(current.getX() / 2.0 + pull.getX(),
                        Math.max(current.getY(), 0.22), current.getZ() / 2.0 + pull.getZ()));
                rodUses--;
                rodCooldown = 60;
                itemRation = 30;
                world.playSound(bot.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.9f, 1.0f);
            }
        }
        if (itemRation > 0) {
            return;
        }
        if (trapCooldown == 0 && distance < 8.0 && bot.hasLineOfSight(player)) {
            if (distance >= 2.2 && distance < 4.2 && cobwebs > 0 && tryPlaceTrap(Material.COBWEB)) {
                cobwebs--;
                trapCooldown = 140;
                itemRation = 40;
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2, true, true, true));
            } else if (distance >= 2.2 && distance < 4.2 && lavaBuckets > 0 && tryPlaceTrap(Material.LAVA)) {
                lavaBuckets--;
                trapCooldown = 160;
                itemRation = 40;
            } else if (distance >= 3.0 && slownessPotions > 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2, true, true, true));
                slownessPotions--;
                trapCooldown = 140;
                itemRation = 40;
                Location eyes = botEye();
                world.spawnParticle(Particle.BLOCK, eyes, 10, 0.1, 0.1, 0.1, 0.0,
                        Material.SLIME_BLOCK.createBlockData());
                world.playSound(eyes, Sound.ENTITY_SPLASH_POTION_BREAK, 1.0f, 1.0f);
            }
        }
    }

    /** Places a trap block at the player's feet if the spot allows it. */
    private boolean tryPlaceTrap(Material material) {
        Block feet = player.getLocation().getBlock();
        if (!feet.isEmpty() || !withinBlockReach(feet)) {
            Block above = feet.getRelative(0, 1, 0);
            if (feet.getType() == Material.LAVA) {
                return false;
            }
            feet = player.getLocation().getBlock();
            if (!feet.isEmpty()) {
                if (!above.isEmpty()) {
                    return false;
                }
                feet = above;
            }
        }
        if (!feet.isEmpty() || !withinBlockReach(feet)) {
            return false;
        }
        if (material == Material.LAVA && bot.getLocation().distanceSquared(feet.getLocation().add(0.5, 0.5, 0.5)) < 9.0) {
            return false;
        }
        placedBlocks.put(feet, feet.getType());
        feet.setType(material, false);
        world.playSound(feet.getLocation(), material == Material.LAVA
                ? Sound.ITEM_BUCKET_EMPTY_LAVA : Sound.BLOCK_COBWEB_PLACE, 0.9f, 1.0f);
        return true;
    }

    /** Finds solid ground 2 to 7 blocks above the player for a pearl landing. */
    private Location findHighSpot() {
        World w = bot.getWorld();
        Location pl = player.getLocation();
        Location best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double horiz = Math.hypot(dx, dz);
                if (horiz < 1.5 || horiz > 6.0) {
                    continue;
                }
                int x = pl.getBlockX() + dx;
                int z = pl.getBlockZ() + dz;
                for (int dy = 2; dy <= 7; dy++) {
                    int y = pl.getBlockY() + dy;
                    if (y + 2 >= w.getMaxHeight()) {
                        continue;
                    }
                    Block ground = w.getBlockAt(x, y - 1, z);
                    Block at = w.getBlockAt(x, y, z);
                    Block above = w.getBlockAt(x, y + 1, z);
                    if (!ground.getType().isSolid() || !at.isEmpty() || !above.isEmpty()) {
                        continue;
                    }
                    double score = horiz + Math.abs(dy - 3) * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = new Location(w, x + 0.5, y, z + 0.5, bot.getYaw(), bot.getPitch());
                    }
                }
            }
        }
        return best;
    }

    /** Drinks strength and speed potions when the player backs off. */
    private void tryBuffs() {
        if (!unbeatable() || useTicks > 0 || buffCooldown > 0 || itemRation > 0 || drawingBow) {
            return;
        }
        // Ration buffs: drink only while the player is far away.
        if (horizontalDistance() < 5.0 || horizontalDistance() > 12.0) {
            return;
        }
        if (strengthPotions > 0 && bot.getPotionEffect(PotionEffectType.STRENGTH) == null) {
            strengthPotions--;
            useTicks = 32;
            useKind = 3;
            itemRation = 40;
            world.playSound(bot.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.0f);
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot drinks a potion of strength..."));
            return;
        }
        if (speedPotions > 0 && bot.getPotionEffect(PotionEffectType.SPEED) == null) {
            speedPotions--;
            useTicks = 32;
            useKind = 4;
            itemRation = 40;
            world.playSound(bot.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.0f);
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot drinks a potion of swiftness..."));
        }
    }

    /** True on the unbeatable setting: combos, high ground and every item. */
    private boolean unbeatable() {
        return "unbeatable".equalsIgnoreCase(difficulty.id()) || difficulty.prediction() >= 1.0;
    }

    /** Bow use: ranged kits always, unbeatable bots with any kit, and only with arrows left. */
    private boolean usesRanged() {
        return arrows > 0 && (kit.ranged() || (unbeatable() && kitBow));
    }

    /** The fastest hit the weapon allows, the same as for a player. */
    private int minHitCooldown() {
        int floor = kit.hitCooldownTicks() > 0 ? kit.hitCooldownTicks() : kit.attackSpeedTicks();
        return Math.max(1, floor);
    }

    /** Hit speed: the difficulty can click slower, but never faster than the weapon. */
    private int hitCooldown() {
        int base = Math.max(minHitCooldown(), difficulty.attackCooldownTicks());
        Learner.Profile profile = profile();
        if (profile != null && profile.known() && difficulty.learning() > 0.0) {
            int tempo = (int) Math.max((double) minHitCooldown(), Math.round(profile.avgHitInterval));
            if (tempo < base) {
                base = (int) Math.round(base + (tempo - base) * difficulty.learning() * 0.6);
            }
        }
        return Math.max(minHitCooldown(), base);
    }

    // --- incoming damage --------------------------------------------------

    /** Called when the player hits the bot with a melee weapon or a projectile. */
    public void onPlayerHit(Player attacker, boolean projectile) {
        idleTicks = 0;
        if (lastHitTick > 0) {
            hitIntervalSum += ticks - lastHitTick;
            playerHits++;
        }
        lastHitTick = ticks;
        totalHits++;
        if (projectile) {
            bowHits++;
        } else {
            meleeHits++;
            if (attacker != null && !attacker.isOnGround()
                    && attacker.getVelocity().getY() < 0.0) {
                critHits++;
            }
        }
        // Good players change their strafe direction at once after they get hit.
        if (difficulty.prediction() >= 0.5
                && random.nextDouble() < 0.35 * difficulty.prediction()) {
            strafeTimer = Math.min(strafeTimer, 2);
        }
    }

    /** The player knocked the bot back; a zombie without AI does not get vanilla knockback. */
    public void knockbackFrom(Player attacker) {
        Vector direction = bot.getLocation().toVector()
                .subtract(attacker.getLocation().toVector()).setY(0);
        if (direction.lengthSquared() < 1.0E-4) {
            direction = new Vector(0, 0, 1);
        }
        direction.normalize();
        // The same knockback a player would get: 0.4, plus 0.4 when the
        // attacker is sprinting, plus 0.5 per Knockback level. The old
        // velocity is halved first.
        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        int knockbackLevel = weapon == null ? 0 : weapon.getEnchantmentLevel(Enchantment.KNOCKBACK);
        double strength = KNOCKBACK + (attacker.isSprinting() ? KNOCKBACK : 0.0)
                + 0.5 * knockbackLevel;
        AttributeInstance resistance = bot.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            strength *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        double oldVelY = velY;
        velX = velX / 2.0 + direction.getX() * strength;
        velZ = velZ / 2.0 + direction.getZ() * strength;
        if (onGround) {
            velY = Math.min(0.4, oldVelY / 2.0 + strength);
            onGround = false;
        }
    }

    /** Arrow hit: a small push in the arrow's direction, like vanilla, plus Punch. */
    public void knockbackFromProjectile(double dirX, double dirZ, double strength, boolean sprinting,
            int punchLevel) {
        double dx = dirX;
        double dz = dirZ;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4) {
            return;
        }
        dx /= len;
        dz /= len;
        double push = strength + (sprinting ? 0.1 : 0.0) + 0.5 * punchLevel;
        AttributeInstance resistance = bot.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            push *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        velX = velX / 2.0 + dx * push;
        velZ = velZ / 2.0 + dz * push;
    }

    /** @return true while the bot's own calculated hit is being applied */
    public boolean isApplyingHit() {
        return applyingHit;
    }

    /** True when the player holds a raised shield towards the bot. */
    private boolean playerShieldBlocks() {
        if (!player.isBlocking() || player.getCooldown(Material.SHIELD) > 0) {
            return false;
        }
        Vector toBot = botEye().toVector().subtract(player.getEyeLocation().toVector()).setY(0);
        Vector look = player.getEyeLocation().getDirection().setY(0);
        if (toBot.lengthSquared() < 1.0E-4 || look.lengthSquared() < 1.0E-4) {
            return true;
        }
        return look.normalize().dot(toBot.normalize()) > 0.15;
    }

    /** True when the bot currently holds its axe to break a shield. */
    private boolean botUsesAxe() {
        return axeShown && botAxe != null;
    }

    /** True when the kit gives the bot an axe to break shields. */
    private boolean hasAxe() {
        return botAxe != null;
    }

    private static boolean isAxeItem(Material material) {
        return switch (material) {
            case WOODEN_AXE, STONE_AXE, IRON_AXE, GOLDEN_AXE, DIAMOND_AXE, NETHERITE_AXE -> true;
            default -> false;
        };
    }

    /** Shows the kit axe in the main hand while the bot breaks a shield. */
    private void showAxe(boolean show) {
        if (bot == null || !bot.isValid() || bot.getEquipment() == null || botAxe == null) {
            return;
        }
        if (show) {
            if (!axeShown) {
                pickaxeShown = false;
                bowShown = false;
                axeShown = true;
                bot.getEquipment().setItemInMainHand(botAxe.clone());
            }
        } else if (axeShown) {
            axeShown = false;
            if (botMainHand != null) {
                bot.getEquipment().setItemInMainHand(botMainHand.clone());
            }
        }
    }

    /** Raises or lowers the bot's shield to show the guard animation. */
    private void syncShield() {
        if (bot == null || !bot.isValid()) {
            return;
        }
        boolean guard = guarding() && bot.getEquipment() != null
                && bot.getEquipment().getItemInOffHand().getType() == Material.SHIELD;
        if (guard && !shieldRaised) {
            bot.startUsingItem(EquipmentSlot.OFF_HAND);
            shieldRaised = true;
        } else if (!guard && shieldRaised) {
            bot.clearActiveItem();
            shieldRaised = false;
        }
    }

    /** Shield guard: the bot blocks between its own hits on advanced and up, when the player is close. */
    public boolean guarding() {
        if (!kit.shield() || difficulty.prediction() < 0.5 || shieldDisabledTicks > 0) {
            return false;
        }
        if (unbeatable()) {
            // Unbeatable: keep the shield up and block every incoming hit while it is usable.
            return true;
        }
        if (attackCooldown <= 4 || useTicks > 0 || drawingBow) {
            return false;
        }
        return horizontalDistance() < 4.2;
    }

    /** True on the unbeatable setting: perfect aim, always crits, blocks every shot. */
    public boolean godlike() {
        return unbeatable();
    }

    /** True when a raised shield faces the hit, as in vanilla: the front arc only. */
    public boolean botBlocksHit(Entity source) {
        if (!guarding() || source == null) {
            return false;
        }
        if (unbeatable()) {
            // Block from every side: the shield covers every shot that is not an axe.
            return true;
        }
        Vector look = botEye().getDirection().setY(0);
        Location from = source.getLocation().add(0, source.getHeight() * 0.5, 0);
        Vector to = from.toVector().subtract(botEye().toVector()).setY(0);
        if (look.lengthSquared() < 1.0E-4 || to.lengthSquared() < 1.0E-4) {
            return true;
        }
        return look.normalize().dot(to.normalize()) > 0.0;
    }

    /** A blocked hit costs no health. An axe also disables the shield for 5 seconds. */
    public void onBlockedHit(boolean axe) {
        if (world == null || bot == null) {
            return;
        }
        world.playSound(bot.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
        if (axe) {
            shieldDisabledTicks = 100;
            if (shieldRaised) {
                bot.clearActiveItem();
                shieldRaised = false;
            }
            world.playSound(bot.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
            player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot's shield is disabled for 5 seconds."));
        }
    }

    /** @return true when a totem saved the bot from a killing hit */
    public boolean useTotem() {
        if (totems <= 0) {
            return false;
        }
        totems--;
        // Vanilla totem: 1 health, all old effects cleared, then Regeneration II
        // (45 s), Absorption II (5 s) and Fire Resistance I (40 s).
        for (PotionEffect effect : new ArrayList<>(bot.getActivePotionEffects())) {
            bot.removePotionEffect(effect.getType());
        }
        bot.setHealth(1.0);
        bot.setAbsorptionAmount(0.0);
        bot.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 900, 1, true, true, true));
        bot.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100, 1, true, true, true));
        bot.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 800, 0, true, true, true));
        bot.setFireTicks(0);
        world.playSound(bot.getLocation(), Sound.ITEM_TOTEM_USE, 1.0f, 1.0f);
        player.sendActionBar(Msg.of("&8[&cObot&8] &7The bot used a totem of undying."));
        return true;
    }

    public boolean isGuarding() {
        return guarding();
    }

    // --- observation ------------------------------------------------------

    private void sample(double distance) {
        Vector velocity = player.getVelocity();
        Vector horizontal = new Vector(velocity.getX(), 0, velocity.getZ());
        if (horizontal.lengthSquared() > 0.0025) {
            Vector right = rightOf(player.getYaw());
            double dot = horizontal.normalize().dot(right);
            if (dot > 0.25) {
                rightSamples++;
            } else if (dot < -0.25) {
                leftSamples++;
            }
        }
        if (!player.isOnGround() && velocity.getY() > 0.05) {
            jumpSamples++;
        }
        if (player.isSprinting()) {
            sprintSamples++;
        }
        distanceSum += distance;
        samples++;
    }

    private static Vector rightOf(float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        return new Vector(-Math.cos(yaw), 0, -Math.sin(yaw));
    }

    private Learner.Observation observation() {
        if (samples <= 0) {
            return Learner.Observation.empty();
        }
        int strafeTotal = leftSamples + rightSamples;
        double left = strafeTotal == 0 ? 0.5 : (double) leftSamples / strafeTotal;
        double right = strafeTotal == 0 ? 0.5 : (double) rightSamples / strafeTotal;
        double hitInterval = playerHits == 0 ? 20.0 : (double) hitIntervalSum / playerHits;
        double critRate = meleeHits == 0 ? 0.0 : (double) critHits / meleeHits;
        double bowRate = totalHits == 0 ? 0.0 : (double) bowHits / totalHits;
        return new Learner.Observation(samples, left, right,
                (double) jumpSamples / samples, (double) sprintSamples / samples,
                distanceSum / samples, hitInterval, playerHits, critRate, bowRate);
    }

    // --- scoreboard -------------------------------------------------------

    private void createScoreboard() {
        if (!plugin.settings().scoreboard()) {
            return;
        }
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return;
        }
        scoreboard = manager.getNewScoreboard();
        objective = scoreboard.registerNewObjective("obot", Criteria.DUMMY,
                Msg.of("&8[&cObot&8] &7" + arenaId));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        player.setScoreboard(scoreboard);
    }

    private void updateScoreboard() {
        if (objective == null || scoreboard == null) {
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("&7Kit: " + kit.displayName());
        lines.add("&7Level: " + difficulty.displayName());
        lines.add("&e");
        lines.add("&cBot &f" + bar(bot.getHealth(), bot.getMaxHealth()));
        lines.add("&f" + String.format("%.1f", bot.getHealth()) + "&7/&f"
                + String.format("%.0f", bot.getMaxHealth()) + " &7hp");
        lines.add("&aYou &f" + bar(player.getHealth(), player.getMaxHealth()));
        lines.add("&7Your hits: &f" + playerHits);
        lines.add("&8&m              ");
        lines.add("&7Say &f/obot stop");
        for (int i = 0; i < lines.size(); i++) {
            String entry = org.bukkit.ChatColor.translateAlternateColorCodes('&', lines.get(i))
                    + "\u00A7" + Integer.toHexString(i % 16);
            String old = scoreLines.put(i, entry);
            if (old != null && !old.equals(entry)) {
                scoreboard.resetScores(old);
            }
            objective.getScore(entry).setScore(lines.size() - i);
        }
    }

    private void clearScoreboard() {
        if (scoreboard != null && player.isOnline()) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager != null) {
                player.setScoreboard(manager.getMainScoreboard());
            }
        }
        scoreboard = null;
        objective = null;
        scoreLines.clear();
    }

    private static String bar(double value, double max) {
        int filled = (int) Math.round(10.0
                * (max <= 0 ? 0.0 : Math.max(0.0, Math.min(1.0, value / max))));
        return "&a" + "|".repeat(filled) + "&8" + "|".repeat(10 - filled);
    }

    /** Unbeatable bots flicker their name to "matt" a few times at the start. */
    private void updateBotName() {
        if (!unbeatable() || bot == null || !bot.isValid() || ticks > 70) {
            return;
        }
        boolean matt = ticks >= 10 && ticks < 62 && ((ticks - 10) % 20) < 6;
        bot.customName(Msg.of(matt ? "&cmatt" : plugin.settings().botName()));
    }

    private void showStatus() {
        double health = bot.getHealth();
        double max = bot.getMaxHealth();
        player.sendActionBar(Msg.of("&c" + plugin.settings().botName() + " &7"
                + String.format("%.1f", health) + "/" + String.format("%.0f", max) + " &8| &7"
                + difficulty.displayName() + " &8| &7" + kit.displayName()));
    }

    // --- end --------------------------------------------------------------

    public void finish(Outcome outcome) {
        if (finished) {
            return;
        }
        finished = true;
        double playerHpLeft = player.isOnline() ? player.getHealth() : 0.0;
        double botHpLeft = bot != null && bot.isValid() ? bot.getHealth() : 0.0;
        if (fuseCrystal != null && fuseCrystal.isValid()) {
            fuseCrystal.remove();
        }
        fuseSpot = null;
        fuseCrystal = null;
        if (fuseCart != null && fuseCart.isValid()) {
            fuseCart.remove();
        }
        fuseCart = null;
        cartSpot = null;
        stopMining();
        if (bot != null && bot.isValid()) {
            bot.remove();
        }
        restoreBlocks();
        if (!summoned && plugin.settings().clearArenaItems() && world != null) {
            // Remove what the duel dropped, but keep items that were already here.
            for (Item item : world.getEntitiesByClass(Item.class)) {
                if (!originalItems.contains(item.getUniqueId())) {
                    item.remove();
                }
            }
        }
        restorePlayer();
        clearScoreboard();
        // The saved spot may be in the air (for example after a fall or a respawn):
        // put the player on the ground there, so they do not fall when they come back.
        Location back = safeReturn();
        // Move the player out before the arena world can unload.
        if (!summoned && plugin.settings().returnPlayer() && player.isOnline() && !player.isDead()
                && outcome != Outcome.BOT_WON) {
            player.teleport(back);
            player.setFallDistance(0.0f);
        }
        if (player.isOnline() && !player.isDead()) {
            player.setFireTicks(0);
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
        }
        plugin.bots().unregister(this);
        if (worldName != null) {
            plugin.arenas().releaseDuel(worldName);
        }

        switch (outcome) {
            case PLAYER_WON -> {
                player.sendMessage(Msg.of("&8[&cObot&8] &aYou beat the bot. Well fought."));
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            }
            case BOT_WON -> player.sendMessage(Msg.of("&8[&cObot&8] &cThe bot won this duel."));
            case ABORTED -> player.sendMessage(Msg.of("&8[&cObot&8] &7The duel ended."));
        }
        if (outcome != Outcome.ABORTED && player.isOnline()) {
            String where = summoned ? "" : " &7in &f" + arenaId;
            player.sendMessage(Msg.of("&8[&cObot&8] &7Battle report: &f" + kit.displayName()
                    + where + " &7- &f" + String.format("%.1f", ticks / 20.0)
                    + "&7s, hits &f" + playerHits + "&7/&f" + botHits
                    + "&7, HP left &f" + String.format("%.1f", playerHpLeft)
                    + "&7/&f" + String.format("%.1f", botHpLeft)));
            if (!plugin.bots().isAuto(player.getUniqueId())) {
                player.sendMessage(Msg.of("&8[&cObot&8] &eNext test: &f" + nextTest(outcome)));
            }
        }

        boolean unlockedNow = outcome != Outcome.ABORTED
                && plugin.unlocks().record(player.getUniqueId(), difficulty.id(),
                        outcome == Outcome.PLAYER_WON);
        if (unlockedNow && player.isOnline()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &aYou beat the second hardest bot twice in a row! "
                    + "The unbeatable difficulty is now unlocked."));
        } else if (outcome == Outcome.PLAYER_WON && player.isOnline()
                && !plugin.unlocks().isUnlocked(player.getUniqueId())) {
            String second = plugin.settings().secondHardestId();
            if (second != null && second.equalsIgnoreCase(difficulty.id())) {
                int streak = plugin.unlocks().streak(player.getUniqueId());
                player.sendMessage(Msg.of("&8[&cObot&8] &7Win streak against &f"
                        + difficulty.displayName() + "&7: &f" + streak + "/"
                        + UnlockManager.WINS_NEEDED + "&7. Win once more in a row to unlock the next difficulty."));
            }
        }
        plugin.learner().record(player.getUniqueId(), player.getName(),
                observation(), outcome == Outcome.PLAYER_WON,
                outcome != Outcome.ABORTED,
                plugin.settings().learningEnabled() ? difficulty.learning() : 0.0,
                plugin.settings().pointsFor(difficulty.id()));
        plugin.learner().save();
        if (outcome == Outcome.BOT_WON && !summoned) {
            plugin.bots().setReturnLocation(player.getUniqueId(), back);
        }
        if (outcome == Outcome.PLAYER_WON && player.isOnline()) {
            plugin.economy().recordBotKill(player,
                    EconomyManager.BOT_KILL_BASE * plugin.settings().pointsFor(difficulty.id()));
        } else if (outcome == Outcome.BOT_WON && player.isOnline()) {
            plugin.economy().recordDeath(player);
        }
        logBattle(outcome, playerHpLeft, botHpLeft);
        plugin.bots().onDuelEnd(player.getUniqueId(), outcome);
    }

    /** A suggested next test, based on the kit that was just played. */
    private String nextTest(Outcome outcome) {
        if (summoned) {
            return outcome == Outcome.PLAYER_WON
                    ? "Try /obot summon " + kit.id() + " advanced for a harder fight."
                    : "Try /obot summon " + kit.id() + " beginner, or pick another kit: /obot kit list";
        }
        if (outcome == Outcome.PLAYER_WON) {
            return switch (kit.id()) {
                case "classic" -> "Try /obot mace " + arenaId + " intermediate and watch the smash hit effect.";
                case "mace" -> "Try /obot crystal " + arenaId + " advanced and watch the anchor charges.";
                case "crystal" -> "Try /obot builduhc " + arenaId + " intermediate. Build a wall or a gap and look for stuck spots.";
                case "builduhc" -> "Try /obot classic " + arenaId + " advanced and hit the bot with your bow.";
                default -> "Try /obot " + kit.id() + " " + arenaId + " advanced for a harder fight.";
            };
        }
        return outcome == Outcome.BOT_WON
                ? "Try the same kit on beginner, or pick another kit: /obot kit list"
                : "Pick another kit to test: /obot kit list";
    }

    /** Writes a short battle report to plugins/Obot/battles.log for commentary. */
    private void logBattle(Outcome outcome, double playerHpLeft, double botHpLeft) {
        try {
            File folder = plugin.getDataFolder();
            if (!folder.exists()) {
                folder.mkdirs();
            }
            String line = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                    + " | " + player.getName()
                    + " | " + kit.id()
                    + " | " + arenaId
                    + " | " + difficulty.id()
                    + " | " + outcome
                    + " | " + String.format("%.1f", ticks / 20.0) + "s"
                    + " | hits " + playerHits + "/" + botHits
                    + " | hp " + String.format("%.1f", playerHpLeft) + "/" + String.format("%.1f", botHpLeft);
            Files.writeString(new File(folder, "battles.log").toPath(),
                    line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            plugin.getLogger().info("Battle " + line);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write battles.log: " + e.getMessage());
        }
    }

    /** The duel start position, moved down to solid ground when it is in the air. */
    private Location safeReturn() {
        Location loc = returnLocation.clone();
        World w = loc.getWorld();
        if (w == null) {
            return loc;
        }
        int top = Math.min(w.getMaxHeight() - 1, loc.getBlockY() + 2);
        for (int y = top; y >= w.getMinHeight(); y--) {
            Material type = w.getBlockAt(loc.getBlockX(), y, loc.getBlockZ()).getType();
            if (!type.isAir() && type.isSolid()) {
                loc.setY(y + 1.0);
                break;
            }
        }
        loc.setPitch(0.0f);
        return loc;
    }

    public boolean finished() {
        return finished;
    }

    public Player player() {
        return player;
    }

    public UUID botId() {
        return botId;
    }

    public LivingEntity bot() {
        return bot;
    }

    public Kit kit() {
        return kit;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    public String arenaId() {
        return arenaId;
    }

    public World world() {
        return world;
    }

    private double horizontalDistance() {
        Location a = bot.getLocation();
        Location b = player.getLocation();
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }
}
