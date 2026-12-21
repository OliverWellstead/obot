package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Floating leaderboards in the main world: player duels at (8, 89, 0.5),
 * bot duels at (-8, 89, 0.5), other leaderboards at (0, 89, -8) and the pit
 * sign at the middle of the pit (-45, 90, 0).
 */
public final class HologramManager {

    private static final String HOLO_TAG = "obot_hologram";
    private static final double SIDE_Y = 89.0;
    private static final double SIDE_Z = 0.5;
    private static final double DUELS_X = 8.0;
    private static final double BOTS_X = -8.0;
    private static final double OTHER_X = 0.0;
    private static final double OTHER_Y = 89.0;
    private static final double OTHER_Z = -8.0;
    private static final double PIT_X = -45.0;
    private static final double PIT_Y = 90.0;
    private static final double PIT_Z = 0.0;
    private static final float PIT_SCALE = 2.0f;
    private static final double PIT_BOARD_X = -45.0;
    private static final double PIT_BOARD_Y = 92.0;
    private static final double PIT_BOARD_Z = 8.0;

    private final ObotPlugin plugin;
    private TextDisplay duelBoard;
    private TextDisplay botBoard;
    private TextDisplay otherBoard;
    private TextDisplay pitBoard;
    private TextDisplay pitLbBoard;

    HologramManager(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** Removes the old holograms and places fresh ones in the main world. */
    public void refresh() {
        clear();
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            plugin.getLogger().warning("No world is loaded, so the Obot holograms were not placed.");
            return;
        }
        World world = worlds.get(0);
        duelBoard = spawn(world, DUELS_X, SIDE_Y, SIDE_Z);
        botBoard = spawn(world, BOTS_X, SIDE_Y, SIDE_Z);
        otherBoard = spawn(world, OTHER_X, OTHER_Y, OTHER_Z);
        pitBoard = spawn(world, PIT_X, PIT_Y, PIT_Z);
        if (pitBoard != null) {
            pitBoard.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                    new Vector3f(PIT_SCALE, PIT_SCALE, PIT_SCALE), new Quaternionf()));
        }
        pitLbBoard = spawn(world, PIT_BOARD_X, PIT_BOARD_Y, PIT_BOARD_Z);
        update();
    }

    /** Removes all hologram entities. */
    public void clear() {
        duelBoard = null;
        botBoard = null;
        otherBoard = null;
        pitBoard = null;
        pitLbBoard = null;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (entity.getScoreboardTags().contains(HOLO_TAG)) {
                    entity.remove();
                }
            }
        }
    }

    private TextDisplay spawn(World world, double x, double y, double z) {
        Location location = new Location(world, x, y, z);
        world.getChunkAt(location).load();
        world.getChunkAt(location).setForceLoaded(true);
        return world.spawn(location, TextDisplay.class, display -> {
            display.setBillboard(Display.Billboard.CENTER);
            display.setAlignment(TextDisplay.TextAlignment.CENTER);
            display.setDefaultBackground(false);
            display.setShadowed(true);
            display.setSeeThrough(true);
            display.setPersistent(true);
            display.setInvulnerable(true);
            display.setGravity(false);
            display.addScoreboardTag(HOLO_TAG);
        });
    }

    /** Rebuilds the text of all holograms. */
    public void update() {
        if (duelBoard != null && duelBoard.isValid()) {
            duelBoard.text(Msg.of(duelText()));
        }
        if (botBoard != null && botBoard.isValid()) {
            botBoard.text(Msg.of(botText()));
        }
        if (otherBoard != null && otherBoard.isValid()) {
            otherBoard.text(Msg.of(otherText()));
        }
        if (pitBoard != null && pitBoard.isValid()) {
            pitBoard.text(Msg.of(pitText()));
        }
        if (pitLbBoard != null && pitLbBoard.isValid()) {
            pitLbBoard.text(Msg.of(pitLbText()));
        }
    }

    private String pitLbText() {
        StringBuilder text = new StringBuilder("&c&lPIT LEADERBOARD\n&8-----------------\n");
        text.append("&eTop Reputation\n");
        List<String> rep = plugin.economy().topReputationLines(3);
        if (rep.isEmpty()) {
            text.append("&7No reputation yet.\n");
        } else {
            text.append(String.join("\n", rep)).append("\n");
        }
        text.append("&eTop Pit Kills\n");
        List<String> kills = plugin.pit().topLines(3);
        if (kills.isEmpty()) {
            text.append("&7No pit kills yet.\n");
        } else {
            text.append(String.join("\n", kills)).append("\n");
        }
        text.append("&eBest Streak\n");
        List<String> streaks = plugin.economy().topStreakLines(3);
        if (streaks.isEmpty()) {
            text.append("&7No streaks yet.");
        } else {
            text.append(String.join("\n", streaks));
        }
        return text.toString();
    }

    private String pitText() {
        return "&c&lPIT MODE\n"
                + "&7Drop into the pit to fight.\n"
                + "&fYou get a free iron sword.\n"
                + "&7Right-click the &cred dye &7to leave\n"
                + "&7and go back to spawn.";
    }

    private String duelText() {
        StringBuilder text = new StringBuilder("&c&lDUELS\n&7Top duel players\n&8-----------------\n");
        List<String> lines = plugin.playerDuels().topLines();
        if (lines.isEmpty()) {
            text.append("&7No duels yet.");
            return text.toString();
        }
        text.append(String.join("\n", lines));
        return text.toString();
    }

    private String botText() {
        StringBuilder text = new StringBuilder("&c&lBOTS\n&7Top players vs bot by points\n&8-----------------\n");
        List<Learner.Profile> best = plugin.learner().top(10);
        if (best.isEmpty()) {
            text.append("&7No bot duels yet.");
            return text.toString();
        }
        int place = 1;
        for (Learner.Profile profile : best) {
            String name = profile.name == null || profile.name.isBlank()
                    ? "unknown" : profile.name;
            text.append("&e#").append(place).append(" &f").append(name)
                    .append(" &7- &a").append(profile.points).append(" &7pts (&f")
                    .append(profile.wins).append(" &7wins)");
            if (place < best.size()) {
                text.append("\n");
            }
            place++;
        }
        return text.toString();
    }

    private String otherText() {
        List<String> combo = plugin.combo().topLines();
        List<String> aim = plugin.aim().topLines();
        List<String> bridge = plugin.bridge().topLines();
        StringBuilder text = new StringBuilder("&c&lOTHER LEADERBOARDS\n&8-----------------\n");
        text.append("&eCombo\n");
        if (combo.isEmpty()) {
            text.append("&7No combo scores yet.\n");
        } else {
            text.append(String.join("\n", combo.subList(0, Math.min(5, combo.size())))).append("\n");
        }
        text.append("&eAim\n");
        if (aim.isEmpty()) {
            text.append("&7No aim scores yet.\n");
        } else {
            text.append(String.join("\n", aim.subList(0, Math.min(5, aim.size())))).append("\n");
        }
        text.append("&eBridge\n");
        if (bridge.isEmpty()) {
            text.append("&7No bridge times yet.");
        } else {
            text.append(String.join("\n", bridge.subList(0, Math.min(5, bridge.size()))));
        }
        return text.toString();
    }
}
