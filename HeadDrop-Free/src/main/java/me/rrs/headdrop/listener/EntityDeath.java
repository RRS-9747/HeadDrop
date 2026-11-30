package me.rrs.headdrop.listener;

import dev.dejvokep.boostedyaml.YamlDocument;
import me.clip.placeholderapi.PlaceholderAPI;
import me.rrs.headdrop.HeadDrop;
import me.rrs.headdrop.api.HeadDropAPI;
import me.rrs.headdrop.api.HeadDropEvent;
import me.rrs.headdrop.hook.WorldGuardSupport;
import me.rrs.headdrop.util.Embed;
import me.rrs.headdrop.util.ItemUtils;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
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
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public class EntityDeath implements Listener {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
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

    private static final String MULTIPLIER_PERMISSION_PREFIX = "headdrop.multiplier.";

    private record DropModifiers(double lootingLevel, double permBonus, double permMultiplier,
                                 double weaponBonus, double spawnMultiplier, boolean chargedCreeperKill) {}

    private final YamlDocument config = HeadDrop.getInstance().getConfiguration();
    private final Map<EntityType, Consumer<EntityDeathEvent>> entityActions = new EnumMap<>(EntityType.class);
    private final ItemUtils itemUtils = new ItemUtils();
    private final NamespacedKey spawnerMobKey = new NamespacedKey(HeadDrop.getInstance(), "spawner_mob");
    private final NamespacedKey spawnReasonKey = new NamespacedKey(HeadDrop.getInstance(), "spawn_reason");
    private final Map<UUID, Double> preDeathHealthRatios = new ConcurrentHashMap<>();
    private final Map<UUID, Long> playerHeadCooldowns = new ConcurrentHashMap<>();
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
        var pdc = event.getEntity().getPersistentDataContainer();
        if (config.getBoolean("Spawn-Modifiers.Enable", false)) {
            pdc.set(spawnReasonKey, PersistentDataType.STRING, event.getSpawnReason().name());
        }
        if (event.getSpawnReason() == CreatureSpawnEvent.SpawnReason.SPAWNER
                && config.getBoolean("Config.Nerf-Spawner")) {
            pdc.set(spawnerMobKey, PersistentDataType.BYTE, (byte) 1);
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
            boolean chargedCreeperKill = isChargedCreeperKill(entity);
            double spawnMultiplier = getSpawnMultiplier(entity);
            if (spawnMultiplier <= 0.0 && !chargedCreeperKill) {
                return;
            }
            if (!canProcessDrop(entity, killer, chargedCreeperKill)) {
                return;
            }

            Consumer<EntityDeathEvent> action = entityActions.get(entity.getType());
            if (action == null) {
                return;
            }

            DropModifiers modifiers = calculateModifiers(killer, spawnMultiplier, chargedCreeperKill);
            double additiveBonus = (modifiers.lootingLevel() * config.getDouble("Looting.Multiplier", 1.0))
                    + modifiers.permBonus() + modifiers.weaponBonus();
            ActionContext.set(additiveBonus, modifiers);
            try {
                action.accept(event);
            } finally {
                ActionContext.clearLootBonus();
            }
        } finally {
            preDeathHealthRatios.remove(entityId);
        }
    }

    private boolean isChargedCreeperKill(LivingEntity entity) {
        if (!config.getBoolean("Config.Charged-Creeper-Behead", false)) {
            return false;
        }
        return entity.getLastDamageCause() instanceof EntityDamageByEntityEvent dbe
                && dbe.getDamager() instanceof Creeper creeper
                && creeper.isPowered();
    }

    private double getSpawnMultiplier(LivingEntity entity) {
        var pdc = entity.getPersistentDataContainer();
        if (config.getBoolean("Spawn-Modifiers.Enable", false)) {
            String reason = pdc.getOrDefault(spawnReasonKey, PersistentDataType.STRING, "NATURAL");
            double defaultMod = config.getDouble("Spawn-Modifiers.Default", 1.0);
            return Math.max(0.0, config.getDouble("Spawn-Modifiers.Reasons." + reason, defaultMod));
        }
        if (config.getBoolean("Config.Nerf-Spawner") && pdc.has(spawnerMobKey, PersistentDataType.BYTE)) {
            return 0.0;
        }
        return 1.0;
    }

    private boolean canProcessDrop(LivingEntity entity, Player killer, boolean chargedCreeperKill) {
        String configKey = entity.getType().name().equals("SNOWMAN") ? "SNOW_GOLEM" : entity.getType().name();
        if (!config.getBoolean(configKey + ".Drop")) {
            return false;
        }
        if (!isDropAllowed(entity, killer, chargedCreeperKill)) {
            return false;
        }
        if (entity instanceof Player victim && !passesAntiFarmChecks(victim, killer)) {
            return false;
        }
        return !worldGuardEnabled || WorldGuardSupport.canDrop(entity.getLocation());
    }

    private boolean passesAntiFarmChecks(Player victim, Player killer) {
        if (config.getBoolean("Anti-Farm.Block-Same-IP", false) && killer != null) {
            if (killer.getUniqueId().equals(victim.getUniqueId())) {
                return false;
            }
            String killerIp = getHostAddress(killer.getAddress());
            String victimIp = getHostAddress(victim.getAddress());
            if (killerIp != null && killerIp.equals(victimIp)) {
                return false;
            }
        }

        long cooldownSeconds = config.getLong("Anti-Farm.Player-Cooldown-Seconds", 0L);
        if (cooldownSeconds > 0) {
            Long lastDrop = playerHeadCooldowns.get(victim.getUniqueId());
            if (lastDrop != null && (System.currentTimeMillis() - lastDrop) < cooldownSeconds * 1000L) {
                return false;
            }
        }
        return true;
    }

    private static String getHostAddress(InetSocketAddress addr) {
        return (addr != null && addr.getAddress() != null) ? addr.getAddress().getHostAddress() : null;
    }

    private DropModifiers calculateModifiers(Player killer, double spawnMultiplier, boolean chargedCreeperKill) {
        if (killer == null) {
            return new DropModifiers(0, 0, 1.0, 0, spawnMultiplier, chargedCreeperKill);
        }

        ItemStack weapon = killer.getInventory().getItemInMainHand();
        double lootingLevel = 0;
        if (config.getBoolean("Config.Enable-Looting")) {
            lootingLevel = weapon.getEnchantmentLevel(LOOTING_ENCHANTMENT);
        }

        double permBonus = 0;
        if (config.getBoolean("Config.Enable-Perm-Chance")) {
            for (int i = 100; i >= 1; i--) {
                if (killer.hasPermission(CHANCE_PERMISSIONS[i])) {
                    permBonus = i;
                    break;
                }
            }
        }

        double permMultiplier = 1.0;
        if (config.getBoolean("Config.Enable-Perm-Multiplier", false)) {
            permMultiplier = getPermissionMultiplier(killer);
        }

        double weaponBonus = 0;
        if (config.getBoolean("Weapon-Bonuses.Enable", false) && !weapon.getType().isAir()) {
            weaponBonus = config.getDouble("Weapon-Bonuses.Weapons." + weapon.getType().name(), 0.0);
        }

        return new DropModifiers(lootingLevel, permBonus, permMultiplier, weaponBonus, spawnMultiplier, chargedCreeperKill);
    }

    public static double getPermissionMultiplier(Player player) {
        if (player == null) return 1.0;
        double best = 1.0;
        for (var permInfo : player.getEffectivePermissions()) {
            if (!permInfo.getValue()) continue;
            String perm = permInfo.getPermission().toLowerCase(Locale.ROOT);
            if (!perm.startsWith(MULTIPLIER_PERMISSION_PREFIX)) continue;
            try {
                double val = Double.parseDouble(perm.substring(MULTIPLIER_PERMISSION_PREFIX.length()));
                if (val > best && Double.isFinite(val)) {
                    best = val;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return best;
    }

    private boolean isDropAllowed(LivingEntity entity, Player killer, boolean chargedCreeperKill) {
        if (config.getBoolean("Config.Ignore-NPCs", true) && entity.hasMetadata("NPC")) {
            return false;
        }

        if (!config.getBoolean("Config.Baby-HeadDrop")
                && entity instanceof Ageable ageable
                && !ageable.isAdult()) {
            return false;
        }

        String worldName = entity.getWorld().getName();
        for (String disabledWorld : config.getStringList("Config.Disable-Worlds")) {
            if (disabledWorld != null && disabledWorld.equalsIgnoreCase(worldName)) {
                return false;
            }
        }

        if (killer != null && HeadDrop.getInstance().isHeadDropsDisabled(killer)) {
            return false;
        }

        if (chargedCreeperKill) {
            return true;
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

        return killer == null || killer.hasPermission("headdrop.killer");
    }

    private float computeFinalChance(float baseChance, DropModifiers mod) {
        var boostManager = HeadDrop.getInstance().getBoostManager();
        double boostMult = boostManager != null ? boostManager.getActiveMultiplier() : 1.0;

        if (mod == null) {
            return (float) Math.max(0.0, Math.min((baseChance + ActionContext.getLootBonus()) * boostMult, 100.0));
        }
        if (mod.chargedCreeperKill()) {
            return 100.0F;
        }

        double multiplier = config.getDouble("Looting.Multiplier", 1.0);
        String mode = config.getString("Looting.Mode", "ADDITIVE");
        double chance;
        if ("MULTIPLICATIVE".equalsIgnoreCase(mode)) {
            chance = baseChance * (1.0 + mod.lootingLevel() * multiplier);
        } else {
            chance = baseChance + (mod.lootingLevel() * multiplier);
        }
        chance += mod.permBonus() + mod.weaponBonus();
        chance *= mod.spawnMultiplier() * mod.permMultiplier() * boostMult;
        return (float) Math.max(0.0, Math.min(chance, 100.0));
    }

    protected void handleEntityDrop(EntityDeathEvent event, String entityType, Supplier<ItemStack> itemSupplier) {
        DropModifiers mod = ActionContext.getModifiers();
        float totalChance = computeFinalChance(config.getFloat(entityType + ".Chance"), mod);
        if (totalChance <= 0.0F || ThreadLocalRandom.current().nextFloat() * 100.0F > totalChance) {
            return;
        }

        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        ItemStack headItem = itemSupplier.get();
        if (headItem == null) {
            return;
        }

        HeadDropEvent headDropEvent = new HeadDropEvent(killer, victim, headItem);
        Bukkit.getPluginManager().callEvent(headDropEvent);
        if (headDropEvent.isCancelled()) {
            return;
        }

        ItemStack finalHead = headDropEvent.getHeadItem();
        if (finalHead == null) {
            return;
        }

        itemUtils.addLore(finalHead, config.getStringList("Lores"), killer, victim);

        if (config.getBoolean("Config.Drop-To-Inventory", false) && killer != null) {
            ItemStack toGive = finalHead.clone();
            HeadDrop.getInstance().runForPlayer(killer, () ->
                    killer.getInventory().addItem(toGive).values()
                            .forEach(left -> killer.getWorld().dropItem(killer.getLocation(), left)));
        } else {
            event.getDrops().add(finalHead);
        }

        if (victim instanceof Player && config.getLong("Anti-Farm.Player-Cooldown-Seconds", 0L) > 0) {
            if (playerHeadCooldowns.size() > 2048) {
                playerHeadCooldowns.clear();
            }
            playerHeadCooldowns.put(victim.getUniqueId(), System.currentTimeMillis());
        }

        broadcastBeheadMessage(killer, victim, mod != null && mod.chargedCreeperKill());

        if (killer != null) {
            if (config.getBoolean("Bot.Enable")) {
                sendEmbedMessage(killer, victim);
            }
            updateDatabase(killer, config.getInt(entityType + ".Point"), headDropEvent.getHeadVariant());
        }
    }

    private void broadcastBeheadMessage(Player killer, LivingEntity victim, boolean chargedCreeperKill) {
        if (!config.getBoolean("Behead-Message.Enable", false)) {
            return;
        }
        if (config.getBoolean("Behead-Message.Players-Only", true) && !(victim instanceof Player)) {
            return;
        }
        if (killer != null && killer.hasPermission("headdrop.silentbehead")) {
            return;
        }

        String template = config.getString("Behead-Message.Format",
                "<gold>[HeadDrop]</gold> <yellow>{KILLER}</yellow> <gray>beheaded</gray> <red>{VICTIM}</red> <gray>using</gray> <aqua>{WEAPON}</aqua><gray>!</gray>");
        if (template.isBlank()) {
            return;
        }

        String killerName = killer != null ? killer.getName()
                : (chargedCreeperKill ? "Charged Creeper" : "Environment");
        String victimName = victim.getName();

        Component weaponComponent;
        if (killer != null) {
            ItemStack weapon = killer.getInventory().getItemInMainHand();
            if (!weapon.getType().isAir()) {
                Component itemLabel = (weapon.hasItemMeta() && weapon.getItemMeta().hasDisplayName()
                        && weapon.getItemMeta().displayName() != null)
                        ? weapon.getItemMeta().displayName()
                        : Component.text(formatMaterialName(weapon.getType()));
                weaponComponent = itemLabel.hoverEvent(weapon.asHoverEvent());
            } else {
                weaponComponent = Component.text("Fist");
            }
        } else {
            weaponComponent = Component.text(chargedCreeperKill ? "Explosion" : "Environment");
        }

        String normalized = template
                .replace("{KILLER}", "<killer>")
                .replace("{VICTIM}", "<victim>")
                .replace("{WEAPON}", "<weapon>");

        Component message = MINI_MESSAGE.deserialize(normalized,
                Placeholder.unparsed("killer", killerName),
                Placeholder.unparsed("victim", victimName),
                Placeholder.component("weapon", weaponComponent));
        HeadDrop plugin = HeadDrop.getInstance();
        Bukkit.getConsoleSender().sendMessage(message);
        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (!plugin.isBeheadMessagesMuted(recipient)) {
                recipient.sendMessage(message);
            }
        }
    }

    private static String formatMaterialName(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    private void updateDatabase(Player player, int point) {
        updateDatabase(player, point, null);
    }

    private void updateDatabase(Player player, int point, String headVariant) {
        if (!config.getBoolean("Database.Enable")) {
            return;
        }

        final UUID playerUuid = player.getUniqueId();
        final String uuid = playerUuid.toString();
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
            if (headVariant != null && !headVariant.isBlank()) {
                db.recordCollectedHead(playerUuid, headVariant);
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
        private static final ThreadLocal<DropModifiers> modifiers = new ThreadLocal<>();

        public static void setLootBonus(double bonus) {
            lootBonus.set(bonus);
        }

        static void set(double bonus, DropModifiers dropModifiers) {
            lootBonus.set(bonus);
            modifiers.set(dropModifiers);
        }

        public static double getLootBonus() {
            Double bonus = lootBonus.get();
            return bonus != null ? bonus : 0;
        }

        static DropModifiers getModifiers() {
            return modifiers.get();
        }

        public static void clearLootBonus() {
            lootBonus.remove();
            modifiers.remove();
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
