package dev.obot.pvpbot;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Everything the plugin reads from config.yml. */
public final class Settings {

    private final File arenasFolder;
    private final String botName;
    private final double botHealth;
    private final int idleTimeoutTicks;
    private final boolean learningEnabled;
    private final double learningRate;
    private final boolean actionBar;
    private final boolean clearArenaItems;
    private final boolean returnPlayer;
    private final boolean scoreboard;
    private final boolean playerKit;
    private final boolean spawnAdventure;
    private final double spawnRadius;
    private final Map<String, Difficulty> difficulties = new LinkedHashMap<>();
    private final Map<String, Kit> kits = new LinkedHashMap<>();

    private Settings(ObotPlugin plugin, FileConfiguration config) {
        File root = Bukkit.getWorldContainer();
        String folderName = config.getString("arenas-folder", "arenas");
        this.arenasFolder = new File(root, folderName);
        if (!arenasFolder.exists()) {
            arenasFolder.mkdirs();
        }

        this.botName = config.getString("bot.name", "&cObot");
        this.botHealth = config.getDouble("bot.health", 20.0);
        this.idleTimeoutTicks = config.getInt("bot.idle-timeout-ticks", 1200);
        this.actionBar = config.getBoolean("bot.action-bar", true);
        this.clearArenaItems = config.getBoolean("bot.clear-arena-items", true);
        this.returnPlayer = config.getBoolean("bot.return-player", true);
        this.scoreboard = config.getBoolean("bot.scoreboard", true);
        this.playerKit = config.getBoolean("bot.player-kit", true);
        this.spawnAdventure = config.getBoolean("spawn-area.adventure", true);
        this.spawnRadius = Math.max(1.0, config.getDouble("spawn-area.radius", 64.0));
        this.learningEnabled = config.getBoolean("learning.enabled", true);
        this.learningRate = clamp(config.getDouble("learning.rate", 0.25), 0.01, 1.0);

        readDifficulties(config, plugin);
        readKits(config, plugin);
        // Kits made or changed in game by an operator live in their own file,
        // so config.yml and its comments stay untouched. They override config kits.
        File customFile = plugin.customKitsFile();
        if (customFile.isFile()) {
            FileConfiguration custom = org.bukkit.configuration.file.YamlConfiguration
                    .loadConfiguration(customFile);
            ConfigurationSection customSection = custom.getConfigurationSection("kits");
            if (customSection != null) {
                readKitSections(customSection, plugin);
            }
        }
    }

    static Settings load(ObotPlugin plugin) {
        return new Settings(plugin, plugin.getConfig());
    }

    /**
     * Points for a win against a difficulty: 1 for the easiest (first in
     * config.yml), 2 for the next, and so on.
     */
    public int pointsFor(String difficultyId) {
        int place = 1;
        for (String id : difficulties.keySet()) {
            if (id.equalsIgnoreCase(difficultyId)) {
                return place;
            }
            place++;
        }
        return 1;
    }

    private void readDifficulties(FileConfiguration config, ObotPlugin plugin) {
        ConfigurationSection section = config.getConfigurationSection("difficulties");
        if (section == null) {
            plugin.getLogger().warning("config.yml has no 'difficulties' section, no /obot duel can start.");
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection d = section.getConfigurationSection(key);
            if (d == null) {
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            difficulties.put(id, new Difficulty(
                    id,
                    d.getString("display-name", id),
                    d.getDouble("aim-error-degrees", 8.0),
                    Math.max(1, d.getInt("reaction-ticks", 10)),
                    Math.max(1, d.getInt("attack-cooldown-ticks", 16)),
                    clamp(d.getDouble("strafe", 0.3), 0.0, 1.0),
                    clamp(d.getDouble("jump-chance", 0.05), 0.0, 1.0),
                    clamp(d.getDouble("learning", 0.5), 0.0, 1.0),
                    clamp(d.getDouble("prediction", 0.3), 0.0, 1.0)));
        }
    }

    private void readKits(FileConfiguration config, ObotPlugin plugin) {
        ConfigurationSection section = config.getConfigurationSection("kits");
        if (section == null) {
            plugin.getLogger().warning("config.yml has no 'kits' section, no /obot duel can start.");
            return;
        }
        readKitSections(section, plugin);
    }

    private void readKitSections(ConfigurationSection section, ObotPlugin plugin) {
        for (String key : section.getKeys(false)) {
            ConfigurationSection k = section.getConfigurationSection(key);
            if (k == null) {
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            Map<String, Integer> enchants = new LinkedHashMap<>();
            ConfigurationSection enchantSection = k.getConfigurationSection("enchants");
            if (enchantSection != null) {
                for (String itemName : enchantSection.getKeys(false)) {
                    ConfigurationSection one = enchantSection.getConfigurationSection(itemName);
                    if (one == null) {
                        continue;
                    }
                    for (String enchantName : one.getKeys(false)) {
                        enchants.put(itemName.toUpperCase(Locale.ROOT) + "|" + enchantName, one.getInt(enchantName));
                    }
                }
            }
            Map<String, Integer> effects = new LinkedHashMap<>();
            ConfigurationSection effectSection = k.getConfigurationSection("effects");
            if (effectSection != null) {
                for (String effectName : effectSection.getKeys(false)) {
                    if (Kit.potionType(effectName) == null) {
                        plugin.getLogger().warning("Kit '" + id + "' has an unknown effect '"
                                + effectName + "' in config.yml; it is skipped.");
                        continue;
                    }
                    effects.put(effectName.toLowerCase(Locale.ROOT),
                            Math.max(0, effectSection.getInt(effectName) - 1));
                }
            }
            ItemStackFactory factory = new ItemStackFactory(plugin, id, enchants);
            // Real player values: the damage comes from the actual item and its
            // enchantments, not from a tuning number.
            ItemStack mainHand = factory.build(k.getString("main-hand", ""));
            ItemStack offHand = factory.build(k.getString("off-hand", ""));
            double weaponDamage = Kit.weaponDamageOf(mainHand);
            Material blockMaterial = Kit.materialOf(k.getString("block-material", "COBBLESTONE"));
            if (blockMaterial == null) {
                plugin.getLogger().warning("Kit '" + id + "' has an unknown block-material '"
                        + k.getString("block-material") + "'; cobblestone is used instead.");
                blockMaterial = Material.COBBLESTONE;
            }
            kits.put(id, new Kit.Builder(id)
                    .displayName(k.getString("display-name", id))
                    .icon(Kit.materialOf(k.getString("icon", "")))
                    .armor(factory.build(k.getString("helmet", "")),
                            factory.build(k.getString("chestplate", "")),
                            factory.build(k.getString("leggings", "")),
                            factory.build(k.getString("boots", "")))
                    .hands(mainHand, offHand)
                    .items(readInventory(k, plugin, id))
                    .shield(k.getBoolean("shield", false))
                    .weaponDamage(weaponDamage)
                    .totems(Math.max(0, k.getInt("totems", 0)))
                    .healPotions(Math.max(0, k.getInt("heal-potions", 0)))
                    .goldenApples(Math.max(0, k.getInt("golden-apples", 0)))
                    .ranged(k.getBoolean("ranged", false))
                    .crystals(k.getBoolean("crystals", false))
                    .mace(k.getBoolean("mace", false))
                    .blocks(k.getBoolean("blocks", false))
                    .blockMaterial(blockMaterial)
                    .blockCount(k.getInt("block-count", 64))
                    .windCharges(k.getInt("wind-charges", 0))
                    .pickaxe(factory.build(k.getString("pickaxe", "")))
                    .obsidian(k.getInt("obsidian", 0))
                    .glowstone(k.getInt("glowstone", 0))
                    .anchors(k.getInt("anchors", 0))
                    .tntCarts(k.getInt("tnt-carts", 0))
                    .rails(k.getInt("rails", 0))
                    .hitCooldownTicks(k.getInt("hit-cooldown-ticks", 0))
                    .effects(effects)
                    .build());
        }
    }

    /**
     * Reads a kit inventory. A saved kit has "inventory" (Base64 stacks from the
     * kit editor); a hand-written kit has "inventory-items" with slot, item,
     * amount, enchants and potion.
     */
    private static ItemStack[] readInventory(ConfigurationSection k, ObotPlugin plugin, String kitId) {
        List<?> saved = k.getList("inventory");
        if (saved != null && !saved.isEmpty()) {
            return Kit.decodeItems(saved);
        }
        ItemStack[] slots = new ItemStack[36];
        List<Map<?, ?>> list = k.getMapList("inventory-items");
        int nextFree = 0;
        for (Map<?, ?> entry : list) {
            if (entry == null) {
                continue;
            }
            String itemName = entry.get("item") == null ? "" : entry.get("item").toString();
            Material material = Kit.materialOf(itemName);
            if (material == null) {
                plugin.getLogger().warning("Kit '" + kitId + "' has an unknown item '"
                        + itemName + "' in its inventory; it is skipped.");
                continue;
            }
            int amount = 1;
            Object amountValue = entry.containsKey("amount") ? entry.get("amount") : entry.get("count");
            if (amountValue instanceof Number number) {
                amount = Math.max(1, number.intValue());
            }
            ItemStack stack = new ItemStack(material, amount);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                Object enchants = entry.get("enchants");
                if (enchants instanceof Map<?, ?> map) {
                    for (Map.Entry<?, ?> e : map.entrySet()) {
                        Enchantment enchantment = Registry.ENCHANTMENT.get(
                                NamespacedKey.minecraft(e.getKey().toString().toLowerCase(Locale.ROOT)));
                        if (enchantment == null) {
                            plugin.getLogger().warning("Kit '" + kitId + "' has an unknown enchantment '"
                                    + e.getKey() + "'; it is skipped.");
                            continue;
                        }
                        int level = e.getValue() instanceof Number number ? number.intValue() : 1;
                        meta.addEnchant(enchantment, Math.max(1, level), true);
                    }
                }
                if (meta instanceof PotionMeta potionMeta && entry.get("potion") != null) {
                    String potionName = entry.get("potion").toString().toLowerCase(Locale.ROOT);
                    PotionType type = Registry.POTION.get(NamespacedKey.minecraft(potionName));
                    if (type == null) {
                        plugin.getLogger().warning("Kit '" + kitId + "' has an unknown potion '"
                                + potionName + "'; the potion stays plain.");
                    } else {
                        potionMeta.setBasePotionType(type);
                    }
                }
                if (entry.get("name") != null && !entry.get("name").toString().isBlank()) {
                    meta.displayName(Msg.of(entry.get("name").toString()));
                }
                stack.setItemMeta(meta);
            }
            int slot = -1;
            if (entry.get("slot") instanceof Number number) {
                slot = number.intValue();
            }
            if (slot < 0 || slot >= slots.length) {
                while (nextFree < slots.length && slots[nextFree] != null) {
                    nextFree++;
                }
                if (nextFree >= slots.length) {
                    plugin.getLogger().warning("Kit '" + kitId + "' inventory is full; extra items are skipped.");
                    break;
                }
                slot = nextFree;
            }
            slots[slot] = stack;
        }
        return slots;
    }

    /** Small helper so enchants from config land on the right item. */
    private static final class ItemStackFactory {
        private final ObotPlugin plugin;
        private final String kitId;
        private final Map<String, Integer> flat;

        ItemStackFactory(ObotPlugin plugin, String kitId, Map<String, Integer> flat) {
            this.plugin = plugin;
            this.kitId = kitId;
            this.flat = flat;
        }

        org.bukkit.inventory.ItemStack build(String materialName) {
            if (materialName == null || materialName.isBlank()) {
                return null;
            }
            if (Kit.materialOf(materialName) == null) {
                plugin.getLogger().warning("Kit '" + kitId + "' has an unknown material '"
                        + materialName + "' in config.yml; that item is skipped.");
                return null;
            }
            Map<String, Integer> forItem = new LinkedHashMap<>();
            String prefix = materialName.trim().toUpperCase(Locale.ROOT) + "|";
            for (Map.Entry<String, Integer> entry : flat.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    forItem.put(entry.getKey().substring(prefix.length()), entry.getValue());
                }
            }
            return Kit.item(materialName, forItem);
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public File arenasFolder() {
        return arenasFolder;
    }

    public String botName() {
        return botName;
    }

    public double botHealth() {
        return botHealth;
    }

    public int idleTimeoutTicks() {
        return idleTimeoutTicks;
    }

    public boolean learningEnabled() {
        return learningEnabled;
    }

    public double learningRate() {
        return learningRate;
    }

    public boolean actionBar() {
        return actionBar;
    }

    public boolean clearArenaItems() {
        return clearArenaItems;
    }

    public boolean returnPlayer() {
        return returnPlayer;
    }

    public boolean scoreboard() {
        return scoreboard;
    }

    public boolean playerKit() {
        return playerKit;
    }

    public boolean spawnAdventure() {
        return spawnAdventure;
    }

    public double spawnRadius() {
        return spawnRadius;
    }

    public Map<String, Difficulty> difficulties() {
        return difficulties;
    }

    public Map<String, Kit> kits() {
        return kits;
    }

    public List<String> difficultyIds() {
        return new ArrayList<>(difficulties.keySet());
    }

    /** The strongest difficulty id: "unbeatable" or the first full-prediction one. */
    public String unbeatableId() {
        for (String id : difficulties.keySet()) {
            Difficulty difficulty = difficulties.get(id);
            if ("unbeatable".equalsIgnoreCase(id)
                    || (difficulty != null && difficulty.prediction() >= 1.0)) {
                return id;
            }
        }
        return null;
    }

    /** The difficulty just below the unbeatable one in config order. */
    public String secondHardestId() {
        List<String> ids = difficultyIds();
        String top = unbeatableId();
        if (top == null) {
            return ids.size() >= 2 ? ids.get(ids.size() - 2) : null;
        }
        int index = ids.indexOf(top);
        return index > 0 ? ids.get(index - 1) : null;
    }

    public List<String> kitIds() {
        return new ArrayList<>(kits.keySet());
    }
}
