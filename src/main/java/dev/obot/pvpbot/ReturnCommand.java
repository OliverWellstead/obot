package dev.obot.pvpbot;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /return: leaves pit or duel combat and goes to the pit entrance at -45 89 10. */
public final class ReturnCommand implements CommandExecutor {

    private static final double RETURN_X = -45.5;
    private static final double RETURN_Y = 89.0;
    private static final double RETURN_Z = 10.5;

    private final ObotPlugin plugin;

    ReturnCommand(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can use /return."));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use /return."));
            return true;
        }
        leaveCombat(player);
        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (world == null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe lobby world is not loaded."));
            return true;
        }
        Location target = new Location(world, RETURN_X, RETURN_Y, RETURN_Z,
                player.getLocation().getYaw(), player.getLocation().getPitch());
        player.teleport(target);
        player.setFallDistance(0.0f);
        player.sendMessage(Msg.of("&8[&cObot&8] &7You left combat and returned to the pit entrance."));
        return true;
    }

    /** Ends pit mode, duels and training so the player is out of combat. */
    private void leaveCombat(Player player) {
        if (plugin.command() != null) {
            plugin.command().restoreEdit(player);
        }
        plugin.bots().clearAuto(player.getUniqueId());
        if (plugin.bots().duelByPlayer(player.getUniqueId()) != null) {
            plugin.bots().stop(player.getUniqueId());
        }
        plugin.playerDuels().stop(player.getUniqueId());
        if (plugin.pit() != null && plugin.pit().inPit(player.getUniqueId())) {
            plugin.pit().leavePit(player);
        }
        plugin.bridge().stop(player);
        plugin.combo().stop(player);
        plugin.aim().stop(player);
    }
}
