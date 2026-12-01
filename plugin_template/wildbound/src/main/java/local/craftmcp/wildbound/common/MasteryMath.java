package local.craftmcp.wildbound.common;

/** Magic mastery curve, shared by the magic service and requirement checks. */
public final class MasteryMath {
    public static double base = 40;
    public static double exponent = 1.4;
    public static int maxLevel = 20;

    private MasteryMath() {}

    public static double xpFor(int level) {
        return base * Math.pow(level, exponent);
    }

    /** Mastery level from accumulated xp (level 0 = untrained). */
    public static int level(double xp) {
        int lvl = 0;
        double need = xpFor(1);
        while (lvl < maxLevel && xp >= need) {
            xp -= need;
            lvl++;
            need = xpFor(lvl + 1);
        }
        return lvl;
    }

    /** Fraction of progress into the current level. */
    public static double progress(double xp) {
        int lvl = 0;
        double need = xpFor(1);
        while (lvl < maxLevel && xp >= need) {
            xp -= need;
            lvl++;
            need = xpFor(lvl + 1);
        }
        return lvl >= maxLevel ? 1 : xp / need;
    }
}
