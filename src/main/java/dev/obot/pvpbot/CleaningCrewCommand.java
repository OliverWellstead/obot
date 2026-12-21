package dev.obot.pvpbot;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/** /cleaning-crew: sends 30 unbeatable bots into the pit to kill players. */
public final class CleaningCrewCommand implements CommandExecutor {

    private final ObotPlugin plugin;

    CleaningCrewCommand(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("obot.admin")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use /cleaning-crew."));
            return true;
        }
        int spawned = plugin.pitBots().startCleaningCrew();
        sender.sendMessage(Msg.of("&8[&cObot&8] &7Cleaning Crew spawned: &c" + spawned + " &7bots."));
        return true;
    }
}
