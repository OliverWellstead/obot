package dev.obot.pvpbot;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** Plugin entry point: wires the managers and starts the combat clock. */
public final class ObotPlugin extends JavaPlugin {

    /** Bump this when config.yml gets new keys, so old files are replaced. */
    private static final int CONFIG_VERSION = 12;

    private Settings settings;
    private ArenaManager arenas;
    private Learner learner;
    private BotManager bots;
    private BridgeManager bridge;
    private ComboManager combo;
    private AimManager aim;
    private ObotCommand command;
    private NpcManager npc;
    private HologramManager holograms;
    private PlayerDuelManager playerDuels;
    private PitManager pit;
    private PitBots pitBots;
    private UnlockManager unlocks;
    private EconomyManager economy;
    private SidebarManager sidebar;

    @Override
    public void onEnable() {
        migrateConfig();
        reloadConfig();
        if (!new ServerLock(this).allow()) {
            return;
        }
        this.settings = Settings.load(this);
        this.arenas = new ArenaManager(this, settings.arenasFolder());
        this.learner = new Learner(this);
        this.learner.writeSampleIfMissing();
        this.bridge = new BridgeManager(this);
        this.combo = new ComboManager(this);
        this.aim = new AimManager(this);
        this.bots = new BotManager(this);
        this.npc = new NpcManager(this);
        this.holograms = new HologramManager(this);
        this.playerDuels = new PlayerDuelManager(this);
        this.pit = new PitManager(this);
        this.pitBots = new PitBots(this);
        this.unlocks = new UnlockManager(this);
        this.economy = new EconomyManager(this);
        this.sidebar = new SidebarManager(this);

        Listeners listeners = new Listeners(this);
        getServer().getPluginManager().registerEvents(listeners, this);
        getServer().getPluginManager().registerEvents(bridge, this);
        getServer().getPluginManager().registerEvents(combo, this);
        getServer().getPluginManager().registerEvents(aim, this);
        getServer().getPluginManager().registerEvents(npc, this);
        getServer().getPluginManager().registerEvents(playerDuels, this);
        getServer().getPluginManager().registerEvents(pit, this);
        getServer().getPluginManager().registerEvents(pitBots, this);
        getServer().getPluginManager().registerEvents(economy, this);
        getServer().getPluginManager().registerEvents(new ReplantManager(this), this);
        getServer().getPluginManager().registerEvents(sidebar, this);

        ObotCommand executor = new ObotCommand(this);
        this.command = executor;
        PluginCommand command = getCommand("obot");
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        } else {
            getLogger().severe("The /obot command is missing from plugin.yml.");
        }

        PluginCommand rep = getCommand("rep");
        if (rep != null) {
            rep.setExecutor(economy);
        } else {
            getLogger().severe("The /rep command is missing from plugin.yml.");
        }
        PluginCommand shop = getCommand("shop");
        if (shop != null) {
            shop.setExecutor(economy);
        } else {
            getLogger().severe("The /shop command is missing from plugin.yml.");
        }
        PluginCommand returnCommand = getCommand("return");
        if (returnCommand != null) {
            returnCommand.setExecutor(new ReturnCommand(this));
        } else {
            getLogger().severe("The /return command is missing from plugin.yml.");
        }

        DuelCommand duelCommand = new DuelCommand(this);
        PluginCommand duel = getCommand("duel");
        if (duel != null) {
            duel.setExecutor(duelCommand);
            duel.setTabCompleter(duelCommand);
        } else {
            getLogger().severe("The /duel command is missing from plugin.yml.");
        }

        PluginCommand lobby = getCommand("lobby");
        if (lobby != null) {
            lobby.setExecutor(new LobbyCommand(this));
        } else {
            getLogger().severe("The /lobby command is missing from plugin.yml.");
        }

        PluginCommand cleaningCrew = getCommand("cleaning-crew");
        if (cleaningCrew != null) {
            cleaningCrew.setExecutor(new CleaningCrewCommand(this));
        } else {
            getLogger().severe("The /cleaning-crew command is missing from plugin.yml.");
        }

        npc.refresh();
        holograms.refresh();

        getServer().getScheduler().runTaskTimer(this, bots::tickAll, 1L, 1L);
        // Pit bots think at 10 Hz to save CPU; their physics steps keep the same speed.
        getServer().getScheduler().runTaskTimer(this, pitBots::tickAll, 1L, 2L);
        getServer().getScheduler().runTaskTimer(this, bridge::tickAll, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, combo::tickAll, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, aim::tickAll, 1L, 1L);
        // Remove temporary duel copies after the last player leaves the arena.
        getServer().getScheduler().runTaskTimer(this, arenas::sweep, 10L, 10L);
        getServer().getScheduler().runTaskTimer(this, learner::save, 6000L, 6000L);
        getServer().getScheduler().runTaskTimer(this, listeners::tickSpawnArea, 20L, 10L);
        getServer().getScheduler().runTaskTimer(this, listeners::updateTabList, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, holograms::update, 100L, 100L);
        getServer().getScheduler().runTaskTimer(this, sidebar::updateAll, 20L, 20L);

        getLogger().info("Obot is ready: " + settings.kits().size() + " kits, "
                + settings.difficulties().size() + " difficulties, "
                + arenas.list().size() + " arenas in " + arenas.folder().getAbsolutePath());
    }

    @Override
    public void onDisable() {
        if (pitBots != null) {
            pitBots.stopAll();
        }
        if (pit != null) {
            pit.stopAll();
        }
        if (holograms != null) {
            holograms.clear();
        }
        if (combo != null) {
            combo.stopAll();
        }
        if (aim != null) {
            aim.stopAll();
        }
        if (bridge != null) {
            bridge.stopAll();
        }
        if (bots != null) {
            bots.stopAll();
        }
        if (learner != null) {
            learner.save();
        }
        if (economy != null) {
            economy.save();
        }
        if (arenas != null) {
            arenas.unloadAll();
        }
    }

    public void reloadSettings() {
        reloadConfig();
        this.settings = Settings.load(this);
        if (arenas != null) {
            arenas.setFolder(settings.arenasFolder());
        }
        if (holograms != null) {
            holograms.refresh();
        }
    }

    /**
     * An old config.yml does not have the current keys, so the plugin would keep
     * old difficulties and kits. Keep the old file and write a fresh one.
     */
    private void migrateConfig() {
        File file = new File(getDataFolder(), "config.yml");
        if (!file.isFile()) {
            saveDefaultConfig();
            return;
        }
        YamlConfiguration current = YamlConfiguration.loadConfiguration(file);
        int version = current.getInt("config-version", 1);
        if (version >= CONFIG_VERSION) {
            return;
        }
        File backup = new File(getDataFolder(), "config-old-" + System.currentTimeMillis() + ".yml");
        try {
            Files.copy(file.toPath(), backup.toPath());
        } catch (IOException e) {
            getLogger().warning("Could not copy the old config.yml: " + e.getMessage());
            return;
        }
        saveResource("config.yml", true);
        getLogger().warning("config.yml was old (version " + version + "). Wrote the new file "
                + "and kept your old one as " + backup.getName() + " in the plugin folder.");
    }

    public Settings settings() {
        return settings;
    }

    /** Kits made or edited in game by operators. */
    public File customKitsFile() {
        return new File(getDataFolder(), "custom-kits.yml");
    }

    public ObotCommand command() {
        return command;
    }

    public ArenaManager arenas() {
        return arenas;
    }

    public Learner learner() {
        return learner;
    }

    public BotManager bots() {
        return bots;
    }

    public BridgeManager bridge() {
        return bridge;
    }

    public ComboManager combo() {
        return combo;
    }

    public AimManager aim() {
        return aim;
    }

    public NpcManager npc() {
        return npc;
    }

    public HologramManager holograms() {
        return holograms;
    }

    public PlayerDuelManager playerDuels() {
        return playerDuels;
    }

    public PitManager pit() {
        return pit;
    }

    public PitBots pitBots() {
        return pitBots;
    }

    public UnlockManager unlocks() {
        return unlocks;
    }

    public EconomyManager economy() {
        return economy;
    }
}
