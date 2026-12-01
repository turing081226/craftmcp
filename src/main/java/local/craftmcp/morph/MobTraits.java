package local.craftmcp.morph;

import java.util.List;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** Static per-mob data: movement traits, immunities, and ability descriptions. */
final class MobTraits {
    private MobTraits() {
    }

    static boolean canFly(EntityType type) {
        return switch (type) {
            case ALLAY, BAT, BEE, BLAZE, ENDER_DRAGON, GHAST, PARROT, PHANTOM, VEX, WITHER -> true;
            default -> false;
        };
    }

    /** Player fly speed (vanilla default is 0.1). */
    static float flySpeed(EntityType type) {
        return switch (type) {
            case GHAST -> 0.05f;
            case BLAZE, BEE -> 0.07f;
            case BAT, PARROT, ALLAY -> 0.08f;
            case PHANTOM, VEX -> 0.12f;
            case ENDER_DRAGON -> 0.15f;
            default -> 0.1f;
        };
    }

    static boolean fireImmune(EntityType type) {
        return switch (type) {
            case BLAZE, GHAST, MAGMA_CUBE, STRIDER, WITHER_SKELETON, WITHER, ZOMBIFIED_PIGLIN, ZOGLIN, ENDER_DRAGON -> true;
            default -> false;
        };
    }

    /** Water mobs and undead mobs do not drown in vanilla. */
    static boolean breathesUnderwater(EntityType type) {
        return switch (type) {
            case AXOLOTL, COD, ELDER_GUARDIAN, FROG, GLOW_SQUID, GUARDIAN, PUFFERFISH, SALMON, SQUID, TADPOLE,
                    TROPICAL_FISH, TURTLE,
                    DROWNED, HUSK, PHANTOM, SKELETON, SKELETON_HORSE, STRAY, WITHER, WITHER_SKELETON, ZOGLIN,
                    ZOMBIE, ZOMBIE_HORSE, ZOMBIE_VILLAGER, ZOMBIFIED_PIGLIN -> true;
            default -> false;
        };
    }

    static boolean ignoresFallDamage(EntityType type) {
        return canFly(type) || type == EntityType.CHICKEN;
    }

    static boolean climbsWalls(EntityType type) {
        return type == EntityType.SPIDER || type == EntityType.CAVE_SPIDER;
    }

    static List<PotionEffect> passiveEffects(EntityType type) {
        return switch (type) {
            case CHICKEN -> List.of(hidden(PotionEffectType.SLOW_FALLING, 0));
            case SLIME -> List.of(hidden(PotionEffectType.JUMP, 0));
            case MAGMA_CUBE -> List.of(hidden(PotionEffectType.JUMP, 2));
            case RABBIT, GOAT, FROG -> List.of(hidden(PotionEffectType.JUMP, 1));
            case DOLPHIN -> List.of(hidden(PotionEffectType.DOLPHINS_GRACE, 0));
            default -> List.of();
        };
    }

    private static PotionEffect hidden(PotionEffectType type, int amplifier) {
        return new PotionEffect(type, PotionEffect.INFINITE_DURATION, amplifier, false, false, true);
    }

    static boolean isHostile(EntityType type) {
        Class<?> entityClass = type.getEntityClass();
        return entityClass != null && Enemy.class.isAssignableFrom(entityClass);
    }

    /** Description of the F / right-click ability, or null if the mob has none. */
    static String primaryHelp(EntityType type) {
        return switch (type) {
            case SKELETON -> "shoot an arrow";
            case STRAY -> "shoot a slowness arrow";
            case ILLUSIONER -> "shoot an arrow";
            case PILLAGER, PIGLIN -> "fire a crossbow bolt";
            case DROWNED -> "throw a trident";
            case BLAZE -> "fire 3 fireballs in a burst";
            case GHAST -> "charge and spit an explosive fireball";
            case WITHER -> "fire a wither skull";
            case ENDER_DRAGON -> "spit a dragon fireball";
            case SNOWMAN -> "throw a snowball";
            case LLAMA, TRADER_LLAMA -> "spit";
            case WITCH -> "throw a splash potion (chosen like a real witch)";
            case SHULKER -> "fire a homing bullet at the aimed target";
            case EVOKER -> "summon a line of evoker fangs";
            case ENDERMAN -> "teleport to the block you look at";
            case WARDEN -> "charge a sonic boom (passes through walls)";
            case GUARDIAN, ELDER_GUARDIAN -> "lock a laser beam on the aimed target";
            case CREEPER -> "ignite and explode";
            case GOAT -> "ram forward";
            case CAMEL -> "dash";
            case RAVAGER -> "roar and knock back nearby mobs";
            case PUFFERFISH -> "puff up and poison nearby mobs";
            default -> null;
        };
    }

    /** Description of the sneak + F ability, or null if the mob has none. */
    static String secondaryHelp(EntityType type) {
        return switch (type) {
            case WITHER -> "fire a blue (charged) wither skull";
            case ENDER_DRAGON -> "beat wings to knock back nearby mobs";
            case WITCH -> "drink a healing potion";
            case EVOKER -> "summon a ring of fangs around you";
            case ELDER_GUARDIAN -> "curse nearby players with mining fatigue";
            case ILLUSIONER -> "blind the aimed target";
            default -> null;
        };
    }
}
