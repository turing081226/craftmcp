package local.craftmcp.wildbound.attribute;

import local.craftmcp.wildbound.player.PlayerProfile;

/** Pure attribute point allocation logic (used by both the GUI and commands through AttributeService). */
public final class AttributeAllocator {
    public enum Result { OK, NO_POINTS, MAXED, INVALID }

    private AttributeAllocator() {}

    public static Result allocate(PlayerProfile p, StatCalculator calc, String attr, int amount) {
        if (attr == null || amount <= 0 || !calc.attributes().containsKey(attr)) return Result.INVALID;
        if (p.attributePoints < amount) return Result.NO_POINTS;
        int current = p.attr(attr);
        if (current + amount > calc.maxPerAttribute()) return Result.MAXED;
        p.attributePoints -= amount;
        p.attributes.put(attr, current + amount);
        return Result.OK;
    }

    /** Refunds all spent points. Returns points refunded. */
    public static int reset(PlayerProfile p) {
        int refunded = 0;
        for (int v : p.attributes.values()) refunded += Math.max(0, v);
        p.attributes.clear();
        p.attributePoints += refunded;
        return refunded;
    }
}
