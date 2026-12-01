package local.craftmcp.wildbound.attribute;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bukkit-facing side of the stat system: caches each player's {@link StatSheet}, resolves situational
 * conditions, tracks combat state and applies vanilla attribute modifiers (health, speed, knockback).
 */
public final class StatService {
    public static final String COND_NIGHT = "NIGHT", COND_UNDERGROUND = "UNDERGROUND", COND_UNDERWATER = "UNDERWATER",
            COND_IN_COMBAT = "IN_COMBAT", COND_OUT_OF_COMBAT = "OUT_OF_COMBAT", COND_LOW_HEALTH = "LOW_HEALTH",
            COND_DEEP = "DEEP", COND_ECLIPSE = "ECLIPSE";

    private static final UUID HEALTH_ID = UUID.fromString("6b7c5f8e-1a2b-4c3d-9e8f-000000000001");
    private static final UUID SPEED_ID = UUID.fromString("6b7c5f8e-1a2b-4c3d-9e8f-000000000002");
    private static final UUID KNOCKBACK_ID = UUID.fromString("6b7c5f8e-1a2b-4c3d-9e8f-000000000003");

    private final StatCalculator calculator;
    private final Map<UUID, StatSheet> cache = new HashMap<>();
    private final Map<UUID, Long> lastCombat = new HashMap<>();
    public long combatWindowMs = 8000;

    public StatService(StatCalculator calculator) {
        this.calculator = calculator;
    }

    public StatCalculator calculator() { return calculator; }

    public StatSheet sheet(PlayerProfile prof) {
        return cache.computeIfAbsent(prof.uuid, k -> calculator.compute(prof));
    }

    public StatSheet sheet(Player p) {
        PlayerProfile prof = WB.profiles.get(p);
        return prof == null ? StatSheet.empty() : sheet(prof);
    }

    /** Situational value of a stat for an online player. */
    public double get(Player p, String stat) {
        return sheet(p).get(stat, conditions(p));
    }

    public boolean flag(Player p, String f) {
        return sheet(p).flag(f);
    }

    /** Recompute after any change to attributes, professions, traits, skills or guild. */
    public void invalidate(PlayerProfile prof) {
        cache.remove(prof.uuid);
        Player p = org.bukkit.Bukkit.getPlayer(prof.uuid);
        if (p != null) apply(p);
    }

    public void invalidateAll() {
        cache.clear();
        for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) apply(p);
    }

    public void forget(UUID id) {
        cache.remove(id);
        lastCombat.remove(id);
    }

    public void markCombat(Player p) {
        lastCombat.put(p.getUniqueId(), System.currentTimeMillis());
    }

    public boolean inCombat(Player p) {
        Long t = lastCombat.get(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t < combatWindowMs;
    }

    public Set<String> conditions(Player p) {
        Set<String> s = new HashSet<>();
        World w = p.getWorld();
        Location l = p.getLocation();
        if (w.getEnvironment() == World.Environment.NORMAL) {
            long t = w.getTime();
            if (t >= 13000 && t <= 23000) s.add(COND_NIGHT);
        }
        Block b = l.getBlock();
        if (l.getY() < 40 && b.getLightFromSky() < 4) s.add(COND_UNDERGROUND);
        if (l.getY() < 0) s.add(COND_DEEP);
        if (p.isInWater() || p.getEyeLocation().getBlock().isLiquid()) s.add(COND_UNDERWATER);
        s.add(inCombat(p) ? COND_IN_COMBAT : COND_OUT_OF_COMBAT);
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (max != null && p.getHealth() <= max.getValue() * 0.3) s.add(COND_LOW_HEALTH);
        if (WB.events != null && WB.events.isEclipse()) s.add(COND_ECLIPSE);
        return s;
    }

    /** Applies vanilla attribute modifiers derived from the stat sheet. */
    public void apply(Player p) {
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        StatSheet sh = sheet(prof);
        setModifier(p, Attribute.GENERIC_MAX_HEALTH, HEALTH_ID, "wildbound.health", sh.get("max_health"), AttributeModifier.Operation.ADD_NUMBER);
        setModifier(p, Attribute.GENERIC_MOVEMENT_SPEED, SPEED_ID, "wildbound.speed", sh.get("move_speed"), AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        setModifier(p, Attribute.GENERIC_KNOCKBACK_RESISTANCE, KNOCKBACK_ID, "wildbound.knockback", sh.get("knockback_resist"), AttributeModifier.Operation.ADD_NUMBER);
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (max != null && p.getHealth() > max.getValue()) p.setHealth(max.getValue());
        int air = (int) Math.round(300 * (1 + sh.get("max_air")));
        p.setMaximumAir(Math.max(300, air));
    }

    /** Removes every Wildbound modifier (on quit and plugin disable) so nothing leaks into vanilla data. */
    public void strip(Player p) {
        removeModifier(p, Attribute.GENERIC_MAX_HEALTH, HEALTH_ID);
        removeModifier(p, Attribute.GENERIC_MOVEMENT_SPEED, SPEED_ID);
        removeModifier(p, Attribute.GENERIC_KNOCKBACK_RESISTANCE, KNOCKBACK_ID);
        p.setMaximumAir(300);
    }

    private static void removeModifier(Player p, Attribute attr, UUID id) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        for (AttributeModifier m : inst.getModifiers()) {
            if (m.getUniqueId().equals(id)) inst.removeModifier(m);
        }
    }

    private static void setModifier(Player p, Attribute attr, UUID id, String name, double value, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        removeModifier(p, attr, id);
        if (Math.abs(value) > 1e-6) inst.addModifier(new AttributeModifier(id, name, value, op));
    }
}
