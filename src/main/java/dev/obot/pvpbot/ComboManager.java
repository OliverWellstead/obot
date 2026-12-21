package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Combo training: a moving training dummy appears in front of the player.
 * The player keeps their own gear and hits it. The manager counts hits, clicks
 * per second (CPS), critical hits, the current combo and the best combo.
 */
public final class ComboManager implements Listener {

    private final ObotPlugin plugin;
    private final Map<UUID, ComboSession> sessions = new HashMap<>();
    private final File recordsFile;
    private final YamlConfiguration records;

    private static final class ComboSession {
        final Player player;
        final Location anchor;
        final Vector right;
        final int durationTicks;
        final Location origin;
        Zombie dummy;
        UUID dummyId;
        int ticks;
        int hits;
        int crits;
        int combo;
        int bestCombo;
        int bestCps;
        int lastHitTick;
        final Deque<Integer> hitTicks = new ArrayDeque<>();
        double phase;

        ComboSession(Player player, Location anchor, Vector right, int durationTicks,
                Location origin) {
            this.player = player;
            this.anchor = anchor;
            this.right = right;
            this.durationTicks = durationTicks;
            this.origin = origin;
        }
    }

    ComboManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.recordsFile = new File(plugin.getDataFolder(), "combo-records.yml");
        this.records = YamlConfiguration.loadConfiguration(recordsFile);
    }

    public boolean hasSession(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    public boolean start(Player player, int seconds) {
        UUID id = player.getUniqueId();
        if (sessions.containsKey(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cCombo training is already running. Use &f/obot stop&c."));
            return false;
        }
        if (plugin.bots().duelByPlayer(id) != null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou already fight the bot. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.bridge().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cBridge practice is running. Use &f/obot stop&c first."));
            return false;
        }
        if (plugin.aim().hasSession(id)) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cAim training is running. Use &f/obot stop&c first."));
            return false;
        }
        if (player.isDead()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou are dead. Respawn first."));
            return false;
        }
        List<String> pool = plugin.arenas().pool("combo");
        if (pool.isEmpty()) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThere is no combo arena. Add one with &f/obot arena create combo_arena&c."));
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
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe combo arena did not load: " + e.getMessage()));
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
        for (double distance : new double[]{2.6, 2.2, 3.0, 3.4}) {
            Location probe = base.clone().add(facing.clone().multiply(distance));
            probe.setY(base.getY());
            probe.getChunk().load();
            if (probe.getBlock().isEmpty() && probe.clone().add(0, 1, 0).getBlock().isEmpty()
                    && probe.clone().subtract(0, 1, 0).getBlock().getType().isSolid()) {
                anchor = probe;
                probe.getChunk().load();
                break;
            }
        }
        if (anchor == null) {
            anchor = base.clone().add(facing.clone().multiply(2.4));
            anchor.setY(base.getY());
        }
        ComboSession session = new ComboSession(player, anchor, right,
                Math.max(5, seconds) * 20, origin);
        Zombie dummy = anchor.getWorld().spawn(anchor, Zombie.class, zombie -> {
            zombie.setAI(false);
            zombie.setSilent(true);
            zombie.setPersistent(false);
            zombie.setRemoveWhenFarAway(false);
            zombie.setCanPickupItems(false);
            zombie.setShouldBurnInDay(false);
            zombie.setFireTicks(0);
            zombie.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,
                    Integer.MAX_VALUE, 0, false, false, false));
            zombie.setBaby(false);
            zombie.setGravity(false);
            zombie.customName(Msg.of("&e&lTRAINING DUMMY"));
            zombie.setCustomNameVisible(true);
            zombie.setGlowing(true);
            AttributeInstance health = zombie.getAttribute(Attribute.MAX_HEALTH);
            if (health != null) {
                health.setBaseValue(1024.0);
                zombie.setHealth(1024.0);
            }
        });
        if (dummy == null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe training dummy could not spawn here."));
            return false;
        }
        session.dummy = dummy;
        session.dummyId = dummy.getUniqueId();
        sessions.put(id, session);
        player.sendMessage(Msg.of("&8[&cObot&8] &7Combo training for &f" + seconds
                + "&7s. Hit the moving dummy with your own weapon."));
        player.sendMessage(Msg.of("&8[&cObot&8] &7Jump and hit while falling for a critical hit. "
                + "&f/obot stop &7ends it early."));
        return true;
    }

    public void tickAll() {
        if (sessions.isEmpty()) {
            return;
        }
        for (ComboSession session : new ArrayList<>(sessions.values())) {
            tickSession(session);
        }
    }

    private void tickSession(ComboSession session) {
        Player player = session.player;
        if (!player.isOnline() || player.isDead()) {
            end(session, false);
            return;
        }
        session.ticks++;
        session.phase += 0.09;
        Zombie dummy = session.dummy;
        if (dummy != null && dummy.isValid()) {
            if (dummy.getFireTicks() > 0) {
                dummy.setFireTicks(0);
            }
            double side = Math.sin(session.phase) * 1.15;
            double up = Math.max(0.0, Math.sin(session.phase * 2.0)) * 0.05;
            Location loc = session.anchor.clone().add(session.right.clone().multiply(side));
            loc.add(0, up, 0);
            dummy.teleport(loc);
        }
        while (!session.hitTicks.isEmpty() && session.hitTicks.peekFirst() <= session.ticks - 20) {
            session.hitTicks.pollFirst();
        }
        if (session.ticks % 10 == 0) {
            int secondsLeft = Math.max(0, (session.durationTicks - session.ticks + 19) / 20);
            int critPct = session.hits == 0 ? 0
                    : (int) Math.round(100.0 * session.crits / session.hits);
            player.sendActionBar(Msg.of("&eCombo training &8| &7Hits: &f" + session.hits
                    + " &8| &7CPS: &f" + session.hitTicks.size()
                    + " &8| &7Crits: &f" + critPct + "% &8| &7Combo: &f" + session.combo
                    + " &8| &7Time: &f" + secondsLeft + "s"));
            if (session.ticks >= session.durationTicks) {
                end(session, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDummyHit(EntityDamageByEntityEvent event) {
        ComboSession session = null;
        for (ComboSession candidate : sessions.values()) {
            if (candidate.dummyId != null
                    && event.getEntity().getUniqueId().equals(candidate.dummyId)) {
                session = candidate;
                break;
            }
        }
        if (session == null) {
            return;
        }
        // The dummy never takes damage and never dies.
        event.setCancelled(true);
        if (event.getDamager() instanceof Projectile) {
            return;
        }
        if (!(event.getDamager() instanceof Player attacker) || !attacker.equals(session.player)) {
            return;
        }
        session.hits++;
        if (session.lastHitTick > 0 && session.ticks - session.lastHitTick <= 25) {
            session.combo++;
        } else {
            session.combo = 1;
        }
        session.bestCombo = Math.max(session.bestCombo, session.combo);
        session.lastHitTick = session.ticks;
        session.hitTicks.addLast(session.ticks);
        session.bestCps = Math.max(session.bestCps, session.hitTicks.size());
        boolean crit = !attacker.isOnGround() && attacker.getVelocity().getY() < 0.0;
        if (crit) {
            session.crits++;
        }
        Location soundAt = event.getEntity().getLocation().add(0, 1.0, 0);
        session.player.getWorld().playSound(soundAt,
                crit ? Sound.ENTITY_PLAYER_ATTACK_CRIT : Sound.ENTITY_PLAYER_ATTACK_STRONG,
                0.9f, 0.9f + (float) Math.random() * 0.2f);
        session.player.getWorld().spawnParticle(crit ? Particle.CRIT : Particle.ENCHANTED_HIT,
                soundAt, crit ? 10 : 5, 0.22, 0.25, 0.22, 0.05);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ComboSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null) {
            end(session, false);
        }
    }

    public boolean stop(Player player) {
        ComboSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return false;
        }
        end(session, false);
        return true;
    }

    public void stopAll() {
        for (ComboSession session : new ArrayList<>(sessions.values())) {
            end(session, false);
        }
    }

    private void end(ComboSession session, boolean timeUp) {
        if (sessions.get(session.player.getUniqueId()) != session) {
            return;
        }
        sessions.remove(session.player.getUniqueId());
        if (session.dummy != null && session.dummy.isValid()) {
            session.dummy.remove();
        }
        session.dummy = null;
        if (!session.player.isOnline()) {
            return;
        }
        if (session.origin != null && session.origin.getWorld() != null) {
            session.player.teleport(session.origin);
            session.player.setFallDistance(0.0f);
        }
        int critPct = session.hits == 0 ? 0
                : (int) Math.round(100.0 * session.crits / session.hits);
        boolean newBest = session.hits >= 5
                && submitRecord(session.player, session.bestCombo, session.bestCps);
        session.player.sendMessage(Msg.of("&8[&cObot&8] &7Combo training "
                + (timeUp ? "done" : "stopped") + ": &f" + session.hits
                + " &7hits, &f" + critPct + "% &7crits, best combo &f"
                + session.bestCombo + "&7, best CPS &f" + session.bestCps + "&7."
                + (newBest ? " &6New personal best!" : "")));
    }

    private boolean submitRecord(Player player, int bestCombo, int bestCps) {
        String path = "players." + player.getUniqueId() + ".";
        int oldCombo = records.getInt(path + "best-combo", 0);
        int oldCps = records.getInt(path + "best-cps", 0);
        if (bestCombo <= oldCombo && bestCps <= oldCps) {
            return false;
        }
        if (bestCombo > oldCombo) {
            records.set(path + "best-combo", bestCombo);
        }
        if (bestCps > oldCps) {
            records.set(path + "best-cps", bestCps);
        }
        records.set(path + "name", player.getName());
        try {
            if (!plugin.getDataFolder().isDirectory()) {
                plugin.getDataFolder().mkdirs();
            }
            records.save(recordsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save combo-records.yml: " + e.getMessage());
        }
        return true;
    }

    public int bestCombo(UUID playerId) {
        return records.getInt("players." + playerId + ".best-combo", 0);
    }

    public int bestCps(UUID playerId) {
        return records.getInt("players." + playerId + ".best-cps", 0);
    }

    /** Best combo training scores, highest combo first. */
    public List<String> topLines() {
        List<String> lines = new ArrayList<>();
        ConfigurationSection players = records.getConfigurationSection("players");
        if (players == null) {
            return lines;
        }
        List<String> keys = new ArrayList<>(players.getKeys(false));
        keys.sort((a, b) -> Integer.compare(
                players.getInt(b + ".best-combo", 0),
                players.getInt(a + ".best-combo", 0)));
        int place = 1;
        for (String key : keys) {
            if (place > 10) {
                break;
            }
            lines.add("&7" + place + ". &f" + players.getString(key + ".name", "unknown")
                    + " &7- combo &f" + players.getInt(key + ".best-combo", 0)
                    + " &7, CPS &f" + players.getInt(key + ".best-cps", 0));
            place++;
        }
        return lines;
    }
}
