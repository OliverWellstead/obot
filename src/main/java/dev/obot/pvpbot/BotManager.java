package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/** Keeps track of the running duels and ticks them. */
public final class BotManager {

    private final ObotPlugin plugin;
    private final Map<UUID, Duel> byPlayer = new HashMap<>();
    private final Map<UUID, Duel> byBot = new HashMap<>();
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final Map<UUID, LastDuel> lastDuels = new HashMap<>();
    private final Map<UUID, AutoDuel> autoDuels = new HashMap<>();

    /** The last duel a player started, so /obot rematch can repeat it. */
    public record LastDuel(String kitId, String difficultyId, String arenaId) {
    }

    /** Auto-duel state: same kit and arena, difficulty moves with the player's streak. */
    private static final class AutoDuel {
        final String kitId;
        final String arenaId;
        String difficultyId;
        int winStreak;
        int lossStreak;
        BukkitTask nextTask;

        AutoDuel(String kitId, String difficultyId, String arenaId) {
            this.kitId = kitId;
            this.difficultyId = difficultyId;
            this.arenaId = arenaId;
        }
    }

    BotManager(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** A manual duel start; it turns auto-duel off. */
    public boolean start(Player player, Kit kit, Difficulty difficulty, String arenaId) {
        if (clearAuto(player.getUniqueId())) {
            player.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel stopped."));
        }
        return startDuel(player, kit, difficulty, arenaId);
    }

    private boolean startDuel(Player player, Kit kit, Difficulty difficulty, String arenaId) {
        if (isLocked(player, difficulty)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThat difficulty is locked. Beat the second hardest bot twice in a row to unlock it."));
            return false;
        }
        if (plugin.playerDuels().inDuel(player.getUniqueId())) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are in a player duel. Use &f/duel stop&c first."));
            return false;
        }
        Duel running = byPlayer.get(player.getUniqueId());
        if (running != null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c."));
            return false;
        }
        if (!player.hasPermission("obot.use")) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return false;
        }
        if (inOtherTraining(player)) {
            return false;
        }
        Duel duel = new Duel(plugin, player, kit, difficulty, arenaId);
        if (!duel.start()) {
            return false;
        }
        byPlayer.put(player.getUniqueId(), duel);
        if (duel.botId() != null) {
            byBot.put(duel.botId(), duel);
        }
        lastDuels.put(player.getUniqueId(),
                new LastDuel(kit.id(), difficulty.id(), arenaId));
        return true;
    }

    /** Summons a bot in the player's own world. The player keeps their own gear. */
    public boolean startSummon(Player player, Kit kit, Difficulty difficulty) {
        if (isLocked(player, difficulty)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThat difficulty is locked. Beat the second hardest bot twice in a row to unlock it."));
            return false;
        }
        if (clearAuto(player.getUniqueId())) {
            player.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel stopped."));
        }
        Duel running = byPlayer.get(player.getUniqueId());
        if (running != null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c."));
            return false;
        }
        if (!player.hasPermission("obot.use")) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return false;
        }
        if (inOtherTraining(player)) {
            return false;
        }
        Duel duel = new Duel(plugin, player, kit, difficulty, "summon", true);
        if (!duel.start()) {
            return false;
        }
        byPlayer.put(player.getUniqueId(), duel);
        if (duel.botId() != null) {
            byBot.put(duel.botId(), duel);
        }
        lastDuels.put(player.getUniqueId(),
                new LastDuel(kit.id(), difficulty.id(), "summon"));
        return true;
    }

    /** Starts an auto-duel: every round starts by itself and the difficulty moves with wins and losses. */
    public boolean startAuto(Player player, Kit kit, Difficulty difficulty, String arenaId) {
        if (isLocked(player, difficulty)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThat difficulty is locked. Beat the second hardest bot twice in a row to unlock it."));
            return false;
        }
        if (byPlayer.containsKey(player.getUniqueId())) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c."));
            return false;
        }
        if (!player.hasPermission("obot.use")) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to fight the bot."));
            return false;
        }
        if (inOtherTraining(player)) {
            return false;
        }
        clearAuto(player.getUniqueId());
        if (!startDuel(player, kit, difficulty, arenaId)) {
            return false;
        }
        autoDuels.put(player.getUniqueId(),
                new AutoDuel(kit.id(), difficulty.id(), arenaId));
        player.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel on: &f" + kit.displayName()
                + " &7in &f" + arenaId + "&7. Starts at &f" + difficulty.displayName()
                + "&7. Win or lose 2 in a row to change difficulty. Use &f/obot stop&7 to end."));
        return true;
    }

    public boolean isAuto(UUID playerId) {
        return autoDuels.containsKey(playerId);
    }

    /** A player can only do one training mode at a time. */
    private boolean inOtherTraining(Player player) {
        UUID id = player.getUniqueId();
        if (plugin.bridge().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cBridge practice is running. Use &f/obot stop&c first."));
            return true;
        }
        if (plugin.combo().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cCombo training is running. Use &f/obot stop&c first."));
            return true;
        }
        if (plugin.aim().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cAim training is running. Use &f/obot stop&c first."));
            return true;
        }
        return false;
    }

    /** Cancels a scheduled auto-duel round, if there is one. */
    public boolean clearAuto(UUID playerId) {
        AutoDuel auto = autoDuels.remove(playerId);
        if (auto == null) {
            return false;
        }
        if (auto.nextTask != null) {
            auto.nextTask.cancel();
            auto.nextTask = null;
        }
        return true;
    }

    /** Called when a duel ends: moves the difficulty and queues the next round. */
    public void onDuelEnd(UUID playerId, Duel.Outcome outcome) {
        AutoDuel auto = autoDuels.get(playerId);
        if (auto == null) {
            return;
        }
        if (outcome == Duel.Outcome.ABORTED) {
            clearAuto(playerId);
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            clearAuto(playerId);
            return;
        }
        if (outcome == Duel.Outcome.PLAYER_WON) {
            auto.winStreak++;
            auto.lossStreak = 0;
        } else {
            auto.lossStreak++;
            auto.winStreak = 0;
        }
        if (auto.winStreak >= 2 || auto.lossStreak >= 2) {
            String before = auto.difficultyId;
            int step = auto.winStreak >= 2 ? 1 : -1;
            auto.difficultyId = stepDifficulty(playerId, auto.difficultyId, step);
            auto.winStreak = 0;
            auto.lossStreak = 0;
            if (!auto.difficultyId.equals(before)) {
                Difficulty difficulty = plugin.settings().difficulties().get(auto.difficultyId);
                String name = difficulty == null ? auto.difficultyId : difficulty.displayName();
                if (step > 0) {
                    player.sendMessage(Msg.of("&8[&cObot&8] &eAuto-duel: two wins in a row! Difficulty goes up to &f"
                            + name + "&e."));
                } else {
                    player.sendMessage(Msg.of("&8[&cObot&8] &eAuto-duel: two losses in a row. Difficulty goes down to &f"
                            + name + "&e."));
                }
            }
        }
        if (outcome == Duel.Outcome.BOT_WON || player.isDead()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel: the next round starts when you respawn."));
            return;
        }
        scheduleNext(player, auto, 60L);
    }

    /** After a respawn, queue the next auto-duel round. */
    public void onPlayerRespawn(Player player) {
        AutoDuel auto = autoDuels.get(player.getUniqueId());
        if (auto != null) {
            scheduleNext(player, auto, 50L);
        }
    }

    private void scheduleNext(Player player, AutoDuel auto, long delayTicks) {
        if (auto.nextTask != null) {
            auto.nextTask.cancel();
        }
        auto.nextTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            auto.nextTask = null;
            if (autoDuels.get(player.getUniqueId()) != auto) {
                return;
            }
            if (!player.isOnline() || player.isDead() || byPlayer.containsKey(player.getUniqueId())) {
                if (!player.isOnline()) {
                    clearAuto(player.getUniqueId());
                }
                return;
            }
            startAutoRound(player, auto);
        }, Math.max(1L, delayTicks));
    }

    private void startAutoRound(Player player, AutoDuel auto) {
        Kit kit = auto.kitId.equals("mirror")
                ? Kit.mirrorOf(player)
                : plugin.settings().kits().get(auto.kitId);
        Difficulty difficulty = plugin.settings().difficulties().get(auto.difficultyId);
        String arena = null;
        for (String candidate : plugin.arenas().list()) {
            if (candidate.equalsIgnoreCase(auto.arenaId)) {
                arena = candidate;
                break;
            }
        }
        if (kit == null || difficulty == null || arena == null || isLocked(player, difficulty)) {
            clearAuto(player.getUniqueId());
            player.sendMessage(Msg.of("&8[&cObot&8] &cAuto-duel stopped: the kit, arena or difficulty is not available."));
            return;
        }
        player.sendMessage(Msg.of("&8[&cObot&8] &7Auto-duel next round: &f" + kit.displayName()
                + " &7vs &f" + difficulty.displayName() + "&7."));
        if (!startDuel(player, kit, difficulty, arena)) {
            clearAuto(player.getUniqueId());
        }
    }

    /** True when the difficulty is the unbeatable bot and the player has not unlocked it. */
    private boolean isLocked(Player player, Difficulty difficulty) {
        String top = plugin.settings().unbeatableId();
        if (top == null || difficulty == null || !top.equalsIgnoreCase(difficulty.id())) {
            return false;
        }
        if (player.hasPermission("obot.admin") || plugin.unlocks().isUnlocked(player.getUniqueId())) {
            return false;
        }
        return true;
    }

    private String stepDifficulty(UUID playerId, String id, int step) {
        List<String> order = plugin.settings().difficultyIds();
        if (order.isEmpty()) {
            return id;
        }
        int index = order.indexOf(id);
        if (index < 0) {
            return order.get(0);
        }
        int next = Math.max(0, Math.min(order.size() - 1, index + step));
        if (step > 0) {
            String top = plugin.settings().unbeatableId();
            Player player = Bukkit.getPlayer(playerId);
            boolean unlocked = plugin.unlocks().isUnlocked(playerId)
                    || (player != null && player.hasPermission("obot.admin"));
            if (top != null && order.get(next).equalsIgnoreCase(top) && !unlocked) {
                next = Math.max(0, next - 1);
            }
        }
        return order.get(next);
    }

    void unregister(Duel duel) {
        byPlayer.remove(duel.player().getUniqueId());
        if (duel.botId() != null) {
            byBot.remove(duel.botId());
        }
    }

    public void tickAll() {
        if (byPlayer.isEmpty()) {
            return;
        }
        for (Duel duel : new ArrayList<>(byPlayer.values())) {
            duel.tick();
        }
    }

    public Duel duelByPlayer(UUID playerId) {
        return byPlayer.get(playerId);
    }

    public Duel duelByBot(UUID botId) {
        return byBot.get(botId);
    }

    public List<Duel> running() {
        return new ArrayList<>(byPlayer.values());
    }

    public void stop(UUID playerId) {
        plugin.playerDuels().stop(playerId);
        clearAuto(playerId);
        Duel duel = byPlayer.get(playerId);
        if (duel != null) {
            duel.finish(Duel.Outcome.ABORTED);
        }
    }

    public void stopAll() {
        for (UUID playerId : new ArrayList<>(autoDuels.keySet())) {
            clearAuto(playerId);
        }
        for (Duel duel : running()) {
            duel.finish(Duel.Outcome.ABORTED);
        }
        byPlayer.clear();
        byBot.clear();
    }

    public LastDuel lastDuel(UUID playerId) {
        return lastDuels.get(playerId);
    }

    public void setReturnLocation(UUID playerId, Location location) {
        returnLocations.put(playerId, location);
    }

    public Location takeReturnLocation(UUID playerId) {
        return returnLocations.remove(playerId);
    }
}
