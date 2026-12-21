package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Aim trainer: the player goes to an aim arena with a bow and arrows, and a
 * moving target floats in front of them. The manager counts shots, hits and
 * accuracy for the session.
 */
public final class AimManager implements Listener {

    private final ObotPlugin plugin;
    private final Map<UUID, AimSession> sessions = new HashMap<>();
    private final File recordsFile;
    private final YamlConfiguration records;

    private static final class AimSession {
        final Player player;
        final Location anchor;
        final Vector right;
        final int durationTicks;
        final Location origin;
        final ItemStack[] storage;
        final ItemStack[] armor;
        final ItemStack offhand;
        final GameMode gameMode;
        Zombie target;
        UUID targetId;
        int ticks;
        int shots;
        int hits;
        double phase;

        AimSession(Player player, Location anchor, Vector right, int durationTicks,
                Location origin) {
            this.player = player;
            this.anchor = anchor;
            this.right = right;
            this.durationTicks = durationTicks;
            this.origin = origin;
            PlayerInventory inv = player.getInventory();
            this.storage = copyAll(inv.getStorageContents());
            this.armor = copyAll(inv.getArmorContents());
            this.offhand = inv.getItemInOffHand() == null ? null : inv.getItemInOffHand().clone();
            this.gameMode = player.getGameMode();
        }
    }

    AimManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.recordsFile = new File(plugin.getDataFolder(), "aim-records.yml");
        this.records = YamlConfiguration.loadConfiguration(recordsFile);
    }

    /** Best aim training scores, highest accuracy first. */
    public List<String> topLines() {
        List<String> lines = new ArrayList<>();
        ConfigurationSection players = records.getConfigurationSection("players");
        if (players == null) {
            return lines;
        }
        List<String> keys = new ArrayList<>(players.getKeys(false));
        keys.sort((a, b) -> {
            int byAccuracy = Integer.compare(players.getInt(b + ".accuracy", 0),
                    players.getInt(a + ".accuracy", 0));
            if (byAccuracy != 0) {
                return byAccuracy;
            }
            return Integer.compare(players.getInt(b + ".hits", 0),
                    players.getInt(a + ".hits", 0));
        });
        int place = 1;
        for (String key : keys) {
            if (place > 10) {
                break;
            }
            if (players.getInt(key + ".shots", 0) <= 0) {
                continue;
            }
            lines.add("&7" + place + ". &f" + players.getString(key + ".name", "unknown")
                    + " &7- &a" + players.getInt(key + ".accuracy", 0)
                    + "% &7accuracy, &f" + players.getInt(key + ".hits", 0) + " &7hits");
            place++;
        }
        return lines;
    }

    private void submitRecord(Player player, int hits, int shots, int accuracy) {
        if (shots <= 0) {
            return;
        }
        String path = "players." + player.getUniqueId() + ".";
        int oldAccuracy = records.getInt(path + "accuracy", -1);
        int oldHits = records.getInt(path + "hits", -1);
        if (accuracy < oldAccuracy || (accuracy == oldAccuracy && hits <= oldHits)) {
            return;
        }
        records.set(path + "name", player.getName());
        records.set(path + "accuracy", accuracy);
        records.set(path + "hits", hits);
        records.set(path + "shots", shots);
        try {
            if (!plugin.getDataFolder().isDirectory()) {
                plugin.getDataFolder().mkdirs();
            }
            records.save(recordsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save aim-records.yml: " + e.getMessage());
        }
    }

    public boolean hasSession(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    public boolean start(Player player, int seconds) {
        UUID id = player.getUniqueId();
        if (sessions.containsKey(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cAim training is already running. Use &f/obot stop&c."));
            return false;
        }
        if (plugin.bots().duelByPlayer(id) != null || plugin.bots().isAuto(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.bridge().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cBridge practice is running. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.combo().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cCombo training is running. Use &f/obot stop&c first."));
            return false;
        }
        if (player.isDead()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are dead. Respawn first."));
            return false;
        }
        java.util.List<String> pool = plugin.arenas().pool("aim");
        if (pool.isEmpty()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThere is no aim arena. Add one with &f/obot arena create aim_arena&c."));
            return false;
        }
        String arenaId = pool.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(pool.size()));
        Location origin = player.getLocation().clone();
        try {
            if (!plugin.arenas().exists(arenaId)) {
                plugin.arenas().createArena(arenaId);
            }
            org.bukkit.World world = plugin.arenas().load(arenaId);
            Location spawn = plugin.arenas().spawn(arenaId, world).clone();
            player.teleport(spawn);
            player.setFallDistance(0.0f);
        } catch (Exception e) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe aim arena did not load: " + e.getMessage()));
            return false;
        }
        Vector facing = player.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 0.01) {
            facing = new Vector(0, 0, 1);
        }
        facing.normalize();
        Vector right = new Vector(-facing.getZ(), 0, facing.getX());
        Location base = player.getLocation().clone();
        Location anchor = null;
        for (double distance : new double[]{10.0, 8.0, 12.0, 6.0}) {
            Location probe = base.clone().add(facing.clone().multiply(distance));
            probe.setY(base.getY() + 1.0);
            probe.getChunk().load();
            if (probe.getBlock().isEmpty()) {
                anchor = probe;
                break;
            }
        }
        if (anchor == null) {
            anchor = base.clone().add(facing.clone().multiply(8.0));
            anchor.setY(base.getY() + 1.0);
        }
        AimSession session = new AimSession(player, anchor, right,
                Math.max(5, seconds) * 20, origin);
        preparePlayer(player);
        Zombie target = anchor.getWorld().spawn(anchor, Zombie.class, zombie -> {
            zombie.setAI(false);
            zombie.setSilent(true);
            zombie.setPersistent(false);
            zombie.setRemoveWhenFarAway(false);
            zombie.setCanPickupItems(false);
            zombie.setShouldBurnInDay(false);
            zombie.setFireTicks(0);
            zombie.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,
                    Integer.MAX_VALUE, 0, false, false, false));
            zombie.setGravity(false);
            zombie.customName(Msg.of("&e&lAIM TARGET"));
            zombie.setCustomNameVisible(true);
            zombie.setGlowing(true);
            AttributeInstance health = zombie.getAttribute(Attribute.MAX_HEALTH);
            if (health != null) {
                health.setBaseValue(1024.0);
                zombie.setHealth(1024.0);
            }
        });
        if (target == null) {
            restore(session);
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe aim target could not spawn here."));
            return false;
        }
        session.target = target;
        session.targetId = target.getUniqueId();
        sessions.put(id, session);
        player.sendMessage(Msg.of("&8[&cObot&8] &7Aim training for &f" + seconds
                + "&7s. Shoot the moving target with your bow."));
        player.sendMessage(Msg.of("&8[&cObot&8] &f/obot stop &7ends it early."));
        return true;
    }

    public void tickAll() {
        if (sessions.isEmpty()) {
            return;
        }
        for (AimSession session : new ArrayList<>(sessions.values())) {
            tickSession(session);
        }
    }

    private void tickSession(AimSession session) {
        Player player = session.player;
        if (!player.isOnline() || player.isDead()) {
            end(session, false);
            return;
        }
        session.ticks++;
        session.phase += 0.08;
        Zombie target = session.target;
        if (target != null && target.isValid()) {
            if (target.getFireTicks() > 0) {
                target.setFireTicks(0);
            }
            double side = Math.sin(session.phase) * 2.2;
            double up = Math.sin(session.phase * 2.0) * 0.4;
            Location loc = session.anchor.clone().add(session.right.clone().multiply(side));
            loc.add(0, up, 0);
            target.teleport(loc);
        }
        if (session.ticks % 10 == 0) {
            int secondsLeft = Math.max(0, (session.durationTicks - session.ticks + 19) / 20);
            int accuracy = session.shots == 0 ? 0
                    : (int) Math.round(100.0 * session.hits / session.shots);
            player.sendActionBar(Msg.of("&eAim training &8| &7Hits: &f" + session.hits
                    + " &8| &7Shots: &f" + session.shots
                    + " &8| &7Accuracy: &f" + accuracy + "% &8| &7Time: &f"
                    + secondsLeft + "s"));
            if (session.ticks >= session.durationTicks) {
                end(session, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        AimSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            session.shots++;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTargetHit(EntityDamageByEntityEvent event) {
        AimSession session = null;
        for (AimSession candidate : sessions.values()) {
            if (candidate.targetId != null
                    && event.getEntity().getUniqueId().equals(candidate.targetId)) {
                session = candidate;
                break;
            }
        }
        if (session == null) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getDamager() instanceof Projectile projectile)) {
            return;
        }
        if (!(projectile.getShooter() instanceof Player shooter)
                || !shooter.equals(session.player)) {
            return;
        }
        session.hits++;
        Location at = event.getEntity().getLocation().add(0, 1.0, 0);
        session.player.getWorld().playSound(at, Sound.ENTITY_ARROW_HIT_PLAYER, 0.9f, 1.1f);
        session.player.getWorld().spawnParticle(Particle.CRIT, at, 8, 0.2, 0.2, 0.2, 0.05);
        if (projectile instanceof Arrow arrow) {
            arrow.remove();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        AimSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null) {
            end(session, false);
        }
    }

    /** Sneaking ends aim training early. */
    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && sessions.containsKey(event.getPlayer().getUniqueId())) {
            end(sessions.get(event.getPlayer().getUniqueId()), false);
        }
    }

    public boolean stop(Player player) {
        AimSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return false;
        }
        end(session, false);
        return true;
    }

    public void stopAll() {
        for (AimSession session : new ArrayList<>(sessions.values())) {
            end(session, false);
        }
    }

    private void end(AimSession session, boolean timeUp) {
        if (sessions.get(session.player.getUniqueId()) != session) {
            return;
        }
        sessions.remove(session.player.getUniqueId());
        if (session.target != null && session.target.isValid()) {
            session.target.remove();
        }
        session.target = null;
        int accuracy = session.shots == 0 ? 0
                : (int) Math.round(100.0 * session.hits / session.shots);
        submitRecord(session.player, session.hits, session.shots, accuracy);
        if (!session.player.isOnline()) {
            return;
        }
        restore(session);
        session.player.sendMessage(Msg.of("&8[&cObot&8] &7Aim training "
                + (timeUp ? "done" : "stopped") + ": &f" + session.hits
                + " &7hits from &f" + session.shots + " &7shots (&f"
                + accuracy + "% &7accuracy)."));
    }

    /** Clears the inventory and gives a bow and arrows for the session. */
    private void preparePlayer(Player player) {
        PlayerInventory inv = player.getInventory();
        inv.clear();
        player.setGameMode(GameMode.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta != null) {
            meta.setUnbreakable(true);
            bow.setItemMeta(meta);
        }
        inv.setItem(0, bow);
        inv.setItem(1, new ItemStack(Material.ARROW, 64));
    }

    /** Puts the inventory, game mode and position back. */
    private void restore(AimSession session) {
        Player player = session.player;
        if (player.isOnline()) {
            PlayerInventory inv = player.getInventory();
            inv.setStorageContents(copyAll(session.storage));
            inv.setArmorContents(copyAll(session.armor));
            inv.setItemInOffHand(session.offhand == null ? null : session.offhand.clone());
            if (session.gameMode != null) {
                player.setGameMode(session.gameMode);
            }
            if (session.origin != null && session.origin.getWorld() != null) {
                player.teleport(session.origin);
                player.setFallDistance(0.0f);
            }
        }
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }
}
