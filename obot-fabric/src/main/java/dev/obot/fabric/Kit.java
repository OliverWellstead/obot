package dev.obot.fabric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The gear a bot wears, and the small rules that come with it. */
public final class Kit {

    private final String id;
    private final String displayName;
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
    private final Item blockItem;
    private final BlockState blockState;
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
        this.helmet = copy(builder.helmet);
        this.chestplate = copy(builder.chestplate);
        this.leggings = copy(builder.leggings);
        this.boots = copy(builder.boots);
        this.mainHand = copy(builder.mainHand);
        this.offHand = copy(builder.offHand);
        this.items = copyItems(builder.items);
        this.shield = builder.shield;
        this.weaponDamage = builder.weaponDamage;
        this.totems = builder.totems;
        this.healPotions = builder.healPotions;
        this.goldenApples = builder.goldenApples;
        this.ranged = builder.ranged;
        this.crystals = builder.crystals;
        this.mace = builder.mace;
        this.maceDensity = Math.max(0, enchantLevel(this.mainHand, Enchantments.DENSITY));
        this.maceBreach = Math.max(0, enchantLevel(this.mainHand, Enchantments.BREACH));
        this.windBurst = Math.max(0, enchantLevel(this.mainHand, Enchantments.WIND_BURST));
        this.blocks = builder.blocks;
        this.blockItem = builder.blockItem == null ? Items.COBBLESTONE : builder.blockItem;
        Block block = Block.byItem(this.blockItem);
        this.blockState = (block == null || block == Blocks.AIR)
                ? Blocks.COBBLESTONE.defaultBlockState() : block.defaultBlockState();
        this.blockCount = builder.blockCount;
        this.windCharges = builder.windCharges;
        this.pickaxe = copy(builder.pickaxe);
        this.obsidian = builder.obsidian;
        this.glowstone = builder.glowstone;
        this.anchors = builder.anchors;
        this.tntCarts = builder.tntCarts;
        this.rails = builder.rails;
        this.hitCooldownTicks = builder.hitCooldownTicks;
        this.effects = new LinkedHashMap<>(builder.effects);
    }

    /** Builds a kit from rules and gear. */
    public static final class Builder {
        private final String id;
        private String displayName;
        private ItemStack helmet = ItemStack.EMPTY;
        private ItemStack chestplate = ItemStack.EMPTY;
        private ItemStack leggings = ItemStack.EMPTY;
        private ItemStack boots = ItemStack.EMPTY;
        private ItemStack mainHand = ItemStack.EMPTY;
        private ItemStack offHand = ItemStack.EMPTY;
        private ItemStack[] items;
        private boolean shield;
        private double weaponDamage = -1.0;
        private int totems;
        private int healPotions;
        private int goldenApples;
        private boolean ranged;
        private boolean crystals;
        private boolean mace;
        private boolean blocks;
        private Item blockItem = Items.COBBLESTONE;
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
            this.totems = Math.max(0, value);
            return this;
        }

        public Builder healPotions(int value) {
            this.healPotions = Math.max(0, value);
            return this;
        }

        public Builder goldenApples(int value) {
            this.goldenApples = Math.max(0, value);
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

        public Builder blockItem(Item value) {
            this.blockItem = value == null ? Items.COBBLESTONE : value;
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

        public Builder effects(Map<String, Integer> value) {
            this.effects = value == null ? new LinkedHashMap<>() : new LinkedHashMap<>(value);
            return this;
        }

        public Kit build() {
            if (weaponDamage < 0.0) {
                weaponDamage = weaponDamageOf(mainHand);
            }
            if (offHand != null && offHand.is(Items.SHIELD)) {
                shield = true;
            }
            if (mainHand != null && (mainHand.is(Items.BOW) || mainHand.is(Items.CROSSBOW))) {
                ranged = true;
            }
            if (mainHand != null && mainHand.is(Items.MACE)) {
                mace = true;
            }
            return new Kit(this);
        }
    }

    // --- kit list -----------------------------------------------------------

    private static ItemStack gear(HolderLookup.Provider registries, Item item, Map<ResourceKeyHolder, Integer> enchants) {
        ItemStack stack = new ItemStack(item);
        for (Map.Entry<ResourceKeyHolder, Integer> e : enchants.entrySet()) {
            enchant(registries, stack, e.getKey().key, e.getValue());
        }
        return stack;
    }

    /** Small key wrapper so kit definitions read cleanly. */
    private record ResourceKeyHolder(net.minecraft.resources.ResourceKey<Enchantment> key) {
    }

    private static Map<ResourceKeyHolder, Integer> ench(Object... pairs) {
        Map<ResourceKeyHolder, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            @SuppressWarnings("unchecked")
            net.minecraft.resources.ResourceKey<Enchantment> key =
                    (net.minecraft.resources.ResourceKey<Enchantment>) pairs[i];
            out.put(new ResourceKeyHolder(key), (Integer) pairs[i + 1]);
        }
        return out;
    }

    public static void enchant(HolderLookup.Provider registries, ItemStack stack, Object key, int level) {
        if (stack == null || stack.isEmpty() || key == null || level <= 0) {
            return;
        }
        @SuppressWarnings("unchecked")
        net.minecraft.resources.ResourceKey<Enchantment> resourceKey =
                (net.minecraft.resources.ResourceKey<Enchantment>) key;
        try {
            Holder.Reference<Enchantment> holder = registries.lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(resourceKey);
            stack.enchant(holder, level);
        } catch (RuntimeException e) {
            ObotState.LOGGER.warn("Unknown enchantment " + resourceKey + ": " + e.getMessage());
        }
    }

    private static ItemStack armor(HolderLookup.Provider reg, Item item, int prot) {
        return prot > 0 ? gear(reg, item, ench(Enchantments.PROTECTION, prot)) : new ItemStack(item);
    }

    private static ItemStack weapon(HolderLookup.Provider reg, Item item, int sharp) {
        return sharp > 0 ? gear(reg, item, ench(Enchantments.SHARPNESS, sharp)) : new ItemStack(item);
    }

    private static ItemStack pick(HolderLookup.Provider reg, Item item) {
        return gear(reg, item, ench(Enchantments.UNBREAKING, 3));
    }

    private static ItemStack shieldStack() {
        return new ItemStack(Items.SHIELD);
    }

    private static ItemStack mace(HolderLookup.Provider reg) {
        ItemStack stack = new ItemStack(Items.MACE);
        enchant(reg, stack, Enchantments.DENSITY, 4);
        enchant(reg, stack, Enchantments.BREACH, 3);
        enchant(reg, stack, Enchantments.WIND_BURST, 2);
        return stack;
    }

    /** All the built-in PvP kits, plus the dynamic mirror kit. */
    public static Map<String, Kit> defaults(HolderLookup.Provider reg) {
        Map<String, Kit> kits = new LinkedHashMap<>();
        ItemStack gapple = new ItemStack(Items.GOLDEN_APPLE);
        ItemStack potion = PotionContents.createItemStack(Items.POTION, Potions.STRONG_HEALING);
        ItemStack totem = new ItemStack(Items.TOTEM_OF_UNDYING);
        ItemStack arrow = new ItemStack(Items.ARROW, 64);
        ItemStack blocks = new ItemStack(Items.COBBLESTONE, 64);
        ItemStack wind = new ItemStack(Items.WIND_CHARGE, 16);
        ItemStack crystal = new ItemStack(Items.END_CRYSTAL, 16);
        ItemStack obsidian = new ItemStack(Items.OBSIDIAN, 16);
        ItemStack glowstone = new ItemStack(Items.GLOWSTONE, 16);
        ItemStack anchor = new ItemStack(Items.RESPAWN_ANCHOR, 8);
        ItemStack cart = new ItemStack(Items.TNT_MINECART, 8);
        ItemStack rail = new ItemStack(Items.RAIL, 12);
        ItemStack bow = new ItemStack(Items.BOW);

        kits.put("sword", new Builder("sword").displayName("&fSword")
                .armor(armor(reg, Items.IRON_HELMET, 2), armor(reg, Items.IRON_CHESTPLATE, 2),
                        armor(reg, Items.IRON_LEGGINGS, 2), armor(reg, Items.IRON_BOOTS, 2))
                .hands(weapon(reg, Items.IRON_SWORD, 2), ItemStack.EMPTY)
                .goldenApples(1).build());

        kits.put("axe", new Builder("axe").displayName("&fAxe")
                .armor(armor(reg, Items.IRON_HELMET, 2), armor(reg, Items.IRON_CHESTPLATE, 2),
                        armor(reg, Items.IRON_LEGGINGS, 2), armor(reg, Items.IRON_BOOTS, 2))
                .hands(weapon(reg, Items.IRON_AXE, 1), shieldStack())
                .goldenApples(1).build());

        kits.put("netherite", new Builder("netherite").displayName("&8Netherite")
                .armor(armor(reg, Items.NETHERITE_HELMET, 4), armor(reg, Items.NETHERITE_CHESTPLATE, 4),
                        armor(reg, Items.NETHERITE_LEGGINGS, 4), armor(reg, Items.NETHERITE_BOOTS, 4))
                .hands(weapon(reg, Items.NETHERITE_SWORD, 5), ItemStack.EMPTY)
                .totems(1).goldenApples(2).healPotions(1).build());

        kits.put("diamondpot", new Builder("diamondpot").displayName("&bDiamond Pot")
                .armor(armor(reg, Items.DIAMOND_HELMET, 4), armor(reg, Items.DIAMOND_CHESTPLATE, 4),
                        armor(reg, Items.DIAMOND_LEGGINGS, 4), armor(reg, Items.DIAMOND_BOOTS, 4))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 3), ItemStack.EMPTY)
                .healPotions(2).goldenApples(1).build());

        kits.put("ironpot", new Builder("ironpot").displayName("&7Iron Pot")
                .armor(armor(reg, Items.IRON_HELMET, 4), armor(reg, Items.IRON_CHESTPLATE, 4),
                        armor(reg, Items.IRON_LEGGINGS, 4), armor(reg, Items.IRON_BOOTS, 4))
                .hands(weapon(reg, Items.IRON_SWORD, 3), ItemStack.EMPTY)
                .healPotions(2).goldenApples(1).build());

        kits.put("smp", new Builder("smp").displayName("&9SMP")
                .armor(armor(reg, Items.DIAMOND_HELMET, 3), armor(reg, Items.DIAMOND_CHESTPLATE, 3),
                        armor(reg, Items.DIAMOND_LEGGINGS, 3), armor(reg, Items.DIAMOND_BOOTS, 3))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 4), shieldStack())
                .totems(1).goldenApples(2).healPotions(2).build());

        kits.put("uhc", new Builder("uhc").displayName("&6UHC")
                .armor(armor(reg, Items.IRON_HELMET, 3), armor(reg, Items.IRON_CHESTPLATE, 3),
                        armor(reg, Items.IRON_LEGGINGS, 3), armor(reg, Items.IRON_BOOTS, 3))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 3), shieldStack())
                .goldenApples(1).blocks(true).blockCount(64).pickaxe(pick(reg, Items.IRON_PICKAXE)).build());

        kits.put("builduhc", new Builder("builduhc").displayName("&eBuild UHC")
                .armor(armor(reg, Items.DIAMOND_HELMET, 2), armor(reg, Items.DIAMOND_CHESTPLATE, 2),
                        armor(reg, Items.DIAMOND_LEGGINGS, 2), armor(reg, Items.DIAMOND_BOOTS, 2))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 2), ItemStack.EMPTY)
                .goldenApples(1).blocks(true).blockCount(64).pickaxe(pick(reg, Items.DIAMOND_PICKAXE)).build());

        kits.put("sumo", new Builder("sumo").displayName("&aSumo")
                .hands(ItemStack.EMPTY, ItemStack.EMPTY)
                .effects(Map.of("speed", 1)).build());

        kits.put("boxing", new Builder("boxing").displayName("&dBoxing")
                .hands(ItemStack.EMPTY, ItemStack.EMPTY)
                .effects(Map.of("speed", 0)).build());

        kits.put("classic", new Builder("classic").displayName("&7Classic")
                .armor(armor(reg, Items.IRON_HELMET, 1), armor(reg, Items.IRON_CHESTPLATE, 1),
                        armor(reg, Items.IRON_LEGGINGS, 1), armor(reg, Items.IRON_BOOTS, 1))
                .hands(weapon(reg, Items.IRON_SWORD, 2), bow)
                .ranged(true).build());

        kits.put("gapple", new Builder("gapple").displayName("&cGapple")
                .armor(armor(reg, Items.DIAMOND_HELMET, 2), armor(reg, Items.DIAMOND_CHESTPLATE, 2),
                        armor(reg, Items.DIAMOND_LEGGINGS, 2), armor(reg, Items.DIAMOND_BOOTS, 2))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 2), ItemStack.EMPTY)
                .goldenApples(8).build());

        kits.put("crystal", new Builder("crystal").displayName("&dCrystal")
                .armor(armor(reg, Items.DIAMOND_HELMET, 4), armor(reg, Items.DIAMOND_CHESTPLATE, 4),
                        armor(reg, Items.DIAMOND_LEGGINGS, 4), armor(reg, Items.DIAMOND_BOOTS, 4))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 3), ItemStack.EMPTY)
                .crystals(true).obsidian(16).glowstone(16).anchors(8)
                .goldenApples(2).healPotions(1).build());

        kits.put("mace", new Builder("mace").displayName("&5Mace")
                .armor(armor(reg, Items.NETHERITE_HELMET, 4), armor(reg, Items.NETHERITE_CHESTPLATE, 4),
                        armor(reg, Items.NETHERITE_LEGGINGS, 4), armor(reg, Items.NETHERITE_BOOTS, 4))
                .hands(mace(reg), ItemStack.EMPTY)
                .mace(true).windCharges(16).goldenApples(2).healPotions(1).totems(1).build());

        kits.put("tntcart", new Builder("tntcart").displayName("&cTNT Cart")
                .armor(armor(reg, Items.DIAMOND_HELMET, 4), armor(reg, Items.DIAMOND_CHESTPLATE, 4),
                        armor(reg, Items.DIAMOND_LEGGINGS, 4), armor(reg, Items.DIAMOND_BOOTS, 4))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 3), ItemStack.EMPTY)
                .tntCarts(8).rails(12).goldenApples(2).build());

        kits.put("skywars", new Builder("skywars").displayName("&bSkywars")
                .armor(armor(reg, Items.IRON_HELMET, 2), armor(reg, Items.IRON_CHESTPLATE, 2),
                        armor(reg, Items.IRON_LEGGINGS, 2), armor(reg, Items.IRON_BOOTS, 2))
                .hands(weapon(reg, Items.DIAMOND_SWORD, 2), bow)
                .ranged(true).blocks(true).blockCount(64).pickaxe(pick(reg, Items.IRON_PICKAXE))
                .goldenApples(2).build());

        kits.put("bedfight", new Builder("bedfight").displayName("&cBedfight")
                .armor(armor(reg, Items.IRON_HELMET, 3), armor(reg, Items.IRON_CHESTPLATE, 3),
                        armor(reg, Items.IRON_LEGGINGS, 3), armor(reg, Items.IRON_BOOTS, 3))
                .hands(weapon(reg, Items.IRON_SWORD, 2), ItemStack.EMPTY)
                .blocks(true).blockCount(64).pickaxe(pick(reg, Items.IRON_PICKAXE)).goldenApples(1).build());

        kits.put("bridge", new Builder("bridge").displayName("&aBridge")
                .hands(weapon(reg, Items.IRON_SWORD, 1), ItemStack.EMPTY)
                .blocks(true).blockCount(64).pickaxe(pick(reg, Items.IRON_PICKAXE)).build());

        kits.put("mlgrush", new Builder("mlgrush").displayName("&eMLG Rush")
                .armor(armor(reg, Items.IRON_HELMET, 1), armor(reg, Items.IRON_CHESTPLATE, 1),
                        armor(reg, Items.IRON_LEGGINGS, 1), armor(reg, Items.IRON_BOOTS, 1))
                .hands(weapon(reg, Items.IRON_SWORD, 1), ItemStack.EMPTY)
                .blocks(true).blockCount(64).pickaxe(pick(reg, Items.IRON_PICKAXE)).build());

        kits.put("trident", new Builder("trident").displayName("&3Trident")
                .armor(armor(reg, Items.DIAMOND_HELMET, 3), armor(reg, Items.DIAMOND_CHESTPLATE, 3),
                        armor(reg, Items.DIAMOND_LEGGINGS, 3), armor(reg, Items.DIAMOND_BOOTS, 3))
                .hands(weapon(reg, Items.TRIDENT, 3), shieldStack())
                .goldenApples(1).build());

        kits.put("soup", new Builder("soup").displayName("&6Soup")
                .armor(armor(reg, Items.IRON_HELMET, 2), armor(reg, Items.IRON_CHESTPLATE, 2),
                        armor(reg, Items.IRON_LEGGINGS, 2), armor(reg, Items.IRON_BOOTS, 2))
                .hands(weapon(reg, Items.IRON_SWORD, 1), ItemStack.EMPTY)
                .healPotions(8).build());

        // The mirror kit is built from the player's current inventory every duel.
        kits.put("mirror", new Builder("mirror").displayName("&dMirror").build());

        // Keep the variables above referenced so the kit item list stays consistent.
        @SuppressWarnings("unused")
        List<ItemStack> extra = List.of(gapple, potion, totem, arrow, blocks, wind, crystal,
                obsidian, glowstone, anchor, cart, rail);
        return kits;
    }

    /**
     * A kit that copies the player's current inventory: armour, off hand, all 36
     * storage slots and every usable item. The player keeps their own items.
     */
    public static Kit mirrorOf(Player player) {
        Inventory inv = player.getInventory();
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
        ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS).copy();
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET).copy();
        ItemStack offHand = player.getOffhandItem().copy();
        ItemStack mainHand = storage[0] == null ? ItemStack.EMPTY : storage[0].copy();

        List<ItemStack> all = new ArrayList<>();
        for (ItemStack stack : storage) {
            if (stack != null && !stack.isEmpty()) {
                all.add(stack);
            }
        }
        all.add(helmet);
        all.add(chest);
        all.add(legs);
        all.add(boots);
        all.add(offHand);

        int arrows = Math.min(64, count(all, Items.ARROW) + count(all, Items.SPECTRAL_ARROW));
        int windCharges = Math.min(64, count(all, Items.WIND_CHARGE));
        int apples = Math.min(64, count(all, Items.GOLDEN_APPLE) + count(all, Items.ENCHANTED_GOLDEN_APPLE));
        int potions = (int) Math.min(64, all.stream().filter(s -> s.is(Items.POTION) || s.is(Items.SPLASH_POTION)).count());
        int totems = Math.min(4, count(all, Items.TOTEM_OF_UNDYING));
        int endCrystals = Math.min(64, count(all, Items.END_CRYSTAL));
        int obsidian = Math.min(64, count(all, Items.OBSIDIAN));
        int glowstone = Math.min(64, count(all, Items.GLOWSTONE));
        int anchors = 0;
        for (ItemStack stack : all) {
            if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("respawn_anchor")) {
                anchors += stack.getCount();
            }
        }
        anchors = Math.min(64, anchors);
        int tntCarts = Math.min(32, count(all, Items.TNT_MINECART));
        int rails = Math.min(64, count(all, Items.RAIL) + count(all, Items.POWERED_RAIL) + count(all, Items.DETECTOR_RAIL));

        boolean hasBow = false;
        boolean hasMace = false;
        boolean hasShield = offHand.is(Items.SHIELD);
        ItemStack pickaxe = ItemStack.EMPTY;
        Item buildingBlock = null;
        int buildingCount = 0;
        for (ItemStack stack : all) {
            if (stack.is(Items.BOW) || stack.is(Items.CROSSBOW)) {
                hasBow = true;
            }
            if (stack.is(Items.MACE)) {
                hasMace = true;
            }
            if (stack.is(Items.SHIELD)) {
                hasShield = true;
            }
            if (pickaxe.isEmpty()
                    && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("_pickaxe")) {
                pickaxe = stack.copy();
            }
            if (buildingBlock == null && stack.getItem() instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                if (block.defaultBlockState().isSolid() && block != Blocks.OBSIDIAN
                        && block != Blocks.GLOWSTONE) {
                    buildingBlock = stack.getItem();
                    buildingCount = count(all, stack.getItem());
                }
            }
        }
        boolean ranged = hasBow || arrows > 0;
        boolean mace = hasMace;
        Builder builder = new Builder("mirror").displayName("&dMirror")
                .armor(helmet, chest, legs, boots)
                .hands(mainHand, offHand)
                .items(storage)
                .shield(hasShield)
                .weaponDamage(weaponDamageOf(mainHand))
                .ranged(ranged)
                .mace(mace)
                .totems(totems)
                .healPotions(Math.min(potions, 8))
                .goldenApples(apples)
                .windCharges(windCharges)
                .crystals(endCrystals > 0)
                .obsidian(obsidian)
                .glowstone(glowstone)
                .anchors(anchors)
                .tntCarts(tntCarts)
                .rails(rails);
        if (pickaxe != null && !pickaxe.isEmpty()) {
            builder.pickaxe(pickaxe);
        }
        if (buildingBlock != null && buildingCount > 0) {
            builder.blocks(true).blockItem(buildingBlock).blockCount(Math.min(64, buildingCount));
        }
        return builder.build();
    }

    private static int count(List<ItemStack> stacks, Item item) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (stack != null && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    // --- applying -----------------------------------------------------------

    public void applyTo(LivingEntity entity) {
        entity.setItemSlot(EquipmentSlot.HEAD, copy(helmet));
        entity.setItemSlot(EquipmentSlot.CHEST, copy(chestplate));
        entity.setItemSlot(EquipmentSlot.LEGS, copy(leggings));
        entity.setItemSlot(EquipmentSlot.FEET, copy(boots));
        entity.setItemSlot(EquipmentSlot.MAINHAND, copy(items != null && !items[0].isEmpty() ? items[0] : mainHand));
        entity.setItemSlot(EquipmentSlot.OFFHAND, copy(offHand));
        for (Map.Entry<String, Integer> entry : effects.entrySet()) {
            Holder<MobEffect> type = effectType(entry.getKey());
            if (type != null) {
                entity.addEffect(new MobEffectInstance(type, Integer.MAX_VALUE,
                        Math.max(0, entry.getValue()), false, false));
            }
        }
    }

    public static Holder<MobEffect> effectType(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String key = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT
                .get(Identifier.fromNamespaceAndPath("minecraft", key)).orElse(null);
        if (effect != null) {
            return effect;
        }
        return switch (key) {
            case "speed" -> MobEffects.SPEED;
            case "strength" -> MobEffects.STRENGTH;
            case "regeneration" -> MobEffects.REGENERATION;
            case "resistance" -> MobEffects.RESISTANCE;
            case "fire_resistance" -> MobEffects.FIRE_RESISTANCE;
            case "jump_boost" -> MobEffects.JUMP_BOOST;
            case "absorption" -> MobEffects.ABSORPTION;
            case "slow_falling" -> MobEffects.SLOW_FALLING;
            default -> null;
        };
    }

    public static int enchantLevel(ItemStack stack, net.minecraft.resources.ResourceKey<Enchantment> key) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        for (Map.Entry<Holder<Enchantment>, Integer> entry : stack.getEnchantments().entrySet()) {
            if (entry.getKey().is(key)) {
                return entry.getValue();
            }
        }
        return 0;
    }

    /** Base melee damage of an item, before the difficulty multiplier. */
    public static double weaponDamageOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 1.0;
        }
        Item type = stack.getItem();
        double base;
        if (type == Items.NETHERITE_SWORD) {
            base = 8.0;
        } else if (type == Items.DIAMOND_SWORD) {
            base = 7.0;
        } else if (type == Items.IRON_SWORD) {
            base = 6.0;
        } else if (type == Items.STONE_SWORD) {
            base = 5.0;
        } else if (type == Items.WOODEN_SWORD || type == Items.GOLDEN_SWORD) {
            base = 4.0;
        } else if (type == Items.NETHERITE_AXE) {
            base = 10.0;
        } else if (type == Items.DIAMOND_AXE || type == Items.IRON_AXE || type == Items.STONE_AXE) {
            base = 9.0;
        } else if (type == Items.WOODEN_AXE || type == Items.GOLDEN_AXE) {
            base = 7.0;
        } else if (type == Items.TRIDENT) {
            base = 9.0;
        } else if (type == Items.MACE) {
            base = 6.0;
        } else {
            base = 1.0;
        }
        int sharpness = enchantLevel(stack, Enchantments.SHARPNESS);
        if (sharpness > 0) {
            base += 0.5 * sharpness + 0.5;
        }
        return base;
    }

    public static boolean isAxe(Item item) {
        return item == Items.WOODEN_AXE || item == Items.STONE_AXE || item == Items.IRON_AXE
                || item == Items.GOLDEN_AXE || item == Items.DIAMOND_AXE || item == Items.NETHERITE_AXE;
    }

    private static ItemStack copy(ItemStack stack) {
        return stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
    }

    private static ItemStack[] copyItems(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[36];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = ItemStack.EMPTY;
        }
        if (source == null) {
            return copy;
        }
        int limit = Math.min(copy.length, source.length);
        for (int i = 0; i < limit; i++) {
            copy[i] = source[i] == null ? ItemStack.EMPTY : source[i].copy();
        }
        return copy;
    }

    // --- getters ------------------------------------------------------------

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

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

    public ItemStack[] items() {
        return copyItems(items);
    }

    public boolean hasItems() {
        if (items == null) {
            return false;
        }
        for (ItemStack stack : items) {
            if (stack != null && !stack.isEmpty()) {
                return true;
            }
        }
        return false;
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

    public Item blockItem() {
        return blockItem;
    }

    public BlockState blockState() {
        return blockState;
    }

    public int blockCount() {
        return blockCount;
    }

    public int windCharges() {
        return windCharges;
    }

    public ItemStack pickaxe() {
        return pickaxe == null ? ItemStack.EMPTY : pickaxe.copy();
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

    public int hitCooldownTicks() {
        return hitCooldownTicks;
    }

    public Map<String, Integer> effects() {
        return new LinkedHashMap<>(effects);
    }

    /** Attack speed of the main hand item, the same value a player has. */
    public double attackSpeed() {
        Item type = mainHand == null || mainHand.isEmpty() ? Items.AIR : mainHand.getItem();
        if (type == Items.WOODEN_SWORD || type == Items.STONE_SWORD || type == Items.IRON_SWORD
                || type == Items.DIAMOND_SWORD || type == Items.GOLDEN_SWORD || type == Items.NETHERITE_SWORD) {
            return 1.6;
        }
        if (type == Items.NETHERITE_AXE || type == Items.DIAMOND_AXE || type == Items.GOLDEN_AXE) {
            return 1.0;
        }
        if (type == Items.IRON_AXE) {
            return 0.9;
        }
        if (type == Items.WOODEN_AXE || type == Items.STONE_AXE) {
            return 0.8;
        }
        if (type == Items.TRIDENT) {
            return 1.1;
        }
        if (type == Items.MACE) {
            return 0.6;
        }
        if (type == Items.BOW) {
            return 1.0;
        }
        return 4.0;
    }

    public int attackSpeedTicks() {
        return (int) Math.ceil(20.0 / attackSpeed());
    }

    public List<String> summary() {
        List<String> lines = new ArrayList<>();
        lines.add("&7Main hand: &f" + name(mainHand));
        lines.add("&7Off hand: &f" + name(offHand));
        lines.add("&7Armour: &f" + name(helmet) + "&7, &f" + name(chestplate) + "&7, &f"
                + name(leggings) + "&7, &f" + name(boots));
        return lines;
    }

    public List<String> rules() {
        List<String> lines = new ArrayList<>();
        lines.add("&7Damage: &f" + String.format(Locale.ROOT, "%.1f", weaponDamage)
                + "&7, attack speed: &f" + String.format(Locale.ROOT, "%.1f", attackSpeed())
                + " &7(&f" + attackSpeedTicks() + " &7ticks per hit)");
        if (shield) {
            lines.add("&7Shield guard: &fyes");
        }
        if (totems > 0) {
            lines.add("&7Totems: &f" + totems);
        }
        if (healPotions > 0) {
            lines.add("&7Healing potions: &f" + healPotions);
        }
        if (goldenApples > 0) {
            lines.add("&7Golden apples: &f" + goldenApples);
        }
        if (ranged) {
            lines.add("&7Bow: &fyes");
        }
        if (crystals) {
            lines.add("&7End crystals: &fyes");
        }
        if (mace) {
            lines.add("&7Mace: &fyes");
        }
        if (windCharges > 0) {
            lines.add("&7Wind charges: &f" + windCharges);
        }
        if (blocks) {
            lines.add("&7Blocks: &f" + blockCount + " " + name(new ItemStack(blockItem)));
        }
        if (pickaxe != null && !pickaxe.isEmpty()) {
            lines.add("&7Pickaxe: &f" + name(pickaxe));
        }
        if (obsidian > 0 || anchors > 0) {
            lines.add("&7Crystal blocks: &f" + obsidian + " obsidian, " + glowstone
                    + " glowstone, " + anchors + " respawn anchors");
        }
        if (tntCarts > 0) {
            lines.add("&7TNT minecarts: &f" + tntCarts + " &7with &f" + rails + " rails");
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
        if (stack == null || stack.isEmpty()) {
            return "-";
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }
}
