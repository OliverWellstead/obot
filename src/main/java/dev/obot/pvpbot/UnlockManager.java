package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Tracks which players unlocked the unbeatable difficulty. A player unlocks it
 * after two wins in a row against the second hardest bot.
 */
public final class UnlockManager {

    public static final int WINS_NEEDED = 2;

    private static final class Entry {
        int streak;
        boolean unlocked;
    }

    private final ObotPlugin plugin;
    private final File file;
    private final Map<UUID, Entry> entries = new HashMap<>();

    UnlockManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "unlocks.yml");
        load();
    }

    public boolean isUnlocked(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry != null && entry.unlocked;
    }

    /** Current streak of wins in a row against the second hardest bot. */
    public int streak(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry == null ? 0 : entry.streak;
    }

    /** Records a finished duel result. Returns true when this win unlocks the bot. */
    public boolean record(UUID playerId, String difficultyId, boolean playerWon) {
        String second = plugin.settings().secondHardestId();
        if (second == null) {
            return false;
        }
        Entry entry = entries.computeIfAbsent(playerId, key -> new Entry());
        // Only a win against the second hardest bot keeps the streak going.
        if (playerWon && second.equalsIgnoreCase(difficultyId)) {
            entry.streak++;
        } else {
            entry.streak = 0;
        }
        boolean newlyUnlocked = !entry.unlocked && entry.streak >= WINS_NEEDED;
        if (newlyUnlocked) {
            entry.unlocked = true;
        }
        save();
        return newlyUnlocked;
    }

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
            entry.streak = section.getInt(key + ".streak", 0);
            entry.unlocked = section.getBoolean(key + ".unlocked", false);
            entries.put(id, entry);
        }
    }

    private synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Entry> mapEntry : entries.entrySet()) {
            String path = "players." + mapEntry.getKey() + ".";
            yaml.set(path + "streak", mapEntry.getValue().streak);
            yaml.set(path + "unlocked", mapEntry.getValue().unlocked);
        }
        try {
            if (!plugin.getDataFolder().isDirectory() && !plugin.getDataFolder().mkdirs()) {
                return;
            }
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save unlocks.yml: " + e.getMessage());
        }
    }
}
