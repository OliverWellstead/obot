package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import net.kyori.adventure.text.Component;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Reputation: a score each player earns from kills, crops, logs and fishing.
 * Kills transfer half of the victim's reputation and kill streaks raise the
 * gain. Reputation is spent in /shop.
 */
public final class EconomyManager implements Listener, CommandExecutor {

    /** Reputation from one bot kill at the easiest difficulty. */
    public static final long BOT_KILL_BASE = 10L;
    /** Flat part of a player kill, before the half of the victim's reputation. */
    public static final long PVP_KILL_BASE = 10L;
    public static final long CROP_REWARD = 1L;
    public static final long LOG_REWARD = 2L;
    public static final long FISH_REWARD = 5L;
    /** A kill streak of this size puts a bounty on the player. */
    public static final int BOUNTY_MIN_STREAK = 3;
    /** Extra rep the bounty pays for each kill in the victim's streak. */
    public static final long BOUNTY_PER_STREAK = 15L;
    /** Each kill on the streak adds 10% reputation, up to 2.5x at 15 kills. */
    private static final int STREAK_STEP_PERCENT = 10;
    private static final int STREAK_CAP = 15;
    private static final long SAVE_INTERVAL_TICKS = 6000L;

    private static final String PREFIX = "&8[&eRep&8] ";
    private static final long ENCHANT_PRICE = 3000L;
    /** Price to summon the Supreme boss into the pit from the shop. */
    private static final long SUPREME_SUMMON_PRICE = 100000L;

    private record Offer(Material material, int amount, long price, String name,
                         Supplier<List<ItemStack>> items) {
        Offer(Material material, int amount, long price, String name) {
            this(material, amount, price, name, null);
        }

        List<ItemStack> build() {
            if (items != null) {
                return items.get();
            }
            return List.of(new ItemStack(material, amount));
        }
    }

    private static final List<Offer> OFFERS = List.of(
            // OP items: top tier gear with enchants above the normal limits.
            new Offer(Material.NETHERITE_SWORD, 1, 2000000, "&c&lOP &6God Blade",
                    () -> List.of(godSword())),
            new Offer(Material.BOW, 1, 1000000, "&c&lOP &6God Bow",
                    () -> List.of(godBow())),
            new Offer(Material.MACE, 1, 3000000, "&c&lOP &6God Mace",
                    () -> List.of(godMace())),
            new Offer(Material.NETHERITE_CHESTPLATE, 1, 10000000, "&c&lOP &6God Armor Set",
                    EconomyManager::godArmorSet),
            // Premium items: bulk bundles and big-ticket items.
            new Offer(Material.GOLDEN_APPLE, 32, 500, "Golden Apples x32"),
            new Offer(Material.EXPERIENCE_BOTTLE, 64, 250, "XP Bottles x64"),
            new Offer(Material.ENDER_PEARL, 16, 250, "Ender Pearls x16"),
            new Offer(Material.COBWEB, 64, 200, "Cobwebs x64"),
            new Offer(Material.WIND_CHARGE, 64, 500, "Breeze Balls x64"),
            new Offer(Material.ENCHANTED_GOLDEN_APPLE, 16, 4000, "Enchanted Golden Apples x16"),
            new Offer(Material.TOTEM_OF_UNDYING, 8, 16000, "Totems of Undying x8"),
            new Offer(Material.NETHERITE_SWORD, 1, 100000, "Champion's Blade",
                    () -> List.of(championSword())),
            new Offer(Material.NETHERITE_CHESTPLATE, 1, 500000, "Champion's Kit",
                    EconomyManager::championKit),
            // Normal offers.
            new Offer(Material.GOLDEN_APPLE, 1, 20, "Golden Apple"),
            new Offer(Material.COOKED_BEEF, 8, 10, "Cooked Beef x8"),
            new Offer(Material.IRON_SWORD, 1, 25, "Iron Sword"),
            new Offer(Material.IRON_HELMET, 1, 20, "Iron Helmet"),
            new Offer(Material.IRON_CHESTPLATE, 1, 30, "Iron Chestplate"),
            new Offer(Material.IRON_LEGGINGS, 1, 25, "Iron Leggings"),
            new Offer(Material.IRON_BOOTS, 1, 20, "Iron Boots"),
            new Offer(Material.BOW, 1, 40, "Bow"),
            new Offer(Material.ARROW, 16, 10, "Arrows x16"),
            new Offer(Material.EXPERIENCE_BOTTLE, 8, 30, "XP Bottles x8"),
            new Offer(Material.SHIELD, 1, 20, "Shield"),
            new Offer(Material.ENDER_PEARL, 2, 30, "Ender Pearls x2"),
            new Offer(Material.DIAMOND_SWORD, 1, 80, "Diamond Sword"),
            new Offer(Material.DIAMOND_HELMET, 1, 60, "Diamond Helmet"),
            new Offer(Material.DIAMOND_CHESTPLATE, 1, 80, "Diamond Chestplate"),
            new Offer(Material.DIAMOND_LEGGINGS, 1, 70, "Diamond Leggings"),
            new Offer(Material.DIAMOND_BOOTS, 1, 60, "Diamond Boots"),
            new Offer(Material.ENCHANTED_GOLDEN_APPLE, 1, 300, "Enchanted Golden Apple"),
            new Offer(Material.TOTEM_OF_UNDYING, 1, 2500, "Totem of Undying"),
            new Offer(Material.NETHERITE_SWORD, 1, 1000, "Netherite Sword"),
            new Offer(Material.NETHERITE_HELMET, 1, 800, "Netherite Helmet"),
            new Offer(Material.NETHERITE_CHESTPLATE, 1, 1500, "Netherite Chestplate"),
            new Offer(Material.NETHERITE_LEGGINGS, 1, 1200, "Netherite Leggings"),
            new Offer(Material.NETHERITE_BOOTS, 1, 800, "Netherite Boots"),
            new Offer(Material.COBWEB, 16, 60, "Cobwebs x16"),
            new Offer(Material.WIND_CHARGE, 8, 80, "Breeze Balls x8"),
            new Offer(Material.MACE, 1, 2500, "Mace"));

    private static final int[] SHOP_SLOTS = {
            0, 1, 2, 3, 4, 5, 6, 7, 8,
            9, 10, 11, 12, 13, 14, 15, 16, 17,
            18, 19, 20, 21, 22, 23, 24, 25, 26,
            27, 28, 29, 30, 31, 32, 33, 34, 35,
            36, 37, 38, 39, 40, 41, 42, 43, 44};

    /** Slots used by the enchant menu, so its layout stays the same. */
    private static final int[] ENCHANT_SLOTS = {
            0, 1, 2, 3, 4, 5, 6, 7, 8,
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43};

    private static final class Entry {
        String name = "";
        long reputation;
        int killStreak;
        int bestStreak;
        long manualBounty;
    }

    private static final class ShopHolder implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, Offer> offers = new HashMap<>();
        private final Map<Integer, String> actions = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class EnchantHolder implements InventoryHolder {
        private Inventory inventory;
        private ItemStack target;
        private final Map<Integer, Enchantment> enchants = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int ENCHANT_HELD_SLOT = 47;
    private static final int SELL_HELD_SLOT = 49;
    private static final int SELL_ALL_SLOT = 51;
    private static final int ENCHANT_BACK_SLOT = 48;
    private static final int ENCHANT_ALL_SLOT = 50;
    private static final int SUPREME_SUMMON_SLOT = 45;

    /** Maxed netherite sword sold as the Champion's Blade. */
    private static ItemStack championSword() {
        ItemStack stack = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&6Champion's Blade"));
            meta.addEnchant(Enchantment.SHARPNESS, 5, true);
            meta.addEnchant(Enchantment.KNOCKBACK, 2, true);
            meta.addEnchant(Enchantment.FIRE_ASPECT, 2, true);
            meta.addEnchant(Enchantment.SWEEPING_EDGE, 3, true);
            meta.addEnchant(Enchantment.LOOTING, 3, true);
            meta.addEnchant(Enchantment.UNBREAKING, 3, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Maxed netherite armor piece for the Champion's Kit. */
    private static ItemStack championArmor(Material material, int slot, String name) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&6" + name));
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
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static List<ItemStack> championKit() {
        return List.of(
                championArmor(Material.NETHERITE_HELMET, 0, "Champion's Helmet"),
                championArmor(Material.NETHERITE_CHESTPLATE, 1, "Champion's Chestplate"),
                championArmor(Material.NETHERITE_LEGGINGS, 2, "Champion's Leggings"),
                championArmor(Material.NETHERITE_BOOTS, 3, "Champion's Boots"),
                championSword());
    }

    /** OP sword: very high damage and fire, unbreakable. */
    static ItemStack godSword() {
        ItemStack stack = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&c&lOP &6God Blade"));
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.SHARPNESS, 10, true);
            meta.addEnchant(Enchantment.KNOCKBACK, 5, true);
            meta.addEnchant(Enchantment.FIRE_ASPECT, 5, true);
            meta.addEnchant(Enchantment.SWEEPING_EDGE, 5, true);
            meta.addEnchant(Enchantment.LOOTING, 5, true);
            meta.addEnchant(Enchantment.UNBREAKING, 10, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** OP bow: very high damage, flame and punch, unbreakable. */
    static ItemStack godBow() {
        ItemStack stack = new ItemStack(Material.BOW);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&c&lOP &6God Bow"));
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.POWER, 10, true);
            meta.addEnchant(Enchantment.PUNCH, 5, true);
            meta.addEnchant(Enchantment.FLAME, 5, true);
            meta.addEnchant(Enchantment.INFINITY, 1, true);
            meta.addEnchant(Enchantment.UNBREAKING, 10, true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** OP mace: huge smash damage, unbreakable. */
    static ItemStack godMace() {
        ItemStack stack = new ItemStack(Material.MACE);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&c&lOP &6God Mace"));
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.DENSITY, 10, true);
            meta.addEnchant(Enchantment.BREACH, 5, true);
            meta.addEnchant(Enchantment.WIND_BURST, 5, true);
            meta.addEnchant(Enchantment.FIRE_ASPECT, 5, true);
            meta.addEnchant(Enchantment.UNBREAKING, 10, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static ItemStack godArmor(Material material, int slot, String name) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&c&lOP &6" + name));
            meta.setUnbreakable(true);
            meta.addEnchant(Enchantment.PROTECTION, 10, true);
            meta.addEnchant(Enchantment.THORNS, 5, true);
            meta.addEnchant(Enchantment.UNBREAKING, 10, true);
            meta.addEnchant(Enchantment.MENDING, 1, true);
            if (slot == 0) {
                meta.addEnchant(Enchantment.RESPIRATION, 5, true);
                meta.addEnchant(Enchantment.AQUA_AFFINITY, 1, true);
            } else if (slot == 3) {
                meta.addEnchant(Enchantment.FEATHER_FALLING, 10, true);
                meta.addEnchant(Enchantment.DEPTH_STRIDER, 5, true);
                meta.addEnchant(Enchantment.SOUL_SPEED, 5, true);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    static List<ItemStack> godArmorSet() {
        return List.of(
                godArmor(Material.NETHERITE_HELMET, 0, "God Helmet"),
                godArmor(Material.NETHERITE_CHESTPLATE, 1, "God Chestplate"),
                godArmor(Material.NETHERITE_LEGGINGS, 2, "God Leggings"),
                godArmor(Material.NETHERITE_BOOTS, 3, "God Boots"));
    }

    /** Reputation the trader pays for one item; 0 when the item cannot be sold. */
    private static long sellPrice(Material material) {
        String name = material.name();
        if (name.endsWith("_LOG") || name.endsWith("_WOOD")
                || name.equals("CRIMSON_STEM") || name.equals("WARPED_STEM")
                || name.equals("CRIMSON_HYPHAE") || name.equals("WARPED_HYPHAE")) {
            return 3L;
        }
        if (name.endsWith("_SAPLING") || material == Material.MANGROVE_PROPAGULE
                || name.endsWith("_FUNGUS")) {
            return 2L;
        }
        if (name.endsWith("_LEAVES")) {
            return 1L;
        }
        return switch (material) {
            case GOLDEN_APPLE -> 8L;
            case ENCHANTED_GOLDEN_APPLE -> 50L;
            case EXPERIENCE_BOTTLE -> 2L;
            case IRON_SWORD -> 10L;
            case CHAINMAIL_HELMET -> 8L;
            case CHAINMAIL_CHESTPLATE -> 10L;
            case CHAINMAIL_LEGGINGS -> 9L;
            case CHAINMAIL_BOOTS -> 8L;
            case IRON_HELMET -> 12L;
            case IRON_CHESTPLATE -> 15L;
            case IRON_LEGGINGS -> 14L;
            case IRON_BOOTS -> 12L;
            case DIAMOND_HELMET -> 30L;
            case DIAMOND_CHESTPLATE -> 40L;
            case DIAMOND_LEGGINGS -> 35L;
            case DIAMOND_BOOTS -> 30L;
            // Fishing catches and fishing junk.
            case COD -> 3L;
            case SALMON -> 4L;
            case TROPICAL_FISH -> 5L;
            case PUFFERFISH -> 5L;
            case COOKED_COD -> 4L;
            case COOKED_SALMON -> 5L;
            case LEATHER -> 3L;
            case LEATHER_BOOTS -> 2L;
            case BONE -> 2L;
            case STRING -> 2L;
            case INK_SAC -> 2L;
            case GLOW_INK_SAC -> 3L;
            case LILY_PAD -> 2L;
            case BOWL -> 1L;
            case TRIPWIRE_HOOK -> 2L;
            case FISHING_ROD -> 10L;
            case BOW -> 15L;
            case ENCHANTED_BOOK -> 25L;
            case NAME_TAG -> 10L;
            case SADDLE -> 15L;
            case NAUTILUS_SHELL -> 8L;
            // Crop drops and seeds.
            case WHEAT -> 1L;
            case WHEAT_SEEDS -> 1L;
            case CARROT -> 1L;
            case POTATO -> 1L;
            case POISONOUS_POTATO -> 1L;
            case BEETROOT -> 1L;
            case BEETROOT_SEEDS -> 1L;
            case PUMPKIN_SEEDS -> 1L;
            case MELON_SEEDS -> 1L;
            case NETHER_WART -> 2L;
            case COCOA_BEANS -> 2L;
            case SWEET_BERRIES -> 1L;
            case GLOW_BERRIES -> 2L;
            case SUGAR_CANE -> 1L;
            case CACTUS -> 1L;
            case BAMBOO -> 1L;
            case KELP -> 1L;
            case PUMPKIN -> 2L;
            case MELON_SLICE -> 1L;
            case MELON -> 3L;
            case TORCHFLOWER_SEEDS -> 2L;
            case TORCHFLOWER -> 3L;
            case PITCHER_POD -> 2L;
            case PITCHER_PLANT -> 3L;
            case BROWN_MUSHROOM -> 1L;
            case RED_MUSHROOM -> 1L;
            // Leaf drops.
            case APPLE -> 2L;
            case STICK -> 1L;
            default -> 0L;
        };
    }

    private final ObotPlugin plugin;
    private final File file;
    private final Map<UUID, Entry> entries = new HashMap<>();
    private boolean dirty;

    EconomyManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "reputation.yml");
        load();
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::saveIfDirty,
                SAVE_INTERVAL_TICKS, SAVE_INTERVAL_TICKS);
    }

    // --- balances ---------------------------------------------------------

    public long reputation(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry == null ? 0L : entry.reputation;
    }

    public int killStreak(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry == null ? 0 : entry.killStreak;
    }

    /** Bounty in reputation on a player, or 0 when their streak is too small. */
    public long bounty(UUID playerId) {
        Entry entry = entries.get(playerId);
        if (entry == null) {
            return 0L;
        }
        if (entry.manualBounty > 0) {
            return entry.manualBounty;
        }
        if (entry.killStreak < BOUNTY_MIN_STREAK) {
            return 0L;
        }
        return entry.killStreak * BOUNTY_PER_STREAK;
    }

    /** Announces the bounty to the pit when a player reaches the bounty streak. */
    private void announceBounty(Player player, Entry entry) {
        long bounty = bounty(player.getUniqueId());
        if (bounty <= 0 || !plugin.pit().inPit(player.getUniqueId())) {
            return;
        }
        plugin.pit().broadcastPitMessage("&6Bounty: &f" + player.getName()
                + " &7is on a &f" + entry.killStreak + " &7kill streak! &e+"
                + bounty + " rep &7bounty.");
    }

    /** Reputation multiplier for a streak: 1.0 at 0 kills, up to 2.5 at 15. */
    public static double streakMultiplier(int streak) {
        int steps = Math.max(0, Math.min(STREAK_CAP, streak));
        return 1.0 + (STREAK_STEP_PERCENT * steps) / 100.0;
    }

    private Entry entry(Player player) {
        Entry entry = entries.computeIfAbsent(player.getUniqueId(), key -> new Entry());
        entry.name = player.getName();
        return entry;
    }

    private long scaled(Entry entry, long base) {
        return Math.max(1L, Math.round(base * streakMultiplier(entry.killStreak)));
    }

    /** Adds reputation from work like crops, logs and fishing; streak multiplies it. */
    public long addReputation(Player player, long base, String reason) {
        if (base <= 0) {
            return 0L;
        }
        Entry entry = entry(player);
        long gained = scaled(entry, base);
        entry.reputation += gained;
        dirty = true;
        save();
        showGain(player, gained, reason);
        return gained;
    }

    private void showGain(Player player, long gained, String reason) {
        if (!player.isOnline()) {
            return;
        }
        int streak = killStreak(player.getUniqueId());
        String tail = reason == null || reason.isBlank() ? "" : " &8(&7" + reason + "&8)";
        player.sendActionBar(Msg.of("&e+" + gained + " rep" + tail + " &8| &7Streak &fx"
                + String.format("%.1f", streakMultiplier(streak)) + " &8| &7Total &e"
                + reputation(player.getUniqueId())));
    }

    /** A bot kill: base depends on the bot, streak multiplies the gain. */
    public long recordBotKill(Player killer, long base) {
        if (killer == null || !killer.isOnline()) {
            return 0L;
        }
        Entry entry = entry(killer);
        entry.killStreak++;
        entry.bestStreak = Math.max(entry.bestStreak, entry.killStreak);
        long gained = scaled(entry, base);
        entry.reputation += gained;
        dirty = true;
        killer.sendMessage(Msg.of(PREFIX + "&7Bot kill: &e+" + gained + " rep &7(streak &f"
                + entry.killStreak + "&7, x" + String.format("%.1f", streakMultiplier(entry.killStreak))
                + "&7). Total: &e" + entry.reputation));
        announceBounty(killer, entry);
        save();
        return gained;
    }

    /**
     * A player kill: the killer gets half of the victim's reputation (plus a
     * small base), raised by the killer's kill streak. The victim loses that
     * half and their streak resets.
     */
    public long recordPvpKill(Player killer, Player victim) {
        if (killer == null || victim == null || killer.getUniqueId().equals(victim.getUniqueId())) {
            return 0L;
        }
        Entry k = entry(killer);
        Entry v = entry(victim);
        long bounty = bounty(victim.getUniqueId());
        long half = v.reputation / 2;
        v.reputation -= half;
        v.killStreak = 0;
        v.manualBounty = 0;
        k.killStreak++;
        k.bestStreak = Math.max(k.bestStreak, k.killStreak);
        long gained = scaled(k, PVP_KILL_BASE + half) + bounty;
        k.reputation += gained;
        dirty = true;
        if (killer.isOnline()) {
            killer.sendMessage(Msg.of(PREFIX + "&7Kill: &e+" + gained + " rep &7(stole &f"
                    + half + " &7from " + victim.getName()
                    + (bounty > 0 ? ", bounty &6+" + bounty : "")
                    + ", streak &f" + k.killStreak
                    + "&7, x" + String.format("%.1f", streakMultiplier(k.killStreak))
                    + "&7). Total: &e" + k.reputation));
        }
        announceBounty(killer, k);
        if (victim.isOnline()) {
            victim.sendMessage(Msg.of(PREFIX + "&cLost &f" + half + " &crep to "
                    + killer.getName() + "&c. Streak reset. Total: &f" + v.reputation));
        }
        save();
        return gained;
    }

    /** Resets a player's kill streak when they die. */
    public void recordDeath(Player player) {
        if (player == null) {
            return;
        }
        Entry entry = entries.get(player.getUniqueId());
        if (entry != null && entry.killStreak != 0) {
            entry.killStreak = 0;
            dirty = true;
            save();
        }
    }

    // --- shop -------------------------------------------------------------

    public void openShop(Player player) {
        ShopHolder holder = new ShopHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, Msg.of("&8Pit Trader &7- Buy & Sell"));
        holder.inventory = inv;
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Msg.of(" "));
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
        for (int i = 0; i < OFFERS.size() && i < SHOP_SLOTS.length; i++) {
            Offer offer = OFFERS.get(i);
            int slot = SHOP_SLOTS[i];
            holder.offers.put(slot, offer);
            ItemStack icon = offer.build().get(0).clone();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.of("&f" + offer.name()));
                meta.lore(List.of(
                        Msg.of("&7Price: &e" + offer.price() + " rep"),
                        Msg.of("&7You have: &e" + reputation(player.getUniqueId()) + " rep"),
                        Msg.of(" "),
                        Msg.of("&aClick to buy")));
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
        }
        // Enchant button: opens a menu of applicable enchantments for the held item.
        ItemStack enchantHeld = new ItemStack(Material.ENCHANTING_TABLE);
        ItemMeta enchantMeta = enchantHeld.getItemMeta();
        if (enchantMeta != null) {
            enchantMeta.displayName(Msg.of("&eEnchant Item"));
            enchantMeta.lore(List.of(
                    Msg.of("&7Lists every enchantment that works on your held item."),
                    Msg.of("&7Each enchantment costs &e" + ENCHANT_PRICE + " rep &7at max level."),
                    Msg.of("&7Hold the item you want to enchant.")));
            enchantHeld.setItemMeta(enchantMeta);
        }
        inv.setItem(ENCHANT_HELD_SLOT, enchantHeld);
        holder.actions.put(ENCHANT_HELD_SLOT, "enchantheld");
        // Sell buttons: the trader buys pit loot for reputation.
        ItemStack sellHeld = new ItemStack(Material.HOPPER);
        ItemMeta heldMeta = sellHeld.getItemMeta();
        if (heldMeta != null) {
            heldMeta.displayName(Msg.of("&eSell Held Item"));
            heldMeta.lore(List.of(
                    Msg.of("&7Sells the item in your hand."),
                    Msg.of("&7Buys golden apples, swords and armor.")));
            sellHeld.setItemMeta(heldMeta);
        }
        inv.setItem(SELL_HELD_SLOT, sellHeld);
        holder.actions.put(SELL_HELD_SLOT, "sellheld");
        ItemStack sellAll = new ItemStack(Material.CHEST);
        ItemMeta allMeta = sellAll.getItemMeta();
        if (allMeta != null) {
            allMeta.displayName(Msg.of("&eSell All Pit Items"));
            allMeta.lore(List.of(
                    Msg.of("&7Sells every sellable item in your inventory."),
                    Msg.of("&7Armor you are wearing stays on.")));
            sellAll.setItemMeta(allMeta);
        }
        inv.setItem(SELL_ALL_SLOT, sellAll);
        holder.actions.put(SELL_ALL_SLOT, "sellall");
        // Summon button: spend a large pile of rep to spawn the Supreme boss in the pit.
        ItemStack summon = new ItemStack(Material.DRAGON_EGG);
        ItemMeta summonMeta = summon.getItemMeta();
        if (summonMeta != null) {
            summonMeta.displayName(Msg.of("&4&lSummon Supreme Boss"));
            summonMeta.lore(List.of(
                    Msg.of("&7Spawns the Supreme Pit Bot in the pit."),
                    Msg.of("&7It fights only players and cannot die to bots."),
                    Msg.of("&7Only one can be in the pit at a time."),
                    Msg.of(" "),
                    Msg.of("&7Price: &e" + SUPREME_SUMMON_PRICE + " rep"),
                    Msg.of("&7You have: &e" + reputation(player.getUniqueId()) + " rep"),
                    Msg.of(" "),
                    Msg.of("&aClick to summon")));
            summon.setItemMeta(summonMeta);
        }
        inv.setItem(SUPREME_SUMMON_SLOT, summon);
        holder.actions.put(SUPREME_SUMMON_SLOT, "summonsupreme");
        player.openInventory(inv);
    }

    /** Sells one whole stack for reputation and returns the earned amount. */
    private long sellStack(Entry entry, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return 0L;
        }
        long price = sellPrice(stack.getType());
        if (price <= 0) {
            return 0L;
        }
        long earned = price * stack.getAmount();
        entry.reputation += earned;
        return earned;
    }

    private void openEnchantMenu(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand == null || hand.getType().isAir()) {
            player.sendMessage(Msg.of(PREFIX + "&cHold the item you want to enchant in your main hand."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        openEnchantMenu(player, hand.clone());
    }

    private void openEnchantMenu(Player player, ItemStack target) {
        EnchantHolder holder = new EnchantHolder();
        holder.target = target.clone();
        Inventory inv = Bukkit.createInventory(holder, 54, Msg.of("&8Enchant Item &7- Max Level"));
        holder.inventory = inv;
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.displayName(Msg.of(" "));
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
        ItemStack display = holder.target.clone();
        ItemMeta displayMeta = display.getItemMeta();
        if (displayMeta != null) {
            List<Component> lore = displayMeta.lore() != null
                    ? new ArrayList<>(displayMeta.lore()) : new ArrayList<>();
            lore.add(Msg.of(" "));
            lore.add(Msg.of("&7Item being enchanted"));
            displayMeta.lore(lore);
            display.setItemMeta(displayMeta);
        }
        inv.setItem(4, display);
        List<Enchantment> applicable = applicableEnchants(holder.target);
        int placed = 0;
        for (Enchantment enchantment : applicable) {
            if (placed >= ENCHANT_SLOTS.length) {
                break;
            }
            int slot = ENCHANT_SLOTS[placed];
            holder.enchants.put(slot, enchantment);
            int max = enchantment.getMaxLevel();
            int current = holder.target.getEnchantmentLevel(enchantment);
            boolean applied = current >= max;
            ItemStack icon = new ItemStack(Material.ENCHANTED_BOOK);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(Msg.of("&d" + prettyKey(enchantment.getKey().getKey())
                        + " &7(Max " + max + ")"));
                meta.lore(List.of(
                        Msg.of(applied ? "&aAlready at max level." : "&7Click to apply at max level."),
                        Msg.of(applied ? " " : "&7Cost: &e" + ENCHANT_PRICE + " rep"),
                        Msg.of(applied ? "&7Current level: &f" + current
                                : "&7You have: &e" + reputation(player.getUniqueId()) + " rep")));
                icon.setItemMeta(meta);
            }
            inv.setItem(slot, icon);
            placed++;
        }
        List<Enchantment> missing = new ArrayList<>();
        for (Enchantment enchantment : applicable) {
            if (holder.target.getEnchantmentLevel(enchantment) < enchantment.getMaxLevel()) {
                missing.add(enchantment);
            }
        }
        long allCost = missing.size() * ENCHANT_PRICE;
        ItemStack applyAll = new ItemStack(Material.NETHER_STAR);
        ItemMeta allMeta = applyAll.getItemMeta();
        if (allMeta != null) {
            allMeta.displayName(Msg.of("&eApply All Missing Enchants"));
            allMeta.lore(List.of(
                    Msg.of("&7Applies every missing applicable enchantment at max level."),
                    Msg.of("&7Missing: &f" + missing.size()),
                    Msg.of("&7Cost: &e" + allCost + " rep"),
                    Msg.of("&7You have: &e" + reputation(player.getUniqueId()) + " rep")));
            applyAll.setItemMeta(allMeta);
        }
        inv.setItem(ENCHANT_ALL_SLOT, applyAll);
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.displayName(Msg.of("&eBack to Shop"));
            backMeta.lore(List.of(Msg.of("&7Return to the Pit Trader shop.")));
            back.setItemMeta(backMeta);
        }
        inv.setItem(ENCHANT_BACK_SLOT, back);
        player.openInventory(inv);
    }

    private static List<Enchantment> applicableEnchants(ItemStack target) {
        List<Enchantment> list = new ArrayList<>();
        for (Enchantment enchantment : Registry.ENCHANTMENT) {
            if (enchantment != null && enchantment.canEnchantItem(target)) {
                list.add(enchantment);
            }
        }
        return list;
    }

    private void applyEnchant(Player player, EnchantHolder holder, Enchantment enchantment) {
        ItemStack target = holder.target;
        if (target == null || target.getType().isAir() || !enchantment.canEnchantItem(target)) {
            return;
        }
        String name = prettyKey(enchantment.getKey().getKey());
        int max = enchantment.getMaxLevel();
        if (target.getEnchantmentLevel(enchantment) >= max) {
            player.sendMessage(Msg.of(PREFIX + "&7That item already has &f" + name + " " + max + "&7."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        Entry entry = entry(player);
        if (entry.reputation < ENCHANT_PRICE) {
            player.sendMessage(Msg.of(PREFIX + "&cYou need &f" + ENCHANT_PRICE
                    + " &crep to apply &f" + name + "&c. You have &f" + entry.reputation + "&c."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        ItemMeta meta = target.getItemMeta();
        if (meta == null) {
            player.sendMessage(Msg.of(PREFIX + "&cThat item cannot be enchanted."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        meta.addEnchant(enchantment, max, true);
        target.setItemMeta(meta);
        player.getInventory().setItemInMainHand(target);
        entry.reputation -= ENCHANT_PRICE;
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&aApplied &f" + name + " " + max + " &ato &f"
                + pretty(target.getType()) + " &afor &e" + ENCHANT_PRICE
                + " rep&a. Left: &e" + entry.reputation));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        openEnchantMenu(player, target);
    }

    private void applyAllEnchants(Player player, EnchantHolder holder) {
        ItemStack target = holder.target;
        if (target == null || target.getType().isAir()) {
            return;
        }
        List<Enchantment> missing = new ArrayList<>();
        for (Enchantment enchantment : applicableEnchants(target)) {
            if (target.getEnchantmentLevel(enchantment) < enchantment.getMaxLevel()) {
                missing.add(enchantment);
            }
        }
        if (missing.isEmpty()) {
            player.sendMessage(Msg.of(PREFIX + "&7That item already has every applicable enchantment at max level."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        long cost = missing.size() * ENCHANT_PRICE;
        Entry entry = entry(player);
        if (entry.reputation < cost) {
            player.sendMessage(Msg.of(PREFIX + "&cYou need &f" + cost
                    + " &crep to apply all missing enchantments. You have &f" + entry.reputation + "&c."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        ItemMeta meta = target.getItemMeta();
        if (meta == null) {
            player.sendMessage(Msg.of(PREFIX + "&cThat item cannot be enchanted."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        for (Enchantment enchantment : missing) {
            meta.addEnchant(enchantment, enchantment.getMaxLevel(), true);
        }
        target.setItemMeta(meta);
        player.getInventory().setItemInMainHand(target);
        entry.reputation -= cost;
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&aApplied &f" + missing.size()
                + " &aenchantments to &f" + pretty(target.getType()) + " &afor &e" + cost
                + " rep&a. Left: &e" + entry.reputation));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        openEnchantMenu(player, target);
    }

    private void buySummon(Player player) {
        Entry entry = entry(player);
        if (!plugin.pit().inPit(player.getUniqueId())) {
            player.sendMessage(Msg.of(PREFIX + "&cBe in the pit to summon the Supreme Pit Bot."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        if (plugin.pitBots().hasSupreme()) {
            player.sendMessage(Msg.of(PREFIX + "&cThe Supreme Pit Bot is already in the pit."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        if (entry.reputation < SUPREME_SUMMON_PRICE) {
            player.sendMessage(Msg.of(PREFIX + "&cYou need &f" + SUPREME_SUMMON_PRICE
                    + " &crep to summon the Supreme Pit Bot. You have &f" + entry.reputation + "&c."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        if (!plugin.pitBots().summonSupreme()) {
            player.sendMessage(Msg.of(PREFIX + "&cThe Supreme Pit Bot could not spawn right now."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        entry.reputation -= SUPREME_SUMMON_PRICE;
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&4Summoned the Supreme Pit Bot &7for &e"
                + SUPREME_SUMMON_PRICE + " rep&7. Left: &e" + entry.reputation));
        plugin.pit().broadcastPitMessage(
                "&4&lSUPREME &fA player has summoned the Supreme Pit Bot!");
        player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 1.0f);
        openShop(player);
    }

    private void sellHeld(Player player) {
        Entry entry = entry(player);
        ItemStack hand = player.getInventory().getItemInMainHand();
        long earned = sellStack(entry, hand);
        if (earned <= 0) {
            player.sendMessage(Msg.of(PREFIX + "&cThe trader does not buy that item."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        player.getInventory().setItemInMainHand(null);
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&aSold &f" + hand.getAmount() + "x "
                + pretty(hand.getType()) + " &afor &e" + earned + " rep&a. Total: &e"
                + entry.reputation));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
        openShop(player);
    }

    private void sellAll(Player player) {
        Entry entry = entry(player);
        ItemStack[] contents = player.getInventory().getStorageContents();
        long earned = 0L;
        int count = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            long price = stack == null ? 0L : sellStack(entry, stack);
            if (price > 0) {
                earned += price;
                count += stack.getAmount();
                contents[i] = null;
            }
        }
        if (earned <= 0) {
            player.sendMessage(Msg.of(PREFIX + "&cYou have no pit items to sell."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        player.getInventory().setStorageContents(contents);
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&aSold &f" + count + " &aitems for &e"
                + earned + " rep&a. Total: &e" + entry.reputation));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
        openShop(player);
    }

    private static String pretty(Material material) {
        return prettyKey(material.name());
    }

    private static String prettyKey(String key) {
        String[] parts = key.toLowerCase().split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private void buy(Player player, Offer offer) {
        Entry entry = entry(player);
        if (entry.reputation < offer.price()) {
            player.sendMessage(Msg.of(PREFIX + "&cYou need &f" + offer.price()
                    + " &crep for " + offer.name() + "&c. You have &f" + entry.reputation + "&c."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        ItemStack[] before = player.getInventory().getContents();
        List<ItemStack> items = offer.build();
        Map<Integer, ItemStack> leftover = player.getInventory()
                .addItem(items.toArray(new ItemStack[0]));
        if (!leftover.isEmpty()) {
            player.getInventory().setContents(before);
            player.sendMessage(Msg.of(PREFIX + "&cYour inventory is full."));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        entry.reputation -= offer.price();
        dirty = true;
        save();
        player.sendMessage(Msg.of(PREFIX + "&aBought &f" + offer.name() + " &afor &e"
                + offer.price() + " rep&a. Left: &e" + entry.reputation));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        openShop(player);
    }

    @EventHandler
    public void onShopClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ShopHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        int slot = event.getRawSlot();
        String action = holder.actions.get(slot);
        if ("enchantheld".equals(action)) {
            openEnchantMenu(player);
            return;
        }
        if ("sellheld".equals(action)) {
            sellHeld(player);
            return;
        }
        if ("sellall".equals(action)) {
            sellAll(player);
            return;
        }
        if ("summonsupreme".equals(action)) {
            buySummon(player);
            return;
        }
        Offer offer = holder.offers.get(slot);
        if (offer != null) {
            buy(player, offer);
        }
    }

    @EventHandler
    public void onEnchantClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof EnchantHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot == ENCHANT_BACK_SLOT) {
            openShop(player);
            return;
        }
        if (slot == ENCHANT_ALL_SLOT) {
            applyAllEnchants(player, holder);
            return;
        }
        Enchantment enchantment = holder.enchants.get(slot);
        if (enchantment != null) {
            applyEnchant(player, holder, enchantment);
        }
    }

    // --- earning from the world ------------------------------------------

    private boolean busy(Player player) {
        UUID id = player.getUniqueId();
        return plugin.pit().inPit(id)
                || plugin.bots().duelByPlayer(id) != null
                || plugin.playerDuels().inDuel(id)
                || plugin.bridge().hasSession(id)
                || plugin.combo().hasSession(id)
                || plugin.aim().hasSession(id)
                || (plugin.command() != null && plugin.command().isEditing(id));
    }

    private static boolean mainWorld(Player player) {
        List<World> worlds = Bukkit.getWorlds();
        return !worlds.isEmpty() && worlds.get(0).equals(player.getWorld());
    }

    private static boolean isLog(Material material) {
        String name = material.name();
        return name.endsWith("_LOG") || name.endsWith("_WOOD")
                || name.endsWith("_STEM") || name.endsWith("_HYPHAE");
    }

    private static boolean isCrop(Block block) {
        Material type = block.getType();
        if (block.getBlockData() instanceof Ageable) {
            return true;
        }
        return switch (type) {
            case PUMPKIN, MELON, COCOA, SWEET_BERRY_BUSH, KELP, BAMBOO, SUGAR_CANE, CACTUS -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!mainWorld(player) || busy(player)) {
            return;
        }
        Block block = event.getBlock();
        if (isLog(block.getType())) {
            addReputation(player, LOG_REWARD, "log");
        } else if (isCrop(block)) {
            addReputation(player, CROP_REWARD, "crop");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        if (event.getCaught() instanceof Item || event.getCaught() != null) {
            Player player = event.getPlayer();
            if (!mainWorld(player) || busy(player)) {
                return;
            }
            addReputation(player, FISH_REWARD, "fish");
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        recordDeath(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Entry entry = entries.get(event.getPlayer().getUniqueId());
        if (entry != null) {
            entry.name = event.getPlayer().getName();
        }
        saveIfDirty();
    }

    // --- commands ---------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("shop")) {
            return shopCommand(sender);
        }
        return repCommand(sender, args);
    }

    private boolean repCommand(CommandSender sender, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("top")) {
            showTop(sender);
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("setbounty")) {
            return setBountyCommand(sender, args);
        }
        UUID id;
        String name;
        if (args.length >= 1) {
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(Msg.of(PREFIX + "&cNo player named &f" + args[0] + "&c is online."));
                return true;
            }
            id = target.getUniqueId();
            name = target.getName();
        } else if (sender instanceof Player player) {
            id = player.getUniqueId();
            name = player.getName();
        } else {
            sender.sendMessage(Msg.of(PREFIX + "&7Usage: &f/rep [player] &7or &f/rep top"));
            return true;
        }
        int streak = killStreak(id);
        long bounty = bounty(id);
        sender.sendMessage(Msg.of(PREFIX + "&7" + name + ": &e" + reputation(id) + " rep"));
        sender.sendMessage(Msg.of("&7Kill streak: &f" + streak + " &7(reputation x"
                + String.format("%.1f", streakMultiplier(streak)) + ")"));
        if (bounty > 0) {
            sender.sendMessage(Msg.of("&6Bounty: &e+" + bounty + " rep &7for ending the streak."));
        }
        sender.sendMessage(Msg.of("&7Spend it with &f/shop&7. Earn more from kills, crops, logs and fishing."));
        return true;
    }

    private boolean setBountyCommand(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(Msg.of(PREFIX + "&7Usage: &f/rep setbounty <player> <amount>"));
            return true;
        }
        long amount;
        try {
            amount = Long.parseLong(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(Msg.of(PREFIX + "&cThat is not a valid number."));
            return true;
        }
        if (amount < 0) {
            sender.sendMessage(Msg.of(PREFIX + "&cThe amount cannot be negative."));
            return true;
        }
        UUID id = null;
        String name = args[1];
        Player online = Bukkit.getPlayerExact(args[1]);
        if (online != null) {
            id = online.getUniqueId();
            name = online.getName();
        } else {
            for (Map.Entry<UUID, Entry> mapEntry : entries.entrySet()) {
                if (name.equalsIgnoreCase(mapEntry.getValue().name)) {
                    id = mapEntry.getKey();
                    name = mapEntry.getValue().name;
                    break;
                }
            }
        }
        if (id == null) {
            sender.sendMessage(Msg.of(PREFIX + "&cNo player named &f" + args[1] + "&c was found."));
            return true;
        }
        Entry entry = entries.computeIfAbsent(id, key -> new Entry());
        entry.name = name;
        entry.manualBounty = amount;
        dirty = true;
        save();
        sender.sendMessage(Msg.of(PREFIX + "&aSet the bounty on &f" + name + " &ato &e"
                + amount + " rep&a."));
        if (online != null) {
            online.sendMessage(Msg.of(PREFIX + "&6A bounty of &e" + amount
                    + " rep &6is now on you!"));
        }
        return true;
    }

    /** Top reputation players, formatted for the pit leaderboard. */
    public List<String> topReputationLines(int limit) {
        List<Map.Entry<UUID, Entry>> list = new ArrayList<>(entries.entrySet());
        list.removeIf(entry -> entry.getValue().reputation <= 0);
        list.sort(Comparator.comparingLong((Map.Entry<UUID, Entry> e) -> e.getValue().reputation).reversed());
        List<String> lines = new ArrayList<>();
        int place = 1;
        for (Map.Entry<UUID, Entry> mapEntry : list) {
            if (place > limit) {
                break;
            }
            Entry entry = mapEntry.getValue();
            String name = entry.name == null || entry.name.isBlank() ? "unknown" : entry.name;
            lines.add("&e#" + place + " &f" + name + " &7- &a" + entry.reputation + " rep");
            place++;
        }
        return lines;
    }

    /** Top all-time kill streaks, formatted for the pit leaderboard. */
    public List<String> topStreakLines(int limit) {
        List<Map.Entry<UUID, Entry>> list = new ArrayList<>(entries.entrySet());
        list.removeIf(entry -> entry.getValue().bestStreak <= 0);
        list.sort(Comparator.comparingInt((Map.Entry<UUID, Entry> e) -> e.getValue().bestStreak).reversed());
        List<String> lines = new ArrayList<>();
        int place = 1;
        for (Map.Entry<UUID, Entry> mapEntry : list) {
            if (place > limit) {
                break;
            }
            Entry entry = mapEntry.getValue();
            String name = entry.name == null || entry.name.isBlank() ? "unknown" : entry.name;
            lines.add("&e#" + place + " &f" + name + " &7- &a" + entry.bestStreak
                    + (entry.bestStreak == 1 ? " &7kill" : " &7kills"));
            place++;
        }
        return lines;
    }

    private void showTop(CommandSender sender) {
        List<String> lines = topReputationLines(10);
        sender.sendMessage(Msg.of(PREFIX + "&7Top reputation:"));
        if (lines.isEmpty()) {
            sender.sendMessage(Msg.of("&7No reputation earned yet."));
            return;
        }
        for (String line : lines) {
            sender.sendMessage(Msg.of("&7" + line));
        }
    }

    private boolean shopCommand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of(PREFIX + "&7Shop items:"));
            for (Offer offer : OFFERS) {
                sender.sendMessage(Msg.of("&7- &f" + offer.name() + " &7for &e" + offer.price() + " rep"));
            }
            sender.sendMessage(Msg.of("&7- &fEnchant Item (menu, max-level enchants) &7for &e"
                    + ENCHANT_PRICE + " rep each"));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of(PREFIX + "&cYou are not allowed to use the shop."));
            return true;
        }
        openShop(player);
        return true;
    }

    // --- saving -----------------------------------------------------------

    private synchronized void load() {
        if (!file.isFile()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("players");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            Entry entry = new Entry();
            entry.name = section.getString(key + ".name", "");
            entry.reputation = Math.max(0L, section.getLong(key + ".reputation", 0L));
            entry.killStreak = Math.max(0, section.getInt(key + ".kill-streak", 0));
            entry.bestStreak = Math.max(entry.killStreak, Math.max(0, section.getInt(key + ".best-streak", 0)));
            entry.manualBounty = Math.max(0L, section.getLong(key + ".bounty", 0L));
            entries.put(id, entry);
        }
    }

    private synchronized void saveIfDirty() {
        if (dirty) {
            save();
        }
    }

    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Entry> mapEntry : entries.entrySet()) {
            String path = "players." + mapEntry.getKey() + ".";
            Entry entry = mapEntry.getValue();
            yaml.set(path + "name", entry.name);
            yaml.set(path + "reputation", entry.reputation);
            yaml.set(path + "kill-streak", entry.killStreak);
            yaml.set(path + "best-streak", entry.bestStreak);
            if (entry.manualBounty > 0) {
                yaml.set(path + "bounty", entry.manualBounty);
            }
        }
        try {
            if (!plugin.getDataFolder().isDirectory() && !plugin.getDataFolder().mkdirs()) {
                return;
            }
            yaml.save(file);
            dirty = false;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save reputation.yml: " + e.getMessage());
        }
    }
}
