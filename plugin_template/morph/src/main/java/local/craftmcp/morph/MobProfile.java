package local.craftmcp.morph;

import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Slime;

/** Stats and sounds of a mob type, read once from a short-lived template entity. */
final class MobProfile {
    final EntityType type;
    final double attackDamage;
    final Material weapon;
    final Sound hurtSound;
    final Sound deathSound;
    final Sound ambientSound;
    final Sound stepSound;

    private MobProfile(EntityType type, double attackDamage, Material weapon,
                       Sound hurtSound, Sound deathSound, Sound ambientSound, Sound stepSound) {
        this.type = type;
        this.attackDamage = attackDamage;
        this.weapon = weapon;
        this.hurtSound = hurtSound;
        this.deathSound = deathSound;
        this.ambientSound = ambientSound;
        this.stepSound = stepSound;
    }

    /** Spawns the mob for an instant (it is removed in the same tick, so no client ever sees it). */
    static MobProfile capture(Location at, EntityType type) {
        Class<? extends Entity> entityClass = type.getEntityClass();
        if (entityClass == null) return null;
        Entity entity;
        try {
            entity = at.getWorld().spawn(at, entityClass, false, spawned -> {
                spawned.setSilent(true);
                spawned.setPersistent(false);
                if (spawned instanceof Mob mob) mob.setAI(false);
                if (spawned instanceof Slime slime) slime.setSize(2);
            });
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return null;
        }
        try {
            if (!(entity instanceof LivingEntity living)) return null;
            Material weapon = defaultWeapon(type);
            AttributeInstance attack = living.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE);
            double damage = attack == null ? 1.0 : attack.getBaseValue() + weaponBonus(weapon);
            Sound ambient = living instanceof Mob mob ? mob.getAmbientSound() : null;
            return new MobProfile(type, damage, weapon, living.getHurtSound(), living.getDeathSound(), ambient, stepSound(type));
        } finally {
            entity.remove();
        }
    }

    /** The item the mob normally holds; shown to other players. */
    static Material defaultWeapon(EntityType type) {
        return switch (type) {
            case SKELETON, STRAY, ILLUSIONER -> Material.BOW;
            case WITHER_SKELETON -> Material.STONE_SWORD;
            case PILLAGER, PIGLIN -> Material.CROSSBOW;
            case PIGLIN_BRUTE -> Material.GOLDEN_AXE;
            case VINDICATOR -> Material.IRON_AXE;
            case DROWNED -> Material.TRIDENT;
            case ZOMBIFIED_PIGLIN -> Material.GOLDEN_SWORD;
            case VEX -> Material.IRON_SWORD;
            default -> null;
        };
    }

    /** Melee bonus of the held weapon (vanilla attribute modifiers). Ranged weapons add nothing. */
    private static double weaponBonus(Material weapon) {
        if (weapon == null) return 0;
        return switch (weapon) {
            case STONE_SWORD -> 4;
            case IRON_SWORD -> 5;
            case GOLDEN_SWORD -> 3;
            case IRON_AXE -> 8;
            case GOLDEN_AXE -> 6;
            default -> 0;
        };
    }

    private static Sound stepSound(EntityType type) {
        String name = switch (type) {
            case SNOWMAN -> "SNOW_GOLEM";
            case MUSHROOM_COW -> "COW";
            default -> type.name();
        };
        try {
            return Sound.valueOf("ENTITY_" + name.toUpperCase(Locale.ROOT) + "_STEP");
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
