package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Keeps one profile per player. The values are running averages of how that
 * player moves while fighting the bot, and the duel uses them to adapt.
 */
public final class Learner {

    public static final class Profile {
        public String name = "";
        public int duels;
        public int wins;
        public int losses;
        public int points;
        public int samples;

        /** How often the player strafes to their left or to their right. */
        public double strafeLeft = 0.5;
        public double strafeRight = 0.5;
        public double jumpRate;
        public double sprintRate;
        public double critRate;
        public double bowRate;
        public double avgDistance = 3.0;
        public double avgHitInterval = 20.0;
        public int hits;

        public boolean known() {
            return samples > 20;
        }
    }

    private final ObotPlugin plugin;
    private final Map<UUID, Profile> profiles = new HashMap<>();
    private final File file;

    Learner(ObotPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "learned.yml");
        load();
    }

    public Profile get(UUID id) {
        return profiles.computeIfAbsent(id, key -> new Profile());
    }

    public boolean has(UUID id) {
        Profile profile = profiles.get(id);
        return profile != null && profile.samples > 0;
    }

    public Map<UUID, Profile> all() {
        return profiles;
    }

    /**
     * Adds one finished duel to the profile of the player.
     *
     * @param observation what the player did during the duel
     * @param decided     false when the duel stopped early, so it is not a win or a loss
     * @param rating      0 (no learning) to 1 (learn everything)
     */
    void record(UUID id, String name, Observation observation, boolean playerWon,
            boolean decided, double rating, int winPoints) {
        Profile profile = get(id);
        profile.name = name;
        profile.duels++;
        if (decided) {
            if (playerWon) {
                profile.wins++;
                profile.points += Math.max(0, winPoints);
            } else {
                profile.losses++;
            }
        }
        if (observation == null || observation.samples() <= 0) {
            return;
        }
        double weight = Math.max(0.0, Math.min(1.0, rating)) * plugin.settings().learningRate();
        if (weight <= 0.0) {
            return;
        }
        double n = Math.max(1, profile.samples);
        double w = weight;

        profile.strafeLeft = mix(profile.strafeLeft, observation.strafeLeft(), w, n);
        profile.strafeRight = mix(profile.strafeRight, observation.strafeRight(), w, n);
        profile.jumpRate = mix(profile.jumpRate, observation.jumpRate(), w, n);
        profile.sprintRate = mix(profile.sprintRate, observation.sprintRate(), w, n);
        profile.critRate = mix(profile.critRate, observation.critRate(), w, n);
        profile.bowRate = mix(profile.bowRate, observation.bowRate(), w, n);
        profile.avgDistance = mix(profile.avgDistance, observation.avgDistance(), w, n);
        if (observation.hits() > 0) {
            profile.avgHitInterval = mix(profile.avgHitInterval, observation.avgHitInterval(), w, n);
        }
        profile.samples += observation.samples();
        profile.hits += observation.hits();
    }

    private static double mix(double oldValue, double newValue, double weight, double samples) {
        double alpha = weight * Math.min(1.0, 1.0 / Math.sqrt(samples));
        return oldValue * (1.0 - alpha) + newValue * alpha;
    }

    /** Best players by points, for /obot top and the leaderboard. */
    public List<Profile> top(int limit) {
        List<Profile> list = new ArrayList<>(profiles.values());
        list.sort((a, b) -> {
            int byPoints = Integer.compare(b.points, a.points);
            if (byPoints != 0) {
                return byPoints;
            }
            int byWins = Integer.compare(b.wins, a.wins);
            if (byWins != 0) {
                return byWins;
            }
            return Integer.compare(b.duels, a.duels);
        });
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    public void reset(UUID id) {
        profiles.remove(id);
        save();
    }

    public synchronized void load() {
        if (!file.isFile()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("profiles");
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
            ConfigurationSection s = section.getConfigurationSection(key);
            if (s == null) {
                continue;
            }
            Profile profile = new Profile();
            profile.name = s.getString("name", "");
            profile.duels = s.getInt("duels", 0);
            profile.wins = s.getInt("wins", 0);
            profile.losses = s.getInt("losses", 0);
            profile.points = s.getInt("points", 0);
            profile.samples = s.getInt("samples", 0);
            profile.strafeLeft = s.getDouble("strafe-left", 0.5);
            profile.strafeRight = s.getDouble("strafe-right", 0.5);
            profile.jumpRate = s.getDouble("jump-rate", 0.0);
            profile.sprintRate = s.getDouble("sprint-rate", 0.0);
            profile.critRate = s.getDouble("crit-rate", 0.0);
            profile.bowRate = s.getDouble("bow-rate", 0.0);
            profile.avgDistance = s.getDouble("avg-distance", 3.0);
            profile.avgHitInterval = s.getDouble("avg-hit-interval", 20.0);
            profile.hits = s.getInt("hits", 0);
            profiles.put(id, profile);
        }
    }

    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Profile> entry : profiles.entrySet()) {
            Profile profile = entry.getValue();
            String path = "profiles." + entry.getKey() + ".";
            yaml.set(path + "name", profile.name);
            yaml.set(path + "duels", profile.duels);
            yaml.set(path + "wins", profile.wins);
            yaml.set(path + "losses", profile.losses);
            yaml.set(path + "points", profile.points);
            yaml.set(path + "samples", profile.samples);
            yaml.set(path + "strafe-left", profile.strafeLeft);
            yaml.set(path + "strafe-right", profile.strafeRight);
            yaml.set(path + "jump-rate", profile.jumpRate);
            yaml.set(path + "sprint-rate", profile.sprintRate);
            yaml.set(path + "crit-rate", profile.critRate);
            yaml.set(path + "bow-rate", profile.bowRate);
            yaml.set(path + "avg-distance", profile.avgDistance);
            yaml.set(path + "avg-hit-interval", profile.avgHitInterval);
            yaml.set(path + "hits", profile.hits);
        }
        try {
            if (!plugin.getDataFolder().isDirectory() && !plugin.getDataFolder().mkdirs()) {
                return;
            }
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save learned.yml: " + e.getMessage());
        }
    }

    /** Writes data/sample.yml once, so the import format is easy to copy. */
    public void writeSampleIfMissing() {
        File sample = new File(dataFolder(), "sample.yml");
        if (sample.isFile()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().setHeader(List.of(
                "Obot profile in the import format. Copy this file, change the numbers, then run",
                "/obot data import <file> <player>. The values describe how a player moves.",
                "strafe-left plus strafe-right should be about 1.0.",
                "samples must be more than 0. See DATA-FORMAT.md for every key."));
        yaml.set("name", "Sample");
        yaml.set("samples", 400);
        yaml.set("duels", 5);
        yaml.set("wins", 3);
        yaml.set("losses", 2);
        yaml.set("strafe-left", 0.55);
        yaml.set("strafe-right", 0.45);
        yaml.set("jump-rate", 0.12);
        yaml.set("sprint-rate", 0.7);
        yaml.set("crit-rate", 0.25);
        yaml.set("bow-rate", 0.1);
        yaml.set("avg-distance", 2.8);
        yaml.set("avg-hit-interval", 11.0);
        yaml.set("hits", 60);
        try {
            yaml.save(sample);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write data/sample.yml: " + e.getMessage());
        }
    }

    /** Folder for imported and exported profiles. */
    public File dataFolder() {
        File folder = new File(plugin.getDataFolder(), "data");
        if (!folder.isDirectory()) {
            folder.mkdirs();
        }
        return folder;
    }

    /** Reads one profile from a file, in either the export format or learned.yml format. */
    public Profile readProfile(File file) throws IOException {
        if (!file.isFile()) {
            throw new IOException("no file at " + file.getAbsolutePath());
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("profiles");
        if (section != null && !section.getKeys(false).isEmpty()) {
            section = section.getConfigurationSection(section.getKeys(false).iterator().next());
        } else {
            section = yaml;
        }
        if (section == null) {
            throw new IOException("the file has no profile data");
        }
        Profile profile = new Profile();
        profile.name = section.getString("name", "");
        profile.samples = section.getInt("samples", 0);
        profile.duels = section.getInt("duels", 0);
        profile.wins = section.getInt("wins", 0);
        profile.losses = section.getInt("losses", 0);
        profile.points = section.getInt("points", 0);
        profile.strafeLeft = clamp01(section.getDouble("strafe-left", 0.5));
        profile.strafeRight = clamp01(section.getDouble("strafe-right", 0.5));
        profile.jumpRate = clamp01(section.getDouble("jump-rate", 0.0));
        profile.sprintRate = clamp01(section.getDouble("sprint-rate", 0.0));
        profile.critRate = clamp01(section.getDouble("crit-rate", 0.0));
        profile.bowRate = clamp01(section.getDouble("bow-rate", 0.0));
        profile.avgDistance = section.getDouble("avg-distance", 3.0);
        profile.avgHitInterval = Math.max(1.0, section.getDouble("avg-hit-interval", 20.0));
        profile.hits = section.getInt("hits", 0);
        if (profile.samples <= 0) {
            throw new IOException("the file has no samples, so it teaches the bot nothing");
        }
        return profile;
    }

    /** Writes one profile in the import format. */
    public File exportProfile(String name, Profile profile) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("name", name);
        yaml.set("samples", profile.samples);
        yaml.set("duels", profile.duels);
        yaml.set("wins", profile.wins);
        yaml.set("losses", profile.losses);
        yaml.set("strafe-left", profile.strafeLeft);
        yaml.set("strafe-right", profile.strafeRight);
        yaml.set("jump-rate", profile.jumpRate);
        yaml.set("sprint-rate", profile.sprintRate);
        yaml.set("crit-rate", profile.critRate);
        yaml.set("bow-rate", profile.bowRate);
        yaml.set("avg-distance", profile.avgDistance);
        yaml.set("avg-hit-interval", profile.avgHitInterval);
        yaml.set("hits", profile.hits);
        File file = new File(dataFolder(), name.toLowerCase(java.util.Locale.ROOT) + ".yml");
        yaml.save(file);
        return file;
    }

    /** Replaces a player profile with imported data. */
    public void importInto(UUID id, String name, Profile source) {
        Profile target = get(id);
        target.name = name;
        target.samples = source.samples;
        target.duels = source.duels;
        target.wins = source.wins;
        target.losses = source.losses;
        target.points = source.points;
        target.strafeLeft = source.strafeLeft;
        target.strafeRight = source.strafeRight;
        target.jumpRate = source.jumpRate;
        target.sprintRate = source.sprintRate;
        target.critRate = source.critRate;
        target.bowRate = source.bowRate;
        target.avgDistance = source.avgDistance;
        target.avgHitInterval = source.avgHitInterval;
        target.hits = source.hits;
        save();
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    /** What one duel looked like from the player's side. */
    public record Observation(
            int samples,
            double strafeLeft,
            double strafeRight,
            double jumpRate,
            double sprintRate,
            double avgDistance,
            double avgHitInterval,
            int hits,
            double critRate,
            double bowRate) {

        public static Observation empty() {
            return new Observation(0, 0.5, 0.5, 0, 0, 3.0, 20.0, 0, 0, 0);
        }
    }
}
