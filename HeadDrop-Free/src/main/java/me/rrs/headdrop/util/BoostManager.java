package me.rrs.headdrop.util;

import me.rrs.headdrop.HeadDrop;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;

public class BoostManager implements Listener {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final HeadDrop plugin;
    private volatile double activeMultiplier = 1.0;
    private volatile long startTimeMillis = 0L;
    private volatile long endTimeMillis = 0L;
    private BossBar bossBar;
    private BukkitTask bukkitTask;
    private Object foliaTask;

    public BoostManager(HeadDrop plugin) {
        this.plugin = plugin;
    }

    public synchronized void startBoost(double multiplier, int minutes) {
        stopBoostInternal(false);

        double clampedMult = Math.max(0.1, Math.min(multiplier, 100.0));
        int clampedMinutes = Math.max(1, Math.min(minutes, 1440));

        this.activeMultiplier = clampedMult;
        this.startTimeMillis = System.currentTimeMillis();
        this.endTimeMillis = this.startTimeMillis + (clampedMinutes * 60L * 1000L);

        this.bossBar = BossBar.bossBar(
                buildBarTitle(),
                1.0f,
                BossBar.Color.YELLOW,
                BossBar.Overlay.NOTCHED_10
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showBossBar(bossBar);
        }

        String formattedMult = formatMultiplier(clampedMult);
        Bukkit.broadcast(MINI_MESSAGE.deserialize(
                "<gold><bold>[HeadDrop]</bold></gold> <yellow>A <gold><bold>" + formattedMult
                        + "x</bold></gold> Head Drop Boost event has started for <aqua>"
                        + clampedMinutes + " minute(s)</aqua>!</yellow>"
        ));

        if (plugin.isFolia()) {
            this.foliaTask = Bukkit.getServer().getGlobalRegionScheduler()
                    .runAtFixedRate(plugin, task -> tick(), 20L, 20L);
        } else {
            this.bukkitTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        }
    }

    public synchronized void stopBoost(boolean announce) {
        stopBoostInternal(announce);
    }

    private void stopBoostInternal(boolean announce) {
        boolean wasActive = isActive();
        cancelTask();
        this.activeMultiplier = 1.0;
        this.startTimeMillis = 0L;
        this.endTimeMillis = 0L;

        if (this.bossBar != null) {
            BossBar barToHide = this.bossBar;
            this.bossBar = null;
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.hideBossBar(barToHide);
            }
        }

        if (announce && wasActive) {
            Bukkit.broadcast(MINI_MESSAGE.deserialize(
                    "<gold><bold>[HeadDrop]</bold></gold> <gray>The Head Drop Boost event has ended!</gray>"
            ));
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        if (endTimeMillis <= 0L || now >= endTimeMillis) {
            synchronized (this) {
                stopBoostInternal(true);
            }
            return;
        }

        BossBar bar = this.bossBar;
        if (bar != null) {
            long total = Math.max(1L, endTimeMillis - startTimeMillis);
            long remaining = Math.max(0L, endTimeMillis - now);
            float progress = Math.max(0.0f, Math.min(1.0f, (float) remaining / (float) total));
            bar.name(buildBarTitle());
            bar.progress(progress);
        }
    }

    private void cancelTask() {
        if (bukkitTask != null) {
            bukkitTask.cancel();
            bukkitTask = null;
        }
        if (foliaTask != null) {
            try {
                foliaTask.getClass().getMethod("cancel").invoke(foliaTask);
            } catch (Exception ignored) {
            }
            foliaTask = null;
        }
    }

    public void shutdown() {
        stopBoost(false);
    }

    public boolean isActive() {
        return endTimeMillis > System.currentTimeMillis() && activeMultiplier != 1.0;
    }

    public double getActiveMultiplier() {
        return isActive() ? activeMultiplier : 1.0;
    }

    public long getRemainingSeconds() {
        if (!isActive()) return 0L;
        return Math.max(0L, (endTimeMillis - System.currentTimeMillis()) / 1000L);
    }

    public String formatRemaining() {
        long seconds = getRemainingSeconds();
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) {
            return String.format("%dh %02dm %02ds", hours, minutes, secs);
        }
        return String.format("%02dm %02ds", minutes, secs);
    }

    private Component buildBarTitle() {
        return MINI_MESSAGE.deserialize(
                "<gold><bold>HeadDrop Boost:</bold></gold> <yellow>"
                        + formatMultiplier(activeMultiplier)
                        + "x Drop Rate</yellow> <gray>(" + formatRemaining() + ")</gray>"
        );
    }

    public static String formatMultiplier(double mult) {
        if (mult == Math.rint(mult)) {
            return String.valueOf((long) mult);
        }
        return String.format(Locale.ROOT, "%.2f", mult).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        BossBar bar = this.bossBar;
        if (bar != null && isActive()) {
            event.getPlayer().showBossBar(bar);
        }
    }
}
