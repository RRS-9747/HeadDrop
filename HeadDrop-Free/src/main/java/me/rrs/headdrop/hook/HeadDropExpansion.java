package me.rrs.headdrop.hook;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.rrs.headdrop.HeadDrop;
import me.rrs.headdrop.listener.EntityDeath;
import me.rrs.headdrop.util.BoostManager;
import org.bukkit.OfflinePlayer;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

public class HeadDropExpansion extends PlaceholderExpansion {
    private static volatile List<Map.Entry<String, Integer>> leaderboardCache = Collections.emptyList();
    private static volatile long lastCacheUpdate = 0;
    private static final AtomicBoolean leaderboardRefreshing = new AtomicBoolean(false);

    private record CachedPoints(int value, long timestamp) {}
    private static final Map<UUID, CachedPoints> pointsCache = new ConcurrentHashMap<>();
    private static final long POINTS_CACHE_TTL_MS = 5000L;

    private static final String[] CHANCE_PERMISSIONS = new String[101];
    static {
        for (int i = 1; i <= 100; i++) {
            CHANCE_PERMISSIONS[i] = "headdrop.chance." + i;
        }
    }
    @Override
    public @NotNull String getIdentifier() {
        return "headdrop";
    }

    @Override
    public @NotNull String getAuthor() {
        return "RRS";
    }

    @Override
    public @NotNull String getVersion() {
        return HeadDrop.getInstance().getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params.equals("points") || params.equals("headcount")) {
            if (player == null) return "0";
            return String.valueOf(getCachedPoints(player.getUniqueId()));
        }

        // Leaderboard Placeholders: %headdrop_top_name_1%, %headdrop_top_points_1%
        if (params.startsWith("top_")) {
            updateLeaderboardCache();
            String[] parts = params.split("_");
            if (parts.length < 3) return "";
            
            try {
                int rank = Integer.parseInt(parts[2]);
                List<Map.Entry<String, Integer>> cache = leaderboardCache;
                if (rank < 1 || rank > cache.size()) return "N/A";
                
                Map.Entry<String, Integer> entry = cache.get(rank - 1);
                if (parts[1].equals("name")) return entry.getKey();
                if (parts[1].equals("points")) return String.valueOf(entry.getValue());
            } catch (NumberFormatException ignored) {}
            return "";
        }

        // Mob Config Placeholders: %headdrop_mob_chance_ZOMBIE%, %headdrop_mob_points_ZOMBIE%, %headdrop_mob_enabled_ZOMBIE%
        if (params.startsWith("mob_")) {
            String[] parts = params.split("_", 3);
            if (parts.length < 3) return "";
            
            String mobName = parts[2].toUpperCase();
            var config = HeadDrop.getInstance().getConfiguration();
            if (!config.contains(mobName)) return "Unknown Mob";

            if (parts[1].equals("chance")) return String.valueOf(config.getFloat(mobName + ".Chance", 0f));
            if (parts[1].equals("points")) return String.valueOf(config.getInt(mobName + ".Point", 0));
            if (parts[1].equals("enabled")) return String.valueOf(config.getBoolean(mobName + ".Drop", false));
        }

        if (params.equals("boost_multiplier")) {
            BoostManager bm = HeadDrop.getInstance().getBoostManager();
            return BoostManager.formatMultiplier(bm != null ? bm.getActiveMultiplier() : 1.0);
        }
        if (params.equals("boost_remaining")) {
            BoostManager bm = HeadDrop.getInstance().getBoostManager();
            return (bm != null && bm.isActive()) ? bm.formatRemaining() : "00m 00s";
        }

        // Real-time Bonus Placeholders (requires online player)
        if (player != null && player.isOnline()) {
            Player onlinePlayer = player.getPlayer();
            if (onlinePlayer != null) {
                ItemStack hand = onlinePlayer.getInventory().getItemInMainHand();
                if (params.equals("looting_bonus")) return String.valueOf(getLootingBonus(hand));
                if (params.equals("perm_bonus")) return String.valueOf(getPermBonus(onlinePlayer));
                if (params.equals("perm_multiplier")) {
                    double mult = HeadDrop.getInstance().getConfiguration().getBoolean("Config.Enable-Perm-Multiplier", false)
                            ? EntityDeath.getPermissionMultiplier(onlinePlayer) : 1.0;
                    return BoostManager.formatMultiplier(mult);
                }
                if (params.equals("weapon_bonus")) return String.valueOf(getWeaponBonus(hand));
                if (params.equals("total_bonus")) return String.valueOf(getLootingBonus(hand) + getPermBonus(onlinePlayer) + getWeaponBonus(hand));
            }
        }

        return "";
    }

    private int getCachedPoints(UUID uuid) {
        long now = System.currentTimeMillis();
        CachedPoints cached = pointsCache.get(uuid);
        if (cached != null && now - cached.timestamp() < POINTS_CACHE_TTL_MS) {
            return cached.value();
        }
        var plugin = HeadDrop.getInstance();
        var db = plugin != null ? plugin.getDatabase() : null;
        if (db == null) return 0;

        if (pointsCache.size() > 2048) {
            pointsCache.clear();
        }
        if (cached == null) {
            pointsCache.put(uuid, new CachedPoints(0, now));
        } else {
            pointsCache.put(uuid, new CachedPoints(cached.value(), now));
        }
        plugin.runAsync(() -> {
            int val = db.getDataByUuid(uuid.toString());
            pointsCache.put(uuid, new CachedPoints(val, System.currentTimeMillis()));
        });
        return cached != null ? cached.value() : 0;
    }

    private void updateLeaderboardCache() {
        long now = System.currentTimeMillis();
        // Cache leaderboard for 30 seconds and refresh asynchronously to avoid blocking main thread
        if (now - lastCacheUpdate > 30000 && leaderboardRefreshing.compareAndSet(false, true)) {
            var plugin = HeadDrop.getInstance();
            var db = plugin != null ? plugin.getDatabase() : null;
            if (db == null) {
                leaderboardRefreshing.set(false);
                return;
            }
            plugin.runAsync(() -> {
                try {
                    Map<String, Integer> data = db.getPlayerData();
                    leaderboardCache = data.entrySet().stream()
                            .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                            .collect(Collectors.toList());
                    lastCacheUpdate = System.currentTimeMillis();
                } finally {
                    leaderboardRefreshing.set(false);
                }
            });
        }
    }

    private double getLootingBonus(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        var config = HeadDrop.getInstance().getConfiguration();
        if (!config.getBoolean("Config.Enable-Looting", false)) return 0;
        return item.getEnchantmentLevel(Enchantment.LOOTING) * config.getDouble("Looting.Multiplier", 1.0);
    }

    private double getWeaponBonus(ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        var config = HeadDrop.getInstance().getConfiguration();
        if (!config.getBoolean("Weapon-Bonuses.Enable", false)) return 0;
        return config.getDouble("Weapon-Bonuses.Weapons." + item.getType().name(), 0.0);
    }

    private int getPermBonus(Player player) {
        if (!HeadDrop.getInstance().getConfiguration().getBoolean("Config.Enable-Perm-Chance", false)) return 0;

        for (int i = 100; i >= 1; i--) {
            if (player.hasPermission(CHANCE_PERMISSIONS[i])) {
                return i;
            }
        }
        return 0;
    }
}
