package dev.obot.pvpbot;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BookMeta;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** /lobby: stop any fight, go to the main lobby spawn, and hand over the command book. */
public final class LobbyCommand implements CommandExecutor {

    private static final List<String> LINES = List.of(
            "&0&lObot &0&lCommands",
            "",
            "&1/obot help &0- show this command list",
            "&1/lobby &0- go back to the lobby spawn",
            "&1/rep [player|top] &0- your reputation and kill streak",
            "&1/shop &0- save up and buy items with reputation",
            "&1/return &0- leave combat and go to the pit entrance",
            "",
            "&1Duels",
            "&1/obot <kit> <difficulty> [arena] &0- duel the bot",
            "&1/obot list &0- show kits, arenas and difficulties",
            "&1/obot auto <kit> <difficulty> [arena] &0- endless rounds",
            "&1/obot summon <kit> <difficulty> &0- bot in your own world",
            "&1/obot stop [player] &0- end a duel or training",
            "&1/duel <player> <kit> [arena] &0- ask a player for a duel",
            "&1/duel accept <player> &0- accept a duel request",
            "&1/duel deny <player> &0- deny a duel request",
            "&1/duel stop &0- leave a player duel",
            "",
            "&1Training",
            "&1/obot combo [seconds] &0- combo training on a dummy",
            "&1/obot bridge &0- timed bridge practice",
            "&1/obot aim [seconds] &0- aim training on a target",
            "&1/obot train &0- list all training modes",
            "&1/obot combo top &0- best combo scores",
            "&1/obot bridge top &0- best bridge times",
            "&1/obot top [duels|combo|aim|bridge] &0- leaderboards",
            "",
            "&1Stats",
            "&1/obot stats [player] &0- learned profile and records",
            "&1/obot kit <name> &0- gear and rules of one kit",
            "&1/obot reset [player] &0- clear a learned profile",
            "&1/obot help &0- show the command list",
            "",
            "&1Admin commands",
            "&1/obot kiteditor &0- open the kit editor GUI",
            "&1/obot kit create <id> [name] &0- make a kit from your gear",
            "&1/obot kit edit <kit> &0- put kit gear on to change it",
            "&1/obot kit save <kit> &0- keep a gear edit",
            "&1/obot kit cancel &0- undo a gear edit",
            "&1/obot kit set <kit> <field> <value> &0- change a kit rule",
            "&1/obot kit delete <kit> &0- remove a custom kit or edit",
            "&1/obot say <player|all> <message> &0- plugin chat message",
            "&1/obot reload &0- reload config.yml",
            "&1/obot data list &0- list profile files",
            "&1/obot data export [player] &0- write a profile file",
            "&1/obot data import <file> [player] &0- load a profile file",
            "",
            "&1Arenas",
            "&1/obot arena list &0- list arena worlds",
            "&1/obot arena create <name> &0- make a new flat arena world",
            "&1/obot arena save <name> [world] &0- copy a world to arenas",
            "&1/obot arena load <name> &0- load an arena world",
            "&1/obot arena unload <name> &0- save and unload an arena",
            "&1/obot arena tp <name> &0- go to an arena",
            "&1/obot arena edit <name> &0- edit an arena in creative",
            "&1/obot arena setspawn <name> &0- set the arena spawn",
            "&1/obot arena setbotspawn <name> [x y z | clear] &0- bot start",
            "&1/obot arena pool <arena> <duel|combo|aim|bridge|none>",
            "&1/obot arena delete <name> confirm &0- delete an arena"
    );

    private final ObotPlugin plugin;

    LobbyCommand(ObotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cOnly a player can go to the lobby."));
            return true;
        }
        if (!sender.hasPermission("obot.use")) {
            sender.sendMessage(Msg.of("&8[&cObot&8] &cYou are not allowed to use /lobby."));
            return true;
        }
        stopActivities(player);
        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (world == null) {
            player.sendMessage(Msg.of("&8[&cObot&8] &cThe lobby world is not loaded."));
            return true;
        }
        Location spawn = world.getSpawnLocation();
        Location target = new Location(world, spawn.getBlockX() + 0.5, spawn.getBlockY(),
                spawn.getBlockZ() + 0.5, spawn.getYaw(), spawn.getPitch());
        player.teleport(target);
        player.setFallDistance(0.0f);
        giveBook(player);
        player.sendMessage(Msg.of("&8[&cObot&8] &7You are back in the lobby. "
                + "Your command book is in your hand."));
        return true;
    }

    /** Ends any duel, training run, pit session or kit edit before the teleport. */
    private void stopActivities(Player player) {
        if (plugin.command() != null) {
            plugin.command().restoreEdit(player);
        }
        plugin.bots().clearAuto(player.getUniqueId());
        if (plugin.bots().duelByPlayer(player.getUniqueId()) != null) {
            plugin.bots().stop(player.getUniqueId());
        }
        plugin.playerDuels().stop(player.getUniqueId());
        if (plugin.pit() != null && plugin.pit().inPit(player.getUniqueId())) {
            plugin.pit().leavePit(player);
        }
        plugin.bridge().stop(player);
        plugin.combo().stop(player);
        plugin.aim().stop(player);
    }

    /** Puts the command book in the player's hand, or in a free slot and selects it. */
    public static void giveBook(Player player) {
        if (hasCommandBook(player)) {
            return;
        }
        ItemStack book = commandBook();
        PlayerInventory inv = player.getInventory();
        if (inv.getItemInMainHand() == null || inv.getItemInMainHand().getType().isAir()) {
            inv.setItemInMainHand(book);
            return;
        }
        int empty = inv.firstEmpty();
        if (empty >= 0 && empty < 36) {
            inv.setItem(empty, book);
            inv.setHeldItemSlot(empty);
        } else {
            inv.setItemInMainHand(book);
        }
    }

    /** True when the player already carries the Obot command book. */
    public static boolean hasCommandBook(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item == null || item.getType() != Material.WRITTEN_BOOK) {
                continue;
            }
            if (item.getItemMeta() instanceof BookMeta meta
                    && "Obot Commands".equals(meta.getTitle())) {
                return true;
            }
        }
        return false;
    }

    /** Builds the written book with every plugin command, split into pages. */
    public static ItemStack commandBook() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        if (meta == null) {
            return book;
        }
        meta.setTitle("Obot Commands");
        meta.setAuthor("Obot");
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        for (String line : LINES) {
            String plain = PlainTextComponentSerializer.plainText().serialize(Msg.of(line));
            if (page.length() > 0 && page.length() + plain.length() + 1 > 240) {
                pages.add(page.toString());
                page.setLength(0);
            }
            if (page.length() > 0) {
                page.append('\n');
            }
            page.append(plain);
        }
        if (page.length() > 0) {
            pages.add(page.toString());
        }
        meta.setPages(pages);
        book.setItemMeta(meta);
        return book;
    }
}
