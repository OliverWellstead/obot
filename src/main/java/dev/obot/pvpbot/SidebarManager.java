package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;

/** Right-side sidebar with the player's reputation and stats. */
public final class SidebarManager implements Listener {

    private static final class Board {
        Scoreboard scoreboard;
        Objective objective;
        final Map<Integer, String> lines = new HashMap<>();
    }

    private final ObotPlugin plugin;
    private final Map<UUID, Board> boards = new HashMap<>();

    SidebarManager(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** Rebuilds the sidebar for every online player. Called once per second. */
    public void updateAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            // A bot duel shows its own scoreboard; take over again when it ends.
            if (plugin.bots().duelByPlayer(player.getUniqueId()) != null) {
                continue;
            }
            update(player);
        }
    }

    private void update(Player player) {
        UUID id = player.getUniqueId();
        Board board = boards.get(id);
        if (board == null) {
            ScoreboardManager manager = Bukkit.getScoreboardManager();
            if (manager == null) {
                return;
            }
            board = new Board();
            board.scoreboard = manager.getNewScoreboard();
            board.objective = board.scoreboard.registerNewObjective("obot_sidebar",
                    Criteria.DUMMY, Msg.of("&8[&cObot&8] &7Stats"));
            board.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            boards.put(id, board);
        }
        if (player.getScoreboard() != board.scoreboard) {
            player.setScoreboard(board.scoreboard);
        }
        long reputation = plugin.economy().reputation(id);
        int streak = plugin.economy().killStreak(id);
        long bounty = plugin.economy().bounty(id);
        int pitKills = plugin.pit().pitKills(id);
        Learner.Profile profile = plugin.learner().get(id);
        List<String> lines = new ArrayList<>();
        lines.add("&7Reputation: &e" + reputation);
        lines.add("&7Kill streak: &f" + streak + " &8(x"
                + String.format("%.1f", EconomyManager.streakMultiplier(streak)) + ")");
        if (bounty > 0) {
            lines.add("&7Bounty: &6+" + bounty + " rep");
        }
        lines.add("&1");
        lines.add("&c&lPIT");
        lines.add("&7Pit kills: &f" + pitKills);
        lines.add("&2");
        lines.add("&c&lDUELS");
        lines.add("&7Bot wins: &a" + profile.wins);
        lines.add("&7Bot losses: &c" + profile.losses);
        lines.add("&7Points: &f" + profile.points);
        lines.add("&3");
        lines.add("&7Spend rep with &e/shop");
        for (int i = 0; i < lines.size(); i++) {
            String entry = ChatColor.translateAlternateColorCodes('&', lines.get(i))
                    + "\u00A7" + Integer.toHexString(i % 16);
            String old = board.lines.put(i, entry);
            if (old != null && !old.equals(entry)) {
                board.scoreboard.resetScores(old);
            }
            board.objective.getScore(entry).setScore(lines.size() - i);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }
}
