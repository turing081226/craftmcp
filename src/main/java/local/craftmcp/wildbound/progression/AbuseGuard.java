package local.craftmcp.wildbound.progression;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Diminishing returns for repeated identical actions. Each (player, activity type, target) key keeps a
 * rolling window of timestamps; after {@code softCap} hits in the window each additional hit reduces
 * the reward multiplier by {@code decay}, never below {@code min}.
 */
public final class AbuseGuard {
    public record Limits(int softCap, double decay, double min) {}

    private final long windowMs;
    private final Limits defaults;
    private final Map<ActivityType, Limits> perType = new EnumMap<>(ActivityType.class);
    private final Map<String, Deque<Long>> hits = new HashMap<>();

    public AbuseGuard(long windowMs, Limits defaults) {
        this.windowMs = windowMs;
        this.defaults = defaults;
    }

    public static AbuseGuard fromConfig(ConfigurationSection s) {
        if (s == null) return new AbuseGuard(60_000, new Limits(40, 0.03, 0.1));
        Limits def = limits(s.getConfigurationSection("default"), new Limits(40, 0.03, 0.1));
        AbuseGuard g = new AbuseGuard(s.getLong("window-seconds", 60) * 1000L, def);
        ConfigurationSection per = s.getConfigurationSection("per-type");
        if (per != null) {
            for (String k : per.getKeys(false)) {
                ActivityType t = ActivityType.parse(k);
                if (t != null) g.perType.put(t, limits(per.getConfigurationSection(k), def));
            }
        }
        return g;
    }

    private static Limits limits(ConfigurationSection s, Limits def) {
        if (s == null) return def;
        return new Limits(s.getInt("soft-cap", def.softCap()), s.getDouble("decay", def.decay()), s.getDouble("min", def.min()));
    }

    /** Records a hit and returns the multiplier (0..1) to apply to its reward. */
    public double hit(String player, Activity a, long now) {
        Limits l = perType.getOrDefault(a.type(), defaults);
        String key = player + "|" + a.key();
        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
        for (int i = 0; i < a.amount() && q.size() < 10_000; i++) q.addLast(now);
        int count = q.size();
        if (count <= l.softCap()) return 1.0;
        return Math.max(l.min(), 1.0 - (count - l.softCap()) * l.decay());
    }

    /** Drops stale keys; call periodically. */
    public void cleanup(long now) {
        Iterator<Map.Entry<String, Deque<Long>>> it = hits.entrySet().iterator();
        while (it.hasNext()) {
            Deque<Long> q = it.next().getValue();
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.isEmpty()) it.remove();
        }
    }

    public void forget(String player) {
        hits.keySet().removeIf(k -> k.startsWith(player + "|"));
    }

    public int trackedKeys() { return hits.size(); }
}
