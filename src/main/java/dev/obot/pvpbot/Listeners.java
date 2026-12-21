package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/** Damage rules, deaths and disconnects for the running duels. */
public final class Listeners implements Listener {

    private final ObotPlugin plugin;
    /** Game mode a player had before the spawn area put them in adventure mode. */
    private final Map<UUID, GameMode> gameModesBeforeSpawn = new HashMap<>();
    /** Players may break lobby crops and logs for this long without adventure mode coming back. */
    private final Map<UUID, Long> harvestGraceUntil = new HashMap<>();
    private static final long HARVEST_GRACE_MILLIS = 20_000L;

    Listeners(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotDamage(EntityDamageEvent event) {
        Duel duel = plugin.bots().duelByBot(event.getEntity().getUniqueId());
        if (duel == null) {
            return;
        }
        LivingEntity bot = (LivingEntity) event.getEntity();
        double remaining = bot.getHealth() - event.getFinalDamage();
        if (remaining <= 0.0 && duel.useTotem()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotDamageByEntity(EntityDamageByEntityEvent event) {
        Duel duel = plugin.bots().duelByBot(event.getEntity().getUniqueId());
        if (duel == null) {
            return;
        }
        // Explosions from crystals, anchors and carts may hurt the bot,
        // including the bot's own blasts, the same as they hurt a player.
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            return;
        }
        // A bow, crossbow or trident hit arrives as a projectile, not as the player.
        Entity damager = event.getDamager();
        Player attacker = null;
        boolean projectile = false;
        if (damager instanceof Player p) {
            attacker = p;
        } else if (damager instanceof Projectile shot && shot.getShooter() instanceof Player p) {
            attacker = p;
            projectile = true;
        }
        if (attacker == null || !attacker.equals(duel.player())) {
            // Only the player of this duel may hit the bot.
            event.setCancelled(true);
            return;
        }
        // A raised shield blocks the whole hit from the front. An axe also
        // disables the shield for 5 seconds. An unbeatable bot never blocks an
        // axe hit: the hit lands, and the shield is disabled.
        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        boolean axe = !projectile && weapon != null && isAxe(weapon.getType());
        if (duel.botBlocksHit(damager)) {
            if (axe && duel.godlike()) {
                duel.onBlockedHit(true);
            } else {
                event.setCancelled(true);
                duel.onBlockedHit(axe);
                return;
            }
        }
        if (!projectile && weapon != null) {
            // Smite adds damage to undead mobs but not to players. Remove it so
            // a sword hits the bot like it hits a player.
            int smite = weapon.getEnchantmentLevel(Enchantment.SMITE);
            if (smite > 0) {
                double extra = smite * 2.5;
                if (!attacker.isOnGround() && attacker.getVelocity().getY() < 0.0) {
                    extra *= 1.5;
                }
                event.setDamage(Math.max(0.0, event.getDamage() - extra));
            }
        }
        duel.onPlayerHit(attacker, projectile);
        if (projectile) {
            Vector velocity = damager.getVelocity();
            int punch = weapon == null ? 0 : weapon.getEnchantmentLevel(Enchantment.PUNCH);
            duel.knockbackFromProjectile(velocity.getX(), velocity.getZ(), 0.15,
                    attacker.isSprinting(), punch);
        } else {
            duel.knockbackFrom(attacker);
        }
    }

    /** The bot must not hit with vanilla melee damage; the duel calculates every hit itself. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotAttack(EntityDamageByEntityEvent event) {
        Duel duel = plugin.bots().duelByBot(event.getDamager().getUniqueId());
        if (duel == null || duel.isApplyingHit()) {
            return;
        }
        // Explosions from the bot's crystals, respawn anchors and TNT carts use
        // the bot as their source. They must hurt the player, so let them pass.
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            return;
        }
        event.setCancelled(true);
    }

    private static boolean isAxe(Material material) {
        return switch (material) {
            case WOODEN_AXE, STONE_AXE, IRON_AXE, GOLDEN_AXE, DIAMOND_AXE, NETHERITE_AXE -> true;
            default -> false;
        };
    }

    @EventHandler
    public void onBotDeath(EntityDeathEvent event) {
        Duel duel = plugin.bots().duelByBot(event.getEntity().getUniqueId());
        if (duel == null) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        duel.finish(Duel.Outcome.PLAYER_WON);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Duel duel = plugin.bots().duelByPlayer(player.getUniqueId());
        if (duel != null) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            duel.finish(Duel.Outcome.BOT_WON);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        var location = plugin.bots().takeReturnLocation(event.getPlayer().getUniqueId());
        if (location != null && location.getWorld() != null) {
            event.setRespawnLocation(location);
        }
        plugin.bots().onPlayerRespawn(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (plugin.command() != null) {
            plugin.command().restoreEdit(event.getPlayer());
        }
        plugin.bots().clearAuto(event.getPlayer().getUniqueId());
        Duel duel = plugin.bots().duelByPlayer(event.getPlayer().getUniqueId());
        if (duel != null) {
            duel.finish(Duel.Outcome.ABORTED);
        }
    }

    private void allowHarvest(Player player, Block block) {
        if (player.getGameMode() != GameMode.ADVENTURE) {
            return;
        }
        if (!ReplantManager.isLobby(block.getWorld()) || !ReplantManager.isHarvestable(block)) {
            return;
        }
        harvestGraceUntil.put(player.getUniqueId(), System.currentTimeMillis() + HARVEST_GRACE_MILLIS);
        player.setGameMode(GameMode.SURVIVAL);
    }

    @EventHandler(ignoreCancelled = false)
    public void onHarvestClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.LEFT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        allowHarvest(event.getPlayer(), event.getClickedBlock());
    }

    @EventHandler(ignoreCancelled = false)
    public void onHarvestDamage(BlockDamageEvent event) {
        allowHarvest(event.getPlayer(), event.getBlock());
    }

    /** Keeps every player inside the spawn area of the main world in adventure mode. */
    public void tickSpawnArea() {
        if (!plugin.settings().spawnAdventure()) {
            return;
        }
        var worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            return;
        }
        World spawnWorld = worlds.get(0);
        Location center = spawnWorld.getSpawnLocation();
        double radius = plugin.settings().spawnRadius();
        double radiusSquared = radius * radius;
        for (Player player : spawnWorld.getPlayers()) {
            UUID id = player.getUniqueId();
            double dx = player.getLocation().getX() - center.getX();
            double dz = player.getLocation().getZ() - center.getZ();
            boolean inside = dx * dx + dz * dz <= radiusSquared;
            if (inside) {
                Long grace = harvestGraceUntil.get(id);
                boolean harvesting = grace != null && System.currentTimeMillis() < grace;
                if (harvesting || busy(player) || isAdmin(player)) {
                    continue;
                }
                harvestGraceUntil.remove(id);
                if (player.getGameMode() != GameMode.ADVENTURE) {
                    gameModesBeforeSpawn.put(id, player.getGameMode());
                    player.setGameMode(GameMode.ADVENTURE);
                }
            } else {
                GameMode previous = gameModesBeforeSpawn.remove(id);
                if (previous != null && player.getGameMode() == GameMode.ADVENTURE) {
                    player.setGameMode(previous == GameMode.ADVENTURE ? GameMode.SURVIVAL : previous);
                }
            }
        }
        // Forget players from other worlds and players who left.
        gameModesBeforeSpawn.keySet().removeIf(id -> {
            Player online = Bukkit.getPlayer(id);
            return online == null || !online.getWorld().equals(spawnWorld);
        });
        harvestGraceUntil.keySet().removeIf(id -> {
            Player online = Bukkit.getPlayer(id);
            return online == null || !online.getWorld().equals(spawnWorld);
        });
    }

    /** Operators and admins keep the game mode they choose in the lobby. */
    private boolean isAdmin(Player player) {
        return player.isOp() || player.hasPermission("obot.admin");
    }

    /** Puts an [ADMIN] tag in the tab list for operators and admins. */
    public void updateTabList() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playerListName(isAdmin(player)
                    ? Msg.of("&c[ADMIN] &f" + player.getName())
                    : Msg.of("&f" + player.getName()));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        player.playerListName(isAdmin(player)
                ? Msg.of("&c[ADMIN] &f" + player.getName())
                : Msg.of("&f" + player.getName()));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                LobbyCommand.giveBook(player);
            }
        });
    }

    /** A duel, bridge run, combo run or kit edit keeps its own game mode. */
    private boolean busy(Player player) {
        UUID id = player.getUniqueId();
        return plugin.bots().duelByPlayer(id) != null
                || plugin.playerDuels().inDuel(id)
                || plugin.bridge().hasSession(id)
                || plugin.combo().hasSession(id)
                || (plugin.pit() != null && plugin.pit().inPit(id))
                || (plugin.command() != null && plugin.command().isEditing(id));
    }

    /** Writes every player chat message to plugins/Obot/chat.log so it can be read. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        String line = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                + " <" + event.getPlayer().getName() + "> " + message;
        plugin.getLogger().info("Chat " + line);
        File file = new File(plugin.getDataFolder(), "chat.log");
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            Files.writeString(file.toPath(), line + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write chat.log: " + e.getMessage());
        }
    }
}
