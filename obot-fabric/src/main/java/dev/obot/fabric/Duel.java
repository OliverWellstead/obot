package dev.obot.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One bot, one player, one coordinate arena.
 *
 * The bot is a Mannequin: this class decides where it moves, what it looks at
 * and when it hits. Damage towards the player is calculated here, damage
 * towards the bot runs through the normal game rules, so the player's own
 * weapon and armour work as usual.
 */
public final class Duel {

    public enum Outcome {
        PLAYER_WON, BOT_WON, ABORTED
    }

    private static final double SPEED_SPRINT = 0.28;
    private static final double SPEED_WALK = 0.216;
    private static final double REACH = 3.0;
    private static final double BLOCK_REACH = 4.5;
    private static final double KNOCKBACK = 0.4;
    private static final double PLAYER_EYE_HEIGHT = 1.62;
    private static final double PLAYER_HALF_WIDTH = 0.3;
    private static final double PLAYER_HEIGHT = 1.8;

    private final ObotState state;
    private final BotManager manager;
    private final ServerPlayer player;
    private final Kit kit;
    private final Difficulty difficulty;
    private final String arenaId;
    private final Arena arena;
    private final boolean summoned;
    private final Random random = new Random();

    private ServerLevel level;
    private ResourceKey<Level> returnDimension;
    private double returnX;
    private double returnY;
    private double returnZ;
    private float returnYaw;
    private float returnPitch;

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
    private Vec3 lastPosition;
    private double velX;
    private double velY;
    private double velZ;
    private boolean onGround;
    private double fallDistance;
    private ItemStack[] savedStorage;
    private ItemStack savedHelmet;
    private ItemStack savedChest;
    private ItemStack savedLegs;
    private ItemStack savedBoots;
    private ItemStack savedOffhand;
    private boolean applyingHit;
    private boolean kitAppliedToPlayer;

    private int totems;
    private int potions;
    private int apples;
    private int windCharges;
    private int windCooldown;
    private int bowDrawTicks;
    private int bowDrawGoal;
    private int arrows;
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
    private int comboTicks;
    private int itemRation;
    private boolean kitBow;
    private int cartCooldown;
    private MinecartTNT fuseCart;
    private Vec3 cartSpot;
    private int cartTicks;
    private int cartGrace;
    private boolean useAnchorNext = true;
    private Vec3 fuseSpot;
    private BlockPos fuseBlock;
    private int fuseTicks;
    private int fuseTotal;
    private int fuseCharges;
    private boolean fuseAnchor;
    private EndCrystal fuseCrystal;
    private int retreatTicks;
    private int arrowDodgeTicks;
    private int arrowDodgeCooldown;
    private int shieldDisabledTicks;
    private double arrowDodgeSide;
    private BlockPos mineTarget;
    private int mineProgress;
    private boolean pickaxeShown;
    private boolean axeShown;
    private ItemStack botMainHand = ItemStack.EMPTY;
    private ItemStack botAxe;
    private final Map<BlockPos, BlockState> placedBlocks = new HashMap<>();
    private final Map<BlockPos, BlockState> minedBlocks = new HashMap<>();
    private final Set<UUID> originalItems = new HashSet<>();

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

    public Duel(ObotState state, BotManager manager, ServerPlayer player, Kit kit, Difficulty difficulty,
            String arenaId, Arena arena, boolean summoned) {
        this.state = state;
        this.manager = manager;
        this.player = player;
        this.kit = kit;
        this.difficulty = difficulty;
        this.arenaId = arenaId;
        this.arena = arena;
        this.summoned = summoned;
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
        ItemStack main = kit.mainHand();
        ItemStack off = kit.offHand();
        if (!main.isEmpty() && (main.getItem() == Items.BOW || main.getItem() == Items.CROSSBOW)
                || !off.isEmpty() && (off.getItem() == Items.BOW || off.getItem() == Items.CROSSBOW)) {
            this.kitBow = true;
        }
        for (ItemStack stack : kit.items()) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            Item type = stack.getItem();
            int amount = stack.getCount();
            if (type == Items.BOW || type == Items.CROSSBOW) {
                kitBow = true;
            }
            if (type == Items.ARROW || type == Items.SPECTRAL_ARROW) {
                arrows = Math.min(64, arrows + amount);
            }
            if (!unbeatable()) {
                continue;
            }
            if (type == Items.ENDER_PEARL) {
                pearls = Math.min(2, amount);
            } else if (type == Items.LAVA_BUCKET) {
                lavaBuckets = Math.min(1, amount);
            } else if (type == Items.COBWEB) {
                cobwebs = Math.min(2, amount);
            } else if (type == Items.FISHING_ROD) {
                rodUses = Math.min(4, amount);
            } else if (type == Items.SPLASH_POTION || type == Items.LINGERING_POTION) {
                slownessPotions = Math.min(2, amount);
            } else if (type == Items.POTION) {
                PotionContents contents = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
                if (contents != null) {
                    if (contents.is(Potions.STRENGTH) || contents.is(Potions.STRONG_STRENGTH) || contents.is(Potions.LONG_STRENGTH)) {
                        strengthPotions = 1;
                    } else if (contents.is(Potions.SWIFTNESS) || contents.is(Potions.STRONG_SWIFTNESS) || contents.is(Potions.LONG_SWIFTNESS)) {
                        speedPotions = 1;
                    }
                }
            }
        }
        if (kit.ranged()) {
            arrows = Math.max(arrows, 64);
        }
        ItemStack bestAxe = ItemStack.EMPTY;
        if (!main.isEmpty() && Kit.isAxe(main.getItem())) {
            bestAxe = main.copy();
        }
        for (ItemStack stack : kit.items()) {
            if (stack == null || stack.isEmpty() || !Kit.isAxe(stack.getItem())) {
                continue;
            }
            if (bestAxe.isEmpty() || Kit.weaponDamageOf(stack) > Kit.weaponDamageOf(bestAxe)) {
                bestAxe = stack.copy();
            }
        }
        this.botAxe = bestAxe.isEmpty() ? null : bestAxe;
    }

    public boolean start() {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        this.level = serverLevel;
        this.returnDimension = level.dimension();
        this.returnX = player.getX();
        this.returnY = player.getY();
        this.returnZ = player.getZ();
        this.returnYaw = player.getYRot();
        this.returnPitch = player.getXRot();

        double spawnX;
        double spawnY;
        double spawnZ;
        float spawnYaw;
        double botX;
        double botY;
        double botZ;
        float botYaw;

        if (summoned) {
            Vec3 pos = player.position();
            spawnX = pos.x;
            spawnY = pos.y;
            spawnZ = pos.z;
            spawnYaw = player.getYRot();
            Vec3 facing = lookFromYaw(spawnYaw);
            Vec3 spot = findBotSpawn(level, pos, facing, null);
            botX = spot.x;
            botY = spot.y;
            botZ = spot.z;
            botYaw = yawTo(pos.subtract(spot));
        } else {
            if (arena == null) {
                message("&cArena '&f" + arenaId + "&c' does not exist.");
                return false;
            }
            if (!level.dimension().identifier().toString().equals(arena.dimension)) {
                message("&cArena '&f" + arena.name + "&c' is in &f" + arena.dimension
                        + "&c, but you are in &f" + level.dimension().identifier() + "&c.");
                return false;
            }
            spawnX = arena.spawnX;
            spawnY = arena.spawnY;
            spawnZ = arena.spawnZ;
            spawnYaw = arena.spawnYaw;
            Vec3 facing = lookFromYaw(spawnYaw);
            Vec3 spawnPos = new Vec3(spawnX, spawnY, spawnZ);
            if (arena.hasBotSpawn) {
                botX = arena.botX;
                botY = arena.botY;
                botZ = arena.botZ;
                botYaw = yawTo(spawnPos.subtract(new Vec3(botX, botY, botZ)));
            } else {
                Vec3 spot = findBotSpawn(level, spawnPos, facing, arena);
                botX = spot.x;
                botY = spot.y;
                botZ = spot.z;
                botYaw = yawTo(spawnPos.subtract(spot));
            }
            player.teleportTo(level, spawnX, spawnY, spawnZ, Set.of(), spawnYaw, 0.0f, true);
            player.resetFallDistance();
        }

        bot = spawnBot(botX, botY, botZ, botYaw);
        if (bot == null) {
            message(summoned ? "&cThe bot could not spawn here." : "&cThe bot could not spawn in this arena.");
            if (!summoned) {
                teleportBack();
            }
            return false;
        }
        this.botId = bot.getUUID();
        this.botMainHand = bot.getMainHandItem().copy();
        this.aimYaw = botYaw;
        this.aimPitch = 0.0f;
        this.onGround = true;
        if (!summoned) {
            giveKitToPlayer();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity item) {
                    originalItems.add(item.getUUID());
                }
            }
        }
        message(summoned
                ? "&7You summoned the &f" + difficulty.displayName() + " &7bot with the &f" + kit.displayName() + " &7kit."
                : "&7You fight the &f" + difficulty.displayName() + " &7bot with the &f" + kit.displayName()
                        + " &7kit in arena &f" + arenaId + "&7.");
        message("&7Say &f/obot stop &7to end the duel.");
        return true;
    }

    private Mannequin spawnBot(double x, double y, double z, float yaw) {
        try {
            Mannequin mannequin = new Mannequin(net.minecraft.world.entity.EntityTypes.MANNEQUIN, level);
            mannequin.setPos(x, y, z);
            mannequin.setYRot(yaw);
            mannequin.setXRot(0.0f);
            mannequin.setYHeadRot(yaw);
            mannequin.setYBodyRot(yaw);
            mannequin.setNoGravity(true);
            mannequin.setCustomName(Msg.of(state.botName));
            mannequin.setCustomNameVisible(true);
            mannequin.setSilent(true);
            setBase(mannequin, Attributes.MAX_HEALTH, state.botHealth);
            setBase(mannequin, Attributes.ARMOR, 0.0);
            setBase(mannequin, Attributes.ARMOR_TOUGHNESS, 0.0);
            setBase(mannequin, Attributes.KNOCKBACK_RESISTANCE, 0.0);
            setBase(mannequin, Attributes.ATTACK_DAMAGE, 1.0);
            setBase(mannequin, Attributes.MOVEMENT_SPEED, 0.1);
            setBase(mannequin, Attributes.STEP_HEIGHT, 0.6);
            mannequin.setHealth((float) Math.max(1.0, state.botHealth));
            kit.applyTo(mannequin);
            level.addFreshEntity(mannequin);
            return mannequin;
        } catch (RuntimeException e) {
            ObotState.LOGGER.warn("Could not spawn the bot: " + e.getMessage());
            return null;
        }
    }

    private static void setBase(LivingEntity entity, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
            double value) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    private static Vec3 lookFromYaw(float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private static float yawTo(Vec3 direction) {
        if (direction.lengthSqr() < 1.0E-4) {
            return 0.0f;
        }
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    /** Finds a free spot near the player, on the ground, inside the arena when there is one. */
    private static Vec3 findBotSpawn(ServerLevel level, Vec3 spawn, Vec3 facing, Arena arena) {
        double[] distances = arena != null
                ? new double[]{16.0, 12.0, 8.0, 6.0, 4.0, 3.0, 2.0}
                : new double[]{4.0, 3.0, 2.0, 1.5};
        double[] turns = {0.0, 0.4, -0.4, 0.8, -0.8, 1.2, -1.2, 1.6, -1.6, 2.4, -2.4, 3.14159265};
        for (double distance : distances) {
            for (double turn : turns) {
                double cos = Math.cos(turn);
                double sin = Math.sin(turn);
                double dx = facing.x * cos - facing.z * sin;
                double dz = facing.x * sin + facing.z * cos;
                double x = spawn.x + dx * distance;
                double z = spawn.z + dz * distance;
                if (arena != null && !arena.contains(x, spawn.y, z)) {
                    continue;
                }
                double floor = groundBelow(level, x, spawn.y + 0.5, z);
                if (!Double.isFinite(floor)) {
                    continue;
                }
                if (Math.abs(floor - spawn.y) > 3.0) {
                    continue;
                }
                if (!boxFree(level, x, floor, z, arena)) {
                    continue;
                }
                return new Vec3(x, floor, z);
            }
        }
        return spawn;
    }

    private void message(String text) {
        player.sendSystemMessage(Msg.of("&8[&cObot&8] " + text));
    }

    private void actionBar(String text) {
        if (state.actionBar) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] " + text), true);
        }
    }

    // --- kit gear -----------------------------------------------------------

    private void giveKitToPlayer() {
        if (!state.playerKit || kit.id().equals("mirror")) {
            return;
        }
        kitAppliedToPlayer = true;
        savedStorage = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            savedStorage[i] = player.getInventory().getItem(i).copy();
        }
        savedHelmet = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        savedChest = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        savedLegs = player.getItemBySlot(EquipmentSlot.LEGS).copy();
        savedBoots = player.getItemBySlot(EquipmentSlot.FEET).copy();
        savedOffhand = player.getOffhandItem().copy();

        for (int i = 0; i < 36; i++) {
            player.getInventory().setItem(i, ItemStack.EMPTY);
        }
        player.setItemSlot(EquipmentSlot.HEAD, kit.helmet());
        player.setItemSlot(EquipmentSlot.CHEST, kit.chestplate());
        player.setItemSlot(EquipmentSlot.LEGS, kit.leggings());
        player.setItemSlot(EquipmentSlot.FEET, kit.boots());
        player.setItemSlot(EquipmentSlot.OFFHAND, kit.offHand());
        if (kit.hasItems()) {
            ItemStack[] items = kit.items();
            for (int i = 0; i < 36 && i < items.length; i++) {
                player.getInventory().setItem(i, items[i] == null ? ItemStack.EMPTY : items[i].copy());
            }
            player.getInventory().setSelectedSlot(0);
        } else {
            player.getInventory().setItem(0, kit.mainHand().isEmpty() ? ItemStack.EMPTY : kit.mainHand());
        }
        player.setItemSlot(EquipmentSlot.MAINHAND,
                kit.hasItems() && !kit.items()[0].isEmpty() ? kit.items()[0] : kit.mainHand());

        if (!kit.hasItems()) {
            giveIf(player, kit.blocks() ? new ItemStack(kit.blockItem(), kit.blockCount()) : ItemStack.EMPTY);
            giveIf(player, kit.windCharges() > 0 ? new ItemStack(Items.WIND_CHARGE, kit.windCharges()) : ItemStack.EMPTY);
            giveIf(player, kit.obsidian() > 0 ? new ItemStack(Items.OBSIDIAN, kit.obsidian()) : ItemStack.EMPTY);
            giveIf(player, kit.glowstone() > 0 ? new ItemStack(Items.GLOWSTONE, kit.glowstone()) : ItemStack.EMPTY);
            giveIf(player, kit.anchors() > 0 ? new ItemStack(Items.RESPAWN_ANCHOR, kit.anchors()) : ItemStack.EMPTY);
            giveIf(player, kit.pickaxe());
            giveIf(player, kit.goldenApples() > 0 ? new ItemStack(Items.GOLDEN_APPLE, kit.goldenApples()) : ItemStack.EMPTY);
            if (kit.healPotions() > 0) {
                giveIf(player, PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING).copyWithCount(kit.healPotions()));
            }
            giveIf(player, kit.crystals() ? new ItemStack(Items.END_CRYSTAL, 16) : ItemStack.EMPTY);
            if (kit.tntCarts() > 0) {
                giveIf(player, new ItemStack(Items.TNT_MINECART, kit.tntCarts()));
                giveIf(player, new ItemStack(Items.RAIL, Math.max(kit.rails(), kit.tntCarts())));
            }
            giveIf(player, kit.ranged() ? new ItemStack(Items.ARROW, 64) : ItemStack.EMPTY);
            giveIf(player, kit.totems() > 0 ? new ItemStack(Items.TOTEM_OF_UNDYING, kit.totems()) : ItemStack.EMPTY);
        }
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20.0f);
        player.clearFire();
        for (String name : kit.effects().keySet()) {
            Holder<MobEffect> effect = Kit.effectType(name);
            if (effect != null) {
                player.addEffect(new MobEffectInstance(effect, Integer.MAX_VALUE, kit.effects().get(name), false, false));
            }
        }
        player.sendSystemMessage(Msg.of("&8[&cObot&8] &7You wear the &f" + kit.displayName()
                + " &7kit too. Your own items come back after the duel."));
    }

    private static void giveIf(ServerPlayer player, ItemStack stack) {
        if (stack != null && !stack.isEmpty()) {
            player.getInventory().add(stack.copy());
        }
    }

    private void restorePlayer() {
        if (!kitAppliedToPlayer || savedStorage == null) {
            return;
        }
        for (int i = 0; i < 36; i++) {
            player.getInventory().setItem(i, savedStorage[i] == null ? ItemStack.EMPTY : savedStorage[i].copy());
        }
        player.setItemSlot(EquipmentSlot.HEAD, savedHelmet == null ? ItemStack.EMPTY : savedHelmet.copy());
        player.setItemSlot(EquipmentSlot.CHEST, savedChest == null ? ItemStack.EMPTY : savedChest.copy());
        player.setItemSlot(EquipmentSlot.LEGS, savedLegs == null ? ItemStack.EMPTY : savedLegs.copy());
        player.setItemSlot(EquipmentSlot.FEET, savedBoots == null ? ItemStack.EMPTY : savedBoots.copy());
        player.setItemSlot(EquipmentSlot.OFFHAND, savedOffhand == null ? ItemStack.EMPTY : savedOffhand.copy());
        for (String name : kit.effects().keySet()) {
            Holder<MobEffect> effect = Kit.effectType(name);
            if (effect != null) {
                player.removeEffect(effect);
            }
        }
        player.clearFire();
        savedStorage = null;
        kitAppliedToPlayer = false;
    }

    // --- tick ---------------------------------------------------------------

    public void tick() {
        if (finished) {
            return;
        }
        if (bot == null || !bot.isAlive() || bot.isRemoved()) {
            finish(Outcome.PLAYER_WON);
            return;
        }
        if (!player.isAlive() || player.isRemoved() || player.isDeadOrDying()
                || player.level() != level) {
            finish(Outcome.ABORTED);
            return;
        }
        if (arena != null && !arena.contains(player.getX(), player.getY(), player.getZ())) {
            message("&7You left the arena.");
            finish(Outcome.ABORTED);
            return;
        }
        if (bot.getY() < level.getMinY() - 8) {
            message("&7The bot fell out of the arena.");
            finish(Outcome.PLAYER_WON);
            return;
        }
        ticks++;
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
        if (ticks % 10 == 0) {
            showStatus();
        }
        idleTicks++;
        if (idleTicks > state.idleTimeoutTicks) {
            finish(Outcome.ABORTED);
        }
    }

    private double horizontalDistance() {
        if (bot == null) {
            return 0.0;
        }
        return Math.hypot(bot.getX() - player.getX(), bot.getZ() - player.getZ());
    }

    private Vec3 botFeet() {
        return bot.position();
    }

    private Vec3 botEye() {
        Vec3 feet = bot.position();
        return new Vec3(feet.x, feet.y + PLAYER_EYE_HEIGHT, feet.z);
    }

    private Vec3 playerEye() {
        return player.getEyePosition();
    }

    private Vec3 playerFeet() {
        return player.position();
    }

    // --- aiming -------------------------------------------------------------

    private void updateAim() {
        if (unbeatable()) {
            facePlayerExactly();
            return;
        }
        if (--reactionTimer <= 0) {
            reactionTimer = Math.max(1, difficulty.reactionTicks());
            double lead = 1.0 + 4.0 * difficulty.prediction();
            Learner.Profile profile = profile();
            if (profile != null && profile.known() && difficulty.learning() > 0.0) {
                lead += Math.min(2.0, profile.sprintRate * 2.0) * difficulty.learning();
            }
            Vec3 target = playerEye().add(player.getDeltaMovement().scale(lead));
            Vec3 delta = target.subtract(botEye());
            double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
            float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
            float pitch = (float) Math.toDegrees(-Math.atan2(delta.y, flat));
            double error = perfectShots() ? 0.0
                    : (random.nextDouble() - 0.5) * 2.0 * difficulty.aimErrorDegrees();
            aimYaw = (float) (yaw + error);
            aimPitch = (float) Math.max(-90.0, Math.min(90.0, pitch + error * 0.5));
        }
        float smooth = difficulty.reactionTicks() <= 3 ? 0.85f : 0.5f;
        float maxTurn = 10.0f + 12.0f * (float) difficulty.prediction();
        float yawStep = Math.max(-maxTurn, Math.min(maxTurn,
                wrapDegrees(aimYaw - bot.getYRot()) * smooth));
        float pitchStep = Math.max(-maxTurn, Math.min(maxTurn,
                (aimPitch - bot.getXRot()) * smooth));
        float yaw = bot.getYRot() + yawStep;
        float pitch = bot.getXRot() + pitchStep;
        setBotRotation(yaw, Math.max(-90.0f, Math.min(90.0f, pitch)));
    }

    private void setBotRotation(float yaw, float pitch) {
        bot.setYRot(yaw);
        bot.setXRot(pitch);
        bot.setYHeadRot(yaw);
        bot.setYBodyRot(yaw);
    }

    private void facePlayerExactly() {
        if (bot == null || !bot.isAlive()) {
            return;
        }
        Vec3 target = player.getBoundingBox().getCenter();
        Vec3 delta = target.subtract(botEye());
        double flat = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(delta.y, flat));
        setBotRotation(yaw, Math.max(-90.0f, Math.min(90.0f, pitch)));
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

    // --- movement -----------------------------------------------------------

    private void move(double distance) {
        Vec3 toPlayer = playerFeet().subtract(botFeet());
        toPlayer = new Vec3(toPlayer.x, 0, toPlayer.z);
        if (toPlayer.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 direction = toPlayer.normalize();
        Vec3 danger = fuseSpot != null ? fuseSpot : cartSpot;
        boolean retreating = retreatTicks > 0 && danger != null;
        boolean drinking = useTicks > 0 && !retreating;
        if (retreating) {
            retreatTicks--;
            Vec3 away = botFeet().subtract(danger);
            away = new Vec3(away.x, 0, away.z);
            direction = away.lengthSqr() < 1.0E-4 ? direction.scale(-1) : away.normalize();
        } else if (drinking) {
            direction = direction.scale(-1);
        }
        if (comboTicks > 0) {
            comboTicks--;
        }
        Vec3 right = new Vec3(-direction.z, 0, direction.x);
        boolean backing = retreating || drinking;
        if (arrowDodgeCooldown > 0) {
            arrowDodgeCooldown--;
        }
        if (arrowDodgeTicks > 0) {
            arrowDodgeTicks--;
        }
        if (arrowDodgeTicks == 0 && arrowDodgeCooldown == 0 && onGround) {
            Vec3 arrowSide = incomingArrowDodge();
            boolean threat = arrowSide != null;
            double drawDodgeChance = 0.06 + 0.12 * difficulty.prediction();
            Learner.Profile dodgeProfile = profile();
            if (dodgeProfile != null && dodgeProfile.known() && difficulty.learning() > 0.0) {
                drawDodgeChance += dodgeProfile.bowRate * 0.15 * difficulty.learning();
            }
            if (!threat && playerDrawingBow() && random.nextDouble() < drawDodgeChance) {
                Vec3 toward = playerFeet().subtract(botFeet());
                toward = new Vec3(toward.x, 0, toward.z);
                if (toward.lengthSqr() > 1.0E-4) {
                    toward = toward.normalize();
                    arrowSide = new Vec3(-toward.z, 0, toward.x);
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
                strafeTimer = 8 + random.nextInt(10);
                strafeSide = 0;
            }
        }
        double strafeTarget = backing ? 0 : strafeSide * difficulty.strafe();
        if (arrowDodgeTicks > 0 && !backing) {
            strafeTarget = arrowDodgeSide * Math.max(0.55, difficulty.strafe());
        }
        strafeAmount += Math.max(-0.12, Math.min(0.12, strafeTarget - strafeAmount));
        if (!backing && arrowDodgeTicks == 0 && strafeSide != 0
                && Math.abs(strafeAmount) > 0.05
                && dropAhead(right.scale(strafeSide > 0 ? 1.0 : -1.0))) {
            strafeSide = -strafeSide;
            strafeAmount = 0;
        }

        double desired = desiredDistance();
        double forward;
        if (backing) {
            forward = 1.0;
        } else if (distance > desired + 0.35) {
            forward = Math.min(1.0, (distance - desired) * 0.8 + 0.25);
        } else if (distance < desired - 0.5) {
            forward = -Math.min(0.8, (desired - distance) * 0.9 + 0.2);
        } else {
            forward = 0.0;
        }

        if (bridgeCooldown > 0) {
            bridgeCooldown--;
        }
        if (forward > 0.3 && dropAhead(direction)) {
            boolean crossed = !backing && tryParkourJump(direction);
            if (!crossed) {
                crossed = !backing && kit.blocks() && blocksLeft > 0 && tryBridge(direction);
            }
            if (!crossed) {
                forward = 0.0;
            }
        }

        Vec3 move = direction.scale(forward).add(right.scale(strafeAmount));
        if (move.lengthSqr() > 1.0) {
            move = move.normalize();
        }
        if (wtapTicks > 0) {
            wtapTicks--;
            move = move.scale(0.1);
        }
        if (jumpCooldown > 0) {
            jumpCooldown--;
        }

        boolean blockSlow = guarding() && !unbeatable();
        boolean usingItem = useTicks > 0 || blockSlow || drawingBow;
        sprinting = !usingItem && forward > 0.6;
        double speed = sprinting ? SPEED_SPRINT : SPEED_WALK;
        if (useTicks > 0) {
            speed *= 0.35;
        } else if (drawingBow) {
            speed *= 0.35;
        } else if (blockSlow) {
            speed *= 0.3;
        }
        MobEffectInstance speedEffect = bot.getEffect(MobEffects.SPEED);
        if (speedEffect != null) {
            speed *= 1.0 + 0.2 * (speedEffect.getAmplifier() + 1);
        }
        MobEffectInstance slowEffect = bot.getEffect(MobEffects.SLOWNESS);
        if (slowEffect != null) {
            speed *= Math.max(0.0, 1.0 - 0.15 * (slowEffect.getAmplifier() + 1));
        }

        double jumpChance = difficulty.jumpChance() / 4.0;
        Learner.Profile prof = profile();
        if (prof != null && prof.known() && difficulty.learning() > 0.0) {
            jumpChance += prof.jumpRate * 0.15 * difficulty.learning();
            jumpChance += prof.critRate * 0.04 * difficulty.learning();
        }
        boolean wantJump = jumpCooldown == 0 && distance < 3.6 && attackCooldown <= 8
                && random.nextDouble() < jumpChance;
        if (wantJump && onGround) {
            velY = 0.42;
            onGround = false;
            jumpCooldown = 14;
        }

        double targetVx = move.x * speed;
        double targetVz = move.z * speed;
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
            velY = 0.42;
            onGround = false;
            jumpCooldown = 10;
        }
        physics();

        Vec3 now = bot.position();
        if (lastPosition != null && now.distanceToSqr(lastPosition) < 0.0025 && forward > 0.5) {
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

    private boolean playerDrawingBow() {
        if (!player.isUsingItem()) {
            return false;
        }
        Item main = player.getMainHandItem().getItem();
        Item off = player.getOffhandItem().getItem();
        return main == Items.BOW || main == Items.CROSSBOW || off == Items.BOW || off == Items.CROSSBOW;
    }

    private double livePlayerStrafe() {
        Vec3 velocity = player.getDeltaMovement();
        Vec3 horizontal = new Vec3(velocity.x, 0, velocity.z);
        if (horizontal.lengthSqr() < 0.0025) {
            return 0.0;
        }
        double dot = horizontal.normalize().dot(rightOf(player.getYRot()));
        if (dot > 0.25) {
            return 1.0;
        }
        if (dot < -0.25) {
            return -1.0;
        }
        return 0.0;
    }

    private void absorbExternalVelocity() {
        if (bot == null || !bot.isAlive()) {
            return;
        }
        Vec3 velocity = bot.getDeltaMovement();
        if (velocity.lengthSqr() < 1.0E-6) {
            return;
        }
        velX = velocity.x;
        velY = velocity.y;
        velZ = velocity.z;
        if (velY > 0.0) {
            onGround = false;
        }
        bot.setDeltaMovement(Vec3.ZERO);
    }

    private Vec3 incomingArrowDodge() {
        if (bot == null || !bot.isAlive()) {
            return null;
        }
        Vec3 eye = botEye();
        AABB area = new AABB(eye.x - 9, eye.y - 5, eye.z - 9, eye.x + 9, eye.y + 5, eye.z + 9);
        for (Entity nearby : level.getEntities(bot, area, e -> e instanceof Arrow)) {
            if (!(nearby instanceof Arrow arrow)) {
                continue;
            }
            if (arrow.getOwner() != null && arrow.getOwner().equals(bot)) {
                continue;
            }
            Vec3 velocity = arrow.getDeltaMovement();
            if (velocity.lengthSqr() < 0.25) {
                continue;
            }
            Vec3 toBot = eye.subtract(arrow.position());
            double dist = toBot.length();
            if (dist < 1.2 || dist > 9.0) {
                continue;
            }
            double dot = toBot.normalize().dot(velocity.normalize());
            if (dot < 0.75) {
                continue;
            }
            Vec3 side = new Vec3(-velocity.z, 0, velocity.x);
            if (side.lengthSqr() < 1.0E-4) {
                continue;
            }
            return side.normalize();
        }
        return null;
    }

    private void physics() {
        Vec3 pos = bot.position();
        double x = pos.x;
        double y = pos.y;
        double z = pos.z;

        double nextX = x + velX;
        if (boxFree(level, nextX, y, z, arena)) {
            x = nextX;
        } else {
            velX = 0;
        }
        double nextZ = z + velZ;
        if (boxFree(level, x, y, nextZ, arena)) {
            z = nextZ;
        } else {
            velZ = 0;
        }

        if (!onGround) {
            if (velY <= 0) {
                double floor = groundBelow(level, x, y, z);
                if (y + velY <= floor) {
                    double fall = fallDistance;
                    y = floor;
                    velY = 0;
                    fallDistance = 0;
                    onGround = true;
                    if (fall > 3.0) {
                        applyFallDamage(fall);
                    }
                } else {
                    y += velY;
                    onGround = false;
                    fallDistance += -velY;
                }
            } else {
                double nextY = y + velY;
                if (boxFree(level, x, nextY, z, arena)) {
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
        bot.setPos(x, y, z);
        bot.setDeltaMovement(Vec3.ZERO);
    }

    private void applyFallDamage(double fall) {
        double damage = fall - 3.0;
        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST,
                EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack piece = bot.getItemBySlot(slot);
            if (piece.isEmpty()) {
                continue;
            }
            epf += Kit.enchantLevel(piece, net.minecraft.world.item.enchantment.Enchantments.PROTECTION)
                    + 3 * Kit.enchantLevel(piece, net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING);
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
        bot.setHealth((float) remaining);
        sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.PLAYER_HURT, 0.8f, 1.0f);
    }

    private static boolean boxFree(ServerLevel level, double x, double y, double z, Arena arena) {
        if (arena != null && !arena.contains(x, y, z)) {
            return false;
        }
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
                    if (level.getBlockState(new BlockPos(bx, by, bz)).isSolid()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static double groundBelow(ServerLevel level, double x, double y, double z) {
        double half = PLAYER_HALF_WIDTH - 0.001;
        int x0 = (int) Math.floor(x - half);
        int x1 = (int) Math.floor(x + half);
        int z0 = (int) Math.floor(z - half);
        int z1 = (int) Math.floor(z + half);
        int start = (int) Math.floor(y + 0.001);
        for (int by = start; by >= start - 4; by--) {
            for (int bx = x0; bx <= x1; bx++) {
                for (int bz = z0; bz <= z1; bz++) {
                    if (level.getBlockState(new BlockPos(bx, by, bz)).isSolid()) {
                        return by + 1.0;
                    }
                }
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    private void sound(double x, double y, double z, SoundEvent event, float volume, float pitch) {
        level.playSound(null, x, y, z, event, SoundSource.PLAYERS, volume, pitch);
    }

    private void particle(net.minecraft.core.particles.ParticleOptions type, double x, double y, double z,
            int count, double dx, double dy, double dz, double speed) {
        level.sendParticles(type, x, y, z, count, dx, dy, dz, speed);
    }

    // --- building -----------------------------------------------------------

    private void useBlocks() {
        if ((!kit.blocks() && !unbeatable()) || blocksLeft <= 0) {
            return;
        }
        if (fallDistance > 2.0 && velY < 0) {
            BlockPos below = BlockPos.containing(bot.getX(), bot.getY() - 1.0, bot.getZ());
            if (placeBlock(below)) {
                fallDistance = 0;
                velY = 0;
            }
            return;
        }
        if (pillarCooldown > 0) {
            pillarCooldown--;
        }
        if (unbeatable() && onGround && pillarCooldown == 0 && blocksLeft > 0) {
            double height = bot.getY() - player.getY();
            if (height < 2.6 && horizontalDistance() < 5.0) {
                BlockPos atFeet = BlockPos.containing(bot.getX(), bot.getY(), bot.getZ());
                if (placeBlock(atFeet)) {
                    bot.setPos(bot.getX(), bot.getY() + 1.0, bot.getZ());
                    velY = 0;
                    pillarCooldown = 4;
                    return;
                }
            }
        }
        if (onGround && pillarCooldown == 0
                && player.getY() - bot.getY() > 1.4
                && horizontalDistance() < 4.0) {
            BlockPos atFeet = BlockPos.containing(bot.getX(), bot.getY(), bot.getZ());
            if (placeBlock(atFeet)) {
                bot.setPos(bot.getX(), bot.getY() + 1.0, bot.getZ());
                velY = 0;
                pillarCooldown = 5;
                return;
            }
        }
        if (stuckTicks > 14 && pillarCooldown == 0 && (mineTarget == null || stuckTicks > 45)) {
            BlockPos atFeet = BlockPos.containing(bot.getX(), bot.getY(), bot.getZ());
            if (placeBlock(atFeet)) {
                bot.setPos(bot.getX(), bot.getY() + 1.0, bot.getZ());
                stuckTicks = 0;
                pillarCooldown = 5;
            }
        }
    }

    private boolean tryParkourJump(Vec3 direction) {
        if (!onGround || jumpCooldown > 0) {
            return false;
        }
        Vec3 base = bot.position();
        for (double distance = 2.0; distance <= 3.5; distance += 0.5) {
            double x = base.x + direction.x * distance;
            double z = base.z + direction.z * distance;
            int bx = (int) Math.floor(x);
            int bz = (int) Math.floor(z);
            for (int up = 0; up <= 1; up++) {
                int by = (int) Math.floor(base.y) - 1 + up;
                BlockState ground = level.getBlockState(new BlockPos(bx, by, bz));
                if (!ground.isSolid()) {
                    continue;
                }
                if (level.getBlockState(new BlockPos(bx, by + 1, bz)).isAir()
                        && level.getBlockState(new BlockPos(bx, by + 2, bz)).isAir()) {
                    velY = 0.42;
                    onGround = false;
                    jumpCooldown = 12;
                    return true;
                }
            }
        }
        return false;
    }

    private boolean tryBridge(Vec3 direction) {
        if (bridgeCooldown > 0) {
            return false;
        }
        Vec3 pos = bot.position();
        double ax = pos.x + direction.x * 0.9;
        double az = pos.z + direction.z * 0.9;
        int bx = (int) Math.floor(ax);
        int by = (int) Math.floor(pos.y) - 1;
        int bz = (int) Math.floor(az);
        if (bx == (int) Math.floor(pos.x) && bz == (int) Math.floor(pos.z)) {
            return false;
        }
        BlockPos target = new BlockPos(bx, by, bz);
        BlockPos feet = new BlockPos(bx, by + 1, bz);
        if (!level.getBlockState(target).isAir() || !level.getBlockState(feet).isAir()) {
            return false;
        }
        if (level.getBlockState(new BlockPos(bx, by - 1, bz)).isSolid()) {
            return false;
        }
        if (placeBlock(target)) {
            bridgeCooldown = 2;
            return true;
        }
        return false;
    }

    private void mineAhead(Vec3 direction, Vec3 move) {
        if (mineTarget != null) {
            BlockState state = level.getBlockState(mineTarget);
            if (state.isAir() || !state.isSolid()) {
                finishMining();
                return;
            }
        } else {
            Vec3 base = bot.position();
            double floor = groundBelow(level, base.x, base.y, base.z);
            int by = (int) Math.floor(Math.max(floor, base.y - 1.0));
            Vec3 look = move != null && move.lengthSqr() > 0.01
                    ? new Vec3(move.x, 0, move.z) : direction;
            if (look.lengthSqr() < 0.01) {
                look = direction;
            }
            look = look.normalize();
            double[] turns = {0.0, 0.6, -0.6};
            for (double turn : turns) {
                double cos = Math.cos(turn);
                double sin = Math.sin(turn);
                double dx = look.x * cos - look.z * sin;
                double dz = look.x * sin + look.z * cos;
                int bx = (int) Math.floor(base.x + dx * 0.85);
                int bz = (int) Math.floor(base.z + dz * 0.85);
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos b = new BlockPos(bx, by + dy, bz);
                    BlockState state = level.getBlockState(b);
                    if (state.isAir() || !state.isSolid()
                            || state.getDestroySpeed(level, b) < 0) {
                        continue;
                    }
                    if (b.equals(BlockPos.containing(base.x, base.y, base.z)) || !withinBlockReach(b)) {
                        continue;
                    }
                    mineTarget = b;
                    mineProgress = 0;
                    if (!kit.pickaxe().isEmpty()) {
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
        BlockState state = level.getBlockState(mineTarget);
        float hardness = state.getDestroySpeed(level, mineTarget);
        double toolSpeed = !kit.pickaxe().isEmpty() ? 4.5 : 1.0;
        int need = Math.max(2, (int) Math.ceil(hardness * 20.0 / toolSpeed));
        mineProgress++;
        if (mineProgress % 4 == 0) {
            bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            sound(mineTarget.getX() + 0.5, mineTarget.getY() + 0.5, mineTarget.getZ() + 0.5,
                    SoundEvents.PLAYER_ATTACK_WEAK, 0.5f, 0.8f + random.nextFloat() * 0.4f);
        }
        if (mineProgress >= need) {
            minedBlocks.put(mineTarget, state);
            level.setBlock(mineTarget, Blocks.AIR.defaultBlockState(), 3);
            sound(mineTarget.getX() + 0.5, mineTarget.getY() + 0.5, mineTarget.getZ() + 0.5,
                    SoundEvents.PLAYER_ATTACK_STRONG, 0.8f, 0.9f);
            mineTarget = null;
            mineProgress = 0;
            stuckTicks = 0;
            stopMining();
        }
    }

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
        if (bot == null || !bot.isAlive() || kit.pickaxe().isEmpty()) {
            return;
        }
        if (show) {
            if (!pickaxeShown) {
                axeShown = false;
                bowShown = false;
                pickaxeShown = true;
                bot.setItemSlot(EquipmentSlot.MAINHAND, kit.pickaxe());
            }
        } else if (pickaxeShown) {
            pickaxeShown = false;
            restoreMainHand();
        }
    }

    private void restoreMainHand() {
        bot.setItemSlot(EquipmentSlot.MAINHAND, botMainHand.copy());
    }

    private boolean placeBlock(BlockPos pos) {
        if (pos == null || !level.getBlockState(pos).isAir()) {
            return false;
        }
        if (blocksLeft <= 0 || !withinBlockReach(pos)) {
            return false;
        }
        placedBlocks.put(pos.immutable(), level.getBlockState(pos));
        level.setBlock(pos, kit.blockState(), 3);
        blocksLeft--;
        sound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 0.9f);
        bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        return true;
    }

    private void restoreBlocks() {
        for (Map.Entry<BlockPos, BlockState> entry : placedBlocks.entrySet()) {
            BlockState now = level.getBlockState(entry.getKey());
            Block block = now.getBlock();
            if (block == kit.blockState().getBlock() || block == Blocks.OBSIDIAN
                    || block == Blocks.RESPAWN_ANCHOR || block == Blocks.RAIL
                    || block == Blocks.LAVA || block == Blocks.COBWEB) {
                level.setBlock(entry.getKey(), entry.getValue(), 3);
            }
        }
        placedBlocks.clear();
        for (Map.Entry<BlockPos, BlockState> entry : minedBlocks.entrySet()) {
            if (level.getBlockState(entry.getKey()).isAir()) {
                level.setBlock(entry.getKey(), entry.getValue(), 3);
            }
        }
        minedBlocks.clear();
    }

    private Learner.Profile profile() {
        if (!state.learningEnabled || state.learner == null) {
            return null;
        }
        return state.learner.get(player.getUUID());
    }

    private double desiredDistance() {
        Learner.Profile profile = state.learningEnabled && state.learner != null
                ? state.learner.get(player.getUUID()) : null;
        if (playerShieldBlocks() && hasAxe()) {
            return 2.2;
        }
        if (unbeatable()) {
            if (shieldWait > 0 || playerShieldBlocks()) {
                comboTicks = 0;
                return 4.5;
            }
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
            distance += (3.0 - profile.avgDistance) * 0.25 * difficulty.learning();
        }
        if (!player.onGround() && player.getDeltaMovement().y < -0.05
                && difficulty.prediction() >= 0.3) {
            distance += 0.5 * difficulty.prediction();
        }
        return Math.max(1.4, Math.min(3.4, distance));
    }

    private double pickStrafeSide() {
        Learner.Profile profile = state.learningEnabled && state.learner != null
                ? state.learner.get(player.getUUID()) : null;
        if (profile != null && profile.known() && difficulty.learning() > 0) {
            double bias = (profile.strafeRight - profile.strafeLeft) * difficulty.learning();
            if (bias > 0.15) {
                return -1;
            }
            if (bias < -0.15) {
                return 1;
            }
        }
        if (difficulty.prediction() >= 0.5 && random.nextDouble() < 0.5 * difficulty.prediction()) {
            double live = livePlayerStrafe();
            if (live != 0.0) {
                return -live;
            }
        }
        return random.nextBoolean() ? 1 : -1;
    }

    // --- attacking ----------------------------------------------------------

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

        if (useTicks > 0) {
            useTicks--;
            if (useTicks == 0) {
                finishUse();
            }
            return;
        }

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
                    cancelBowDraw();
                } else {
                    if (bowDrawTicks < 20) {
                        bowDrawTicks++;
                    }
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
            facePlayerExactly();
        }
        if (!bot.hasLineOfSight(player)) {
            return;
        }
        if (!aimedAtPlayer()) {
            bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
            attackCooldown = Math.max(5, hitCooldown() / 2);
            return;
        }
        double base = axeShown && botAxe != null ? Kit.weaponDamageOf(botAxe) : kit.weaponDamage();
        hit(base);
    }

    private boolean withinReach() {
        return distanceSquaredToBox(botEye(), player.getBoundingBox()) <= REACH * REACH;
    }

    private static double distanceSquaredToBox(Vec3 point, AABB box) {
        double x = Math.max(box.minX, Math.min(box.maxX, point.x));
        double y = Math.max(box.minY, Math.min(box.maxY, point.y));
        double z = Math.max(box.minZ, Math.min(box.maxZ, point.z));
        double dx = point.x - x;
        double dy = point.y - y;
        double dz = point.z - z;
        return dx * dx + dy * dy + dz * dz;
    }

    private boolean withinBlockReach(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        AABB box = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
        return distanceSquaredToBox(botEye(), box) <= BLOCK_REACH * BLOCK_REACH;
    }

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
        Vec3 toward = playerFeet().subtract(botFeet());
        toward = new Vec3(toward.x, 0, toward.z);
        if (toward.lengthSqr() > 1.0E-4) {
            toward = toward.normalize();
            velX += toward.x * 0.3;
            velZ += toward.z * 0.3;
        }
        velY = 0.9;
        onGround = false;
        sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.WIND_CHARGE_BURST.value(), 0.9f, 1.0f);
    }

    private boolean aimedAtPlayer() {
        Vec3 origin = botEye();
        Vec3 look = bot.getLookAngle();
        if (look.lengthSqr() < 1.0E-6) {
            return false;
        }
        look = look.normalize();
        AABB box = player.getBoundingBox().inflate(1.0E-4);
        if (box.contains(origin)) {
            return true;
        }
        return box.clip(origin, origin.add(look.scale(REACH))).isPresent();
    }

    private boolean dropAhead(Vec3 direction) {
        Vec3 next = bot.position().add(direction.scale(1.0));
        BlockPos below = BlockPos.containing(next.x, next.y, next.z);
        if (!level.getBlockState(below).isAir()) {
            return false;
        }
        for (int d = 1; d <= 3; d++) {
            if (!level.getBlockState(below.below(d)).isAir()) {
                return false;
            }
        }
        return true;
    }

    private void hit(double baseDamage) {
        bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        if (playerShieldBlocks()) {
            sound(player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), 1.0f, 1.0f);
            if (botUsesAxe()) {
                player.getCooldowns().addCooldown(new ItemStack(Items.SHIELD), 100);
                sound(player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK.value(), 1.0f, 1.0f);
                player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Your shield is disabled for 5 seconds."), true);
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
        boolean falling = unbeatable() || (!onGround && velY < -0.05);
        double damage = baseDamage;
        MobEffectInstance strength = bot.getEffect(MobEffects.STRENGTH);
        if (strength != null) {
            damage += 3.0 * (strength.getAmplifier() + 1);
        }
        boolean smash = kit.mace() && !onGround && fallDistance > 1.5;
        if (smash) {
            damage += smashBonus(fallDistance) + 0.5 * kit.maceDensity() * Math.min(fallDistance, 40.0);
        } else if (falling) {
            damage *= 1.5;
        }
        double applied = damage;
        if (kit.maceBreach() > 0) {
            applied = applyBreach(damage, player, kit.maceBreach());
        }

        applyingHit = true;
        try {
            player.damageCooldownTime = 0;
            player.hurtServer(level, level.damageSources().mobAttack(bot), (float) applied);
        } finally {
            applyingHit = false;
        }

        Vec3 direction = playerFeet().subtract(botFeet());
        direction = new Vec3(direction.x, 0, direction.z);
        if (direction.lengthSqr() < 1.0E-4) {
            direction = new Vec3(0, 0, 1);
        }
        direction = direction.normalize();
        double knockback = KNOCKBACK + (sprinting ? KNOCKBACK : 0.0);
        if (unbeatable()) {
            knockback *= 0.06;
        }
        AttributeInstance resistance = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            knockback *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        Vec3 current = player.getDeltaMovement();
        double pushY = player.onGround() ? Math.min(0.4, current.y / 2.0 + knockback) : current.y;
        player.setDeltaMovement(new Vec3(current.x / 2.0 + direction.x * knockback, pushY,
                current.z / 2.0 + direction.z * knockback));

        sound(player.getX(), player.getY(), player.getZ(),
                (falling || smash) ? SoundEvents.PLAYER_ATTACK_CRIT : SoundEvents.PLAYER_ATTACK_STRONG,
                0.9f, 0.9f + random.nextFloat() * 0.2f);
        if (falling && !smash) {
            particle(ParticleTypes.CRIT, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.4, 0.3, 0.3);
        }
        if (smash) {
            sound(player.getX(), player.getY(), player.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0f, 1.0f);
            double ix = player.getX();
            double iy = player.getY() + 1.1;
            double iz = player.getZ();
            particle(ParticleTypes.CRIT, ix, iy, iz, 24, 0.35, 0.45, 0.35, 0.35);
            particle(ParticleTypes.ENCHANTED_HIT, ix, iy, iz, 12, 0.3, 0.4, 0.3, 0.4);
            particle(ParticleTypes.CLOUD, ix, iy, iz, 8, 0.3, 0.2, 0.3, 0.02);
            if (kit.windBurst() > 0) {
                fallDistance = 0;
                velY = Math.min(1.1, 0.42 + 0.16 * kit.windBurst());
                onGround = false;
                sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.WIND_CHARGE_BURST.value(), 0.9f, 1.0f);
            }
        }
        if (unbeatable()) {
            attackCooldown = minHitCooldown();
            wtapTicks = 0;
            comboTicks = 30;
        } else {
            attackCooldown = Math.max(minHitCooldown(), hitCooldown() + random.nextInt(3) - 1);
            wtapTicks = 4;
        }
        idleTicks = 0;
    }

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

    private static double applyBreach(double damage, ServerPlayer target, int level) {
        AttributeInstance armorAttr = target.getAttribute(Attributes.ARMOR);
        AttributeInstance toughAttr = target.getAttribute(Attributes.ARMOR_TOUGHNESS);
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
        Vec3 center = null;
        BlockPos placed;
        boolean anchor = false;
        if (useAnchorNext && anchorsLeft > 0 && glowstoneLeft > 0) {
            placed = findCrystalSpot(true);
            if (placed != null) {
                placedBlocks.put(placed.immutable(), level.getBlockState(placed));
                level.setBlock(placed, Blocks.RESPAWN_ANCHOR.defaultBlockState(), 3);
                setAnchorCharges(placed, 0);
                sound(placed.getX() + 0.5, placed.getY() + 0.5, placed.getZ() + 0.5,
                        SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 0.9f);
                bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
                center = new Vec3(placed.getX() + 0.5, placed.getY() + 0.5, placed.getZ() + 0.5);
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
                    placedBlocks.put(placed.immutable(), level.getBlockState(placed));
                    level.setBlock(placed, Blocks.OBSIDIAN.defaultBlockState(), 3);
                    obsidianLeft--;
                    sound(placed.getX() + 0.5, placed.getY() + 0.5, placed.getZ() + 0.5,
                            SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 0.9f);
                    bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
                }
                center = new Vec3(placed.getX() + 0.5, placed.getY() + 1.0, placed.getZ() + 0.5);
                fuseBlock = placed;
            } else {
                BlockPos under = BlockPos.containing(player.getX(), player.getY() - 1.0, player.getZ());
                BlockState underState = level.getBlockState(under);
                if (underState.isSolid() && underState.getDestroySpeed(level, under) >= 0) {
                    placedBlocks.put(under.immutable(), underState);
                    level.setBlock(under, Blocks.OBSIDIAN.defaultBlockState(), 3);
                    obsidianLeft = Math.max(0, obsidianLeft - 1);
                    sound(under.getX() + 0.5, under.getY() + 0.5, under.getZ() + 0.5,
                            SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 0.9f);
                    bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
                    center = new Vec3(under.getX() + 0.5, under.getY() + 1.0, under.getZ() + 0.5);
                    fuseBlock = under;
                }
            }
            if (center != null) {
                try {
                    EndCrystal crystal = new EndCrystal(level, center.x, center.y, center.z);
                    crystal.setShowBottom(false);
                    level.addFreshEntity(crystal);
                    fuseCrystal = crystal;
                    crystalsLeft--;
                    sound(center.x, center.y, center.z, SoundEvents.END_PORTAL_SPAWN, 0.6f, 1.4f);
                } catch (RuntimeException e) {
                    fuseCrystal = null;
                }
            }
        }
        if (center == null) {
            return;
        }
        if (anchor) {
            sound(center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.9f, 1.0f);
        }
        fuseSpot = center;
        fuseAnchor = anchor;
        fuseTicks = anchor ? 8 : 12;
        fuseTotal = fuseTicks;
        fuseCharges = 0;
        retreatTicks = fuseTicks + 18;
        itemRation = 20;
        crystalCooldown = 30 + random.nextInt(10);
        useAnchorNext = !useAnchorNext;
    }

    private BlockPos findCrystalSpot(boolean forAnchor) {
        int px = (int) Math.floor(player.getX());
        int py = (int) Math.floor(player.getY());
        int pz = (int) Math.floor(player.getZ());
        int[][] offsets = {
                {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
                {2, 0}, {-2, 0}, {0, 2}, {0, -2},
                {2, 1}, {2, -1}, {-2, 1}, {-2, -1},
                {1, 2}, {-1, 2}, {1, -2}, {-1, -2}
        };
        int start = random.nextInt(offsets.length);
        int botX = (int) Math.floor(bot.getX());
        int botY = (int) Math.floor(bot.getY());
        int botZ = (int) Math.floor(bot.getZ());
        for (int i = 0; i < offsets.length; i++) {
            int[] off = offsets[(start + i) % offsets.length];
            int x = px + off[0];
            int z = pz + off[1];
            BlockPos spot;
            int centerY;
            if (forAnchor) {
                spot = new BlockPos(x, py, z);
                if (!level.getBlockState(spot).isAir()
                        || !level.getBlockState(spot.below()).isSolid()
                        || !level.getBlockState(spot.above()).isAir()) {
                    continue;
                }
                centerY = py;
            } else {
                spot = new BlockPos(x, py - 1, z);
                BlockState state = level.getBlockState(spot);
                if (!state.isSolid() || state.getDestroySpeed(level, spot) < 0) {
                    continue;
                }
                if (!level.getBlockState(spot.above()).isAir()
                        || !level.getBlockState(spot.above(2)).isAir()) {
                    continue;
                }
                centerY = py;
            }
            if ((x == botX && centerY == botY && z == botZ)
                    || (x == botX && centerY == botY + 1 && z == botZ)) {
                continue;
            }
            if (!withinBlockReach(spot)) {
                continue;
            }
            return spot;
        }
        return null;
    }

    private void tickFuse() {
        if (fuseSpot == null) {
            return;
        }
        if (fuseTicks > 0) {
            fuseTicks--;
            if (fuseAnchor && fuseBlock != null && level.getBlockState(fuseBlock).getBlock() == Blocks.RESPAWN_ANCHOR) {
                int want = Math.min(4, (fuseTotal - fuseTicks) / 2);
                if (want > fuseCharges) {
                    fuseCharges = want;
                    setAnchorCharges(fuseBlock, fuseCharges);
                    sound(fuseSpot.x, fuseSpot.y, fuseSpot.z, SoundEvents.RESPAWN_ANCHOR_CHARGE,
                            0.9f, 0.75f + 0.15f * fuseCharges);
                    particle(ParticleTypes.REVERSE_PORTAL, fuseSpot.x, fuseSpot.y, fuseSpot.z, 10, 0.25, 0.25, 0.25, 0.02);
                    bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
                }
            }
            if (fuseTicks > 0) {
                return;
            }
        }
        boolean playerNear = player.position().distanceToSqr(fuseSpot) <= 36.0
                && explosionExposure(fuseSpot, player) > 0.0;
        if (!playerNear) {
            fuseSpot = null;
            fuseBlock = null;
            if (fuseCrystal != null && fuseCrystal.isAlive()) {
                fuseCrystal.discard();
            }
            fuseCrystal = null;
            fuseAnchor = false;
            retreatTicks = 0;
            return;
        }
        Vec3 center = fuseSpot;
        BlockPos block = fuseBlock;
        boolean anchor = fuseAnchor;
        EndCrystal crystal = fuseCrystal;
        fuseSpot = null;
        fuseBlock = null;
        fuseCrystal = null;
        fuseCharges = 0;
        fuseTotal = 0;
        retreatTicks = 0;
        if (playerNear) {
            Entity source = crystal;
            level.explode(source, center.x, center.y, center.z, anchor ? 5.0f : 6.0f,
                    false, Level.ExplosionInteraction.NONE);
            absorbExternalVelocity();
        }
        if (crystal != null && crystal.isAlive()) {
            crystal.discard();
        }
        if (anchor && block != null) {
            level.setBlock(block, Blocks.AIR.defaultBlockState(), 3);
            sound(center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.8f, 1.0f);
        }
    }

    private static double explosionExposure(Vec3 center, Entity entity) {
        AABB box = entity.getBoundingBox();
        double stepX = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0);
        double stepY = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0);
        double stepZ = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        int seen = 0;
        int total = 0;
        for (double fx = 0.0; fx <= 1.0; fx += stepX) {
            for (double fy = 0.0; fy <= 1.0; fy += stepY) {
                for (double fz = 0.0; fz <= 1.0; fz += stepZ) {
                    double x = box.minX + (box.maxX - box.minX) * fx;
                    double y = box.minY + (box.maxY - box.minY) * fy;
                    double z = box.minZ + (box.maxZ - box.minZ) * fz;
                    Vec3 point = new Vec3(x, y, z);
                    Vec3 direction = center.subtract(point);
                    double length = direction.length();
                    if (length < 1.0E-6 || entity.level().clip(new net.minecraft.world.level.ClipContext(point,
                            center, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, entity)).getType()
                            == net.minecraft.world.phys.HitResult.Type.MISS) {
                        seen++;
                    }
                    total++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) seen / total;
    }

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
        BlockPos spot = findCrystalSpot(true);
        if (spot == null) {
            return;
        }
        placedBlocks.put(spot.immutable(), level.getBlockState(spot));
        level.setBlock(spot, Blocks.RAIL.defaultBlockState(), 3);
        sound(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 0.9f);
        bot.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        try {
            MinecartTNT cart = new MinecartTNT(net.minecraft.world.entity.EntityTypes.TNT_MINECART, level);
            cart.setPos(spot.getX() + 0.5, spot.getY() + 0.0625, spot.getZ() + 0.5);
            level.addFreshEntity(cart);
            fuseCart = cart;
            cartSpot = new Vec3(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5);
            cartTicks = 24;
            cartGrace = 0;
            railsLeft--;
            tntCartsLeft--;
            sound(cartSpot.x, cartSpot.y, cartSpot.z, SoundEvents.TNT_PRIMED, 1.0f, 1.0f);
            retreatTicks = cartTicks + 18;
            itemRation = 20;
            cartCooldown = 55 + random.nextInt(20);
        } catch (RuntimeException e) {
            level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3);
            placedBlocks.remove(spot);
        }
    }

    private void tickTntCart() {
        if (cartSpot == null) {
            return;
        }
        if (fuseCart == null || !fuseCart.isAlive() || fuseCart.isRemoved()) {
            fuseCart = null;
            cartSpot = null;
            return;
        }
        if (cartTicks > 0) {
            cartTicks--;
            if (cartTicks % 3 == 0) {
                particle(ParticleTypes.SMOKE, cartSpot.x, cartSpot.y, cartSpot.z, 4, 0.2, 0.2, 0.2, 0.01);
            }
            if (cartTicks > 0) {
                return;
            }
        }
        Vec3 center = fuseCart.position().add(0, 0.5, 0);
        MinecartTNT source = fuseCart;
        fuseCart = null;
        cartSpot = null;
        cartGrace = 0;
        retreatTicks = 0;
        sound(center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 1.0f);
        level.explode(source, center.x, center.y, center.z, 4.0f, false, Level.ExplosionInteraction.NONE);
        if (source != null && source.isAlive()) {
            source.discard();
        }
        absorbExternalVelocity();
    }

    private void setAnchorCharges(BlockPos pos, int charges) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() != Blocks.RESPAWN_ANCHOR) {
            return;
        }
        RespawnAnchorBlock anchor = (RespawnAnchorBlock) Blocks.RESPAWN_ANCHOR;
        for (var property : state.getProperties()) {
            if (property instanceof IntegerProperty integer && property.getName().equals("charges")) {
                int clamped = Math.max(0, Math.min(integer.getPossibleValues().size() - 1, charges));
                level.setBlock(pos, state.setValue(integer, clamped), 3);
                return;
            }
        }
    }

    // --- bow ----------------------------------------------------------------

    private void startBowDraw() {
        if (arrows <= 0) {
            return;
        }
        drawingBow = true;
        bowDrawTicks = 0;
        int skill = (int) Math.round(difficulty.prediction() * 5.0);
        bowDrawGoal = Math.max(10, Math.min(20, 15 + skill + random.nextInt(2)));
        showBow(true);
    }

    private void cancelBowDraw() {
        drawingBow = false;
        bowDrawTicks = 0;
        showBow(false);
    }

    private void showBow(boolean show) {
        if (bot == null || !bot.isAlive()) {
            return;
        }
        if (show) {
            if (!bowShown && !pickaxeShown) {
                axeShown = false;
                bowShown = true;
                bot.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            }
        } else if (bowShown) {
            bowShown = false;
            restoreMainHand();
        }
    }

    private void shoot(double distance, int drawTicks) {
        Vec3 eye = botEye();
        double t = Math.max(0.05, Math.min(1.0, drawTicks / 20.0));
        double power = Math.max(0.1, Math.min(1.0, (t * t + 2.0 * t) / 3.0));
        double speed = 3.0 * power;
        double travelTicks = distance / Math.max(0.5, speed);
        boolean perfect = perfectShots();
        double lead = perfect ? travelTicks : travelTicks * (0.25 + 0.75 * difficulty.prediction());
        Learner.Profile profile = profile();
        if (!perfect && profile != null && profile.known() && difficulty.learning() > 0.0) {
            lead += Math.min(2.0, profile.sprintRate * 2.0) * difficulty.learning();
        }
        Vec3 target = playerEye().add(player.getDeltaMovement().scale(lead));
        Vec3 aim = target.subtract(eye);
        if (aim.lengthSqr() < 1.0E-6) {
            return;
        }
        aim = aim.normalize();
        double error = perfect ? 0.0 : difficulty.aimErrorDegrees();
        Vec3 right = aim.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-4) {
            right = new Vec3(1, 0, 0);
        }
        right = right.normalize();
        Vec3 up = right.cross(aim).normalize();
        double yawError = Math.toRadians((random.nextDouble() - 0.5) * 2.0 * error);
        double pitchError = Math.toRadians((random.nextDouble() - 0.5) * error);
        aim = aim.add(right.scale(Math.tan(yawError))).add(up.scale(Math.tan(pitchError))).normalize();
        double arc = 0.02 * (3.0 / Math.max(0.5, speed)) * (3.0 / Math.max(0.5, speed));
        aim = aim.add(new Vec3(0, distance * arc, 0)).normalize();
        if (arrows <= 0) {
            return;
        }
        arrows--;
        try {
            Arrow arrow = new Arrow(level, eye.x, eye.y, eye.z, new ItemStack(Items.ARROW), null);
            arrow.setOwner(bot);
            arrow.shoot(aim.x, aim.y, aim.z, (float) speed, perfect ? 0.0f : 1.0f);
            arrow.setBaseDamage(3.0);
            level.addFreshEntity(arrow);
            if (perfect) {
                guidedArrows.add(arrow);
            }
        } catch (RuntimeException e) {
            arrows++;
            return;
        }
        sound(eye.x, eye.y, eye.z, SoundEvents.ARROW_SHOOT, 1.0f, 0.8f + 0.4f * (float) power);
        attackCooldown = Math.max(4, difficulty.attackCooldownTicks() / 2) + random.nextInt(4);
        idleTicks = 0;
    }

    private boolean perfectShots() {
        return unbeatable();
    }

    private void guideArrows() {
        if (guidedArrows.isEmpty()) {
            return;
        }
        for (int i = guidedArrows.size() - 1; i >= 0; i--) {
            Arrow arrow = guidedArrows.get(i);
            if (arrow == null || !arrow.isAlive() || arrow.isRemoved() || !player.isAlive()) {
                guidedArrows.remove(i);
                continue;
            }
            double speed = arrow.getDeltaMovement().length();
            if (speed < 0.05) {
                guidedArrows.remove(i);
                continue;
            }
            Vec3 center = player.getBoundingBox().getCenter();
            Vec3 to = center.subtract(arrow.position());
            double ticks = to.length() / Math.max(0.5, speed);
            Vec3 target = center.add(player.getDeltaMovement().scale(ticks));
            Vec3 aim = target.subtract(arrow.position());
            if (aim.lengthSqr() > 1.0E-6) {
                arrow.setDeltaMovement(aim.normalize().scale(speed));
            }
        }
    }

    // --- items --------------------------------------------------------------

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
            sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.GENERIC_DRINK.value(), 1.0f, 1.0f);
            actionBar("&7The bot drinks a healing potion...");
            return;
        }
        if (apples > 0) {
            apples--;
            useTicks = 32;
            useKind = 2;
            sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.GENERIC_EAT.value(), 1.0f, 1.0f);
            actionBar("&7The bot eats a golden apple...");
        }
    }

    private void finishUse() {
        int kind = useKind;
        useKind = 0;
        if (kind == 1) {
            bot.setHealth(Math.min(bot.getMaxHealth(), bot.getHealth() + 8.0f));
            healCooldown = 100;
            actionBar("&7The bot drank a healing potion.");
        } else if (kind == 2) {
            bot.setHealth(Math.min(bot.getMaxHealth(), bot.getHealth() + 4.0f));
            bot.setAbsorptionAmount(Math.min(8.0f, bot.getAbsorptionAmount() + 4.0f));
            healCooldown = 140;
            actionBar("&7The bot ate a golden apple.");
        } else if (kind == 3) {
            bot.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 240, 1, true, true));
            buffCooldown = 100;
            actionBar("&7The bot gained strength.");
        } else if (kind == 4) {
            bot.addEffect(new MobEffectInstance(MobEffects.SPEED, 240, 1, true, true));
            buffCooldown = 100;
            actionBar("&7The bot gained speed.");
        }
    }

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
        if (pearlCooldown == 0 && pearls > 0 && distance > 4.0) {
            Vec3 spot = findHighSpot();
            if (spot != null) {
                Vec3 from = botFeet();
                bot.setPos(spot.x, spot.y, spot.z);
                bot.setDeltaMovement(Vec3.ZERO);
                velX = 0;
                velY = 0;
                velZ = 0;
                onGround = true;
                fallDistance = 0;
                pearls--;
                pearlCooldown = 120;
                itemRation = 30;
                particle(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 24, 0.3, 0.5, 0.3, 0.2);
                particle(ParticleTypes.PORTAL, spot.x, spot.y + 1, spot.z, 24, 0.3, 0.5, 0.3, 0.2);
                sound(spot.x, spot.y, spot.z, SoundEvents.ENDER_PEARL_THROW, 0.9f, 1.0f);
            }
        }
        if (itemRation > 0) {
            return;
        }
        if (rodUses > 0 && rodCooldown == 0 && distance > 3.0 && distance < 8.0
                && bot.hasLineOfSight(player)) {
            Vec3 pull = botFeet().subtract(playerFeet());
            pull = new Vec3(pull.x, 0, pull.z);
            if (pull.lengthSqr() > 1.0E-4) {
                pull = pull.normalize().scale(0.9);
                Vec3 current = player.getDeltaMovement();
                player.setDeltaMovement(new Vec3(current.x / 2.0 + pull.x,
                        Math.max(current.y, 0.22), current.z / 2.0 + pull.z));
                        rodUses--;
                rodCooldown = 60;
                itemRation = 30;
                sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, 0.9f, 1.0f);
            }
        }
        if (itemRation > 0) {
            return;
        }
        if (trapCooldown == 0 && distance < 8.0 && bot.hasLineOfSight(player)) {
            if (distance >= 2.2 && distance < 4.2 && cobwebs > 0 && tryPlaceTrap(Blocks.COBWEB)) {
                cobwebs--;
                trapCooldown = 140;
                itemRation = 40;
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2, true, true));
            } else if (distance >= 2.2 && distance < 4.2 && lavaBuckets > 0 && tryPlaceTrap(Blocks.LAVA)) {
                lavaBuckets--;
                trapCooldown = 160;
                itemRation = 40;
            } else if (distance >= 3.0 && slownessPotions > 0) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 2, true, true));
                slownessPotions--;
                trapCooldown = 140;
                itemRation = 40;
                Vec3 eyes = botEye();
                particle(ParticleTypes.CLOUD, eyes.x, eyes.y, eyes.z, 10, 0.1, 0.1, 0.1, 0.0);
                sound(eyes.x, eyes.y, eyes.z, SoundEvents.SPLASH_POTION_BREAK, 1.0f, 1.0f);
            }
        }
    }

    private boolean tryPlaceTrap(Block block) {
        BlockPos feet = BlockPos.containing(player.getX(), player.getY(), player.getZ());
        if (!level.getBlockState(feet).isAir() || !withinBlockReach(feet)) {
            if (level.getBlockState(feet).getBlock() == Blocks.LAVA) {
                return false;
            }
            if (!level.getBlockState(feet).isAir()) {
                BlockPos above = feet.above();
                if (!level.getBlockState(above).isAir()) {
                    return false;
                }
                feet = above;
            }
        }
        if (!level.getBlockState(feet).isAir() || !withinBlockReach(feet)) {
            return false;
        }
        if (block == Blocks.LAVA && bot.position().distanceToSqr(feet.getX() + 0.5, feet.getY() + 0.5,
                feet.getZ() + 0.5) < 9.0) {
            return false;
        }
        placedBlocks.put(feet.immutable(), level.getBlockState(feet));
        level.setBlock(feet, block.defaultBlockState(), 3);
        sound(feet.getX(), feet.getY(), feet.getZ(),
                block == Blocks.LAVA ? SoundEvents.LAVA_POP : SoundEvents.PLAYER_ATTACK_WEAK, 0.9f, 1.0f);
        return true;
    }

    private Vec3 findHighSpot() {
        Vec3 pl = player.position();
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double horiz = Math.hypot(dx, dz);
                if (horiz < 1.5 || horiz > 6.0) {
                    continue;
                }
                int x = (int) Math.floor(pl.x) + dx;
                int z = (int) Math.floor(pl.z) + dz;
                for (int dy = 2; dy <= 7; dy++) {
                    int y = (int) Math.floor(pl.y) + dy;
                    if (y + 2 >= level.getMaxY()) {
                        continue;
                    }
                    BlockPos ground = new BlockPos(x, y - 1, z);
                    BlockPos at = new BlockPos(x, y, z);
                    BlockPos above = new BlockPos(x, y + 1, z);
                    if (!level.getBlockState(ground).isSolid() || !level.getBlockState(at).isAir()
                            || !level.getBlockState(above).isAir()) {
                        continue;
                    }
                    if (arena != null && !arena.contains(x + 0.5, y, z + 0.5)) {
                        continue;
                    }
                    double score = horiz + Math.abs(dy - 3) * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = new Vec3(x + 0.5, y, z + 0.5);
                    }
                }
            }
        }
        return best;
    }

    private void tryBuffs() {
        if (!unbeatable() || useTicks > 0 || buffCooldown > 0 || itemRation > 0 || drawingBow) {
            return;
        }
        if (horizontalDistance() < 5.0 || horizontalDistance() > 12.0) {
            return;
        }
        if (strengthPotions > 0 && bot.getEffect(MobEffects.STRENGTH) == null) {
            strengthPotions--;
            useTicks = 32;
            useKind = 3;
            itemRation = 40;
            sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.GENERIC_DRINK.value(), 1.0f, 1.0f);
            actionBar("&7The bot drinks a potion of strength...");
            return;
        }
        if (speedPotions > 0 && bot.getEffect(MobEffects.SPEED) == null) {
            speedPotions--;
            useTicks = 32;
            useKind = 4;
            itemRation = 40;
            sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.GENERIC_DRINK.value(), 1.0f, 1.0f);
            actionBar("&7The bot drinks a potion of swiftness...");
        }
    }

    private boolean unbeatable() {
        return "unbeatable".equalsIgnoreCase(difficulty.id()) || difficulty.prediction() >= 1.0;
    }

    private boolean usesRanged() {
        return arrows > 0 && (kit.ranged() || (unbeatable() && kitBow));
    }

    private int minHitCooldown() {
        int floor = kit.hitCooldownTicks() > 0 ? kit.hitCooldownTicks() : kit.attackSpeedTicks();
        return Math.max(1, floor);
    }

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

    // --- incoming damage ----------------------------------------------------

    public void onPlayerHit(ServerPlayer attacker, boolean projectile) {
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
            if (attacker != null && !attacker.onGround() && attacker.getDeltaMovement().y < 0.0) {
                critHits++;
            }
        }
        if (difficulty.prediction() >= 0.5 && random.nextDouble() < 0.35 * difficulty.prediction()) {
            strafeTimer = Math.min(strafeTimer, 2);
        }
    }

    public void knockbackFrom(ServerPlayer attacker) {
        Vec3 direction = botFeet().subtract(attacker.position());
        direction = new Vec3(direction.x, 0, direction.z);
        if (direction.lengthSqr() < 1.0E-4) {
            direction = new Vec3(0, 0, 1);
        }
        direction = direction.normalize();
        ItemStack weapon = attacker.getInventory().getSelectedItem();
        int knockbackLevel = Kit.enchantLevel(weapon, net.minecraft.world.item.enchantment.Enchantments.KNOCKBACK);
        double strength = KNOCKBACK + (attacker.isSprinting() ? KNOCKBACK : 0.0) + 0.5 * knockbackLevel;
        AttributeInstance resistance = bot.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            strength *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        double oldVelY = velY;
        velX = velX / 2.0 + direction.x * strength;
        velZ = velZ / 2.0 + direction.z * strength;
        if (onGround) {
            velY = Math.min(0.4, oldVelY / 2.0 + strength);
            onGround = false;
        }
    }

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
        AttributeInstance resistance = bot.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (resistance != null) {
            push *= 1.0 - Math.min(1.0, Math.max(0.0, resistance.getValue()));
        }
        velX = velX / 2.0 + dx * push;
        velZ = velZ / 2.0 + dz * push;
    }

    public boolean isApplyingHit() {
        return applyingHit;
    }

    private boolean playerShieldBlocks() {
        if (!player.isUsingItem() || !player.getUseItem().getItem().equals(Items.SHIELD)
                || player.getCooldowns().isOnCooldown(new ItemStack(Items.SHIELD))) {
            return false;
        }
        Vec3 toBot = botEye().subtract(playerEye());
        toBot = new Vec3(toBot.x, 0, toBot.z);
        Vec3 look = player.getLookAngle();
        look = new Vec3(look.x, 0, look.z);
        if (toBot.lengthSqr() < 1.0E-4 || look.lengthSqr() < 1.0E-4) {
            return true;
        }
        return look.normalize().dot(toBot.normalize()) > 0.15;
    }

    private boolean botUsesAxe() {
        return axeShown && botAxe != null;
    }

    private boolean hasAxe() {
        return botAxe != null;
    }

    private void showAxe(boolean show) {
        if (bot == null || !bot.isAlive() || botAxe == null) {
            return;
        }
        if (show) {
            if (!axeShown) {
                pickaxeShown = false;
                bowShown = false;
                axeShown = true;
                bot.setItemSlot(EquipmentSlot.MAINHAND, botAxe.copy());
            }
        } else if (axeShown) {
            axeShown = false;
            restoreMainHand();
        }
    }

    private void syncShield() {
        if (bot == null || !bot.isAlive()) {
            return;
        }
        boolean guard = guarding() && bot.getOffhandItem().getItem() == Items.SHIELD;
        if (guard && !shieldRaised) {
            bot.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            shieldRaised = true;
        } else if (!guard && shieldRaised) {
            bot.stopUsingItem();
            shieldRaised = false;
        }
    }

    public boolean guarding() {
        if (!kit.shield() || difficulty.prediction() < 0.5 || shieldDisabledTicks > 0) {
            return false;
        }
        if (unbeatable()) {
            return true;
        }
        if (attackCooldown <= 4 || useTicks > 0 || drawingBow) {
            return false;
        }
        return horizontalDistance() < 4.2;
    }

    public boolean godlike() {
        return unbeatable();
    }

    public boolean botBlocksHit(Entity source) {
        if (!guarding() || source == null) {
            return false;
        }
        if (unbeatable()) {
            return true;
        }
        Vec3 look = bot.getLookAngle();
        look = new Vec3(look.x, 0, look.z);
        Vec3 to = source.position().add(0, source.getBbHeight() * 0.5, 0).subtract(botEye());
        to = new Vec3(to.x, 0, to.z);
        if (look.lengthSqr() < 1.0E-4 || to.lengthSqr() < 1.0E-4) {
            return true;
        }
        return look.normalize().dot(to.normalize()) > 0.0;
    }

    public void onBlockedHit(boolean axe) {
        if (level == null || bot == null) {
            return;
        }
        sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.SHIELD_BLOCK.value(), 1.0f, 1.0f);
        if (axe) {
            shieldDisabledTicks = 100;
            if (shieldRaised) {
                bot.stopUsingItem();
                shieldRaised = false;
            }
            sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.SHIELD_BREAK.value(), 1.0f, 1.0f);
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &7The bot's shield is disabled for 5 seconds."), true);
        }
    }

    public boolean useTotem() {
        if (totems <= 0) {
            return false;
        }
        totems--;
        for (MobEffectInstance effect : new ArrayList<>(bot.getActiveEffects())) {
            bot.removeEffect(effect.getEffect());
        }
        bot.setHealth(1.0f);
        bot.setAbsorptionAmount(0.0f);
        bot.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1, true, true));
        bot.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1, true, true));
        bot.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0, true, true));
        bot.clearFire();
        sound(bot.getX(), bot.getY(), bot.getZ(), SoundEvents.TOTEM_USE, 1.0f, 1.0f);
        actionBar("&7The bot used a totem of undying.");
        return true;
    }

    // --- observation --------------------------------------------------------

    private void sample(double distance) {
        Vec3 velocity = player.getDeltaMovement();
        Vec3 horizontal = new Vec3(velocity.x, 0, velocity.z);
        if (horizontal.lengthSqr() > 0.0025) {
            double dot = horizontal.normalize().dot(rightOf(player.getYRot()));
            if (dot > 0.25) {
                rightSamples++;
            } else if (dot < -0.25) {
                leftSamples++;
            }
        }
        if (!player.onGround() && velocity.y > 0.05) {
            jumpSamples++;
        }
        if (player.isSprinting()) {
            sprintSamples++;
        }
        distanceSum += distance;
        samples++;
    }

    private static Vec3 rightOf(float yawDegrees) {
        double yaw = Math.toRadians(yawDegrees);
        return new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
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

    private void showStatus() {
        double health = bot.getHealth();
        double max = bot.getMaxHealth();
        actionBar("&c" + state.botName + " &7" + String.format(Locale.ROOT, "%.1f", health) + "/"
                + String.format(Locale.ROOT, "%.0f", max) + " &8| &7" + difficulty.displayName()
                + " &8| &7" + kit.displayName() + " &8| &7Your hits: &f" + playerHits);
    }

    // --- end ----------------------------------------------------------------

    public void finish(Outcome outcome) {
        if (finished) {
            return;
        }
        finished = true;
        double playerHpLeft = player.isAlive() ? player.getHealth() : 0.0;
        double botHpLeft = bot != null && bot.isAlive() ? bot.getHealth() : 0.0;
        if (fuseCrystal != null && fuseCrystal.isAlive()) {
            fuseCrystal.discard();
        }
        fuseSpot = null;
        fuseCrystal = null;
        if (fuseCart != null && fuseCart.isAlive()) {
            fuseCart.discard();
        }
        fuseCart = null;
        cartSpot = null;
        stopMining();
        if (bot != null && bot.isAlive()) {
            bot.discard();
        }
        restoreBlocks();
        if (!summoned && state.clearArenaItems && level != null) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity item && !originalItems.contains(item.getUUID())) {
                    item.discard();
                }
            }
        }
        restorePlayer();
        if (!summoned && state.returnPlayer && player.isAlive() && level != null) {
            teleportBack();
        }
        if (player.isAlive()) {
            player.clearFire();
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(20.0f);
        }
        manager.unregister(this);
        switch (outcome) {
            case PLAYER_WON -> {
                player.sendSystemMessage(Msg.of("&8[&cObot&8] &aYou beat the bot. Well fought."));
                sound(player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, 1.0f, 1.2f);
            }
            case BOT_WON -> player.sendSystemMessage(Msg.of("&8[&cObot&8] &cThe bot won this duel."));
            case ABORTED -> player.sendSystemMessage(Msg.of("&8[&cObot&8] &7The duel ended."));
        }
        if (outcome != Outcome.ABORTED && player.isAlive()) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Battle report: &f" + kit.displayName()
                    + " &7- &f" + String.format(Locale.ROOT, "%.1f", ticks / 20.0)
                    + "&7s, hits &f" + playerHits + "&7/&f" + botHits
                    + "&7, HP left &f" + String.format(Locale.ROOT, "%.1f", playerHpLeft)
                    + "&7/&f" + String.format(Locale.ROOT, "%.1f", botHpLeft)));
        }
        if (state.learner != null) {
            state.learner.record(player.getUUID(), player.getName().getString(), observation(),
                    outcome == Outcome.PLAYER_WON, outcome != Outcome.ABORTED,
                    state.learningEnabled ? difficulty.learning() : 0.0,
                    state.pointsFor(difficulty.id()));
            state.learner.save();
        }
        manager.onDuelEnd(player, outcome);
    }

    private void teleportBack() {
        if (level == null || !player.isAlive()) {
            return;
        }
        ServerLevel back = level.getServer().getLevel(returnDimension);
        if (back == null) {
            return;
        }
        double y = safeY(back, returnX, returnY, returnZ);
        player.teleportTo(back, returnX, y, returnZ, Set.of(), returnYaw, 0.0f, true);
        player.resetFallDistance();
    }

    private static double safeY(ServerLevel level, double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int top = Math.min(level.getMaxY() - 1, (int) Math.floor(y) + 2);
        for (int by = top; by >= level.getMinY(); by--) {
            BlockState state = level.getBlockState(new BlockPos(bx, by, bz));
            if (!state.isAir() && state.isSolid()) {
                return by + 1.0;
            }
        }
        return y;
    }

    public boolean finished() {
        return finished;
    }

    public ServerPlayer player() {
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

    public ServerLevel level() {
        return level;
    }
}
