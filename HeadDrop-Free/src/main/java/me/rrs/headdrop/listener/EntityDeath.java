package me.rrs.headdrop.listener;

import dev.dejvokep.boostedyaml.YamlDocument;
import me.clip.placeholderapi.PlaceholderAPI;
import me.rrs.headdrop.HeadDrop;
import me.rrs.headdrop.api.HeadDropAPI;
import me.rrs.headdrop.api.HeadDropEvent;
import me.rrs.headdrop.hook.WorldGuardSupport;
import me.rrs.headdrop.util.Embed;
import me.rrs.headdrop.util.ItemUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public class EntityDeath implements Listener {

    private static final Enchantment LOOTING_ENCHANTMENT = Enchantment.LOOTING;
    private static final String[] CHANCE_PERMISSIONS = new String[101];
    static {
        for (int i = 1; i <= 100; i++) {
            CHANCE_PERMISSIONS[i] = "headdrop.chance." + i;
        }
    }

    private static final Map<EntityType, Material> VANILLA_HEAD_DROPS = Map.of(
            EntityType.CREEPER, Material.CREEPER_HEAD,
            EntityType.SKELETON, Material.SKELETON_SKULL,
            EntityType.WITHER_SKELETON, Material.WITHER_SKELETON_SKULL,
            EntityType.ZOMBIE, Material.ZOMBIE_HEAD
    );

    private final YamlDocument config = HeadDrop.getInstance().getConfiguration();
    private final Map<EntityType, Consumer<EntityDeathEvent>> entityActions = new EnumMap<>(EntityType.class);
    private final ItemUtils itemUtils = new ItemUtils();
    private final NamespacedKey spawnerMobKey = new NamespacedKey(HeadDrop.getInstance(), "spawner_mob");
    private final Map<UUID, Double> preDeathHealthRatios = new ConcurrentHashMap<>();
    private final EntityHeadResolver headResolver = new EntityHeadResolver(preDeathHealthRatios);
    private final boolean worldGuardEnabled;

    public EntityDeath() {
        populateEntityActions();
        this.worldGuardEnabled = Bukkit.getPluginManager().isPluginEnabled("WorldGuard")
                && config.getBoolean("Config.WorldGuard-Integration", true);
        HeadDropAPI.integrateWithEntityDeath(this);
    }

    public void populateEntityActions() {
        entityActions.clear();
        for (Map.Entry<EntityType, Function<LivingEntity, ItemStack>> entry : headResolver.buildResolvers().entrySet()) {
            EntityType type = entry.getKey();
            Function<LivingEntity, ItemStack> resolver = entry.getValue();
            String configKey = type.name().equals("SNOWMAN") ? "SNOW_GOLEM" : type.name();
            Material vanillaHead = VANILLA_HEAD_DROPS.get(type);

            entityActions.put(type, event -> {
                if (type == EntityType.PLAYER && !event.getEntity().hasPermission("headdrop.player")) {
                    return;
                }
                if (vanillaHead != null) {
                    event.getDrops().removeIf(item -> item.getType() == vanillaHead);
                }
                handleEntityDrop(event, configKey, () -> resolver.apply(event.getEntity()));
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntitySpawn(CreatureSpawnEvent event) {
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER
                && config.getBoolean("Config.Nerf-Spawner")) {
            event.getEntity().getPersistentDataContainer().set(spawnerMobKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof IronGolem) && !(event.getEntity() instanceof Wither)) {
            return;
        }
        LivingEntity living = (LivingEntity) event.getEntity();
        if (event.getFinalDamage() >= living.getHealth()) {
            var attr = living.getAttribute(Attribute.MAX_HEALTH);
            double maxHealth = attr != null ? attr.getValue() : (living instanceof Wither ? 300.0 : 100.0);
            if (maxHealth > 0) {
                if (preDeathHealthRatios.size() > 1024) {
                    preDeathHealthRatios.clear();
                }
                preDeathHealthRatios.put(living.getUniqueId(), living.getHealth() / maxHealth);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void entityDropHeadEvent(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        UUID entityId = entity.getUniqueId();

        try {
            Player killer = entity.getKiller();
            if (!canProcessDrop(entity, killer)) {
                return;
            }

            Consumer<EntityDeathEvent> action = entityActions.get(entity.getType());
            if (action == null) {
                return;
            }

            ActionContext.setLootBonus(calculateLootBonus(killer));
            try {
                action.accept(event);
            } finally {
                ActionContext.clearLootBonus();
            }
        } finally {
            preDeathHealthRatios.remove(entityId);
        }
    }

    private boolean canProcessDrop(LivingEntity entity, Player killer) {
        String configKey = entity.getType().name().equals("SNOWMAN") ? "SNOW_GOLEM" : entity.getType().name();
        if (!config.getBoolean(configKey + ".Drop")) {
            return false;
        }
        if (config.getBoolean("Config.Nerf-Spawner")
                && entity.getPersistentDataContainer().has(spawnerMobKey, PersistentDataType.BYTE)) {
            return false;
        }
        if (!isDropAllowed(entity, killer)) {
            return false;
        }
        return !worldGuardEnabled || WorldGuardSupport.canDrop(entity.getLocation());
    }

    private double calculateLootBonus(Player killer) {
        if (killer == null) {
            return 0;
        }
        double bonus = 0;
        if (config.getBoolean("Config.Enable-Looting")) {
            bonus += killer.getInventory().getItemInMainHand().getEnchantmentLevel(LOOTING_ENCHANTMENT);
        }
        if (config.getBoolean("Config.Enable-Perm-Chance")) {
            for (int i = 100; i >= 1; i--) {
                if (killer.hasPermission(CHANCE_PERMISSIONS[i])) {
                    bonus += i;
                    break;
                }
            }
        }
        return bonus;
    }

    private boolean isDropAllowed(LivingEntity entity, Player killer) {
        if (!config.getBoolean("Config.Baby-HeadDrop")
                && entity instanceof Ageable ageable
                && !ageable.isAdult()) {
            return false;
        }

        if (config.getBoolean("Require-Weapon.Enable")) {
            List<String> requiredWeapons = config.getStringList("Require-Weapon.Weapons");
            if (requiredWeapons == null || requiredWeapons.isEmpty() || killer == null) {
                return false;
            }
            String weaponName = killer.getInventory().getItemInMainHand().getType().name();
            boolean weaponMatches = requiredWeapons.stream()
                    .filter(Objects::nonNull)
                    .map(s -> s.toUpperCase(Locale.ROOT))
                    .anyMatch(weaponName::equals);
            if (!weaponMatches) {
                return false;
            }
        }

        if (config.getBoolean("Config.Require-Killer-Player") && killer == null) {
            return false;
        }

        if (killer != null && !killer.hasPermission("headdrop.killer")) {
            return false;
        }

        return !config.getStringList("Config.Disable-Worlds")
                .contains(entity.getWorld().getName());
    }

    protected void handleEntityDrop(EntityDeathEvent event, String entityType, Supplier<ItemStack> itemSupplier) {
        float baseChance = config.getFloat(entityType + ".Chance");
        float totalChance = Math.min(baseChance + (float) ActionContext.getLootBonus(), 100.0F);
        if (ThreadLocalRandom.current().nextFloat() * 100.0F > totalChance) {
            return;
        }

        Player killer = event.getEntity().getKiller();
        ItemStack headItem = itemSupplier.get();
        if (headItem == null) {
            return;
        }

        HeadDropEvent headDropEvent = new HeadDropEvent(killer, event.getEntity(), headItem);
        Bukkit.getPluginManager().callEvent(headDropEvent);
        if (headDropEvent.isCancelled()) {
            return;
        }

        ItemStack finalHead = headDropEvent.getHeadItem();
        if (finalHead == null) {
            return;
        }

        itemUtils.addLore(finalHead, config.getStringList("Lores"), killer);
        event.getDrops().add(finalHead);

        if (killer != null) {
            if (config.getBoolean("Bot.Enable")) {
                sendEmbedMessage(killer, event.getEntity());
            }
            updateDatabase(killer, config.getInt(entityType + ".Point"));
        }
    }

    private void updateDatabase(Player player, int point) {
        if (!config.getBoolean("Database.Enable")) {
            return;
        }

        final String uuid = player.getUniqueId().toString();
        final String playerName = player.getName();
        final boolean useUuid = config.getBoolean("Database.Online");

        HeadDrop.getInstance().runAsync(() -> {
            var db = HeadDrop.getInstance().getDatabase();
            if (db == null) return;
            if (useUuid) {
                int currentCount = db.getDataByUuid(uuid);
                db.updateDataByUuid(uuid, playerName, currentCount + point);
            } else {
                int currentCount = db.getDataByName(playerName);
                db.updateDataByName(playerName, currentCount + point);
            }
        });
    }

    private void sendEmbedMessage(Player killer, LivingEntity entity) {
        if (!config.getBoolean("Bot.Enable") || killer == null) {
            return;
        }

        String killerName = killer.getName();
        String mobName = entity.getName();
        String weaponName = killer.getInventory().getItemInMainHand().getType().toString();

        String title = formatBotText("Bot.Title", killerName, mobName, weaponName);
        String description = formatBotText("Bot.Description", killerName, mobName, weaponName);
        String footer = formatBotText("Bot.Footer", killerName, mobName, weaponName);

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            title = PlaceholderAPI.setPlaceholders(killer, title);
            description = PlaceholderAPI.setPlaceholders(killer, description);
            footer = PlaceholderAPI.setPlaceholders(killer, footer);
        }

        final String finalTitle = title;
        final String finalDescription = description;
        final String finalFooter = footer;

        HeadDrop.getInstance().runAsync(() -> new Embed().msg(finalTitle, finalDescription, finalFooter));
    }

    private String formatBotText(String key, String killer, String mob, String weapon) {
        return config.getString(key, "")
                .replace("{KILLER}", killer)
                .replace("{MOB}", mob)
                .replace("{WEAPON}", weapon);
    }

    public static class ActionContext {
        private static final ThreadLocal<Double> lootBonus = new ThreadLocal<>();

        public static void setLootBonus(double bonus) {
            lootBonus.set(bonus);
        }

        public static double getLootBonus() {
            Double bonus = lootBonus.get();
            return bonus != null ? bonus : 0;
        }

        public static void clearLootBonus() {
            lootBonus.remove();
        }
    }

    public void registerCustomDropHandler(EntityType type, Consumer<EntityDeathEvent> handler) {
        entityActions.put(type, handler);
    }

    public void removeCustomDropHandler(EntityType type) {
        entityActions.remove(type);
    }

    public double getCurrentLootBonus() {
        return ActionContext.getLootBonus();
    }

    public void awardPoints(Player player, int points) {
        updateDatabase(player, points);
    }
}
