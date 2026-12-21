package dev.obot.pvpbot;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

/** The gear a bot wears, and the small rules that come with it. */
public final class Kit {

    private final String id;
    private final String displayName;
    private final Material icon;
    private final ItemStack helmet;
    private final ItemStack chestplate;
    private final ItemStack leggings;
    private final ItemStack boots;
    private final ItemStack mainHand;
    private final ItemStack offHand;
    /** Full player inventory (36 slots) saved for the kit; slot 0 is the main hand. */
    private final ItemStack[] items;
    private final boolean shield;
    private final double weaponDamage;
    private final int totems;
    private final int healPotions;
    private final int goldenApples;
    private final boolean ranged;
    private final boolean crystals;
    private final boolean mace;
    private final int maceDensity;
    private final int maceBreach;
    private final int windBurst;
    private final boolean blocks;
    private final Material blockMaterial;
    private final int blockCount;
    private final int windCharges;
    private final ItemStack pickaxe;
    private final int obsidian;
    private final int glowstone;
    private final int anchors;
    private final int tntCarts;
    private final int rails;
    private final int hitCooldownTicks;
    private final Map<String, Integer> effects;

    private Kit(Builder builder) {
        this.id = builder.id;
        this.displayName = builder.displayName;
        this.icon = builder.icon;
        this.helmet = builder.helmet;
        this.chestplate = builder.chestplate;
        this.leggings = builder.leggings;
        this.boots = builder.boots;
        this.mainHand = builder.mainHand;
        this.offHand = builder.offHand;
        this.items = copyItems(builder.items);
        this.shield = builder.shield;
        this.weaponDamage = builder.weaponDamage;
        this.totems = builder.totems;
        this.healPotions = builder.healPotions;
        this.goldenApples = builder.goldenApples;
        this.ranged = builder.ranged;
        this.crystals = builder.crystals;
        this.mace = builder.mace;
        int density = 0;
        int breach = 0;
        int burst = 0;
        if (builder.mainHand != null) {
            ItemMeta meta = builder.mainHand.getItemMeta();
            if (meta != null) {
                density = meta.getEnchantLevel(Enchantment.DENSITY);
                breach = meta.getEnchantLevel(Enchantment.BREACH);
                burst = meta.getEnchantLevel(Enchantment.WIND_BURST);
            }
        }
        this.maceDensity = density;
        this.maceBreach = breach;
        this.windBurst = burst;
        this.blocks = builder.blocks;
        this.blockMaterial = builder.blockMaterial;
        this.blockCount = builder.blockCount;
        this.windCharges = builder.windCharges;
        this.pickaxe = builder.pickaxe;
        this.obsidian = builder.obsidian;
        this.glowstone = builder.glowstone;
        this.anchors = builder.anchors;
        this.tntCarts = builder.tntCarts;
        this.rails = builder.rails;
        this.hitCooldownTicks = builder.hitCooldownTicks;
        this.effects = new LinkedHashMap<>(builder.effects);
    }

    /** Builds a kit; config.yml fills the fields. */
    public static final class Builder {
        private final String id;
        private String displayName;
        private Material icon;
        private ItemStack helmet;
        private ItemStack chestplate;
        private ItemStack leggings;
        private ItemStack boots;
        private ItemStack mainHand;
        private ItemStack offHand;
        private ItemStack[] items;
        private boolean shield;
        private double weaponDamage = 7.0;
        private int totems;
        private int healPotions;
        private int goldenApples;
        private boolean ranged;
        private boolean crystals;
        private boolean mace;
        private boolean blocks;
        private Material blockMaterial = Material.COBBLESTONE;
        private int blockCount;
        private int windCharges;
        private ItemStack pickaxe;
        private int obsidian;
        private int glowstone;
        private int anchors;
        private int tntCarts;
        private int rails;
        private int hitCooldownTicks;
        private Map<String, Integer> effects = new LinkedHashMap<>();

        public Builder(String id) {
            this.id = id;
            this.displayName = id;
        }

        public Builder displayName(String value) {
            this.displayName = value;
            return this;
        }

        public Builder icon(Material value) {
            this.icon = value;
            return this;
        }

        public Builder armor(ItemStack helmet, ItemStack chestplate, ItemStack leggings, ItemStack boots) {
            this.helmet = helmet;
            this.chestplate = chestplate;
            this.leggings = leggings;
            this.boots = boots;
            return this;
        }

        public Builder hands(ItemStack mainHand, ItemStack offHand) {
            this.mainHand = mainHand;
            this.offHand = offHand;
            return this;
        }

        /** Full player inventory (36 slots), slot 0 is the main hand. */
        public Builder items(ItemStack[] value) {
            this.items = value;
            return this;
        }

        public Builder shield(boolean value) {
            this.shield = value;
            return this;
        }

        public Builder weaponDamage(double value) {
            this.weaponDamage = value;
            return this;
        }

        public Builder totems(int value) {
            this.totems = value;
            return this;
        }

        public Builder healPotions(int value) {
            this.healPotions = value;
            return this;
        }

        public Builder goldenApples(int value) {
            this.goldenApples = value;
            return this;
        }

        public Builder ranged(boolean value) {
            this.ranged = value;
            return this;
        }

        public Builder crystals(boolean value) {
            this.crystals = value;
            return this;
        }

        public Builder mace(boolean value) {
            this.mace = value;
            return this;
        }

        public Builder blocks(boolean value) {
            this.blocks = value;
            return this;
        }

        public Builder blockMaterial(Material value) {
            this.blockMaterial = value == null ? Material.COBBLESTONE : value;
            return this;
        }

        public Builder blockCount(int value) {
            this.blockCount = Math.max(0, value);
            return this;
        }

        public Builder windCharges(int value) {
            this.windCharges = Math.max(0, value);
            return this;
        }

        public Builder pickaxe(ItemStack value) {
            this.pickaxe = value;
            return this;
        }

        public Builder obsidian(int value) {
            this.obsidian = Math.max(0, value);
            return this;
        }

        public Builder glowstone(int value) {
            this.glowstone = Math.max(0, value);
            return this;
        }

        public Builder anchors(int value) {
            this.anchors = Math.max(0, value);
            return this;
        }

        public Builder tntCarts(int value) {
            this.tntCarts = Math.max(0, value);
            return this;
        }

        public Builder rails(int value) {
            this.rails = Math.max(0, value);
            return this;
        }

        public Builder hitCooldownTicks(int value) {
            this.hitCooldownTicks = Math.max(0, value);
            return this;
        }

        /** Potion effects for the bot, for example speed: 2. */
        public Builder effects(Map<String, Integer> value) {
            this.effects = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public Kit build() {
            return new Kit(this);
        }
    }

    /** A kit that copies what the player wears right now. Used by /obot mirror. */
    public static Kit mirrorOf(Player player) {
        EntityEquipment gear = player.getEquipment();
        ItemStack weapon = gear == null ? null : gear.getItemInMainHand();
        ItemStack offHand = gear == null ? null : gear.getItemInOffHand();
        boolean shield = offHand != null && offHand.getType() == Material.SHIELD;
        return new Builder("mirror")
                .displayName("&dMirror")
                .armor(gear == null ? null : gear.getHelmet(),
                        gear == null ? null : gear.getChestplate(),
                        gear == null ? null : gear.getLeggings(),
                        gear == null ? null : gear.getBoots())
                .hands(weapon, offHand)
                .shield(shield)
                .weaponDamage(weaponDamageOf(weapon))
                .ranged(weapon != null && weapon.getType() == Material.BOW)
                .mace(weapon != null && weapon.getType() == Material.MACE)
                .windCharges(offHand != null && offHand.getType() == Material.WIND_CHARGE ? 16 : 0)
                .build();
    }

    public void applyTo(LivingEntity entity) {
        EntityEquipment gear = entity.getEquipment();
        if (gear == null) {
            return;
        }
        gear.setHelmet(copy(helmet));
        gear.setChestplate(copy(chestplate));
        gear.setLeggings(copy(leggings));
        gear.setBoots(copy(boots));
        if (entity instanceof Player player && hasItems()) {
            player.getInventory().setStorageContents(items());
            player.getInventory().setHeldItemSlot(0);
            gear.setItemInMainHand(copy(items[0] != null ? items[0] : mainHand));
        } else {
            gear.setItemInMainHand(copy(mainHand));
        }
        gear.setItemInOffHand(copy(offHand));
        // Only mobs have drop chances; players and mannequins do not.
        if (entity instanceof org.bukkit.entity.Mob) {
            gear.setHelmetDropChance(0.0f);
            gear.setChestplateDropChance(0.0f);
            gear.setLeggingsDropChance(0.0f);
            gear.setBootsDropChance(0.0f);
            gear.setItemInMainHandDropChance(0.0f);
            gear.setItemInOffHandDropChance(0.0f);
        }
        for (Map.Entry<String, Integer> entry : effects.entrySet()) {
            PotionEffectType type = potionType(entry.getKey());
            if (type != null) {
                entity.addPotionEffect(new PotionEffect(type, PotionEffect.INFINITE_DURATION,
                        Math.max(0, entry.getValue()), false, false, true));
            }
        }
    }

    /** Finds a potion effect by its Minecraft name, for example speed or strength. */
    public static PotionEffectType potionType(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String key = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(key));
        if (type != null) {
            return type;
        }
        return switch (key) {
            case "speed" -> PotionEffectType.SPEED;
            case "strength" -> PotionEffectType.STRENGTH;
            case "regeneration" -> PotionEffectType.REGENERATION;
            case "resistance" -> PotionEffectType.RESISTANCE;
            case "fire_resistance" -> PotionEffectType.FIRE_RESISTANCE;
            case "jump_boost" -> PotionEffectType.JUMP_BOOST;
            case "absorption" -> PotionEffectType.ABSORPTION;
            case "health_boost" -> PotionEffectType.HEALTH_BOOST;
            case "slow_falling" -> PotionEffectType.SLOW_FALLING;
            default -> null;
        };
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null ? null : stack.clone();
    }

    static ItemStack copyOf(ItemStack stack) {
        return copy(stack);
    }

    /** Base melee damage of an item, before the difficulty multiplier. */
    public static double weaponDamageOf(ItemStack stack) {
        if (stack == null) {
            return 1.0;
        }
        Material type = stack.getType();
        double base = switch (type) {
            case NETHERITE_SWORD -> 8.0;
            case DIAMOND_SWORD -> 7.0;
            case IRON_SWORD -> 6.0;
            case STONE_SWORD -> 5.0;
            case WOODEN_SWORD, GOLDEN_SWORD -> 4.0;
            case NETHERITE_AXE -> 10.0;
            case DIAMOND_AXE, IRON_AXE, STONE_AXE -> 9.0;
            case WOODEN_AXE, GOLDEN_AXE -> 7.0;
            case TRIDENT -> 9.0;
            case MACE -> 6.0;
            default -> 1.0;
        };
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            int sharpness = meta.getEnchantLevel(Enchantment.SHARPNESS);
            if (sharpness > 0) {
                base += 0.5 * sharpness + 0.5;
            }
        }
        return base;
    }

    /**
     * Finds a material by name. A few short names from older versions no longer
     * exist in Minecraft 26, so they map to their white variant.
     */
    public static Material materialOf(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String key = name.trim().toUpperCase(Locale.ROOT);
        Material material = Material.matchMaterial(key);
        if (material != null) {
            return material;
        }
        return switch (key) {
            case "WOOL" -> Material.WHITE_WOOL;
            case "CARPET" -> Material.WHITE_CARPET;
            case "PLANKS", "WOOD" -> Material.OAK_PLANKS;
            case "LOG" -> Material.OAK_LOG;
            case "LEAVES" -> Material.OAK_LEAVES;
            case "TERRACOTTA", "HARDENED_CLAY" -> Material.TERRACOTTA;
            case "STAINED_CLAY" -> Material.WHITE_TERRACOTTA;
            default -> null;
        };
    }

    static ItemStack item(String materialName, Map<String, Integer> enchants) {
        if (materialName == null || materialName.isBlank()) {
            return null;
        }
        Material material = materialOf(materialName);
        if (material == null) {
            return null;
        }
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (enchants != null) {
                for (Map.Entry<String, Integer> entry : enchants.entrySet()) {
                    Enchantment enchantment = Registry.ENCHANTMENT.get(
                            NamespacedKey.minecraft(entry.getKey().toLowerCase(Locale.ROOT)));
                    if (enchantment != null) {
                        meta.addEnchant(enchantment, entry.getValue(), true);
                    }
                }
            }
            if (meta.hasEnchants()) {
                meta.setUnbreakable(true);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** Menu icon chosen by an operator, or null to use the main hand item. */
    public Material icon() {
        return icon;
    }

    /** Gear getters, used by the kit editor to copy the kit into config. */
    public ItemStack helmet() {
        return copy(helmet);
    }

    public ItemStack chestplate() {
        return copy(chestplate);
    }

    public ItemStack leggings() {
        return copy(leggings);
    }

    public ItemStack boots() {
        return copy(boots);
    }

    public ItemStack mainHand() {
        return copy(mainHand);
    }

    public ItemStack offHand() {
        return copy(offHand);
    }

    /** Full player inventory (36 slots), slot 0 is the main hand. */
    public ItemStack[] items() {
        return copyItems(items);
    }

    /** True when the kit has a saved inventory. */
    public boolean hasItems() {
        if (items == null) {
            return false;
        }
        for (ItemStack stack : items) {
            if (stack != null && !stack.getType().isAir()) {
                return true;
            }
        }
        return false;
    }

    /** Saves inventory slots as Base64 text for custom-kits.yml. */
    public static List<String> encodeItems(ItemStack[] slots) {
        List<String> out = new ArrayList<>();
        if (slots == null) {
            return out;
        }
        for (ItemStack stack : slots) {
            if (stack == null || stack.getType().isAir()) {
                out.add("");
                continue;
            }
            try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    BukkitObjectOutputStream data = new BukkitObjectOutputStream(bytes)) {
                data.writeObject(stack);
                data.flush();
                out.add(Base64.getEncoder().encodeToString(bytes.toByteArray()));
            } catch (IOException e) {
                out.add("");
            }
        }
        return out;
    }

    /** Reads inventory slots saved by encodeItems. */
    public static ItemStack[] decodeItems(List<?> list) {
        ItemStack[] slots = new ItemStack[36];
        if (list == null) {
            return slots;
        }
        int limit = Math.min(slots.length, list.size());
        for (int i = 0; i < limit; i++) {
            Object raw = list.get(i);
            if (!(raw instanceof String text) || text.isEmpty()) {
                continue;
            }
            try (ByteArrayInputStream bytes = new ByteArrayInputStream(Base64.getDecoder().decode(text));
                    BukkitObjectInputStream data = new BukkitObjectInputStream(bytes)) {
                Object value = data.readObject();
                if (value instanceof ItemStack stack && !stack.getType().isAir()) {
                    slots[i] = stack;
                }
            } catch (Exception ignored) {
                // Broken slot: leave it empty.
            }
        }
        return slots;
    }

    private static ItemStack[] copyItems(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[36];
        if (source == null) {
            return copy;
        }
        int limit = Math.min(copy.length, source.length);
        for (int i = 0; i < limit; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }
        return copy;
    }

    public boolean shield() {
        return shield;
    }

    public double weaponDamage() {
        return weaponDamage;
    }

    public int totems() {
        return totems;
    }

    public int healPotions() {
        return healPotions;
    }

    public int goldenApples() {
        return goldenApples;
    }

    public boolean ranged() {
        return ranged;
    }

    public boolean crystals() {
        return crystals;
    }

    public boolean mace() {
        return mace;
    }

    public int maceDensity() {
        return maceDensity;
    }

    public int maceBreach() {
        return maceBreach;
    }

    public int windBurst() {
        return windBurst;
    }

    public boolean blocks() {
        return blocks;
    }

    public Material blockMaterial() {
        return blockMaterial;
    }

    public int blockCount() {
        return blockCount;
    }

    public int windCharges() {
        return windCharges;
    }

    public ItemStack pickaxe() {
        return pickaxe == null ? null : pickaxe.clone();
    }

    public int obsidian() {
        return obsidian;
    }

    public int glowstone() {
        return glowstone;
    }

    public int anchors() {
        return anchors;
    }

    public int tntCarts() {
        return tntCarts;
    }

    public int rails() {
        return rails;
    }

    /** 0 means the difficulty decides the hit speed. */
    public int hitCooldownTicks() {
        return hitCooldownTicks;
    }

    /** Attack speed of the main hand item, the same value a player has. */
    public double attackSpeed() {
        Material type = mainHand == null ? Material.AIR : mainHand.getType();
        return switch (type) {
            case WOODEN_SWORD, STONE_SWORD, IRON_SWORD, DIAMOND_SWORD, GOLDEN_SWORD, NETHERITE_SWORD -> 1.6;
            case NETHERITE_AXE, DIAMOND_AXE, GOLDEN_AXE -> 1.0;
            case IRON_AXE -> 0.9;
            case WOODEN_AXE, STONE_AXE -> 0.8;
            case TRIDENT -> 1.1;
            case MACE -> 0.6;
            case BOW -> 1.0;
            default -> 4.0;
        };
    }

    /** Ticks a player needs for a full-strength hit with this weapon. */
    public int attackSpeedTicks() {
        return (int) Math.ceil(20.0 / attackSpeed());
    }

    /** Potion effect names and levels the bot gets when the duel starts. */
    public Map<String, Integer> effects() {
        return new LinkedHashMap<>(effects);
    }

    /** Short equipment text, used in /obot kit. */
    public List<String> summary() {
        return List.of(
                "&7Main hand: &f" + name(mainHand),
                "&7Off hand: &f" + name(offHand),
                "&7Armour: &f" + name(helmet) + "&7, &f" + name(chestplate) + "&7, &f"
                        + name(leggings) + "&7, &f" + name(boots),
                "&7Inventory items: &f" + itemCount());
    }

    private int itemCount() {
        int count = 0;
        for (ItemStack stack : items) {
            if (stack != null && !stack.getType().isAir()) {
                count++;
            }
        }
        return count;
    }

    /** Rules text, used in /obot kit. */
    public List<String> rules() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        lines.add("&7Damage: &f" + String.format("%.1f", weaponDamage)
                + "&7, attack speed: &f" + String.format("%.1f", attackSpeed())
                + " &7(&f" + attackSpeedTicks() + " &7ticks per hit)");
        if (shield) {
            lines.add("&7Shield guard: &fyes &7(raises its shield between hits and blocks attacks)");
        }
        if (totems > 0) {
            lines.add("&7Totems: &f" + totems);
        }
        if (healPotions > 0) {
            lines.add("&7Healing potions: &f" + healPotions);
        }
        if (goldenApples > 0) {
            lines.add("&7Golden apples: &f" + goldenApples + " &7(heal and absorption)");
        }
        if (ranged) {
            lines.add("&7Bow: &fyes &7(shoots arrows at range)");
        }
        if (crystals) {
            lines.add("&7End crystals: &fyes &7(drops and explodes them)");
        }
        if (mace) {
            lines.add("&7Mace: &fyes &7(throws wind charges, jumps high and slams on the way down)");
            if (maceDensity > 0) {
                lines.add("&7Mace density: &f" + maceDensity);
            }
            if (maceBreach > 0) {
                lines.add("&7Mace breach: &f" + maceBreach + " &7(ignores part of the armour)");
            }
            if (windBurst > 0) {
                lines.add("&7Wind burst: &f" + windBurst + " &7(jumps up again after a slam)");
            }
        }
        if (windCharges > 0) {
            lines.add("&7Wind charges: &f" + windCharges);
        }
        if (blocks) {
            lines.add("&7Blocks: &f" + blockCount + " " + blockMaterial.name().toLowerCase(Locale.ROOT)
                    + " &7(places blocks to bridge, tower, climb or break a fall)");
        }
        if (pickaxe != null) {
            lines.add("&7Pickaxe: &f" + pickaxe.getType().name().toLowerCase(Locale.ROOT)
                    + " &7(mines blocks in the way)");
        }
        if (obsidian > 0 || anchors > 0) {
            lines.add("&7Crystal blocks: &f" + obsidian + " obsidian, " + glowstone
                    + " glowstone, " + anchors + " respawn anchors");
        }
        if (tntCarts > 0) {
            lines.add("&7TNT minecarts: &f" + tntCarts + " &7with &f" + rails
                    + " rails &7(places a rail near you and lights a TNT minecart)");
        }
        if (hitCooldownTicks > 0) {
            lines.add("&7Hit speed: &f" + hitCooldownTicks + " ticks &7(fixed by the kit)");
        }
        if (!effects.isEmpty()) {
            StringBuilder text = new StringBuilder();
            for (Map.Entry<String, Integer> entry : effects.entrySet()) {
                if (text.length() > 0) {
                    text.append("&7, &f");
                }
                text.append(entry.getKey().replace('_', ' ')).append(' ').append(entry.getValue() + 1);
            }
            lines.add("&7Effects: &f" + text);
        }
        return lines;
    }

    private static String name(ItemStack stack) {
        return stack == null ? "-" : stack.getType().name().toLowerCase(Locale.ROOT);
    }
}
