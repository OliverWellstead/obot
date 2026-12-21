package dev.obot.pvpbot;

import java.util.List;

import org.bukkit.World;

/**
 * Pairs this Obot build with one server. The lock is the UUID of the main
 * world, so a copy of the jar on another server turns itself off.
 */
final class ServerLock {

    private final ObotPlugin plugin;

    ServerLock(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** Returns true when Obot is allowed to run on this server. */
    boolean allow() {
        List<World> worlds = plugin.getServer().getWorlds();
        if (worlds.isEmpty()) {
            plugin.getLogger().warning("No world is loaded, so the Obot server lock was skipped.");
            return true;
        }
        String current = worlds.get(0).getUID().toString();
        String expected = plugin.getConfig().getString("server.id", "");
        if (expected == null || expected.isBlank()) {
            plugin.getConfig().set("server.id", current);
            plugin.saveConfig();
            plugin.getLogger().info("Paired Obot with this server: " + current);
            return true;
        }
        if (!expected.equalsIgnoreCase(current)) {
            plugin.getLogger().severe("Obot is made for another server (expected "
                    + expected + ", found " + current + "). Obot turns off.");
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return false;
        }
        return true;
    }
}
