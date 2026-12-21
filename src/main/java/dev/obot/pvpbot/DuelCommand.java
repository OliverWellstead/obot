package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

/** /duel <player> <kit> [arena], /duel accept|deny|stop. */
public final class DuelCommand implements CommandExecutor, TabCompleter {

    private final ObotPlugin plugin;

    DuelCommand(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &7Usage: &f/duel <player> <kit> [arena]"));
            sender.sendMessage(Msg.of("&7Answer: &f/duel accept <player> &7| &f/duel deny <player>"));
            sender.sendMessage(Msg.of("&7Stop: &f/duel stop"));
            return true;
        }
        String first = args[0].toLowerCase(Locale.ROOT);
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &cOnly a player can use /duel."));
            return true;
        }
        if (first.equals("accept")) {
            return plugin.playerDuels().accept(player, args.length >= 2 ? args[1] : null);
        }
        if (first.equals("deny") || first.equals("decline")) {
            return plugin.playerDuels().deny(player, args.length >= 2 ? args[1] : null);
        }
        if (first.equals("stop") || first.equals("leave")) {
            if (!plugin.playerDuels().stop(player.getUniqueId())) {
                player.sendMessage(Msg.of("&8[&cDuel&8] &7You are not in a player duel."));
            }
            return true;
        }
        if (args.length < 2) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &7Usage: &f/duel <player> <kit> [arena]"));
            return true;
        }
        return plugin.playerDuels().request(player, args[0], args[1],
                args.length >= 3 ? args[2] : null);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String sub : List.of("accept", "deny", "stop")) {
                if (sub.startsWith(prefix)) {
                    out.add(sub);
                }
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(p.getName());
                }
            }
            return out;
        }
        if (args.length == 2 && !args[0].equalsIgnoreCase("accept")
                && !args[0].equalsIgnoreCase("deny")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (String kit : plugin.settings().kitIds()) {
                if (kit.startsWith(prefix)) {
                    out.add(kit);
                }
            }
            return out;
        }
        if (args.length == 3 && !args[0].equalsIgnoreCase("accept")
                && !args[0].equalsIgnoreCase("deny")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            for (String arena : plugin.arenas().list()) {
                if (arena.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(arena);
                }
            }
        }
        return out;
    }
}
