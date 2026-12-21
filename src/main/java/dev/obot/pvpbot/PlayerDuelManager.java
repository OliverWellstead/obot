package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Player vs player duels that start when the other player accepts the request. */
public final class PlayerDuelManager implements Listener {

    /** A request stays open for one minute. */
    private static final long REQUEST_MS = 60_000L;

    private final ObotPlugin plugin;
    private final Map<UUID, PlayerDuel> active = new HashMap<>();
    /** Requests waiting for an answer, keyed by the player who must answer. */
    private final Map<UUID, List<Request>> requests = new HashMap<>();
    private final File recordsFile;
    private final YamlConfiguration records;

    private record Request(UUID requester, String kitId, String arenaId, long expiresAt) {
    }

    private static final class PlayerDuel {
        final Player playerA;
        final Player playerB;
        final String worldName;
        final Map<UUID, Saved> saved = new HashMap<>();
        boolean finished;

        PlayerDuel(Player playerA, Player playerB, String worldName) {
            this.playerA = playerA;
            this.playerB = playerB;
            this.worldName = worldName;
        }
    }

    private static final class Saved {
        final Location location;
        final ItemStack[] storage;
        final ItemStack[] armor;
        final ItemStack offhand;
        final GameMode gameMode;
        final Kit kit;
        final boolean gearChanged;

        Saved(Location location, ItemStack[] storage, ItemStack[] armor, ItemStack offhand,
                GameMode gameMode, Kit kit, boolean gearChanged) {
            this.location = location;
            this.storage = storage;
            this.armor = armor;
            this.offhand = offhand;
            this.gameMode = gameMode;
            this.kit = kit;
            this.gearChanged = gearChanged;
        }
    }

    public PlayerDuelManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.recordsFile = new File(plugin.getDataFolder(), "duel-records.yml");
        this.records = YamlConfiguration.loadConfiguration(recordsFile);
    }

    /** Best players by player-vs-player duel wins. */
    public List<String> topLines() {
        List<String> lines = new ArrayList<>();
        ConfigurationSection players = records.getConfigurationSection("players");
        if (players == null) {
            return lines;
        }
        List<String> keys = new ArrayList<>(players.getKeys(false));
        keys.sort((a, b) -> {
            int byWins = Integer.compare(players.getInt(b + ".wins", 0),
                    players.getInt(a + ".wins", 0));
            if (byWins != 0) {
                return byWins;
            }
            return Integer.compare(players.getInt(a + ".losses", 0),
                    players.getInt(b + ".losses", 0));
        });
        int place = 1;
        for (String key : keys) {
            if (place > 10) {
                break;
            }
            int wins = players.getInt(key + ".wins", 0);
            if (wins <= 0) {
                break;
            }
            lines.add("&7" + place + ". &f" + players.getString(key + ".name", "unknown")
                    + " &7- &a" + wins + " &7wins");
            place++;
        }
        return lines;
    }

    private void recordResult(Player winner, Player loser) {
        if (winner == null || loser == null) {
            return;
        }
        String winnerPath = "players." + winner.getUniqueId() + ".";
        records.set(winnerPath + "name", winner.getName());
        records.set(winnerPath + "wins", records.getInt(winnerPath + "wins", 0) + 1);
        String loserPath = "players." + loser.getUniqueId() + ".";
        records.set(loserPath + "name", loser.getName());
        records.set(loserPath + "losses", records.getInt(loserPath + "losses", 0) + 1);
        try {
            if (!plugin.getDataFolder().isDirectory()) {
                plugin.getDataFolder().mkdirs();
            }
            records.save(recordsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save duel-records.yml: " + e.getMessage());
        }
    }

    public boolean inDuel(UUID playerId) {
        return active.containsKey(playerId);
    }

    /** /duel <player> <kit> [arena]: asks another player for a duel. */
    public boolean request(Player sender, String targetName, String kitId, String arenaName) {
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &cYou are not allowed to duel."));
            return true;
        }
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &cNo player named &f" + targetName + "&c is online."));
            return true;
        }
        if (target.equals(sender)) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &cYou cannot duel yourself."));
            return true;
        }
        if (!canDuel(sender) || !canDuel(target)) {
            return true;
        }
        String mine = kitId.toLowerCase(Locale.ROOT);
        if (!validKit(sender, mine)) {
            return true;
        }
        String arena = null;
        if (arenaName != null && !arenaName.isBlank()) {
            for (String candidate : plugin.arenas().list()) {
                if (candidate.equalsIgnoreCase(arenaName)) {
                    arena = candidate;
                    break;
                }
            }
            if (arena == null) {
                sender.sendMessage(Msg.of("&8[&cDuel&8] &cNo arena &f" + arenaName + "&c. Arenas: &f"
                        + String.join(", ", plugin.arenas().list())));
                return true;
            }
        }
        long now = System.currentTimeMillis();
        List<Request> list = requests.computeIfAbsent(target.getUniqueId(), id -> new ArrayList<>());
        list.removeIf(r -> r.expiresAt < now || r.requester.equals(sender.getUniqueId()));
        list.add(new Request(sender.getUniqueId(), mine, arena, now + REQUEST_MS));
        String arenaText = arena == null ? "" : " &7in &f" + arena;
        sender.sendMessage(Msg.of("&8[&cDuel&8] &7Duel request sent to &f" + target.getName()
                + "&7. Kit: &f" + mine + arenaText + "&7."));
        target.sendMessage(Msg.of("&8[&cDuel&8] &e" + sender.getName() + " &7wants to duel you!"));
        target.sendMessage(Msg.of("&7Kit: &f" + mine + arenaText + "&7."));
        target.sendMessage(Component.empty()
                .append(Msg.of("&a[Accept]")
                        .clickEvent(ClickEvent.runCommand("/duel accept " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Msg.of("&7Click to accept the duel."))))
                .append(Msg.of("  "))
                .append(Msg.of("&c[Deny]")
                        .clickEvent(ClickEvent.runCommand("/duel deny " + sender.getName()))
                        .hoverEvent(HoverEvent.showText(Msg.of("&7Click to deny the duel.")))));
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.4f);
        return true;
    }

    private boolean canDuel(Player player) {
        UUID id = player.getUniqueId();
        if (active.containsKey(id)) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &cYou are already in a player duel."));
            return false;
        }
        if (plugin.bots().duelByPlayer(id) != null || plugin.bots().isAuto(id)) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &c" + player.getName()
                    + " is fighting the bot. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.bridge().hasSession(id) || plugin.combo().hasSession(id)
                || plugin.aim().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &c" + player.getName()
                    + " is in training. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.command() != null && plugin.command().isEditing(id)) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &c" + player.getName()
                    + " is editing a kit right now."));
            return false;
        }
        return true;
    }

    private boolean validKit(Player sender, String kitId) {
        if (plugin.settings().kits().containsKey(kitId)) {
            return true;
        }
        sender.sendMessage(Msg.of("&8[&cDuel&8] &cUnknown kit &f" + kitId + "&c. Kits: &f"
                + String.join(", ", plugin.settings().kitIds())));
        return false;
    }

    /** /duel accept [player]: accepts the newest request from that player. */
    public boolean accept(Player target, String requesterName) {
        Request request = takeRequest(target, requesterName);
        if (request == null) {
            target.sendMessage(Msg.of("&8[&cDuel&8] &cYou have no duel request from that player."));
            return true;
        }
        Player sender = Bukkit.getPlayer(request.requester);
        if (sender == null) {
            target.sendMessage(Msg.of("&8[&cDuel&8] &cThat player left the server."));
            return true;
        }
        if (!canDuel(sender) || !canDuel(target)) {
            return true;
        }
        return start(sender, target, request.kitId, request.arenaId);
    }

    /** /duel deny [player]: says no to a duel request. */
    public boolean deny(Player target, String requesterName) {
        Request request = takeRequest(target, requesterName);
        if (request == null) {
            target.sendMessage(Msg.of("&8[&cDuel&8] &cYou have no duel request from that player."));
            return true;
        }
        target.sendMessage(Msg.of("&8[&cDuel&8] &7You said no to the duel request."));
        Player sender = Bukkit.getPlayer(request.requester);
        if (sender != null) {
            sender.sendMessage(Msg.of("&8[&cDuel&8] &c" + target.getName()
                    + " said no to your duel request."));
        }
        return true;
    }

    private Request takeRequest(Player target, String requesterName) {
        List<Request> list = requests.get(target.getUniqueId());
        if (list == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        list.removeIf(r -> r.expiresAt < now);
        Request found = null;
        if (requesterName == null || requesterName.isBlank()) {
            if (!list.isEmpty()) {
                found = list.remove(list.size() - 1);
            }
        } else {
            Player requester = Bukkit.getPlayerExact(requesterName);
            UUID requesterId = requester == null ? null : requester.getUniqueId();
            for (int i = list.size() - 1; i >= 0; i--) {
                if (list.get(i).requester.equals(requesterId)) {
                    found = list.remove(i);
                    break;
                }
            }
        }
        if (list.isEmpty()) {
            requests.remove(target.getUniqueId());
        }
        return found;
    }

    private boolean start(Player playerA, Player playerB, String kitId, String wantedArena) {
        String arenaId = wantedArena;
        if (arenaId == null || arenaId.isBlank()) {
            List<String> arenas = plugin.arenas().pool("duel");
            if (arenas.isEmpty()) {
                playerA.sendMessage(Msg.of("&8[&cDuel&8] &cThere is no arena to duel in."));
                playerB.sendMessage(Msg.of("&8[&cDuel&8] &cThere is no arena to duel in."));
                return true;
            }
            arenaId = arenas.get(java.util.concurrent.ThreadLocalRandom.current()
                    .nextInt(arenas.size()));
        }
        Kit kitA = plugin.settings().kits().get(kitId);
        Kit kitB = kitA;
        if (kitA == null || kitB == null) {
            playerA.sendMessage(Msg.of("&8[&cDuel&8] &cA kit was removed before the duel started."));
            playerB.sendMessage(Msg.of("&8[&cDuel&8] &cA kit was removed before the duel started."));
            return true;
        }
        World world;
        try {
            world = plugin.arenas().loadForDuel(arenaId);
        } catch (Exception e) {
            playerA.sendMessage(Msg.of("&8[&cDuel&8] &cArena '&f" + arenaId + "&c' did not load: "
                    + e.getMessage()));
            playerB.sendMessage(Msg.of("&8[&cDuel&8] &cArena '&f" + arenaId + "&c' did not load: "
                    + e.getMessage()));
            return true;
        }
        PlayerDuel duel = new PlayerDuel(playerA, playerB, world.getName());
        Location spawn = plugin.arenas().spawn(arenaId, world).clone();
        spawn.setX(spawn.getBlockX() + 0.5);
        spawn.setZ(spawn.getBlockZ() + 0.5);
        Location second = plugin.arenas().botSpawn(arenaId, world);
        if (second == null) {
            var facing = spawn.getDirection().setY(0);
            if (facing.lengthSquared() < 0.01) {
                facing = new org.bukkit.util.Vector(0, 0, 1);
            }
            facing.normalize();
            double x = spawn.getX() + facing.getX() * 12.0;
            double z = spawn.getZ() + facing.getZ() * 12.0;
            second = new Location(world, x, world.getHighestBlockYAt((int) Math.floor(x),
                    (int) Math.floor(z)) + 1.0, z);
        } else {
            second = second.clone();
        }
        second.setX(Math.floor(second.getX()) + 0.5);
        second.setZ(Math.floor(second.getZ()) + 0.5);
        world.getChunkAt(spawn).load();
        world.getChunkAt(second).load();

        face(spawn, second);
        face(second, spawn);
        duel.saved.put(playerA.getUniqueId(), prepare(playerA, kitA, spawn, duel));
        duel.saved.put(playerB.getUniqueId(), prepare(playerB, kitB, second, duel));
        active.put(playerA.getUniqueId(), duel);
        active.put(playerB.getUniqueId(), duel);

        playerA.sendMessage(Msg.of("&8[&cDuel&8] &aDuel started: &f" + playerA.getName()
                + " &7vs &f" + playerB.getName() + " &7in &f" + arenaId + "&7."));
        playerB.sendMessage(Msg.of("&8[&cDuel&8] &aDuel started: &f" + playerA.getName()
                + " &7vs &f" + playerB.getName() + " &7in &f" + arenaId + "&7."));
        playerA.playSound(playerA.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.2f);
        playerB.playSound(playerB.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.2f);
        return true;
    }

    private static void face(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        from.setYaw((float) (Math.toDegrees(Math.atan2(-dx, dz))));
        from.setPitch(0.0f);
    }

    private Saved prepare(Player player, Kit kit, Location where, PlayerDuel duel) {
        PlayerInventory inv = player.getInventory();
        Location back = player.getLocation().clone();
        boolean gearChanged = !kit.id().equals("mirror") && plugin.settings().playerKit();
        Saved saved = new Saved(back,
                copyAll(inv.getStorageContents()), copyAll(inv.getArmorContents()),
                inv.getItemInOffHand() == null ? null : inv.getItemInOffHand().clone(),
                player.getGameMode(), kit, gearChanged);
        if (gearChanged) {
            inv.clear();
            kit.applyTo(player);
            if (!kit.hasItems()) {
            if (kit.blocks() && kit.blockCount() > 0) {
                inv.addItem(new ItemStack(kit.blockMaterial(), kit.blockCount()));
            }
            if (kit.windCharges() > 0) {
                inv.addItem(new ItemStack(Material.WIND_CHARGE, kit.windCharges()));
            }
            if (kit.obsidian() > 0) {
                inv.addItem(new ItemStack(Material.OBSIDIAN, kit.obsidian()));
            }
            if (kit.glowstone() > 0) {
                inv.addItem(new ItemStack(Material.GLOWSTONE, kit.glowstone()));
            }
            if (kit.anchors() > 0) {
                inv.addItem(new ItemStack(Material.RESPAWN_ANCHOR, kit.anchors()));
            }
            if (kit.pickaxe() != null) {
                inv.addItem(kit.pickaxe());
            }
            if (kit.goldenApples() > 0) {
                inv.addItem(new ItemStack(Material.GOLDEN_APPLE, kit.goldenApples()));
            }
            if (kit.healPotions() > 0) {
                ItemStack potion = new ItemStack(Material.POTION, kit.healPotions());
                if (potion.getItemMeta() instanceof PotionMeta meta) {
                    meta.setBasePotionType(PotionType.STRONG_HEALING);
                    potion.setItemMeta(meta);
                }
                inv.addItem(potion);
            }
            if (kit.crystals()) {
                inv.addItem(new ItemStack(Material.END_CRYSTAL, 16));
            }
            if (kit.tntCarts() > 0) {
                inv.addItem(new ItemStack(Material.TNT_MINECART, kit.tntCarts()));
                inv.addItem(new ItemStack(Material.RAIL, Math.max(kit.rails(), kit.tntCarts())));
            }
            if (kit.ranged()) {
                inv.addItem(new ItemStack(Material.ARROW, 64));
            }
            if (kit.totems() > 0) {
                inv.addItem(new ItemStack(Material.TOTEM_OF_UNDYING, kit.totems()));
            }
            }
            player.sendMessage(Msg.of("&8[&cDuel&8] &7You wear the &f" + kit.displayName()
                    + " &7kit. Your own items come back after the duel."));
        }
        player.setFireTicks(0);
        player.setGameMode(GameMode.SURVIVAL);
        player.teleport(where);
        player.setFallDistance(0.0f);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        return saved;
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player dead = event.getEntity();
        PlayerDuel duel = active.get(dead.getUniqueId());
        if (duel == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        Player winner = dead.getUniqueId().equals(duel.playerA.getUniqueId())
                ? duel.playerB : duel.playerA;
        Bukkit.getScheduler().runTask(plugin, () -> finish(duel, winner, dead, false));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player quitter = event.getPlayer();
        PlayerDuel duel = active.remove(quitter.getUniqueId());
        if (duel != null) {
            active.remove(other(duel, quitter).getUniqueId());
            restore(duel, quitter, true);
            Player online = other(duel, quitter);
            restore(duel, online, false);
            if (duel.worldName != null) {
                plugin.arenas().releaseDuel(duel.worldName);
            }
            online.sendMessage(Msg.of("&8[&cDuel&8] &7The duel ended because &f" + quitter.getName()
                    + " &7left."));
        }
        requests.remove(quitter.getUniqueId());
    }

    private static Player other(PlayerDuel duel, Player player) {
        return duel.playerA.getUniqueId().equals(player.getUniqueId()) ? duel.playerB : duel.playerA;
    }

    /** Ends the player duel because a player died or stopped it. */
    public boolean stop(UUID playerId) {
        PlayerDuel duel = active.get(playerId);
        if (duel == null) {
            return false;
        }
        Bukkit.getScheduler().runTask(plugin, () -> finish(duel, null, null, true));
        return true;
    }

    private void finish(PlayerDuel duel, Player winner, Player loser, boolean aborted) {
        if (duel.finished) {
            return;
        }
        duel.finished = true;
        active.remove(duel.playerA.getUniqueId());
        active.remove(duel.playerB.getUniqueId());
        restore(duel, duel.playerA, false);
        restore(duel, duel.playerB, false);
        if (duel.worldName != null) {
            plugin.arenas().releaseDuel(duel.worldName);
        }
        if (aborted) {
            for (Player p : List.of(duel.playerA, duel.playerB)) {
                if (p.isOnline()) {
                    p.sendMessage(Msg.of("&8[&cDuel&8] &7The duel ended."));
                }
            }
            return;
        }
        recordResult(winner, loser);
        if (winner != null && loser != null) {
            plugin.economy().recordPvpKill(winner, loser);
        }
        if (winner != null && winner.isOnline()) {
            winner.sendMessage(Msg.of("&8[&cDuel&8] &aYou won the duel against &f"
                    + (loser == null ? "your opponent" : loser.getName()) + "&a!"));
            winner.playSound(winner.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        }
        if (loser != null && loser.isOnline()) {
            loser.sendMessage(Msg.of("&8[&cDuel&8] &cYou lost the duel. &7Use &f/duel "
                    + (winner == null ? "" : winner.getName() + " <kit> ")
                    + "&7for a rematch."));
        }
    }

    /** Puts items, game mode and position back for one player. */
    private void restore(PlayerDuel duel, Player player, boolean quitting) {
        Saved saved = duel.saved.get(player.getUniqueId());
        if (saved == null) {
            return;
        }
        if (player.isOnline()) {
            PlayerInventory inv = player.getInventory();
            if (saved.gearChanged) {
                inv.setStorageContents(saved.storage);
                inv.setArmorContents(saved.armor);
                inv.setItemInOffHand(saved.offhand);
            }
            for (String name : saved.kit.effects().keySet()) {
                var type = Kit.potionType(name);
                if (type != null) {
                    player.removePotionEffect(type);
                }
            }
            player.setFireTicks(0);
            if (player.isDead()) {
                // The player respawns at their old spot; the inventory is already back.
                plugin.bots().setReturnLocation(player.getUniqueId(), saved.location);
            } else {
                if (saved.gameMode != null) {
                    player.setGameMode(saved.gameMode);
                }
                player.teleport(saved.location);
                player.setFallDistance(0.0f);
                player.setHealth(player.getMaxHealth());
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
            }
        }
        duel.saved.remove(player.getUniqueId());
    }
}
