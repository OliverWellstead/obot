package dev.obot.fabric;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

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

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<UUID, Profile> profiles = new LinkedHashMap<>();
    private final Path file;
    private final double learningRate;

    public Learner(Path folder, double learningRate) {
        this.file = folder.resolve("learned.json");
        this.learningRate = Math.max(0.01, Math.min(1.0, learningRate));
        load();
    }

    public Profile get(UUID id) {
        return profiles.computeIfAbsent(id, key -> new Profile());
    }

    public Map<UUID, Profile> all() {
        return profiles;
    }

    public void record(UUID id, String name, Observation observation, boolean playerWon,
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
        double weight = Math.max(0.0, Math.min(1.0, rating)) * learningRate;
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

    public void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, Profile> raw = GSON.fromJson(reader, new TypeToken<Map<String, Profile>>() {
            }.getType());
            if (raw == null) {
                return;
            }
            profiles.clear();
            for (Map.Entry<String, Profile> entry : raw.entrySet()) {
                try {
                    profiles.put(UUID.fromString(entry.getKey()), entry.getValue());
                } catch (IllegalArgumentException ignored) {
                    // Skip an entry with a bad id.
                }
            }
        } catch (Exception e) {
            ObotState.LOGGER.warn("Could not read learned.json: " + e.getMessage());
        }
    }

    public void save() {
        try {
            Files.createDirectories(file.getParent());
            Map<String, Profile> out = new LinkedHashMap<>();
            for (Map.Entry<UUID, Profile> entry : profiles.entrySet()) {
                out.put(entry.getKey().toString(), entry.getValue());
            }
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(out, writer);
            }
        } catch (IOException e) {
            ObotState.LOGGER.warn("Could not save learned.json: " + e.getMessage());
        }
    }
}
