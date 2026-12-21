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
import java.util.Locale;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.HolderLookup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared mod state: settings, difficulties, kits, coordinate arenas and learned profiles. */
public final class ObotState {

    public static final Logger LOGGER = LoggerFactory.getLogger("obot");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final ObotState INSTANCE = new ObotState();

    public Path folder;
    public Learner learner;
    public final Map<String, Arena> arenas = new LinkedHashMap<>();
    public final Map<String, Kit> kits = new LinkedHashMap<>();
    public final Map<String, Difficulty> difficulties = new LinkedHashMap<>();
    public final Map<String, String> customKits = new LinkedHashMap<>();

    public String botName = "&cObot";
    public double botHealth = 20.0;
    public int idleTimeoutTicks = 1200;
    public boolean actionBar = true;
    public boolean clearArenaItems = true;
    public boolean returnPlayer = true;
    public boolean playerKit = true;
    public boolean learningEnabled = true;
    public double learningRate = 0.25;

    private boolean loaded;

    private ObotState() {
    }

    public Path folder() {
        if (folder == null) {
            folder = FabricLoader.getInstance().getConfigDir().resolve("obot");
            try {
                Files.createDirectories(folder);
            } catch (IOException e) {
                LOGGER.warn("Could not create config folder: " + e.getMessage());
            }
        }
        return folder;
    }

    /** Loads defaults once the server registries exist. */
    public synchronized void ensureLoaded(HolderLookup.Provider registries) {
        if (loaded) {
            return;
        }
        folder();
        readDifficulties();
        kits.clear();
        kits.putAll(Kit.defaults(registries));
        readCustomKits(registries);
        readArenas();
        learner = new Learner(folder(), learningRate);
        loaded = true;
        LOGGER.info("Obot ready: {} kits, {} difficulties, {} coordinate arenas in {}",
                kits.size(), difficulties.size(), arenas.size(), folder());
    }

    private void readDifficulties() {
        difficulties.clear();
        difficulties.put("beginner", new Difficulty("beginner", "&aBeginner", 12.0, 20, 26, 0.05, 0.0, 0.0, 0.0));
        difficulties.put("intermediate", new Difficulty("intermediate", "&eIntermediate", 7.0, 10, 16, 0.30, 0.06, 0.25, 0.2));
        difficulties.put("advanced", new Difficulty("advanced", "&6Advanced", 3.5, 6, 13, 0.55, 0.14, 0.5, 0.45));
        difficulties.put("pro", new Difficulty("pro", "&cPro", 1.5, 3, 13, 0.78, 0.24, 0.8, 0.75));
        difficulties.put("unbeatable", new Difficulty("unbeatable", "&4Unbeatable", 0.6, 2, 13, 0.92, 0.35, 1.0, 1.0));
    }

    // --- arenas -------------------------------------------------------------

    private Path arenasFile() {
        return folder().resolve("arenas.json");
    }

    private void readArenas() {
        arenas.clear();
        Path file = arenasFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<Arena> list = GSON.fromJson(reader, new TypeToken<List<Arena>>() {
            }.getType());
            if (list != null) {
                for (Arena arena : list) {
                    if (arena != null && arena.name != null) {
                        arenas.put(arena.name.toLowerCase(Locale.ROOT), arena);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read arenas.json: " + e.getMessage());
        }
    }

    public void saveArenas() {
        try {
            Files.createDirectories(folder());
            try (Writer writer = Files.newBufferedWriter(arenasFile(), StandardCharsets.UTF_8)) {
                GSON.toJson(new ArrayList<>(arenas.values()), writer);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save arenas.json: " + e.getMessage());
        }
    }

    public Arena arena(String name) {
        return name == null ? null : arenas.get(name.toLowerCase(Locale.ROOT));
    }

    public List<String> arenaNames() {
        List<String> out = new ArrayList<>();
        for (Arena arena : arenas.values()) {
            out.add(arena.name);
        }
        return out;
    }

    /** First arena in the list, or null when none exist. */
    public Arena firstArena() {
        for (Arena arena : arenas.values()) {
            return arena;
        }
        return null;
    }

    public Arena createArena(String name, double x1, double y1, double z1, double x2, double y2, double z2,
            String dimension) {
        String key = name.toLowerCase(Locale.ROOT);
        Arena arena = arenas.get(key);
        if (arena == null) {
            arena = new Arena(name);
            arenas.put(key, arena);
        }
        arena.dimension = dimension;
        arena.minX = x1;
        arena.minY = y1;
        arena.minZ = z1;
        arena.maxX = x2;
        arena.maxY = y2;
        arena.maxZ = z2;
        arena.normalise();
        arena.spawnX = (arena.minX + arena.maxX) / 2.0;
        arena.spawnY = arena.minY + 1.0;
        arena.spawnZ = (arena.minZ + arena.maxZ) / 2.0;
        saveArenas();
        return arena;
    }

    // --- kits ---------------------------------------------------------------

    private Path customKitsFile() {
        return folder().resolve("custom-kits.json");
    }

    private void readCustomKits(HolderLookup.Provider registries) {
        customKits.clear();
        Path file = customKitsFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, String> raw = GSON.fromJson(reader, new TypeToken<Map<String, String>>() {
            }.getType());
            if (raw == null) {
                return;
            }
            for (Map.Entry<String, String> entry : raw.entrySet()) {
                Kit parsed = CustomKits.decode(entry.getKey(), entry.getValue(), registries);
                if (parsed != null) {
                    customKits.put(entry.getKey(), entry.getValue());
                    kits.put(entry.getKey(), parsed);
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Could not read custom-kits.json: " + e.getMessage());
        }
    }

    public void saveCustomKits() {
        try {
            Files.createDirectories(folder());
            try (Writer writer = Files.newBufferedWriter(customKitsFile(), StandardCharsets.UTF_8)) {
                GSON.toJson(customKits, writer);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save custom-kits.json: " + e.getMessage());
        }
    }

    // --- lookups ------------------------------------------------------------

    public Kit kit(String id) {
        if (id == null) {
            return null;
        }
        return kits.get(id.toLowerCase(Locale.ROOT));
    }

    public Difficulty difficulty(String id) {
        if (id == null) {
            return null;
        }
        return difficulties.get(id.toLowerCase(Locale.ROOT));
    }

    public List<String> kitIds() {
        return new ArrayList<>(kits.keySet());
    }


    public String unbeatableId() {
        return difficulties.containsKey("unbeatable") ? "unbeatable" : null;
    }

    public List<String> difficultyIds() {
        return new ArrayList<>(difficulties.keySet());
    }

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
}
