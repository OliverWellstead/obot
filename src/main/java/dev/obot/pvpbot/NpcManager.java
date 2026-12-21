package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.papermc.paper.event.packet.UncheckedSignChangeEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.math.Position;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * A clickable NPC at the spawn that opens a menu for every bot command:
 * duels, auto duels, summon, bridge, combo, stats, leaderboards and help.
 */
public final class NpcManager implements Listener {

    private static final String NPC_TAG = "obot_npc";
    private static final String SHOP_NPC_TAG = "obot_shop_npc";
    private static final double NPC_X = 0.5;
    private static final double NPC_Y = 89.0;
    private static final double NPC_Z = 8.5;
    private static final double SHOP_NPC_X = -52.5;
    private static final double SHOP_NPC_Y = 89.0;
    private static final double SHOP_NPC_Z = 0.5;
    private static final int ENDER_CHEST_X = -52;
    private static final int ENDER_CHEST_Y = 89;
    private static final int ENDER_CHEST_Z = 0;

    private final ObotPlugin plugin;
    /** Players who must type a kit id in chat for the kit creator. */
    private final Map<UUID, Boolean> kitCreateInput = new HashMap<>();
    /** Players who are typing a duel target name on a sign, with the chosen kit. */
    private final Map<UUID, SignInput> duelSignInput = new HashMap<>();

    private record SignInput(String kitId, Location block) {
    }

    NpcManager(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    /** Removes the old NPC and places a fresh one in the main world. */
    public void refresh() {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            plugin.getLogger().warning("No world is loaded, so the Obot NPC was not placed.");
            return;
        }
        for (World world : worlds) {
            for (Entity entity : new ArrayList<>(world.getEntities())) {
                if (entity.getScoreboardTags().contains(NPC_TAG)
                        || entity.getScoreboardTags().contains(SHOP_NPC_TAG)) {
                    entity.remove();
                }
            }
        }
        World world = worlds.get(0);
        spawnNpc(world, NPC_X, NPC_Y, NPC_Z, 180.0f, "&e&lObot Commands", NPC_TAG);
        spawnNpc(world, SHOP_NPC_X, SHOP_NPC_Y, SHOP_NPC_Z, 90.0f,
                "&e&lPit Trader", SHOP_NPC_TAG);
        Block enderChest = world.getBlockAt(ENDER_CHEST_X, ENDER_CHEST_Y, ENDER_CHEST_Z);
        if (enderChest.getType() != Material.ENDER_CHEST) {
            enderChest.setType(Material.ENDER_CHEST, false);
        }
    }

    /** Keeps the ender chest next to the Pit Trader in place. */
    @EventHandler(ignoreCancelled = true)
    public void onEnderChestBreak(BlockBreakEvent event) {
        List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty() || !event.getBlock().getWorld().equals(worlds.get(0))) {
            return;
        }
        Block block = event.getBlock();
        if (block.getX() == ENDER_CHEST_X && block.getY() == ENDER_CHEST_Y
                && block.getZ() == ENDER_CHEST_Z) {
            event.setCancelled(true);
        }
    }

    private static void spawnNpc(World world, double x, double y, double z,
            float yaw, String name, String tag) {
        Location location = new Location(world, x, y, z, yaw, 0.0f);
        world.getChunkAt(location).load();
        world.getChunkAt(location).setForceLoaded(true);
        world.spawn(location, Villager.class, villager -> {
            villager.setAI(false);
            villager.setInvulnerable(true);
            villager.setPersistent(true);
            villager.setRemoveWhenFarAway(false);
            villager.setSilent(true);
            villager.setCollidable(false);
            villager.setGravity(false);
            villager.setCustomNameVisible(true);
            villager.customName(Msg.of(name));
            villager.addScoreboardTag(tag);
        });
    }

    private static final class MenuHolder implements InventoryHolder {
        final Map<Integer, String> actions = new HashMap<>();
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static MenuHolder newMenu(String title) {
        MenuHolder holder = new MenuHolder();
        holder.inventory = Bukkit.createInventory(holder, 54, Msg.of(title));
        for (int slot = 0; slot < 54; slot++) {
            int row = slot / 9;
            int col = slot % 9;
            boolean edge = row == 0 || row == 5 || col == 0 || col == 8;
            holder.inventory.setItem(slot, pane(edge
                    ? Material.RED_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE));
        }
        return holder;
    }

    private static ItemStack pane(Material material) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Slots in the 7x3 inner area, centered in each row. */
    private static int[] contentSlots(int count) {
        int rows = Math.max(1, Math.min(3, (count + 6) / 7));
        int top = 1 + (3 - rows) / 2;
        int[] slots = new int[count];
        int index = 0;
        for (int row = 0; row < rows && index < count; row++) {
            int inRow = Math.min(7, count - index);
            int startCol = 1 + (7 - inRow) / 2;
            for (int col = 0; col < inRow; col++) {
                slots[index++] = (top + row) * 9 + startCol + col;
            }
        }
        return slots;
    }

    private static void setNavigation(MenuHolder h, int page, int pages,
            String backAction, String pageAction) {
        if (page > 0) {
            setItem(h, 37, item(Material.ARROW, "&ePrevious Page",
                    List.of("&7Page " + page + " of " + pages)), pageAction + (page - 1));
        }
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), backAction);
        if (page + 1 < pages) {
            setItem(h, 43, item(Material.ARROW, "&eNext Page",
                    List.of("&7Page " + (page + 2) + " of " + pages)), pageAction + (page + 1));
        }
    }

    private static int parsePage(String text) {
        try {
            return Math.max(0, Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void setItem(MenuHolder holder, int slot, ItemStack item, String action) {
        holder.inventory.setItem(slot, item);
        if (action != null) {
            holder.actions.put(slot, action);
        }
    }

    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> lines = new ArrayList<>();
                for (String line : lore) {
                    lines.add(Msg.of(line));
                }
                meta.lore(lines);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void openMain(Player player) {
        MenuHolder h = newMenu("&8&lObot Commands");
        setItem(h, 20, item(Material.DIAMOND_SWORD, "&eDuels",
                List.of("&7Duel another player.")), "open:duels");
        setItem(h, 21, item(Material.EGG, "&eBot Fights",
                List.of("&7Fight the bot.")), "open:botfights");
        setItem(h, 22, item(Material.WHITE_WOOL, "&eBridge Practice",
                List.of("&7Timed bridge practice.")), "run:obot bridge");
        setItem(h, 23, item(Material.BOW, "&eAim Trainer",
                List.of("&7Shoot a moving target.")), "run:obot aim");
        setItem(h, 24, item(Material.STICK, "&eCombo Training",
                List.of("&7Hit a moving dummy.")), "run:obot combo");
        setItem(h, 40, item(Material.NETHER_STAR, "&eStats",
                List.of("&7Your duels and records.")), "run:obot stats");
        if (player.hasPermission("obot.admin")) {
            setItem(h, 25, item(Material.CHEST, "&eKit Creator",
                    List.of("&7Create, edit and remove kits.")), "open:kit_editor");
        }
        player.openInventory(h.inventory);
    }

    /** Bot fights: a normal bot duel or auto duels. */
    private void openBotFights(Player player) {
        MenuHolder h = newMenu("&8&lBot Fights");
        int[] slots = contentSlots(2);
        setItem(h, slots[0], item(Material.IRON_SWORD, "&eNormal",
                List.of("&7Fight the bot in an arena.")), "open:normal_kit");
        setItem(h, slots[1] + 1, item(Material.DIAMOND_SWORD, "&eAuto",
                List.of("&7Endless rounds; difficulty moves", "&7with your wins and losses.")), "open:auto_kit");
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:main");
        player.openInventory(h.inventory);
    }

    /** Player duels: pick a kit first, then type the player name on a sign. */
    private void openDuelKit(Player player, int page) {
        List<String> ids = new ArrayList<>(plugin.settings().kits().keySet());
        MenuHolder h = newMenu("&8Duels - Kit");
        int pages = Math.max(1, (ids.size() + 20) / 21);
        int current = Math.min(Math.max(0, page), pages - 1);
        int from = current * 21;
        int to = Math.min(ids.size(), from + 21);
        int[] slots = contentSlots(to - from);
        for (int i = from; i < to; i++) {
            String kitId = ids.get(i);
            Kit kit = plugin.settings().kits().get(kitId);
            if (kit == null) {
                continue;
            }
            ItemStack icon = kitIcon(kit, List.of("&7Click to choose this kit."));
            setItem(h, slots[i - from], icon, "duelkit:" + kitId);
        }
        setNavigation(h, current, pages, "open:main", "openduelkit:");
        player.openInventory(h.inventory);
    }

    /** Menu icon for a kit: the chosen icon, or the main hand item. */
    private static ItemStack kitIcon(Kit kit, List<String> lore) {
        ItemStack icon;
        if (kit.icon() != null) {
            icon = new ItemStack(kit.icon());
        } else {
            ItemStack hand = kit.mainHand();
            icon = (hand == null || hand.getType().isAir())
                    ? new ItemStack(Material.CHEST) : hand.clone();
        }
        icon.setAmount(1);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.of(kit.displayName()));
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(Msg.of(line));
            }
            meta.lore(lines);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    /** Opens a sign editor so the player can type the duel target name. */
    private void openDuelSign(Player player, String kitId) {
        Location where = player.getLocation().add(0, 3, 0);
        Block block = where.getBlock();
        Location sign = block.getLocation();
        player.sendBlockChange(sign, Material.OAK_SIGN.createBlockData());
        duelSignInput.put(player.getUniqueId(), new SignInput(kitId, sign));
        player.openVirtualSign(Position.block(block.getX(), block.getY(), block.getZ()), Side.FRONT);
        player.sendMessage(Msg.of("&8[&cDuel&8] &7Type the player name on the sign."));
    }

    private void openKit(Player player, String mode) {
        openKit(player, mode, 0);
    }

    private void openKit(Player player, String mode, int page) {
        List<String> ids = new ArrayList<>(plugin.settings().kits().keySet());
        String title = switch (mode) {
            case "auto" -> "&8Auto - Kit";
            case "normal" -> "&8Normal - Kit";
            case "summon" -> "&8Summon Bot - Kit";
            default -> "&8Duel - Kit";
        };
        MenuHolder h = newMenu(title);
        int pages = Math.max(1, (ids.size() + 20) / 21);
        int current = Math.min(Math.max(0, page), pages - 1);
        int from = current * 21;
        int to = Math.min(ids.size(), from + 21);
        int[] slots = contentSlots(to - from);
        for (int i = from; i < to; i++) {
            String kitId = ids.get(i);
            Kit kit = plugin.settings().kits().get(kitId);
            if (kit == null) {
                continue;
            }
            ItemStack icon = kitIcon(kit, List.of("&7Click to choose this kit."));
            setItem(h, slots[i - from], icon, "kit:" + mode + ":" + kitId);
        }
        setNavigation(h, current, pages, "open:main", "openkit:" + mode + ":");
        player.openInventory(h.inventory);
    }

    private void openDifficulty(Player player, String mode, String kitId, String arenaId) {
        String top = plugin.settings().unbeatableId();
        boolean unlocked = player.hasPermission("obot.admin")
                || plugin.unlocks().isUnlocked(player.getUniqueId());
        List<Difficulty> difficulties = new ArrayList<>();
        for (String id : plugin.settings().difficultyIds()) {
            if (top != null && id.equalsIgnoreCase(top) && !unlocked) {
                continue;
            }
            Difficulty difficulty = plugin.settings().difficulties().get(id);
            if (difficulty != null) {
                difficulties.add(difficulty);
            }
        }
        int count = Math.min(difficulties.size(), 21);
        MenuHolder h = newMenu("&8Choose a Difficulty");
        int[] slots = contentSlots(count);
        for (int i = 0; i < count; i++) {
            Difficulty difficulty = difficulties.get(i);
            String action = null;
            if (mode.equals("summon")) {
                action = "run:obot summon " + kitId + " " + difficulty.id();
            } else {
                List<String> arenas = plugin.arenas().pool("duel");
                if (!arenas.isEmpty()) {
                    String arena = arenas.get(java.util.concurrent.ThreadLocalRandom.current()
                            .nextInt(arenas.size()));
                    String command = mode.equals("auto")
                            ? "obot auto " + kitId + " " + difficulty.id() + " " + arena
                            : "obot " + kitId + " " + difficulty.id() + " " + arena;
                    action = "run:" + command;
                }
            }
            setItem(h, slots[i], item(Material.EXPERIENCE_BOTTLE, difficulty.displayName(),
                    List.of("&7Click to start.", "&8" + difficulty.id())), action);
        }
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:botfights");
        player.openInventory(h.inventory);
    }

    private void openTop(Player player) {
        MenuHolder h = newMenu("&8&lLeaderboards");
        int[] slots = contentSlots(4);
        setItem(h, slots[0], item(Material.DIAMOND_SWORD, "&eDuels",
                List.of("&7Best players against the bot.")), "run:obot top duels");
        setItem(h, slots[1], item(Material.BLAZE_ROD, "&eCombo",
                List.of("&7Best combo scores.")), "run:obot top combo");
        setItem(h, slots[2], item(Material.BOW, "&eAim",
                List.of("&7Best aim accuracy.")), "run:obot top aim");
        setItem(h, slots[3], item(Material.BRICKS, "&eBridge",
                List.of("&7Best bridge times.")), "run:obot top bridge");
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:main");
        player.openInventory(h.inventory);
    }

    private void openInfo(Player player) {
        MenuHolder h = newMenu("&8&lKits & Commands");
        int[] slots = contentSlots(3);
        setItem(h, slots[0], item(Material.BOOK, "&eList Kits, Arenas & Difficulties",
                List.of("&7Runs /obot list.")), "run:obot list");
        setItem(h, slots[1], item(Material.WRITABLE_BOOK, "&eAll Commands",
                List.of("&7Shows every command in chat.")), "run:obot help");
        setItem(h, slots[2], item(Material.COMPASS, "&eTrainer Modes",
                List.of("&7Runs /obot train.")), "run:obot train");
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:main");
        player.openInventory(h.inventory);
    }

    private void openAdmin(Player player) {
        MenuHolder h = newMenu("&8&lAdmin Commands");
        int[] slots = contentSlots(5);
        setItem(h, slots[0], item(Material.REDSTONE, "&eReload Config",
                List.of("&7Runs /obot reload.")), "run:obot reload");
        setItem(h, slots[1], item(Material.GRASS_BLOCK, "&eArena List",
                List.of("&7Runs /obot arena list.")), "run:obot arena list");
        setItem(h, slots[2], item(Material.CHEST, "&eData Files",
                List.of("&7Runs /obot data list.")), "run:obot data list");
        setItem(h, slots[3], item(Material.CHEST, "&eKit Editor",
                List.of("&7Create, edit and remove kits.")), "open:kit_editor");
        setItem(h, slots[4], item(Material.BOOK, "&eAll Commands",
                List.of("&7Shows every command in chat.")), "run:obot help");
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:main");
        player.openInventory(h.inventory);
    }

    /** Opens the kit editor GUI. Only operators may use it. */
    public void openKitEditor(Player player) {
        openKitEditor(player, 0);
    }

    private void openKitEditor(Player player, int page) {
        if (!player.hasPermission("obot.admin")) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            return;
        }
        List<String> ids = new ArrayList<>(plugin.settings().kits().keySet());
        MenuHolder h = newMenu("&8&lKit Editor");
        int pages = Math.max(1, (ids.size() + 20) / 21);
        int current = Math.min(Math.max(0, page), pages - 1);
        int from = current * 21;
        int to = Math.min(ids.size(), from + 21);
        int[] slots = contentSlots(to - from);
        for (int i = from; i < to; i++) {
            String kitId = ids.get(i);
            Kit kit = plugin.settings().kits().get(kitId);
            if (kit == null) {
                continue;
            }
            setItem(h, slots[i - from], kitIcon(kit,
                    List.of("&7Click to edit or remove this kit.", "&8" + kitId)),
                    "kitedit:" + kitId);
        }
        if (current > 0) {
            setItem(h, 37, item(Material.ARROW, "&ePrevious Page",
                    List.of("&7Page " + current + " of " + pages)), "openeditor:" + (current - 1));
        }
        setItem(h, 39, item(Material.ARROW, "&cBack", List.of()), "open:admin");
        setItem(h, 41, item(Material.EMERALD, "&aCreate Kit from Your Gear",
                List.of("&7Your current armour and held items", "&7become a new kit.",
                        "&7Type the kit id in chat.")), "kitcreate");
        if (current + 1 < pages) {
            setItem(h, 43, item(Material.ARROW, "&eNext Page",
                    List.of("&7Page " + (current + 2) + " of " + pages)), "openeditor:" + (current + 1));
        }
        player.openInventory(h.inventory);
    }

    private void openKitActions(Player player, String kitId) {
        Kit kit = plugin.settings().kits().get(kitId);
        if (kit == null) {
            openKitEditor(player);
            return;
        }
        MenuHolder h = newMenu("&8&lKit: " + kitId);
        setItem(h, 11, item(Material.IRON_CHESTPLATE, "&eEdit Gear",
                List.of("&7Puts this kit on you to change.", "&7Save or cancel after.")),
                "run:obot kit edit " + kitId);
        setItem(h, 12, item(Material.LIME_DYE, "&aSave Gear Edit",
                List.of("&7Keeps the gear you changed.")),
                "run:obot kit save " + kitId);
        setItem(h, 14, item(Material.GRAY_DYE, "&7Cancel Gear Edit",
                List.of("&7Puts your own items back.")), "run:obot kit cancel");
        setItem(h, 15, item(Material.BARRIER, "&cRemove Kit",
                List.of("&7Removes this custom kit or edit.")), "kitdelete:" + kitId);
        ItemStack held = player.getInventory().getItemInMainHand();
        Material shown = kit.icon() != null ? kit.icon()
                : (held.getType().isAir() ? Material.ITEM_FRAME : held.getType());
        setItem(h, 13, item(shown, "&eSet Icon to Held Item",
                List.of("&7Uses the item in your hand as the menu icon.",
                        held.getType().isAir() ? "&cHold an item first."
                                : "&7Holding: &f" + held.getType().name())),
                held.getType().isAir() ? null
                        : "run:obot kit set " + kitId + " icon " + held.getType().name());
        setItem(h, 20, kitToggle(kit.shield(), "Shield"), "kittoggle:" + kitId + ":shield");
        setItem(h, 21, kitToggle(kit.ranged(), "Ranged"), "kittoggle:" + kitId + ":ranged");
        setItem(h, 22, kitToggle(kit.crystals(), "Crystals"), "kittoggle:" + kitId + ":crystals");
        setItem(h, 23, kitToggle(kit.mace(), "Mace"), "kittoggle:" + kitId + ":mace");
        setItem(h, 24, kitToggle(kit.blocks(), "Blocks"), "kittoggle:" + kitId + ":blocks");
        setItem(h, 40, item(Material.ARROW, "&cBack", List.of()), "open:kit_editor");
        player.openInventory(h.inventory);
    }

    private static ItemStack kitToggle(boolean on, String name) {
        return item(on ? Material.LIME_CONCRETE : Material.RED_CONCRETE, "&e" + name,
                List.of(on ? "&aON &7- click to turn off" : "&cOFF &7- click to turn on"));
    }

    private void openKitDelete(Player player, String kitId) {
        MenuHolder h = newMenu("&8&lRemove Kit " + kitId);
        setItem(h, 30, item(Material.BARRIER, "&cYes, Remove Kit",
                List.of("&7Kit: &f" + kitId, "&7Config kits come back from config.yml.")),
                "run:obot kit delete " + kitId);
        setItem(h, 32, item(Material.ARROW, "&cNo, Go Back", List.of()),
                "kitedit:" + kitId);
        player.openInventory(h.inventory);
    }

    /** /obot kit create needs a kit id in chat; this catches the next chat line. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onKitCreateChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!kitCreateInput.containsKey(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String message = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (kitCreateInput.remove(player.getUniqueId()) == null) {
                return;
            }
            if (message.isEmpty()) {
                player.sendMessage(Msg.of("&8[&cObot&8] &7Kit creation cancelled."));
                return;
            }
            Bukkit.dispatchCommand(player, "obot kit create " + message);
            if (player.isOnline()) {
                openKitEditor(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVirtualSignChange(UncheckedSignChangeEvent event) {
        SignInput input = duelSignInput.get(event.getPlayer().getUniqueId());
        if (input == null) {
            return;
        }
        event.setCancelled(true);
        handleDuelSign(event.getPlayer(), input, event.lines());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSignChange(SignChangeEvent event) {
        SignInput input = duelSignInput.get(event.getPlayer().getUniqueId());
        if (input == null) {
            return;
        }
        event.setCancelled(true);
        handleDuelSign(event.getPlayer(), input, event.lines());
    }

    private void handleDuelSign(Player player, SignInput input, List<Component> lines) {
        duelSignInput.remove(player.getUniqueId());
        Location sign = input.block();
        player.sendBlockChange(sign, sign.getBlock().getBlockData());
        StringBuilder name = new StringBuilder();
        for (Component line : lines) {
            name.append(PlainTextComponentSerializer.plainText().serialize(line).trim());
        }
        String target = name.toString().trim();
        if (target.isEmpty()) {
            player.sendMessage(Msg.of("&8[&cDuel&8] &7Duel request cancelled."));
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () ->
                plugin.playerDuels().request(player, target, input.kitId(), null));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        kitCreateInput.remove(event.getPlayer().getUniqueId());
        duelSignInput.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcDamage(EntityDamageEvent event) {
        if (event.getEntity().getScoreboardTags().contains(NPC_TAG)
                || event.getEntity().getScoreboardTags().contains(SHOP_NPC_TAG)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onNpcInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked().getScoreboardTags().contains(SHOP_NPC_TAG)) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) {
                plugin.economy().openShop(event.getPlayer());
            }
            return;
        }
        if (!event.getRightClicked().getScoreboardTags().contains(NPC_TAG)) {
            return;
        }
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        openMain(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= holder.inventory.getSize()) {
            return;
        }
        String action = holder.actions.get(slot);
        if (action == null) {
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.25f, 1.0f);
        player.closeInventory();
        if (action.startsWith("run:")) {
            String command = action.substring(4);
            Bukkit.dispatchCommand(player, command);
            // After a kit editor command, show the kit menu again.
            if (command.equals("obot kit cancel")
                    || command.startsWith("obot kit delete ")
                    || command.startsWith("obot kit save ")
                    || command.startsWith("obot kit create ")) {
                if (player.isOnline()) {
                    openKitEditor(player);
                }
            } else if (command.startsWith("obot kit set ")) {
                String[] parts = command.split(" ");
                if (parts.length >= 4 && player.isOnline()) {
                    openKitActions(player, parts[3]);
                }
            }
            return;
        }
        if (action.equals("open:main")) {
            openMain(player);
            return;
        }
        if (action.equals("open:duel_kit")) {
            openKit(player, "duel");
            return;
        }
        if (action.equals("open:duels")) {
            openDuelKit(player, 0);
            return;
        }
        if (action.equals("open:botfights")) {
            openBotFights(player);
            return;
        }
        if (action.startsWith("openduelkit:")) {
            openDuelKit(player, parsePage(action.substring("openduelkit:".length())));
            return;
        }
        if (action.startsWith("duelkit:")) {
            openDuelSign(player, action.substring("duelkit:".length()));
            return;
        }
        if (action.equals("open:auto_kit")) {
            openKit(player, "auto");
            return;
        }
        if (action.equals("open:normal_kit")) {
            openKit(player, "normal");
            return;
        }
        if (action.equals("open:top")) {
            openTop(player);
            return;
        }
        if (action.equals("open:info")) {
            openInfo(player);
            return;
        }
        if (action.equals("open:admin")) {
            if (player.hasPermission("obot.admin")) {
                openAdmin(player);
            } else {
                player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            }
            return;
        }
        if (action.equals("open:kit_editor")) {
            openKitEditor(player);
            return;
        }
        if (action.equals("kitcreate")) {
            if (!player.hasPermission("obot.admin")) {
                player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
                return;
            }
            kitCreateInput.put(player.getUniqueId(), Boolean.TRUE);
            player.sendMessage(Msg.of("&8[&cObot&8] &eType the new kit id in chat."));
            player.sendMessage(Msg.of("&7Add a display name after it if you want: &fmykit My Kit"));
            player.sendMessage(Msg.of("&7Use 2 to 24 letters, numbers, '-' or '_'."));
            return;
        }
        if (action.startsWith("kitedit:")) {
            if (player.hasPermission("obot.admin")) {
                openKitActions(player, action.substring("kitedit:".length()));
            } else {
                player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            }
            return;
        }
        if (action.startsWith("kitdelete:")) {
            if (player.hasPermission("obot.admin")) {
                openKitDelete(player, action.substring("kitdelete:".length()));
            } else {
                player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
            }
            return;
        }
        if (action.startsWith("kittoggle:")) {
            if (!player.hasPermission("obot.admin")) {
                player.sendMessage(Msg.of("&8[&cObot&8] &cYou need obot.admin for that."));
                return;
            }
            String[] parts = action.split(":", 3);
            if (parts.length == 3) {
                Kit kit = plugin.settings().kits().get(parts[1]);
                if (kit != null) {
                    boolean current = switch (parts[2]) {
                        case "ranged" -> kit.ranged();
                        case "crystals" -> kit.crystals();
                        case "mace" -> kit.mace();
                        case "blocks" -> kit.blocks();
                        default -> kit.shield();
                    };
                    Bukkit.dispatchCommand(player, "obot kit set " + parts[1] + " "
                            + parts[2] + " " + (!current));
                }
            }
            return;
        }
        if (action.startsWith("openkit:")) {
            String[] parts = action.split(":", 3);
            if (parts.length == 3) {
                openKit(player, parts[1], parsePage(parts[2]));
            }
            return;
        }
        if (action.startsWith("openeditor:")) {
            openKitEditor(player, parsePage(action.substring("openeditor:".length())));
            return;
        }
        if (action.startsWith("kit:")) {
            String[] parts = action.split(":", 3);
            if (parts.length == 3) {
                String mode = parts[1];
                String kitId = parts[2];
                if (mode.equals("summon") || mode.equals("auto") || mode.equals("normal")) {
                    openDifficulty(player, mode, kitId, null);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMenuDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MenuHolder) {
            event.setCancelled(true);
        }
    }
}
