package local.craftmcp.wildbound.attribute;

import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central stat computation. Attribute effects, base values and caps come from attributes.yml; every
 * other system (professions, traits, skills, guilds, world events) registers a {@link Source}.
 */
public final class StatCalculator {
    public interface Source {
        void contribute(PlayerProfile p, StatSheet.Builder b);
    }

    public static final class AttributeDef {
        public String id;
        public String name;
        public String koreanName;
        public String icon;
        public List<String> description = new ArrayList<>();
        public final Map<String, Double> perPoint = new LinkedHashMap<>();
    }

    private final Map<String, AttributeDef> attributes = new LinkedHashMap<>();
    private final Map<String, Double> base = new HashMap<>();
    private final Map<String, Double> caps = new HashMap<>();
    private final List<Source> sources = new ArrayList<>();
    private int maxPerAttribute = 50;
    private long resetCost = 500;

    public void load(ConfigurationSection root) {
        attributes.clear();
        base.clear();
        caps.clear();
        if (root == null) return;
        maxPerAttribute = root.getInt("max-per-attribute", 50);
        resetCost = root.getLong("reset-cost-gold", 500);
        ConfigurationSection attrs = root.getConfigurationSection("attributes");
        if (attrs != null) {
            for (String id : attrs.getKeys(false)) {
                ConfigurationSection s = attrs.getConfigurationSection(id);
                if (s == null) continue;
                AttributeDef d = new AttributeDef();
                d.id = id.toUpperCase();
                d.name = s.getString("name", id);
                d.koreanName = s.getString("korean", d.name);
                d.icon = s.getString("icon", "BOOK");
                d.description = s.getStringList("description");
                ConfigurationSection eff = s.getConfigurationSection("effects");
                if (eff != null) for (String k : eff.getKeys(false)) d.perPoint.put(k, eff.getDouble(k));
                attributes.put(d.id, d);
            }
        }
        ConfigurationSection b = root.getConfigurationSection("base");
        if (b != null) for (String k : b.getKeys(false)) base.put(k, b.getDouble(k));
        ConfigurationSection c = root.getConfigurationSection("caps");
        if (c != null) for (String k : c.getKeys(false)) caps.put(k, c.getDouble(k));
    }

    public void clearSources() { sources.clear(); }

    public void addSource(Source s) { sources.add(s); }

    public StatSheet compute(PlayerProfile p) {
        StatSheet.Builder b = new StatSheet.Builder();
        base.forEach((k, v) -> b.add(k, v, "기본"));
        for (AttributeDef d : attributes.values()) {
            int pts = p.attr(d.id);
            if (pts <= 0) continue;
            for (Map.Entry<String, Double> e : d.perPoint.entrySet()) b.add(e.getKey(), e.getValue() * pts, d.id);
        }
        for (Source s : sources) {
            try {
                s.contribute(p, b);
            } catch (RuntimeException ignored) {
                // a misbehaving source must never break stat computation
            }
        }
        return new StatSheet(b.values, new HashMap<>(caps), b.conditionals, b.flags, b.breakdown);
    }

    public Map<String, AttributeDef> attributes() { return attributes; }

    public int maxPerAttribute() { return maxPerAttribute; }

    public long resetCost() { return resetCost; }

    public Double cap(String stat) { return caps.get(stat); }
}
