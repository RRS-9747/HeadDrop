package me.rrs.headdrop;

import dev.dejvokep.boostedyaml.YamlDocument;
import dev.dejvokep.boostedyaml.dvs.Pattern;
import dev.dejvokep.boostedyaml.dvs.segment.Segment;
import dev.dejvokep.boostedyaml.settings.dumper.DumperSettings;
import dev.dejvokep.boostedyaml.settings.general.GeneralSettings;
import dev.dejvokep.boostedyaml.settings.loader.LoaderSettings;
import dev.dejvokep.boostedyaml.settings.updater.UpdaterSettings;
import me.rrs.headdrop.commands.Head;
import me.rrs.headdrop.commands.MainCommand;
import me.rrs.headdrop.database.Database;
import me.rrs.headdrop.hook.GeyserMC;
import me.rrs.headdrop.hook.HeadDropExpansion;
import me.rrs.headdrop.hook.WorldGuardSupport;
import me.rrs.headdrop.listener.EntityDeath;
import me.rrs.headdrop.listener.LoreListeners;
import me.rrs.headdrop.util.BoostManager;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import me.rrs.headdrop.util.UpdateAPI;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bukkit.Bukkit;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public class HeadDrop extends JavaPlugin {

    private static final boolean IS_FOLIA = detectFolia();

    private static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    // Instance management
    private static HeadDrop instance;

    public static HeadDrop getInstance() {
        return instance;
    }

    // Configuration files
    private YamlDocument lang;
    private YamlDocument config;

    public YamlDocument getConfiguration() {
        return config;
    }

    public YamlDocument getLang() {
        return lang;
    }

    // Core components
    private Database database;
    private BoostManager boostManager;
    private NamespacedKey dropsDisabledKey;
    private NamespacedKey messagesMutedKey;

    public Database getDatabase() {
        return database;
    }

    public BoostManager getBoostManager() {
        return boostManager;
    }

    // Lifecycle methods
    @Override
    public void onLoad() {
        instance = this;
        loadConfigurations();
        setupDatabase();
        initializeWorldGuardSupport();
    }

    @Override
    public void onEnable() {
        setupMetrics();
        registerComponents();
        startUpdateChecker();
        logInfo("HeadDrop v" + getPluginMeta().getVersion() + " enabled!");
    }

    @Override
    public void onDisable() {
        if (boostManager != null) {
            boostManager.shutdown();
        }
        if (database != null) {
            database.close();
        }
    }

    // region Configuration & Setup
    private void loadConfigurations() {
        try {
            lang = createYamlDocument("lang.yml", "Version");
            config = createYamlDocument("config.yml", "Config.Version");
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Failed to load configurations!", e);
        }
    }

    private YamlDocument createYamlDocument(String fileName, String versionKey) throws IOException {
        return YamlDocument.create(
                new File(getDataFolder(), fileName),
                getResource(fileName),
                GeneralSettings.DEFAULT,
                LoaderSettings.builder().setAutoUpdate(true).build(),
                DumperSettings.DEFAULT,
                UpdaterSettings.builder()
                        .setAutoSave(true)
                        .setVersioning(new Pattern(
                                Segment.range(1, Integer.MAX_VALUE),
                                Segment.literal("."),
                                Segment.range(0, 100)),
                                versionKey)
                        .build());
    }

    private void setupDatabase() {
        try {
            database = new Database();
            database.setupDataSource();
            database.createTable();
            database.cleanupOldData(config.getInt("Database.Cleanup", 30));
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Failed to initialize database! Database features will be disabled.", e);
            database = null;
        }
    }

    private void initializeWorldGuardSupport() {
        if (!config.getBoolean("Config.WorldGuard-Integration", true)) return;
        try {
            new WorldGuardSupport();
        } catch (NoClassDefFoundError ignored) {
        }
    }

    // region Component Registration
    private void registerComponents() {
        registerEvents();
        registerCommands();
        registerPlaceholderAPI();
        registerGeyserHook();
    }

    private void registerEvents() {
        this.dropsDisabledKey = new NamespacedKey(this, "drops_disabled");
        this.messagesMutedKey = new NamespacedKey(this, "messages_muted");
        this.boostManager = new BoostManager(this);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new EntityDeath(), this);
        pm.registerEvents(new LoreListeners(), this);
        pm.registerEvents(boostManager, this);
    }

    private void registerCommands() {
        var headCmd = getCommand("head");
        if (headCmd != null) {
            headCmd.setExecutor(new Head());
        }
        var mainCmd = getCommand("headdrop");
        if (mainCmd != null) {
            MainCommand mainCommand = new MainCommand();
            mainCmd.setExecutor(mainCommand);
            mainCmd.setTabCompleter(mainCommand);
        }
    }

    private void registerPlaceholderAPI() {
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new HeadDropExpansion().register();
            logInfo("Hooked into PlaceholderAPI!");
        }
    }

    private void registerGeyserHook() {
        if (GeyserMC.isGeyserEnabled()) {
            GeyserMC.register();
            logInfo("Hooked into Geyser!");
        }
    }

    // region Update Checking
    private void startUpdateChecker() {
        if (IS_FOLIA) {
            getServer().getAsyncScheduler().runAtFixedRate(
                    this,
                    task -> checkForUpdates(),
                    0L,
                    40L,
                    TimeUnit.MINUTES);
            return;
        }

        new BukkitRunnable() {
            @Override
            public void run() {
                checkForUpdates();
            }
        }.runTaskTimerAsynchronously(this, 0L, 20L * 60L * 40L); // Check every 40 minutes
    }

    private void checkForUpdates() {
        UpdateAPI updateAPI = new UpdateAPI();
        String currentVersion = normalizeVersion(getPluginMeta().getVersion());
        String newVersion = normalizeVersion(updateAPI.getGithubVersion("RRS-9747", "HeadDrop"));
        if (!currentVersion.equalsIgnoreCase(newVersion)) {
            notifyPlayers(newVersion);
            logUpdateInfo(newVersion);
        }
    }

    private static String normalizeVersion(String version) {
        if (version == null) return "";
        return version.trim().replaceFirst("^[vV]", "");
    }

    private void notifyPlayers(String newVersion) {
        String[] message = createUpdateMessage(newVersion);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("headdrop.notify")) {
                runForPlayer(p, () -> {
                    for (String line : message) {
                        p.sendMessage(line);
                    }
                });
            }
        }
    }

    private void logUpdateInfo(String newVersion) {
        String currentVersion = getPluginMeta().getVersion();
        logInfo("Update available!");
        logInfo("Current: v" + currentVersion + " | New: v" + newVersion);
        logInfo("Download: https://modrinth.com/plugin/headdrop");
    }

    private String[] createUpdateMessage(String newVersion) {
        String current = getPluginMeta().getVersion();
        return new String[] {
                "§e§l--------------------------------",
                "§b§lCurrent Version: §6§l" + current,
                "§b§lAvailable Update: §6§l" + newVersion,
                "§b§lDownload: §6§lhttps://modrinth.com/plugin/headdrop",
                "§e§l--------------------------------"
        };
    }

    public boolean isFolia() {
        return IS_FOLIA;
    }

    public void runAsync(Runnable task) {
        if (IS_FOLIA) {
            getServer().getAsyncScheduler().runNow(this, scheduledTask -> task.run());
        } else {
            getServer().getScheduler().runTaskAsynchronously(this, task);
        }
    }

    public void runGlobal(Runnable task) {
        if (IS_FOLIA) {
            getServer().getGlobalRegionScheduler().run(this, scheduledTask -> task.run());
        } else {
            getServer().getScheduler().runTask(this, task);
        }
    }

    public void runForPlayer(Player player, Runnable task) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (IS_FOLIA) {
            player.getScheduler().run(this, scheduledTask -> {
                if (player.isOnline()) {
                    task.run();
                }
            }, null);
        } else {
            getServer().getScheduler().runTask(this, () -> {
                if (player.isOnline()) {
                    task.run();
                }
            });
        }
    }

    private void setupMetrics() {
        Metrics metrics = new Metrics(this, 13554);
        metrics.addCustomChart(new SimplePie("discord_bot", () -> String.valueOf(config.getBoolean("Bot.Enable"))));
        metrics.addCustomChart(new SimplePie("web", () -> String.valueOf(config.getBoolean("Web.Enable"))));
    }

    private void logInfo(String message) {
        if (config == null || config.getBoolean("Config.Debug", false)) {
            getLogger().info(message);
        }
    }

    public boolean isHeadDropsDisabled(Player player) {
        if (player == null || dropsDisabledKey == null) return false;
        return player.getPersistentDataContainer().has(dropsDisabledKey, PersistentDataType.BYTE);
    }

    public boolean toggleHeadDrops(Player player) {
        if (player == null || dropsDisabledKey == null) return false;
        var pdc = player.getPersistentDataContainer();
        if (pdc.has(dropsDisabledKey, PersistentDataType.BYTE)) {
            pdc.remove(dropsDisabledKey);
            return false;
        }
        pdc.set(dropsDisabledKey, PersistentDataType.BYTE, (byte) 1);
        return true;
    }

    public boolean isBeheadMessagesMuted(Player player) {
        if (player == null || messagesMutedKey == null) return false;
        return player.getPersistentDataContainer().has(messagesMutedKey, PersistentDataType.BYTE);
    }

    public boolean toggleBeheadMessages(Player player) {
        if (player == null || messagesMutedKey == null) return false;
        var pdc = player.getPersistentDataContainer();
        if (pdc.has(messagesMutedKey, PersistentDataType.BYTE)) {
            pdc.remove(messagesMutedKey);
            return false;
        }
        pdc.set(messagesMutedKey, PersistentDataType.BYTE, (byte) 1);
        return true;
    }

    /**
     * Hook for opening the Head GUI.
     * Overridden in Premium to provide the actual GUI.
     */
    public void openHeadGUI(Player player) {
        player.sendMessage("§e§lHeadDrop §8» §cThis feature is only available in §6HeadDrop-Premium§c!");
        player.sendMessage("§eGet it at: §6§nhttps://www.spigotmc.org/resources/111758/");
    }
}
