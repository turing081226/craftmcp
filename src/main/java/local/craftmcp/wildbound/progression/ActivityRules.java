package local.craftmcp.wildbound.progression;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Data-driven mapping from activities to character XP, proficiency XP and gold (experience.yml). */
public final class ActivityRules {
    public record Rule(String match, double xp, double prof, long gold) {}

    public record Entry(String proficiency, List<Rule> rules) {}

    public record Result(String proficiency, double xp, double profXp, long gold) {}

    private final Map<ActivityType, Entry> entries = new EnumMap<>(ActivityType.class);

    public static ActivityRules parse(ConfigurationSection activities) {
        ActivityRules r = new ActivityRules();
        if (activities == null) return r;
        for (String key : activities.getKeys(false)) {
            ActivityType type = ActivityType.parse(key);
            ConfigurationSection s = activities.getConfigurationSection(key);
            if (type == null || s == null) continue;
            List<Rule> rules = new ArrayList<>();
            for (Map<?, ?> m : s.getMapList("rules")) {
                Object match = m.get("match");
                rules.add(new Rule(match == null ? "*" : String.valueOf(match), d(m.get("xp")), d(m.get("prof")), (long) d(m.get("gold"))));
            }
            String prof = s.getString("proficiency");
            r.entries.put(type, new Entry(prof == null ? null : prof.toUpperCase(Locale.ROOT), rules));
        }
        return r;
    }

    private static double d(Object o) {
        if (o instanceof Number n) return n.doubleValue();
        if (o == null) return 0;
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** First matching rule wins; amount multiplies the per-unit values. */
    public Result evaluate(Activity a) {
        Entry e = entries.get(a.type());
        if (e == null) return null;
        for (Rule rule : e.rules()) {
            if (TargetMatcher.matches(rule.match(), a)) {
                int n = a.amount();
                return new Result(e.proficiency(), rule.xp() * n, rule.prof() * n, rule.gold() * n);
            }
        }
        return null;
    }

    public Entry entry(ActivityType t) { return entries.get(t); }
}
