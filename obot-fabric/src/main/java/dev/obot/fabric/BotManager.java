package dev.obot.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Keeps track of the running duels and ticks them. */
public final class BotManager {

    private final Map<UUID, Duel> byPlayer = new HashMap<>();
    private final Map<UUID, Duel> byBot = new HashMap<>();
    private final Map<UUID, AutoDuel> autoDuels = new HashMap<>();

    /** Auto-duel state: same kit and arena, difficulty moves with the player's streak. */
    private static final class AutoDuel {
        final String kitId;
        final String arenaId;
        String difficultyId;
        int winStreak;
        int lossStreak;
        int nextRoundTicks = -1;

        AutoDuel(String kitId, String difficultyId, String arenaId) {
            this.kitId = kitId;
            this.difficultyId = difficultyId;
            this.arenaId = arenaId;
        }
    }

    /** A manual duel start; it turns auto-duel off. */
    public boolean start(ObotState state, ServerPlayer player, Kit kit, Difficulty difficulty, Arena arena) {
        if (clearAuto(player.getUUID())) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Auto-duel stopped."));
        }
        return startDuel(state, player, kit, difficulty, arena, false);
    }

    private boolean startDuel(ObotState state, ServerPlayer player, Kit kit, Difficulty difficulty, Arena arena,
            boolean summoned) {
        Duel running = byPlayer.get(player.getUUID());
        if (running != null) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c."));
            return false;
        }
        String arenaId = summoned ? "summon" : (arena == null ? "arena" : arena.name);
        Duel duel = new Duel(state, this, player, kit, difficulty, arenaId, arena, summoned);
        if (!duel.start()) {
            return false;
        }
        byPlayer.put(player.getUUID(), duel);
        if (duel.botId() != null) {
            byBot.put(duel.botId(), duel);
        }
        return true;
    }

    /** Summons a bot in front of the player. The player keeps their own gear. */
    public boolean startSummon(ObotState state, ServerPlayer player, Kit kit, Difficulty difficulty) {
        if (clearAuto(player.getUUID())) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Auto-duel stopped."));
        }
        return startDuel(state, player, kit, difficulty, null, true);
    }

    /** Starts an auto-duel: every round starts by itself and the difficulty moves with wins and losses. */
    public boolean startAuto(ObotState state, ServerPlayer player, Kit kit, Difficulty difficulty, Arena arena) {
        if (byPlayer.containsKey(player.getUUID())) {
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c."));
            return false;
        }
        clearAuto(player.getUUID());
        if (!startDuel(state, player, kit, difficulty, arena, false)) {
            return false;
        }
        String arenaId = arena == null ? "" : arena.name;
        autoDuels.put(player.getUUID(), new AutoDuel(kit.id(), difficulty.id(), arenaId));
        player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Auto-duel on: &f" + kit.displayName()
                + (arena == null ? "" : " &7in &f" + arena.name) + "&7. Starts at &f" + difficulty.displayName()
                + "&7. Win or lose 2 in a row to change difficulty. Use &f/obot stop&7 to end."));
        return true;
    }

    public boolean isAuto(UUID playerId) {
        return autoDuels.containsKey(playerId);
    }

    public boolean clearAuto(UUID playerId) {
        return autoDuels.remove(playerId) != null;
    }

    /** Called when a duel ends: moves the difficulty and queues the next round. */
    public void onDuelEnd(ServerPlayer player, Duel.Outcome outcome) {
        AutoDuel auto = autoDuels.get(player.getUUID());
        if (auto == null) {
            return;
        }
        if (outcome == Duel.Outcome.ABORTED) {
            clearAuto(player.getUUID());
            return;
        }
        if (outcome == Duel.Outcome.PLAYER_WON) {
            auto.winStreak++;
            auto.lossStreak = 0;
        } else {
            auto.lossStreak++;
            auto.winStreak = 0;
        }
        ObotState state = ObotState.INSTANCE;
        if (auto.winStreak >= 2 || auto.lossStreak >= 2) {
            String before = auto.difficultyId;
            int step = auto.winStreak >= 2 ? 1 : -1;
            auto.difficultyId = stepDifficulty(state, auto.difficultyId, step);
            auto.winStreak = 0;
            auto.lossStreak = 0;
            if (!auto.difficultyId.equals(before)) {
                Difficulty difficulty = state.difficulty(auto.difficultyId);
                String name = difficulty == null ? auto.difficultyId : difficulty.displayName();
                if (step > 0) {
                    player.sendSystemMessage(Msg.of("&8[&cObot&8] &eAuto-duel: two wins in a row! Difficulty goes up to &f"
                            + name + "&e."));
                } else {
                    player.sendSystemMessage(Msg.of("&8[&cObot&8] &eAuto-duel: two losses in a row. Difficulty goes down to &f"
                            + name + "&e."));
                }
            }
        }
        auto.nextRoundTicks = 60;
        player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Auto-duel: the next round starts in 3 seconds."));
    }

    /** After a respawn, queue the next auto-duel round. */
    public void onPlayerRespawn(ServerPlayer player) {
        AutoDuel auto = autoDuels.get(player.getUUID());
        if (auto != null && auto.nextRoundTicks < 0) {
            auto.nextRoundTicks = 50;
        }
    }

    private String stepDifficulty(ObotState state, String id, int step) {
        List<String> order = state.difficultyIds();
        if (order.isEmpty()) {
            return id;
        }
        int index = order.indexOf(id);
        if (index < 0) {
            return order.get(0);
        }
        int next = Math.max(0, Math.min(order.size() - 1, index + step));
        if (step > 0) {
            String top = state.unbeatableId();
            if (top != null && order.get(next).equalsIgnoreCase(top)) {
                // Unbeatable is always available in this client build, so only stop at the top.
            }
        }
        return order.get(next);
    }

    void unregister(Duel duel) {
        byPlayer.remove(duel.player().getUUID());
        if (duel.botId() != null) {
            byBot.remove(duel.botId());
        }
    }

    public void tickAll(MinecraftServer server) {
        if (!byPlayer.isEmpty()) {
            for (Duel duel : new ArrayList<>(byPlayer.values())) {
                duel.tick();
            }
        }
        if (autoDuels.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, AutoDuel> entry : new ArrayList<>(autoDuels.entrySet())) {
            UUID id = entry.getKey();
            AutoDuel auto = entry.getValue();
            if (auto.nextRoundTicks < 0) {
                continue;
            }
            if (--auto.nextRoundTicks > 0) {
                continue;
            }
            auto.nextRoundTicks = -1;
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                autoDuels.remove(id);
                continue;
            }
            if (!player.isAlive() || byPlayer.containsKey(id)) {
                continue;
            }
            startAutoRound(player, auto);
        }
    }

    private void startAutoRound(ServerPlayer player, AutoDuel auto) {
        ObotState state = ObotState.INSTANCE;
        Kit kit = auto.kitId.equals("mirror") ? Kit.mirrorOf(player) : state.kit(auto.kitId);
        Difficulty difficulty = state.difficulty(auto.difficultyId);
        Arena arena = auto.arenaId.isEmpty() ? null : state.arena(auto.arenaId);
        if (kit == null || difficulty == null || (!auto.arenaId.isEmpty() && arena == null)) {
            autoDuels.remove(player.getUUID());
            player.sendSystemMessage(Msg.of("&8[&cObot&8] &cAuto-duel stopped: the kit, arena or difficulty is not available."));
            return;
        }
        player.sendSystemMessage(Msg.of("&8[&cObot&8] &7Auto-duel next round: &f" + kit.displayName()
                + " &7vs &f" + difficulty.displayName() + "&7."));
        if (!startDuel(state, player, kit, difficulty, arena, false)) {
            autoDuels.remove(player.getUUID());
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

    public void stop(ServerPlayer player) {
        clearAuto(player.getUUID());
        Duel duel = byPlayer.get(player.getUUID());
        if (duel != null) {
            duel.finish(Duel.Outcome.ABORTED);
        }
    }

    public void stopAll() {
        autoDuels.clear();
        for (Duel duel : running()) {
            duel.finish(Duel.Outcome.ABORTED);
        }
        byPlayer.clear();
        byBot.clear();
    }
}
