package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Pit mode: a player who walks through the pit zone in the main lobby gets
 * an iron sword and a red dye. Right-click the dye to leave the pit, get the
 * old items back and go back to spawn. Fall damage is off for the first
 * 3 seconds after entering the pit.
 */
public final class PitManager implements Listener {

    /** The pit zone in the main world, from -50 88 5 to -40 88 -5. */
    private static final double MIN_X = -50.0;
    private static final double MAX_X = -40.0;
    private static final double MIN_Z = -5.0;
    private static final double MAX_Z = 5.0;
    private static final double MIN_Y = 59.5;
    /** Entry starts two blocks below the rim, so players must drop into the pit. */
    private static final double MAX_Y = 87.5;
    private static final long FALL_IMMUNITY_MILLIS = 3000L;
    /** How long a block placed by a pit player stays before it disappears. */
    private static final long BUILD_LIFETIME_TICKS = 600L;

    /** Safe area around the Pit Trader and the /return point. */
    private static final double SAFE_RADIUS = 16.0;
    private static final double TRADER_X = -52.5;
    private static final double TRADER_Y = 89.0;
    private static final double TRADER_Z = 0.5;
    private static final double RETURN_X = -45.5;
    private static final double RETURN_Y = 89.0;
    private static final double RETURN_Z = 10.5;

    private final ObotPlugin plugin;
    private final Map<UUID, PitSession> sessions = new HashMap<>();
    private final Map<UUID, List<ItemStack>> deathKeeps = new HashMap<>();
    private final Map<UUID, PitScore> scores = new HashMap<>();
    /** Blocks placed in the pit and the time they are removed. */
    private final Map<Block, TempBlock> tempBlocks = new HashMap<>();
    private long tempBlockToken;
    private final File scoreFile;

    private record TempBlock(Material material, long token) {
    }

    private static final class PitScore {
        String name = "";
        int kills;
    }

    private static final class PitSession {
        final Player player;
        final GameMode gameMode;
        final long fallImmuneUntil;
        boolean gaveSword;
        boolean gaveDye;

        PitSession(Player player) {
            this.player = player;
            this.gameMode = player.getGameMode();
            this.fallImmuneUntil = System.currentTimeMillis() + FALL_IMMUNITY_MILLIS;
        }
    }

    PitManager(ObotPlugin plugin) {
        this.plugin = plugin;
        this.scoreFile = new File(plugin.getDataFolder(), "pit.yml");
        loadScores();
    }

    private synchronized void loadScores() {
        if (!scoreFile.isFile()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(scoreFile);
        ConfigurationSection section = yaml.getConfigurationSection("scores");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                continue;
            }
            PitScore score = new PitScore();
            score.name = section.getString(key + ".name", "");
            score.kills = section.getInt(key + ".kills", 0);
            scores.put(id, score);
        }
    }

    private synchronized void saveScores() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, PitScore> entry : scores.entrySet()) {
            String path = "scores." + entry.getKey() + ".";
            yaml.set(path + "name", entry.getValue().name);
            yaml.set(path + "kills", entry.getValue().kills);
        }
        try {
            if (!plugin.getDataFolder().isDirectory() && !plugin.getDataFolder().mkdirs()) {
                return;
            }
            yaml.save(scoreFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save pit.yml: " + e.getMessage());
        }
    }

    /** Pit kills ordered from most to least, for the pit leaderboard hologram. */
    public List<String> topLines(int limit) {
        List<Map.Entry<UUID, PitScore>> list = new ArrayList<>(scores.entrySet());
        list.sort((a, b) -> Integer.compare(b.getValue().kills, a.getValue().kills));
        List<String> lines = new ArrayList<>();
        int place = 1;
        for (Map.Entry<UUID, PitScore> entry : list) {
            PitScore score = entry.getValue();
            if (score.kills <= 0 || place > limit) {
                break;
            }
            String name = score.name == null || score.name.isBlank() ? "unknown" : score.name;
            lines.add("&e#" + place + " &f" + name + " &7- &a" + score.kills
                    + (score.kills == 1 ? " &7kill" : " &7kills"));
            place++;
        }
        return lines;
    }

    public boolean inPit(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    /** Sends a message to every online player, used for kill feed and bounties. */
    public void broadcastPitMessage(String text) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(Msg.of(text));
        }
    }

    /** Short kill feed line like: NullAligned killed catboy (+12 rep). */
    public void broadcastKillFeed(String killer, String victim, long rep) {
        String extra = rep > 0 ? " &8(&a+" + rep + " rep&8)" : "";
        broadcastPitMessage("&8[&cPit&8] &f" + killer + " &7killed &f" + victim + extra);
    }

    /** Pit kills of a player, for the sidebar and stats. */
    public int pitKills(UUID playerId) {
        PitScore score = scores.get(playerId);
        return score == null ? 0 : score.kills;
    }

    /** Ends pit mode for a player and puts their own items back. */
    public void leavePit(Player player) {
        leave(player);
    }

    /** Online players who are in the pit right now. */
    public List<Player> pitPlayers() {
        List<Player> list = new ArrayList<>();
        for (PitSession session : sessions.values()) {
            Player player = session.player;
            if (player.isOnline() && !player.isDead()) {
                list.add(player);
            }
        }
        return list;
    }

    public static double pitCenterX() {
        return (MIN_X + MAX_X) / 2.0;
    }

    public static double pitCenterZ() {
        return (MIN_Z + MAX_Z) / 2.0;
    }

    /** True when the location is inside the pit zone of the main world. */
    public boolean inPitZone(Location loc) {
        World main = mainWorld();
        return main != null && loc != null && loc.getWorld() != null
                && loc.getWorld().equals(main) && insideZone(loc);
    }

    /** True when the location is near the Pit Trader or the /return point. */
    public boolean inSafeZone(Location loc) {
        World main = mainWorld();
        if (main == null || loc == null || loc.getWorld() == null
                || !loc.getWorld().equals(main)) {
            return false;
        }
        double radiusSq = SAFE_RADIUS * SAFE_RADIUS;
        return loc.distanceSquared(new Location(main, TRADER_X, TRADER_Y, TRADER_Z)) <= radiusSq
                || loc.distanceSquared(new Location(main, RETURN_X, RETURN_Y, RETURN_Z)) <= radiusSq;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (sessions.containsKey(player.getUniqueId())) {
            return;
        }
        World main = mainWorld();
        if (main == null || !player.getWorld().equals(main)) {
            return;
        }
        if (!insideZone(player.getLocation()) || player.isDead() || busy(player)) {
            return;
        }
        enter(player);
    }

    private static boolean insideZone(Location loc) {
        return loc.getX() >= MIN_X && loc.getX() <= MAX_X
                && loc.getZ() >= MIN_Z && loc.getZ() <= MAX_Z
                && loc.getY() >= MIN_Y && loc.getY() <= MAX_Y;
    }

    private void enter(Player player) {
        PitSession session = new PitSession(player);
        sessions.put(player.getUniqueId(), session);
        player.setGameMode(GameMode.SURVIVAL);
        player.setFallDistance(0.0f);
        // Keep every item the player carries, including earlier pit loot.
        PlayerInventory inv = player.getInventory();
        if (!inv.contains(Material.IRON_SWORD) && !containsInArmor(inv, Material.IRON_SWORD)) {
            giveOrDrop(player, new ItemStack(Material.IRON_SWORD));
            session.gaveSword = true;
        }
        giveOrDrop(player, leaveDye());
        session.gaveDye = true;
        player.sendMessage(Msg.of("&8[&cPit&8] &7You are in pit mode. "
                + "Right-click the red dye to leave."));
    }

    private static boolean containsInArmor(PlayerInventory inv, Material material) {
        for (ItemStack stack : inv.getArmorContents()) {
            if (stack != null && stack.getType() == material) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack leaveDye() {
        ItemStack dye = new ItemStack(Material.RED_DYE);
        ItemMeta meta = dye.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of("&cLeave Pit"));
            meta.lore(java.util.List.of(Msg.of("&7Right-click to return to spawn.")));
            dye.setItemMeta(meta);
        }
        return dye;
    }

    private static void giveOrDrop(Player player, ItemStack stack) {
        if (!player.getInventory().addItem(stack).isEmpty()) {
            player.getWorld().dropItemNaturally(player.getLocation(), stack);
        }
    }

    private static boolean isLeaveDye(ItemStack stack) {
        if (stack == null || stack.getType() != Material.RED_DYE) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.hasDisplayName() && Msg.of("&cLeave Pit").equals(meta.displayName());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_AIR
                && event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isLeaveDye(item)) {
            return;
        }
        if (!sessions.containsKey(event.getPlayer().getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        leave(event.getPlayer());
    }

    private void leave(Player player) {
        PitSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        removeSessionItems(player, session);
        restoreGameMode(session);
        Location spawn = spawnLocation();
        if (spawn != null) {
            player.teleport(spawn);
        }
        player.setFallDistance(0.0f);
        player.sendMessage(Msg.of("&8[&cPit&8] &7Pit mode ended. Back to spawn."));
    }

    /** Removes the free pit sword and the leave dye, and keeps all other items. */
    private static void removeSessionItems(Player player, PitSession session) {
        if (session.gaveDye) {
            removeOne(player, true);
        }
        if (session.gaveSword) {
            removeOne(player, false);
        }
    }

    private static void removeOne(Player player, boolean dye) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] storage = inv.getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            ItemStack stack = storage[i];
            boolean match = dye ? isLeaveDye(stack)
                    : (stack != null && stack.getType() == Material.IRON_SWORD);
            if (!match) {
                continue;
            }
            if (stack.getAmount() <= 1) {
                storage[i] = null;
            } else {
                stack.setAmount(stack.getAmount() - 1);
            }
            inv.setStorageContents(storage);
            return;
        }
        ItemStack off = inv.getItemInOffHand();
        boolean match = dye ? isLeaveDye(off)
                : (off != null && off.getType() == Material.IRON_SWORD);
        if (match) {
            if (off.getAmount() <= 1) {
                inv.setItemInOffHand(null);
            } else {
                off.setAmount(off.getAmount() - 1);
            }
        }
    }

    /** Copies every inventory item, without the leave dye. */
    private static List<ItemStack> allItems(Player player) {
        List<ItemStack> kept = new ArrayList<>();
        PlayerInventory inv = player.getInventory();
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack stack : inv.getStorageContents()) {
            all.add(stack);
        }
        for (ItemStack stack : inv.getArmorContents()) {
            all.add(stack);
        }
        all.add(inv.getItemInOffHand());
        for (ItemStack stack : all) {
            if (stack == null || stack.getType().isAir() || isLeaveDye(stack)) {
                continue;
            }
            kept.add(stack.clone());
        }
        return kept;
    }

    /** Puts items back into the inventory, or drops them at the player's feet. */
    private static void returnItems(Player player, List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (ItemStack stack : items) {
            if (!player.getInventory().addItem(stack).isEmpty()) {
                player.getWorld().dropItemNaturally(player.getLocation(), stack);
            }
        }
    }

    /**
     * Players can only hurt each other in the pit. Player duels in the arena
     * worlds still work.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = null;
        Entity damager = event.getDamager();
        if (damager instanceof Player p) {
            attacker = p;
        } else if (damager instanceof Projectile shot && shot.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        if (plugin.playerDuels().inDuel(victim.getUniqueId())
                && plugin.playerDuels().inDuel(attacker.getUniqueId())) {
            return;
        }
        if (sessions.containsKey(attacker.getUniqueId())
                && sessions.containsKey(victim.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        PitSession session = sessions.get(player.getUniqueId());
        if (session == null || System.currentTimeMillis() >= session.fallImmuneUntil) {
            return;
        }
        event.setCancelled(true);
        player.setFallDistance(0.0f);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!sessions.containsKey(event.getPlayer().getUniqueId())) {
            return;
        }
        // Players may break the temporary blocks they placed.
        if (tempBlocks.remove(event.getBlock()) != null) {
            return;
        }
        if (!ReplantManager.isHarvestable(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    /** Pit players can build, but every block they place vanishes after 30 seconds. */
    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!sessions.containsKey(event.getPlayer().getUniqueId())) {
            return;
        }
        Block block = event.getBlock();
        if (!inPitZone(block.getLocation())) {
            event.setCancelled(true);
            return;
        }
        long token = ++tempBlockToken;
        tempBlocks.put(block, new TempBlock(block.getType(), token));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            TempBlock temp = tempBlocks.get(block);
            if (temp == null || temp.token() != token) {
                return;
            }
            tempBlocks.remove(block);
            if (block.getType() == temp.material()) {
                block.setType(Material.AIR, false);
            }
        }, BUILD_LIFETIME_TICKS);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (!sessions.containsKey(victim.getUniqueId())) {
            return;
        }
        deathKeeps.put(victim.getUniqueId(), allItems(victim));
        event.getDrops().clear();
        event.setDroppedExp(0);
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())
                && sessions.containsKey(killer.getUniqueId())) {
            PitScore score = scores.computeIfAbsent(killer.getUniqueId(), key -> new PitScore());
            score.name = killer.getName();
            score.kills++;
            saveScores();
            giveKillReward(killer);
            long gained = plugin.economy().recordPvpKill(killer, victim);
            broadcastKillFeed(killer.getName(), victim.getName(), gained);
        } else {
            plugin.economy().recordDeath(victim);
        }
    }

    /**
     * One kill reward: a random armour piece or a golden apple. Armour is
     * equipped right away. Drops start as chainmail, move to iron with a full
     * chainmail set, then to diamond with a full iron set.
     */
    void giveKillReward(Player killer) {
        healKill(killer);
        int pick = java.util.concurrent.ThreadLocalRandom.current().nextInt(5);
        if (pick == 4) {
            ItemStack apple = new ItemStack(Material.GOLDEN_APPLE);
            if (!killer.getInventory().addItem(apple).isEmpty()) {
                killer.getWorld().dropItemNaturally(killer.getLocation(), apple);
            }
            killer.sendMessage(Msg.of("&8[&cPit&8] &7Kill reward: &fGolden Apple&7."));
            return;
        }
        giveArmorPiece(killer, pick);
    }

    /** Bot kill: a golden apple, one armour piece and the kill heal. */
    void giveBotKillReward(Player killer) {
        healKill(killer);
        ItemStack apple = new ItemStack(Material.GOLDEN_APPLE);
        if (!killer.getInventory().addItem(apple).isEmpty()) {
            killer.getWorld().dropItemNaturally(killer.getLocation(), apple);
        }
        int slot = java.util.concurrent.ThreadLocalRandom.current().nextInt(4);
        Material material = armorPiece(dropTier(killer), slot);
        boolean equipped = equipArmor(killer, slot, material);
        killer.sendMessage(Msg.of("&8[&cPit&8] &7Kill reward: &fGolden Apple &7and &f"
                + prettyName(material) + (equipped ? " &7(equipped)." : " &7(added to inventory).")));
    }

    /** Cleaning crew kill: the kill heal, two golden apples and a diamond armour piece. */
    void giveCrewKillReward(Player killer) {
        healKill(killer);
        for (int i = 0; i < 2; i++) {
            ItemStack apple = new ItemStack(Material.GOLDEN_APPLE);
            if (!killer.getInventory().addItem(apple).isEmpty()) {
                killer.getWorld().dropItemNaturally(killer.getLocation(), apple);
            }
        }
        int slot = java.util.concurrent.ThreadLocalRandom.current().nextInt(4);
        Material material = armorPiece(ArmorTier.DIAMOND, slot);
        boolean equipped = equipArmor(killer, slot, material);
        killer.sendMessage(Msg.of("&8[&cPit&8] &7Cleaning Crew reward: &f2 Golden Apples &7and &f"
                + prettyName(material) + (equipped ? " &7(equipped)." : " &7(added to inventory).")));
    }

    /** Heals the killer 3 to 5 hearts. */
    private static void healKill(Player killer) {
        double heal = 6 + java.util.concurrent.ThreadLocalRandom.current().nextInt(5);
        double max = killer.getMaxHealth();
        double before = killer.getHealth();
        killer.setHealth(Math.min(max, before + heal));
        int hearts = (int) Math.round(killer.getHealth() - before);
        killer.sendMessage(Msg.of("&8[&cPit&8] &7Kill heal: &f+ "
                + Math.max(1, hearts) + " hearts&7."));
    }

    private static Material armorPiece(ArmorTier tier, int slot) {
        return switch (tier) {
            case IRON -> switch (slot) {
                case 0 -> Material.IRON_HELMET;
                case 1 -> Material.IRON_CHESTPLATE;
                case 2 -> Material.IRON_LEGGINGS;
                default -> Material.IRON_BOOTS;
            };
            case DIAMOND -> switch (slot) {
                case 0 -> Material.DIAMOND_HELMET;
                case 1 -> Material.DIAMOND_CHESTPLATE;
                case 2 -> Material.DIAMOND_LEGGINGS;
                default -> Material.DIAMOND_BOOTS;
            };
            default -> switch (slot) {
                case 0 -> Material.CHAINMAIL_HELMET;
                case 1 -> Material.CHAINMAIL_CHESTPLATE;
                case 2 -> Material.CHAINMAIL_LEGGINGS;
                default -> Material.CHAINMAIL_BOOTS;
            };
        };
    }

    private void giveArmorPiece(Player killer, int slot) {
        Material material = armorPiece(dropTier(killer), slot);
        boolean equipped = equipArmor(killer, slot, material);
        killer.sendMessage(Msg.of("&8[&cPit&8] &7Kill reward: &f"
                + prettyName(material) + (equipped ? " &7(equipped)." : " &7(added to inventory).")));
    }

    /**
     * Equips the reward when it is better than the current piece. A better
     * piece, like netherite, stays on and the reward goes to the inventory.
     */
    private static boolean equipArmor(Player killer, int slot, Material material) {
        PlayerInventory inv = killer.getInventory();
        ItemStack old = switch (slot) {
            case 0 -> inv.getHelmet();
            case 1 -> inv.getChestplate();
            case 2 -> inv.getLeggings();
            default -> inv.getBoots();
        };
        if (old != null && !old.getType().isAir()
                && armorRank(old.getType()) >= armorRank(material)) {
            if (!inv.addItem(new ItemStack(material)).isEmpty()) {
                killer.getWorld().dropItemNaturally(killer.getLocation(), new ItemStack(material));
            }
            return false;
        }
        ItemStack piece = new ItemStack(material);
        switch (slot) {
            case 0 -> inv.setHelmet(piece);
            case 1 -> inv.setChestplate(piece);
            case 2 -> inv.setLeggings(piece);
            default -> inv.setBoots(piece);
        }
        if (old != null && !old.getType().isAir()) {
            if (!inv.addItem(old).isEmpty()) {
                killer.getWorld().dropItemNaturally(killer.getLocation(), old);
            }
        }
        return true;
    }

    private enum ArmorTier { CHAINMAIL, IRON, DIAMOND, NETHERITE }

    /** Drop tier from the killer's current set: full chainmail gives iron, full iron or better gives diamond. */
    private static ArmorTier dropTier(Player killer) {
        PlayerInventory inv = killer.getInventory();
        ItemStack[] armor = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()};
        boolean fullChain = true;
        boolean fullIron = true;
        for (ItemStack piece : armor) {
            ArmorTier tier = piece == null ? null : tierOf(piece.getType());
            if (tier == null) {
                fullChain = false;
                fullIron = false;
            } else if (tier == ArmorTier.CHAINMAIL) {
                fullIron = false;
            }
        }
        if (fullIron) {
            return ArmorTier.DIAMOND;
        }
        if (fullChain) {
            return ArmorTier.IRON;
        }
        return ArmorTier.CHAINMAIL;
    }

    private static ArmorTier tierOf(Material material) {
        String name = material.name();
        if (name.startsWith("NETHERITE_")) {
            return ArmorTier.NETHERITE;
        }
        if (name.startsWith("DIAMOND_")) {
            return ArmorTier.DIAMOND;
        }
        if (name.startsWith("IRON_")) {
            return ArmorTier.IRON;
        }
        if (name.startsWith("CHAINMAIL_")) {
            return ArmorTier.CHAINMAIL;
        }
        return null;
    }

    /** Armor strength rank, used to never replace better armor with a reward. */
    private static int armorRank(Material material) {
        String name = material.name();
        if (!(name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS"))) {
            return -1;
        }
        if (name.startsWith("NETHERITE_")) {
            return 5;
        }
        if (name.startsWith("DIAMOND_")) {
            return 4;
        }
        if (name.startsWith("IRON_")) {
            return 3;
        }
        if (name.startsWith("CHAINMAIL_")) {
            return 2;
        }
        if (name.startsWith("GOLDEN_") || name.startsWith("LEATHER_")) {
            return 1;
        }
        return 0;
    }

    private static String prettyName(Material material) {
        String[] parts = material.name().toLowerCase().split("_");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        PitSession session = sessions.remove(event.getPlayer().getUniqueId());
        if (session == null) {
            return;
        }
        List<ItemStack> kept = deathKeeps.remove(event.getPlayer().getUniqueId());
        Location spawn = spawnLocation();
        if (spawn != null) {
            event.setRespawnLocation(spawn);
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                returnItems(event.getPlayer(), kept);
                removeSessionItems(event.getPlayer(), session);
                restoreGameMode(session);
                event.getPlayer().setFallDistance(0.0f);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PitSession session = sessions.remove(event.getPlayer().getUniqueId());
        if (session == null) {
            return;
        }
        // Keep every item before the player data is saved.
        deathKeeps.remove(event.getPlayer().getUniqueId());
        removeSessionItems(event.getPlayer(), session);
        restoreGameMode(session);
        Location spawn = spawnLocation();
        if (spawn != null) {
            event.getPlayer().teleport(spawn);
        }
    }

    /** Ends every pit session on shutdown and keeps the players' items. */
    public void stopAll() {
        saveScores();
        for (Map.Entry<Block, TempBlock> entry : new ArrayList<>(tempBlocks.entrySet())) {
            Block block = entry.getKey();
            if (block.getType() == entry.getValue().material()) {
                block.setType(Material.AIR, false);
            }
        }
        tempBlocks.clear();
        deathKeeps.clear();
        for (PitSession session : new ArrayList<>(sessions.values())) {
            sessions.remove(session.player.getUniqueId());
            if (session.player.isOnline()) {
                removeSessionItems(session.player, session);
                restoreGameMode(session);
                Location spawn = spawnLocation();
                if (spawn != null) {
                    session.player.teleport(spawn);
                }
                session.player.setFallDistance(0.0f);
            }
        }
    }

    private void restoreGameMode(PitSession session) {
        Player player = session.player;
        if (player.isOnline() && session.gameMode != null) {
            player.setGameMode(session.gameMode);
        }
    }

    private Location spawnLocation() {
        World world = mainWorld();
        if (world == null) {
            return null;
        }
        Location spawn = world.getSpawnLocation();
        return new Location(world, spawn.getBlockX() + 0.5, spawn.getBlockY(),
                spawn.getBlockZ() + 0.5, spawn.getYaw(), spawn.getPitch());
    }

    private static World mainWorld() {
        return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
    }

    private boolean busy(Player player) {
        UUID id = player.getUniqueId();
        return plugin.bots().duelByPlayer(id) != null
                || plugin.playerDuels().inDuel(id)
                || plugin.bridge().hasSession(id)
                || plugin.combo().hasSession(id)
                || plugin.aim().hasSession(id)
                || (plugin.command() != null && plugin.command().isEditing(id));
    }

    private static ItemStack[] copyAll(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = items[i] == null ? null : items[i].clone();
        }
        return copy;
    }
}
