package dev.obot.pvpbot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Replants crops and trees that players harvest in the lobby (main world).
 * Crops and trees come back after 30 to 60 seconds.
 */
public final class ReplantManager implements Listener {

    private static final int MAX_TREE_LOGS = 512;
    private static final int MAX_TREE_BLOCKS = 1024;
    private static final int MIN_REGROW_SECONDS = 30;
    private static final int MAX_REGROW_SECONDS = 60;
    private static final int[][] NEIGHBORS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}};

    private final ObotPlugin plugin;
    private final Random random = new Random();
    private final List<PendingTree> pendingTrees = new ArrayList<>();

    private static final class PendingTree {
        final Map<Location, BlockData> blocks = new HashMap<>();
        final Set<Location> logs = new HashSet<>();
        boolean restoreScheduled;
    }

    ReplantManager(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    public static boolean isLobby(World world) {
        List<World> worlds = Bukkit.getWorlds();
        return !worlds.isEmpty() && worlds.get(0).equals(world);
    }

    public static boolean isLog(Material material) {
        String name = material.name();
        return name.endsWith("_LOG") || name.endsWith("_WOOD")
                || name.endsWith("_STEM") || name.endsWith("_HYPHAE");
    }

    public static boolean isLeaves(Material material) {
        return material.name().endsWith("_LEAVES");
    }

    public static boolean isReplantableCrop(Material type) {
        return switch (type) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART, COCOA,
                    SWEET_BERRY_BUSH, SUGAR_CANE, CACTUS, BAMBOO, KELP, KELP_PLANT,
                    PUMPKIN_STEM, MELON_STEM, ATTACHED_PUMPKIN_STEM, ATTACHED_MELON_STEM,
                    TORCHFLOWER_CROP, PITCHER_CROP, PITCHER_PLANT -> true;
            default -> false;
        };
    }

    /** True for blocks that the lobby farm auto-replants. */
    public static boolean isHarvestable(Block block) {
        Material type = block.getType();
        return isReplantableCrop(type) || isLog(type) || isLeaves(type);
    }

    private long regrowTicks() {
        int seconds = MIN_REGROW_SECONDS + random.nextInt(MAX_REGROW_SECONDS - MIN_REGROW_SECONDS + 1);
        return 20L * seconds;
    }

    /** Stops players from turning lobby farmland into dirt by jumping on it. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFarmlandTrample(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL || event.getClickedBlock() == null) {
            return;
        }
        if (event.getClickedBlock().getType() == Material.FARMLAND
                && isLobby(event.getClickedBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    /** Stops mobs and players from turning lobby farmland into dirt. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTrample(EntityChangeBlockEvent event) {
        if (event.getBlock().getType() == Material.FARMLAND
                && isLobby(event.getBlock().getWorld())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCropBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isLobby(block.getWorld())) {
            return;
        }
        Material type = block.getType();
        if (!isReplantableCrop(type)) {
            return;
        }
        BlockData data = replantData(type, block.getBlockData());
        Location location = block.getLocation();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Block target = location.getBlock();
            if (target.getType().isAir()) {
                target.setBlockData(data.clone(), true);
            }
        }, regrowTicks());
    }

    private static BlockData replantData(Material type, BlockData original) {
        BlockData data;
        if (type == Material.ATTACHED_PUMPKIN_STEM) {
            data = Material.PUMPKIN_STEM.createBlockData();
        } else if (type == Material.ATTACHED_MELON_STEM) {
            data = Material.MELON_STEM.createBlockData();
        } else if (type == Material.KELP_PLANT) {
            data = Material.KELP.createBlockData();
        } else {
            data = original.clone();
        }
        if (data instanceof Ageable ageable) {
            ageable.setAge(ageable.getMaximumAge());
        }
        return data;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLogBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isLobby(block.getWorld())) {
            return;
        }
        if (!isLog(block.getType())) {
            return;
        }
        Location brokenLocation = block.getLocation();
        PendingTree tree = findPendingTree(brokenLocation);
        if (tree == null) {
            tree = captureTree(block);
            pendingTrees.add(tree);
        }
        PendingTree snapshot = tree;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (Location location : snapshot.logs) {
                if (isLog(location.getBlock().getType())) {
                    return;
                }
            }
            if (snapshot.restoreScheduled) {
                return;
            }
            snapshot.restoreScheduled = true;
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> restoreTree(snapshot), regrowTicks());
        });
    }

    private PendingTree findPendingTree(Location location) {
        for (PendingTree tree : pendingTrees) {
            if (tree.logs.contains(location)) {
                return tree;
            }
        }
        return null;
    }

    private PendingTree captureTree(Block start) {
        PendingTree tree = new PendingTree();
        Set<Block> logs = new HashSet<>();
        ArrayDeque<Block> logQueue = new ArrayDeque<>();
        logs.add(start);
        logQueue.add(start);
        while (!logQueue.isEmpty() && logs.size() < MAX_TREE_LOGS) {
            Block current = logQueue.poll();
            for (int[] offset : NEIGHBORS) {
                Block next = current.getRelative(offset[0], offset[1], offset[2]);
                if (isLog(next.getType()) && logs.add(next)) {
                    logQueue.add(next);
                }
            }
        }
        for (Block log : logs) {
            Location location = log.getLocation();
            tree.logs.add(location);
            tree.blocks.put(location, log.getBlockData().clone());
        }
        Set<Block> seen = new HashSet<>(logs);
        ArrayDeque<Block> queue = new ArrayDeque<>(logs);
        while (!queue.isEmpty() && tree.blocks.size() < MAX_TREE_BLOCKS) {
            Block current = queue.poll();
            for (int[] offset : NEIGHBORS) {
                Block next = current.getRelative(offset[0], offset[1], offset[2]);
                if (!isLeaves(next.getType()) || !seen.add(next)) {
                    continue;
                }
                tree.blocks.put(next.getLocation(), next.getBlockData().clone());
                queue.add(next);
            }
        }
        return tree;
    }

    private void restoreTree(PendingTree tree) {
        // Place logs first, then leaves, so the restored tree stays together.
        for (Map.Entry<Location, BlockData> entry : tree.blocks.entrySet()) {
            if (!isLog(entry.getValue().getMaterial())) {
                continue;
            }
            Block block = entry.getKey().getBlock();
            if (block.getType().isAir()) {
                block.setBlockData(entry.getValue().clone(), false);
            }
        }
        for (Map.Entry<Location, BlockData> entry : tree.blocks.entrySet()) {
            if (isLog(entry.getValue().getMaterial())) {
                continue;
            }
            Block block = entry.getKey().getBlock();
            if (block.getType().isAir()) {
                block.setBlockData(entry.getValue().clone(), false);
            }
        }
        pendingTrees.remove(tree);
    }
}
