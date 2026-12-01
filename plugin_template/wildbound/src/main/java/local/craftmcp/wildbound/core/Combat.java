package local.craftmcp.wildbound.core;

import local.craftmcp.wildbound.WB;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Shared targeting and damage rules for skills, spells and events (PvP, NPC and pet safety). */
public final class Combat {
    /** True while Wildbound applies ability damage, so melee bonuses are not stacked on top. */
    public static boolean abilityDamage = false;
    public static boolean pvpAbilities = false;
    public static boolean protectVillagers = true;

    private Combat() {}

    public static boolean isProtected(Entity e) {
        if (e instanceof ArmorStand || e instanceof Display || e instanceof Interaction) return true;
        if (e.getPersistentDataContainer().has(Keys.NPC, PersistentDataType.STRING)) return true;
        String ev = e.getPersistentDataContainer().get(Keys.EVENT_ENTITY, PersistentDataType.STRING);
        return "static".equals(ev);
    }

    public static boolean canHarm(Player caster, Entity target) {
        if (!(target instanceof LivingEntity le) || target.equals(caster) || le.isDead() || !le.isValid()) return false;
        if (isProtected(target)) return false;
        if (protectVillagers && (target instanceof Villager || target instanceof WanderingTrader || target instanceof IronGolem))
            return false;
        if (target instanceof Tameable t && t.isTamed() && t.getOwner() != null
                && Objects.equals(t.getOwner().getUniqueId(), caster.getUniqueId())) return false;
        if (target instanceof Player tp) {
            if (!pvpAbilities || !caster.getWorld().getPVP()) return false;
            if (tp.getGameMode() == GameMode.CREATIVE || tp.getGameMode() == GameMode.SPECTATOR) return false;
            if (WB.guilds != null && WB.guilds.sameGuild(caster.getUniqueId(), tp.getUniqueId())) return false;
        }
        return true;
    }

    /** Applies ability damage attributed to the caster (so protection plugins and kill credit work). */
    public static void damage(Player caster, LivingEntity target, double amount) {
        if (amount <= 0) return;
        abilityDamage = true;
        try {
            target.damage(amount, caster);
        } finally {
            abilityDamage = false;
        }
    }

    public static List<LivingEntity> around(Player caster, Location center, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        if (center.getWorld() == null) return out;
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (e.getLocation().distanceSquared(center) <= radius * radius && canHarm(caster, e)) out.add((LivingEntity) e);
            if (out.size() >= 24) break;
        }
        return out;
    }

    /** First harmable entity along the caster's view, stopping at solid blocks. */
    public static LivingEntity lookTarget(Player caster, double range) {
        Location eye = caster.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = caster.getWorld().rayTrace(eye, dir, range, FluidCollisionMode.NEVER, true, 0.6,
                e -> canHarm(caster, e));
        if (r != null && r.getHitEntity() instanceof LivingEntity le) return le;
        return null;
    }

    /** Point the caster is looking at (block hit or max range). */
    public static Location lookPoint(Player caster, double range) {
        Location eye = caster.getEyeLocation();
        RayTraceResult r = caster.getWorld().rayTrace(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true, 0.3,
                e -> canHarm(caster, e));
        if (r == null) return eye.clone().add(eye.getDirection().multiply(range));
        return r.getHitPosition().toLocation(caster.getWorld());
    }
}
