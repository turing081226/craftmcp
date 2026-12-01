package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.player.PlayerProfile;

/**
 * Pure level / proficiency math. Character curve: xpToNext(L) = base * L^exponent + linear * (L - 1).
 */
public final class Leveling {
    public double base = 60;
    public double exponent = 1.55;
    public double linear = 0;
    public int maxLevel = 100;
    public int attributePointsPerLevel = 3;
    public int skillPointEvery = 2;

    public double profBase = 40;
    public double profExponent = 1.5;
    public int profMaxLevel = 50;

    public double xpToNext(int level) {
        return base * Math.pow(level, exponent) + linear * (level - 1);
    }

    public double profXpToNext(int level) {
        return profBase * Math.pow(level, profExponent);
    }

    /** Adds character XP; returns number of levels gained. Grants attribute and skill points. */
    public int addXp(PlayerProfile p, double amount) {
        if (amount <= 0 || Double.isNaN(amount) || Double.isInfinite(amount)) return 0;
        p.totalXp += amount;
        if (p.level >= maxLevel) {
            p.xp = 0;
            return 0;
        }
        p.xp += amount;
        int gained = 0;
        while (p.level < maxLevel && p.xp >= xpToNext(p.level)) {
            p.xp -= xpToNext(p.level);
            p.level++;
            gained++;
            p.attributePoints += attributePointsPerLevel;
            if (skillPointEvery > 0 && p.level % skillPointEvery == 0) p.skillPoints++;
        }
        if (p.level >= maxLevel) p.xp = 0;
        return gained;
    }

    /** Adds proficiency XP; returns levels gained. */
    public int addProfXp(PlayerProfile.ProfProgress pp, double amount) {
        if (amount <= 0 || Double.isNaN(amount) || Double.isInfinite(amount)) return 0;
        if (pp.level >= profMaxLevel) return 0;
        pp.xp += amount;
        int gained = 0;
        while (pp.level < profMaxLevel && pp.xp >= profXpToNext(pp.level)) {
            pp.xp -= profXpToNext(pp.level);
            pp.level++;
            gained++;
        }
        if (pp.level >= profMaxLevel) pp.xp = 0;
        return gained;
    }

    public double progress(PlayerProfile p) {
        return p.level >= maxLevel ? 1 : p.xp / xpToNext(p.level);
    }

    public double profProgress(PlayerProfile.ProfProgress pp) {
        return pp.level >= profMaxLevel ? 1 : pp.xp / profXpToNext(pp.level);
    }
}
