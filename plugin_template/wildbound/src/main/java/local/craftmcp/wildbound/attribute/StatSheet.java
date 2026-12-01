package local.craftmcp.wildbound.attribute;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The computed, cached stat values of one player. Built only by {@link StatCalculator}; gameplay code
 * reads from here instead of re-deriving bonuses from attributes, professions or traits.
 */
public final class StatSheet {
    public record Conditional(String condition, String stat, double value, String source) {}

    private final Map<String, Double> values;
    private final Map<String, Double> caps;
    private final List<Conditional> conditionals;
    private final Set<String> flags;
    private final Map<String, List<String>> breakdown;

    StatSheet(Map<String, Double> values, Map<String, Double> caps, List<Conditional> conditionals, Set<String> flags,
              Map<String, List<String>> breakdown) {
        this.values = values;
        this.caps = caps;
        this.conditionals = conditionals;
        this.flags = flags;
        this.breakdown = breakdown;
    }

    public static StatSheet empty() {
        return new StatSheet(new HashMap<>(), new HashMap<>(), new ArrayList<>(), new HashSet<>(), new HashMap<>());
    }

    /** Value without situational bonuses. */
    public double get(String stat) {
        return cap(stat, values.getOrDefault(stat, 0.0));
    }

    /** Value including conditional bonuses whose condition is currently active. */
    public double get(String stat, Set<String> activeConditions) {
        double v = values.getOrDefault(stat, 0.0);
        if (activeConditions != null && !activeConditions.isEmpty()) {
            for (Conditional c : conditionals) {
                if (c.stat().equals(stat) && activeConditions.contains(c.condition())) v += c.value();
            }
        }
        return cap(stat, v);
    }

    private double cap(String stat, double v) {
        Double cap = caps.get(stat);
        return cap != null ? Math.min(cap, v) : v;
    }

    public boolean flag(String f) { return flags.contains(f); }

    public Set<String> flags() { return Collections.unmodifiableSet(flags); }

    public Map<String, Double> values() { return Collections.unmodifiableMap(values); }

    public List<Conditional> conditionals() { return Collections.unmodifiableList(conditionals); }

    public List<String> breakdown(String stat) { return breakdown.getOrDefault(stat, List.of()); }

    /** Accumulator handed to every stat source. */
    public static final class Builder {
        final Map<String, Double> values = new HashMap<>();
        final List<Conditional> conditionals = new ArrayList<>();
        final Set<String> flags = new HashSet<>();
        final Map<String, List<String>> breakdown = new HashMap<>();

        public Builder add(String stat, double v, String source) {
            if (v == 0) return this;
            values.merge(stat, v, Double::sum);
            breakdown.computeIfAbsent(stat, k -> new ArrayList<>()).add(source + ": " + (v > 0 ? "+" : "") + round(v));
            return this;
        }

        public Builder conditional(String condition, String stat, double v, String source) {
            if (v != 0) conditionals.add(new Conditional(condition, stat, v, source));
            return this;
        }

        public Builder flag(String f) {
            flags.add(f);
            return this;
        }

        private static String round(double v) {
            return Math.abs(v) < 1 ? String.format("%.1f%%", v * 100) : String.format("%.1f", v);
        }
    }
}
