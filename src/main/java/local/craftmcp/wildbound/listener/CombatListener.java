package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Combat;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.skill.SkillEffects;
import local.craftmcp.wildbound.skill.SkillService;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Wolf;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Applies combat stats from the central stat sheet: melee / bow / animal / execute damage, critical
 * hits, dodge, damage reduction, fall reduction, plus triggered skills (Heavy Strike, Counterattack,
 * Combat Reflex) and the Iron Will lethal save.
 */
public final class CombatListener implements Listener {
    private final Map<UUID, Long> ironWillReady = new HashMap<>();
    private final Map<UUID, Long> lowHpSince = new HashMap<>();

    private static double rand() { return ThreadLocalRandom.current().nextDouble(); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        Entity damager = e.getDamager();
        Player attacker = null;
        boolean ranged = false;
        if (damager instanceof Player p) attacker = p;
        else if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            attacker = p;
            ranged = true;
        }
        // tamed wolves of a Beast Friend hit harder
        if (damager instanceof Wolf w && w.isTamed() && w.getOwner() instanceof Player owner && WB.stats.flag(owner, "beast_friend")) {
            e.setDamage(e.getDamage() * 1.25);
        }
        if (attacker == null) return;
        PlayerProfile prof = WB.profiles.get(attacker);
        if (prof == null) return;
        WB.stats.markCombat(attacker);
        if (victim instanceof Player) WB.stats.markCombat((Player) victim);
        if (Combat.abilityDamage) return; // spell/skill damage already scaled by spell power

        double mult = 1.0;
        if (ranged) mult += damager instanceof AbstractArrow ? WB.stats.get(attacker, "bow_damage") : 0;
        else mult += WB.stats.get(attacker, "melee_damage");
        if (victim instanceof Animals) mult += WB.stats.get(attacker, "animal_damage");
        AttributeInstance vmax = victim.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (vmax != null && victim.getHealth() <= vmax.getValue() * 0.3) mult += WB.stats.get(attacker, "execute_damage");
        double dmg = e.getDamage() * Math.max(0.1, mult);

        // critical hit
        if (rand() < WB.stats.get(attacker, "crit_chance")) {
            dmg *= 1 + WB.stats.get(attacker, "crit_damage");
            Fx.particle(victim.getLocation().add(0, victim.getHeight() / 2, 0), Particle.CRIT, 15, 0.3, 0.2);
            Fx.soundAt(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1.2f);
            WB.hud.flash(attacker, "&c치명타!");
        }

        // Heavy Strike charge
        if (!ranged) {
            int hs = SkillEffects.consumeCharge(SkillEffects.heavyStrike, attacker.getUniqueId());
            if (hs > 0) {
                SkillService.Def d = WB.skills.def("heavy_strike");
                double bonus = d == null ? 0.5 : WB.skills.param(d, "damage-bonus", hs, 0.5);
                dmg *= 1 + bonus;
                Vector kb = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
                if (kb.lengthSquared() > 0) victim.setVelocity(kb.normalize().multiply(0.9).setY(0.4));
                Fx.particle(victim.getLocation().add(0, 1, 0), Particle.SWEEP_ATTACK, 3, 0.5, 0);
                Fx.soundAt(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.6f);
                Fx.soundAt(victim.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.4f, 1.6f);
                double splash = d == null ? 0.4 : WB.skills.param(d, "splash", hs, 0.4);
                final double sd = dmg * splash;
                final Player at = attacker;
                for (LivingEntity near : Combat.around(attacker, victim.getLocation(), 2.5)) {
                    if (!near.equals(victim)) Combat.damage(at, near, sd);
                }
            }
        }
        e.setDamage(dmg);
        prof.addStat("damage_dealt", Math.round(dmg));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDefend(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        WB.stats.markCombat(p);
        prof.stats.put("kill_streak_no_damage", 0L);
        // dodge
        if (rand() < WB.stats.get(p, "dodge_chance")) {
            e.setCancelled(true);
            Fx.particle(p.getLocation().add(0, 1, 0), Particle.CLOUD, 8, 0.3, 0.05);
            Fx.sound(p, Sound.ENTITY_PHANTOM_FLAP, 0.6f, 2f);
            WB.hud.flash(p, "&b회피!");
            return;
        }
        // Counterattack: blocked with a shield -> retaliate
        if (p.isBlocking() && e.getDamager() instanceof LivingEntity attacker) {
            int rank = WB.skills.tryTrigger(p, prof, "counterattack");
            if (rank > 0) {
                SkillService.Def d = WB.skills.def("counterattack");
                double dmg = WB.skills.param(d, "damage", rank, 4) * (1 + WB.stats.get(p, "melee_damage"));
                if (Combat.canHarm(p, attacker)) Combat.damage(p, attacker, dmg);
                Vector kb = attacker.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (kb.lengthSquared() > 0) attacker.setVelocity(kb.normalize().multiply(0.7).setY(0.3));
                Fx.particle(attacker.getLocation().add(0, 1, 0), Particle.SWEEP_ATTACK, 2, 0.3, 0);
                Fx.soundAt(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 0.7f);
                WB.hud.flash(p, "&6반격!");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        double dmg = e.getDamage();
        EntityDamageEvent.DamageCause cause = e.getCause();
        if (cause == EntityDamageEvent.DamageCause.FALL) {
            Long nf = SkillEffects.noFallUntil.get(p.getUniqueId());
            if (nf != null && nf > System.currentTimeMillis() || WB.stats.flag(p, "featherfall") && p.getFallDistance() < 12) {
                e.setCancelled(true);
                return;
            }
            dmg *= 1 - Math.min(0.8, WB.stats.get(p, "fall_damage_reduction"));
        }
        if (cause != EntityDamageEvent.DamageCause.VOID && cause != EntityDamageEvent.DamageCause.STARVATION
                && cause != EntityDamageEvent.DamageCause.SUICIDE) {
            dmg *= 1 - Math.min(0.6, WB.stats.get(p, "damage_reduction"));
        }
        e.setDamage(Math.max(0, dmg));
        prof.addStat("damage_taken", Math.round(dmg));

        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        double maxHp = max == null ? 20 : max.getValue();
        double after = p.getHealth() - e.getFinalDamage();
        // Iron Will: once every 10 minutes survive a lethal blow at 1 HP
        if (after <= 0 && WB.stats.flag(p, "iron_will") && cause != EntityDamageEvent.DamageCause.VOID) {
            long now = System.currentTimeMillis();
            Long ready = ironWillReady.get(p.getUniqueId());
            if (ready == null || ready <= now) {
                ironWillReady.put(p.getUniqueId(), now + 600_000);
                e.setDamage(0);
                p.setHealth(Math.max(1, Math.min(maxHp, 2)));
                p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, 60, 2));
                Fx.particle(p.getLocation().add(0, 1, 0), Particle.TOTEM, 40, 0.5, 0.3);
                Fx.sound(p, Sound.ITEM_TOTEM_USE, 0.6f, 1.4f);
                Text.send(p, "&6불굴의 의지(Iron Will)&e가 당신을 쓰러지지 않게 붙잡았습니다!");
                return;
            }
        }
        // Combat Reflex: falling below the threshold grants a burst of defence and speed
        if (after > 0 && after <= maxHp * 0.35) {
            int rank = WB.skills.tryTrigger(p, prof, "combat_reflex");
            if (rank > 0) {
                SkillService.Def d = WB.skills.def("combat_reflex");
                int secs = (int) WB.skills.param(d, "seconds", rank, 4);
                p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, secs * 20, (int) WB.skills.param(d, "resistance", rank, 0)));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, secs * 20, 1));
                Fx.particle(p.getLocation().add(0, 1, 0), Particle.FLASH, 1, 0, 0);
                Fx.sound(p, Sound.ENTITY_EVOKER_PREPARE_ATTACK, 1f, 1.6f);
                WB.hud.flash(p, "&e전투 반사신경 발동!");
            }
            lowHpSince.putIfAbsent(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    /** Called from the world task: surviving 10 s after dropping to low health counts as a near-death survival. */
    public void checkLowHealth(Player p) {
        Long since = lowHpSince.get(p.getUniqueId());
        if (since == null) return;
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        double maxHp = max == null ? 20 : max.getValue();
        if (p.isDead()) {
            lowHpSince.remove(p.getUniqueId());
        } else if (System.currentTimeMillis() - since > 10_000) {
            lowHpSince.remove(p.getUniqueId());
            if (p.getHealth() > 0) WB.activity.record(p, Activity.of(ActivityType.LOW_HP_SURVIVE, "near_death"));
        } else if (p.getHealth() > maxHp * 0.6) {
            lowHpSince.remove(p.getUniqueId());
            WB.activity.record(p, Activity.of(ActivityType.LOW_HP_SURVIVE, "near_death"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRegen(EntityRegainHealthEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED || e.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN)
            e.setAmount(e.getAmount() * (1 + WB.stats.get(p, "regen_bonus")));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHunger(FoodLevelChangeEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getFoodLevel() >= p.getFoodLevel()) return;
        double red = WB.stats.get(p, "hunger_reduction");
        if (red > 0 && rand() < Math.min(0.7, red)) e.setCancelled(true);
    }

    public void forget(UUID id) {
        ironWillReady.remove(id);
        lowHpSince.remove(id);
    }

    static boolean isPet(Entity e, Player owner) {
        return e instanceof Tameable t && t.isTamed() && t.getOwner() != null && t.getOwner().getUniqueId().equals(owner.getUniqueId());
    }
}
