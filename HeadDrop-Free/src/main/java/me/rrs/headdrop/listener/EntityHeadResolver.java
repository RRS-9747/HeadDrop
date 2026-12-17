package me.rrs.headdrop.listener;

import me.rrs.headdrop.database.EntityHead;
import me.rrs.headdrop.util.SkullCreator;
import org.bukkit.DyeColor;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * Resolves the appropriate head {@link ItemStack} for any supported {@link LivingEntity},
 * including mob variants and states.
 */
final class EntityHeadResolver {

    private static final Map<Class<?>, Optional<Method>> VARIANT_METHOD_CACHE = new ConcurrentHashMap<>();

    private static final Map<String, EntityHead> TROPICAL_FISH_HEADS = Map.ofEntries(
            Map.entry("STRIPEY_ORANGE_GRAY", EntityHead.TROPICAL_FISH_ANEMONE),
            Map.entry("FLOPPER_GRAY_GRAY", EntityHead.TROPICAL_FISH_BLACK_TANG),
            Map.entry("FLOPPER_GRAY_BLUE", EntityHead.TROPICAL_FISH_BLUE_TANG),
            Map.entry("CLAYFISH_WHITE_GRAY", EntityHead.TROPICAL_FISH_BUTTERFLYFISH),
            Map.entry("SUNSTREAK_BLUE_GRAY", EntityHead.TROPICAL_FISH_CICHLID),
            Map.entry("KOB_ORANGE_WHITE", EntityHead.TROPICAL_FISH_CLOWNFISH),
            Map.entry("SPOTTY_PINK_LIGHT_BLUE", EntityHead.TROPICAL_FISH_COTTON_CANDY_BETTA),
            Map.entry("BLOCKFISH_PURPLE_YELLOW", EntityHead.TROPICAL_FISH_DOTTYBACK),
            Map.entry("CLAYFISH_WHITE_RED", EntityHead.TROPICAL_FISH_EMPEROR_RED_SNAPPER),
            Map.entry("SPOTTY_WHITE_YELLOW", EntityHead.TROPICAL_FISH_GOATFISH),
            Map.entry("GLITTER_WHITE_GRAY", EntityHead.TROPICAL_FISH_MOORISH_IDOL),
            Map.entry("CLAYFISH_WHITE_ORANGE", EntityHead.TROPICAL_FISH_ORNATE_BUTTERFLYFISH),
            Map.entry("DASHER_CYAN_PINK", EntityHead.TROPICAL_FISH_PARROTFISH),
            Map.entry("BRINELY_LIME_LIGHT_BLUE", EntityHead.TROPICAL_FISH_QUEEN_ANGELFISH),
            Map.entry("BETTY_RED_WHITE", EntityHead.TROPICAL_FISH_RED_CICHLID),
            Map.entry("SNOOPER_GRAY_RED", EntityHead.TROPICAL_FISH_RED_LIPPED_BLENNY),
            Map.entry("BLOCKFISH_RED_WHITE", EntityHead.TROPICAL_FISH_RED_SNAPPER),
            Map.entry("FLOPPER_WHITE_YELLOW", EntityHead.TROPICAL_FISH_THREADFIN),
            Map.entry("KOB_RED_WHITE", EntityHead.TROPICAL_FISH_TOMATO_CLOWNFISH),
            Map.entry("SUNSTREAK_GRAY_WHITE", EntityHead.TROPICAL_FISH_TRIGGERFISH),
            Map.entry("DASHER_CYAN_YELLOW", EntityHead.TROPICAL_FISH_YELLOWTAIL_PARROTFISH),
            Map.entry("FLOPPER_YELLOW_YELLOW", EntityHead.TROPICAL_FISH_YELLOW_TANG)
    );

    private static final EntityHead[] SIMPLE_HEADS = {
            EntityHead.ALLAY, EntityHead.ARMADILLO, EntityHead.BAT, EntityHead.BLAZE,
            EntityHead.BREEZE, EntityHead.CAMEL, EntityHead.CAMEL_HUSK, EntityHead.CAVE_SPIDER,
            EntityHead.COD, EntityHead.CREAKING, EntityHead.DOLPHIN, EntityHead.DONKEY,
            EntityHead.DROWNED, EntityHead.ELDER_GUARDIAN, EntityHead.ENDERMITE,
            EntityHead.EVOKER, EntityHead.FROSTBITE, EntityHead.GIANT, EntityHead.GLOW_SQUID, EntityHead.GUARDIAN,
            EntityHead.HOGLIN, EntityHead.HUSK, EntityHead.ILLUSIONER, EntityHead.MULE,
            EntityHead.NAUTILUS, EntityHead.PARCHED, EntityHead.PHANTOM, EntityHead.PIGLIN,
            EntityHead.PIGLIN_BRUTE, EntityHead.PILLAGER, EntityHead.POLAR_BEAR, EntityHead.PUFFERFISH,
            EntityHead.RAVAGER, EntityHead.SALMON, EntityHead.SILVERFISH, EntityHead.SKELETON_HORSE,
            EntityHead.SLIME, EntityHead.SNIFFER, EntityHead.SPIDER, EntityHead.SQUID,
            EntityHead.STRAY, EntityHead.SULFUR_CUBE, EntityHead.TADPOLE, EntityHead.TURTLE,
            EntityHead.VINDICATOR, EntityHead.WANDERING_TRADER, EntityHead.WARDEN, EntityHead.WITCH,
            EntityHead.ZOGLIN, EntityHead.ZOMBIE_HORSE, EntityHead.ZOMBIFIED_PIGLIN
    };

    private final Map<UUID, Double> preDeathHealthRatios;

    EntityHeadResolver(Map<UUID, Double> preDeathHealthRatios) {
        this.preDeathHealthRatios = preDeathHealthRatios;
    }

    Map<EntityType, Function<LivingEntity, ItemStack>> buildResolvers() {
        Map<EntityType, Function<LivingEntity, ItemStack>> resolvers = new EnumMap<>(EntityType.class);

        // Simple 1:1 mob heads (entityType name == EntityHead#getName())
        for (EntityHead head : SIMPLE_HEADS) {
            put(resolvers, head.getName(), entity -> head.getSkull());
        }

        // Fixed / special single-head mobs
        put(resolvers, "PLAYER", entity -> SkullCreator.createSkullWithName(entity.getName()));
        put(resolvers, "SKELETON", entity -> EntityHead.SKELETON.getSkull());
        put(resolvers, "WITHER_SKELETON", entity -> EntityHead.WITHER_SKELETON.getSkull());
        put(resolvers, "ZOMBIE", entity -> EntityHead.ZOMBIE.getSkull());
        put(resolvers, "ENDER_DRAGON", entity -> new ItemStack(Material.DRAGON_HEAD));
        put(resolvers, "OCELOT", entity -> EntityHead.OCELOT_WILD_OCELOT.getSkull());

        // Variant & state-aware mobs
        put(resolvers, "CREEPER", entity -> ((Creeper) entity).isPowered()
                ? EntityHead.CREEPER_CHARGED.getSkull() : EntityHead.CREEPER.getSkull());
        put(resolvers, "ENDERMAN", entity -> ((Enderman) entity).isScreaming()
                ? EntityHead.ENDERMAN_SCREAMING.getSkull() : EntityHead.ENDERMAN.getSkull());
        put(resolvers, "BEE", this::resolveBee);
        put(resolvers, "PANDA", entity -> EntityHead.getGenericSkull("PANDA", ((Panda) entity).getMainGene().name()));
        put(resolvers, "MOOSHROOM", entity -> ((MushroomCow) entity).getVariant() == MushroomCow.Variant.BROWN
                ? EntityHead.MUSHROOM_COW_BROWN.getSkull() : EntityHead.MUSHROOM_COW_RED.getSkull());
        put(resolvers, "VILLAGER", this::resolveVillager);
        put(resolvers, "ZOMBIE_VILLAGER", this::resolveZombieVillager);
        put(resolvers, "PARROT", entity -> EntityHead.getGenericSkull("PARROT", ((Parrot) entity).getVariant().name()));
        put(resolvers, "TROPICAL_FISH", this::resolveTropicalFish);
        put(resolvers, "TRADER_LLAMA", entity -> EntityHead.getGenericSkull("TRADER_LLAMA", ((TraderLlama) entity).getColor().name()));
        put(resolvers, "LLAMA", entity -> EntityHead.getGenericSkull("LLAMA", ((Llama) entity).getColor().name()));
        put(resolvers, "FOX", this::resolveFox);
        put(resolvers, "CAT", this::resolveCat);
        put(resolvers, "AXOLOTL", entity -> EntityHead.getGenericSkull("AXOLOTL", ((Axolotl) entity).getVariant().name()));
        put(resolvers, "HORSE", this::resolveHorse);
        put(resolvers, "SHEEP", this::resolveSheep);
        put(resolvers, "WOLF", this::resolveWolf);
        put(resolvers, "RABBIT", this::resolveRabbit);
        put(resolvers, "STRIDER", this::resolveStrider);
        put(resolvers, "FROG", entity -> resolveClimate(entity, EntityHead.FROG_COLD, EntityHead.FROG_WARM, EntityHead.FROG_TEMPERATE));
        put(resolvers, "CHICKEN", entity -> resolveClimate(entity, EntityHead.CHICKEN_COLD, EntityHead.CHICKEN_WARM, EntityHead.CHICKEN_TEMPERATE));
        put(resolvers, "COW", entity -> resolveClimate(entity, EntityHead.COW_COLD, EntityHead.COW_WARM, EntityHead.COW_TEMPERATE));
        put(resolvers, "PIG", entity -> resolveClimate(entity, EntityHead.PIG_COLD, EntityHead.PIG_WARM, EntityHead.PIG_TEMPERATE));
        put(resolvers, "IRON_GOLEM", this::resolveIronGolem);
        put(resolvers, "MAGMA_CUBE", entity -> ThreadLocalRandom.current().nextBoolean()
                ? EntityHead.MAGMA_CUBE_LAVA_INSIDE.getSkull() : EntityHead.MAGMA_CUBE.getSkull());
        put(resolvers, "SNOW_GOLEM", this::resolveSnowGolem);
        put(resolvers, "SNOWMAN", this::resolveSnowGolem); // Legacy enum name
        put(resolvers, "WITHER", this::resolveWither);
        put(resolvers, "GHAST", entity -> ((Ghast) entity).isCharging()
                ? EntityHead.GHAST_SCREAMING.getSkull() : EntityHead.GHAST.getSkull());
        put(resolvers, "SHULKER", this::resolveShulker);
        put(resolvers, "VEX", entity -> ((Vex) entity).isCharging()
                ? EntityHead.VEX_CHARGING.getSkull() : EntityHead.VEX.getSkull());
        put(resolvers, "GOAT", this::resolveGoat);
        put(resolvers, "BOGGED", entity -> ((Bogged) entity).isSheared()
                ? EntityHead.BOGGED_SHEARED.getSkull() : EntityHead.BOGGED.getSkull());
        put(resolvers, "HAPPY_GHAST", this::resolveHappyGhast);
        put(resolvers, "COPPER_GOLEM", this::resolveCopperGolem);
        put(resolvers, "ZOMBIE_NAUTILUS", entity -> "warm".equals(getVariantKey(entity))
                ? EntityHead.ZOMBIE_NAUTILUS_WARM.getSkull() : EntityHead.ZOMBIE_NAUTILUS_TEMPERATE.getSkull());

        return resolvers;
    }

    private static void put(Map<EntityType, Function<LivingEntity, ItemStack>> map,
                            String typeName,
                            Function<LivingEntity, ItemStack> resolver) {
        try {
            map.put(EntityType.valueOf(typeName), resolver);
        } catch (IllegalArgumentException ignored) {
            // EntityType not present on this server version
        }
    }

    private ItemStack resolveBee(LivingEntity entity) {
        Bee bee = (Bee) entity;
        StringBuilder suffix = new StringBuilder();
        if (bee.hasNectar()) suffix.append("POLLINATED");
        if (bee.getAnger() > 0) appendPart(suffix, "ANGRY");
        if (bee.hasStung()) appendPart(suffix, "STUNG");
        return EntityHead.getGenericSkull("BEE", suffix.toString());
    }

    private ItemStack resolveVillager(LivingEntity entity) {
        Villager villager = (Villager) entity;
        String profession = villager.getProfession().getKey().getKey().toUpperCase(Locale.ROOT);
        if ("NITWIT".equals(profession)) {
            profession = "NONE";
        }
        String biome = villager.getVillagerType().getKey().getKey().toUpperCase(Locale.ROOT);
        return EntityHead.getVillagerSkull(profession, biome);
    }

    private ItemStack resolveZombieVillager(LivingEntity entity) {
        ZombieVillager zv = (ZombieVillager) entity;
        String profession = zv.getVillagerProfession().getKey().getKey().toUpperCase(Locale.ROOT);
        String biome = zv.getVillagerType().getKey().getKey().toUpperCase(Locale.ROOT);
        if ("NITWIT".equals(profession)) {
            try {
                return EntityHead.valueOf("ZOMBIE_VILLAGER_NITWIT_" + biome).getSkull();
            } catch (IllegalArgumentException ignored) {
                profession = "NONE";
            }
        }
        return EntityHead.getZombieVillagerSkull(profession, biome);
    }

    private ItemStack resolveTropicalFish(LivingEntity entity) {
        TropicalFish fish = (TropicalFish) entity;
        String key = fish.getPattern().name() + "_" + fish.getBodyColor().name() + "_" + fish.getPatternColor().name();
        return TROPICAL_FISH_HEADS.getOrDefault(key, EntityHead.TROPICAL_FISH).getSkull();
    }

    private ItemStack resolveFox(LivingEntity entity) {
        Fox fox = (Fox) entity;
        String suffix = fox.getFoxType().name() + (fox.isSleeping() ? "_SLEEPING" : "");
        return EntityHead.getGenericSkull("FOX", suffix);
    }

    private ItemStack resolveCat(LivingEntity entity) {
        Cat cat = (Cat) entity;
        String typeStr;
        try {
            typeStr = cat.getCatType().getKey().getKey().toUpperCase(Locale.ROOT);
        } catch (NoSuchMethodError e) {
            typeStr = cat.getCatType().toString().toUpperCase(Locale.ROOT);
        }
        typeStr = switch (typeStr) {
            case "ALL_BLACK" -> "BLACK";
            case "BLACK" -> "TUXEDO";
            case "RED" -> "GINGER";
            default -> typeStr;
        };
        String collar = cat.isTamed() ? "_" + cat.getCollarColor().name() + "_COLLARED" : "";
        ItemStack skull = EntityHead.getGenericSkull("CAT", typeStr + collar);
        return skull != null ? skull : EntityHead.CAT_TABBY.getSkull();
    }

    private ItemStack resolveSheep(LivingEntity entity) {
        Sheep sheep = (Sheep) entity;
        if ("jeb_".equals(sheep.getName())) {
            return EntityHead.SHEEP_JEB.getSkull();
        }
        DyeColor color = sheep.getColor();
        return EntityHead.getGenericSkull("SHEEP", color != null ? color.name() : "WHITE");
    }

    private ItemStack resolveHorse(LivingEntity entity) {
        Horse horse = (Horse) entity;
        String color = horse.getColor().name();
        Horse.Style style = horse.getStyle();
        if (style != Horse.Style.NONE) {
            try {
                return EntityHead.valueOf("HORSE_" + color + "_" + style.name()).getSkull();
            } catch (IllegalArgumentException ignored) {
            }
        }
        return EntityHead.getGenericSkull("HORSE", color);
    }

    private ItemStack resolveWolf(LivingEntity entity) {
        Wolf wolf = (Wolf) entity;
        String variant;
        try {
            variant = wolf.getVariant().getKey().getKey().toUpperCase(Locale.ROOT);
        } catch (Exception ignored) {
            variant = "PALE";
        }
        if (wolf.isAngry()) {
            return EntityHead.getGenericSkull("WOLF", variant + "_ANGRY");
        }
        if (wolf.isTamed()) {
            return EntityHead.getGenericSkull("WOLF", variant + "_TAME_" + wolf.getCollarColor().name() + "_COLLARED");
        }
        return EntityHead.getGenericSkull("WOLF", variant);
    }

    private ItemStack resolveRabbit(LivingEntity entity) {
        Rabbit rabbit = (Rabbit) entity;
        if ("Toast".equals(rabbit.getName())) {
            return EntityHead.RABBIT_TOAST.getSkull();
        }
        return EntityHead.getGenericSkull("RABBIT", rabbit.getRabbitType().name());
    }

    private ItemStack resolveStrider(LivingEntity entity) {
        Strider strider = (Strider) entity;
        String suffix = (strider.isShivering() ? "COLD" : "WARM") + (strider.hasSaddle() ? "_SADDLED" : "");
        return EntityHead.getGenericSkull("STRIDER", suffix);
    }

    private ItemStack resolveClimate(LivingEntity entity, EntityHead cold, EntityHead warm, EntityHead temperate) {
        String variant = getVariantKey(entity);
        if ("cold".equals(variant)) return cold.getSkull();
        if ("warm".equals(variant)) return warm.getSkull();
        return temperate.getSkull();
    }

    private ItemStack resolveIronGolem(LivingEntity entity) {
        IronGolem golem = (IronGolem) entity;
        Double recorded = preDeathHealthRatios.get(golem.getUniqueId());
        double healthPercent;
        if (recorded != null) {
            healthPercent = recorded;
        } else {
            var attr = golem.getAttribute(Attribute.MAX_HEALTH);
            double maxHealth = attr != null ? attr.getValue() : 100.0;
            healthPercent = maxHealth > 0 ? golem.getHealth() / maxHealth : 0.0;
        }
        if (healthPercent <= 0.25) return EntityHead.IRON_GOLEM_HIGH_CRACKINESS.getSkull();
        if (healthPercent <= 0.50) return EntityHead.IRON_GOLEM_MEDIUM_CRACKINESS.getSkull();
        if (healthPercent <= 0.75) return EntityHead.IRON_GOLEM_LOW_CRACKINESS.getSkull();
        return EntityHead.IRON_GOLEM_FULL_HEALTH.getSkull();
    }

    private ItemStack resolveSnowGolem(LivingEntity entity) {
        Snowman snowman = (Snowman) entity;
        return snowman.isDerp() ? EntityHead.SNOWMAN_DERP.getSkull() : EntityHead.SNOWMAN.getSkull();
    }

    private ItemStack resolveWither(LivingEntity entity) {
        Wither wither = (Wither) entity;
        Double recorded = preDeathHealthRatios.get(wither.getUniqueId());
        boolean armored = recorded != null ? recorded <= 0.5 : wither.isCharged();
        boolean invulnerable = wither.getInvulnerableTicks() > 0;
        if (armored && invulnerable) return EntityHead.WITHER_ARMORED_INVULNERABLE.getSkull();
        if (armored) return EntityHead.WITHER_ARMORED.getSkull();
        if (invulnerable) return EntityHead.WITHER_INVULNERABLE.getSkull();
        return EntityHead.WITHER.getSkull();
    }

    private ItemStack resolveShulker(LivingEntity entity) {
        Shulker shulker = (Shulker) entity;
        StringBuilder suffix = new StringBuilder();
        if (shulker.getColor() != null) {
            suffix.append(shulker.getColor().name());
        }
        BlockFace attached = shulker.getAttachedFace();
        String statePart;
        if (shulker.getPeek() <= 0.0f) {
            statePart = (attached == BlockFace.DOWN || attached == BlockFace.UP) ? "CLOSED" : "CLOSED_SIDEWAYS";
        } else {
            statePart = switch (attached) {
                case UP -> "SIDE_DOWN";
                case NORTH, EAST -> "SIDE_LEFT";
                case SOUTH, WEST -> "SIDE_RIGHT";
                default -> "";
            };
        }
        if (!statePart.isEmpty()) {
            appendPart(suffix, statePart);
        }
        return EntityHead.getGenericSkull("SHULKER", suffix.toString());
    }

    private ItemStack resolveGoat(LivingEntity entity) {
        Goat goat = (Goat) entity;
        StringBuilder suffix = new StringBuilder();
        if (!goat.hasLeftHorn()) suffix.append("NO_LEFT_HORN");
        if (!goat.hasRightHorn()) appendPart(suffix, "NO_RIGHT_HORN");
        if (goat.isScreaming()) appendPart(suffix, "SCREAMING");
        return EntityHead.getGenericSkull("GOAT", suffix.toString());
    }

    private ItemStack resolveHappyGhast(LivingEntity entity) {
        if ((entity instanceof Ageable ageable && !ageable.isAdult())
                || (entity instanceof Zombie zombie && !zombie.isAdult())) {
            return EntityHead.HAPPY_GHAST_BABY.getSkull();
        }
        return EntityHead.HAPPY_GHAST.getSkull();
    }

    private ItemStack resolveCopperGolem(LivingEntity entity) {
        CopperGolem golem = (CopperGolem) entity;
        return switch (golem.getWeatheringState()) {
            case EXPOSED -> EntityHead.COPPER_GOLEM_EXPOSED.getSkull();
            case WEATHERED -> EntityHead.COPPER_GOLEM_WEATHERED.getSkull();
            case OXIDIZED -> EntityHead.COPPER_GOLEM_OXIDIZED.getSkull();
            case UNAFFECTED -> EntityHead.COPPER_GOLEM_UNAFFECTED.getSkull();
        };
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (!sb.isEmpty()) {
            sb.append('_');
        }
        sb.append(part);
    }

    private static String getVariantKey(Object entity) {
        try {
            Optional<Method> cached = VARIANT_METHOD_CACHE.computeIfAbsent(entity.getClass(), cls -> {
                try {
                    return Optional.of(cls.getMethod("getVariant"));
                } catch (NoSuchMethodException e) {
                    return Optional.empty();
                }
            });
            if (cached.isEmpty()) return null;
            Object variant = cached.get().invoke(entity);
            return variant instanceof Keyed keyed ? keyed.getKey().getKey() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
