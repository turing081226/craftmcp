package local.craftmcp.wildbound.trait;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Traits are earned automatically from behaviour. Earned traits can be toggled active within a limited
 * number of slots; active traits give (possibly situational) stat bonuses and flags. Traits in the same
 * exclusive group cannot be active together; listed synergies add a bonus when both traits are active.
 */
public final class TraitService implements StatCalculator.Source {
    public static final class Def {
        public String id, name, koreanName, icon, group;
        public List<String> description = new ArrayList<>();
        public Requirements requires = new Requirements();
        public final Map<String, Double> statBonus = new LinkedHashMap<>();
        public final Map<String, Map<String, Double>> conditional = new LinkedHashMap<>();
        public final Set<String> flags = new LinkedHashSet<>();
        public final List<String> relatedProfessions = new ArrayList<>();
    }

    public record Synergy(String id, String name, String a, String b, Map<String, Double> bonus) {}

    public enum Result { OK, NOT_EARNED, NO_SLOT, CONFLICT, UNKNOWN }

    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final List<Synergy> synergies = new ArrayList<>();
    private int baseSlots = 2;
    private final List<Integer> extraSlotLevels = new ArrayList<>();

    public void load(ConfigurationSection root) {
        defs.clear();
        synergies.clear();
        extraSlotLevels.clear();
        if (root == null) return;
        baseSlots = root.getInt("slots.base", 2);
        extraSlotLevels.addAll(root.getIntegerList("slots.extra-at-levels"));
        ConfigurationSection ts = root.getConfigurationSection("traits");
        if (ts != null) for (String id : ts.getKeys(false)) {
            ConfigurationSection s = ts.getConfigurationSection(id);
            if (s == null) continue;
            Def d = new Def();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.koreanName = s.getString("korean", d.name);
            d.icon = s.getString("icon", "PAPER");
            d.group = s.getString("exclusive-group");
            d.description = s.getStringList("description");
            d.requires = Requirements.parse(s.getConfigurationSection("requires"));
            ConfigurationSection sb = s.getConfigurationSection("stat-bonus");
            if (sb != null) for (String k : sb.getKeys(false)) d.statBonus.put(k, sb.getDouble(k));
            ConfigurationSection cond = s.getConfigurationSection("conditional");
            if (cond != null) for (String c : cond.getKeys(false)) {
                ConfigurationSection cs = cond.getConfigurationSection(c);
                if (cs == null) continue;
                Map<String, Double> m = new LinkedHashMap<>();
                for (String k : cs.getKeys(false)) m.put(k, cs.getDouble(k));
                d.conditional.put(c.toUpperCase(Locale.ROOT), m);
            }
            for (String f : s.getStringList("flags")) d.flags.add(f.toLowerCase(Locale.ROOT));
            for (String f : s.getStringList("related-professions")) d.relatedProfessions.add(f.toLowerCase(Locale.ROOT));
            defs.put(d.id, d);
        }
        ConfigurationSection sy = root.getConfigurationSection("synergies");
        if (sy != null) for (String id : sy.getKeys(false)) {
            ConfigurationSection s = sy.getConfigurationSection(id);
            if (s == null) continue;
            List<String> pair = s.getStringList("traits");
            if (pair.size() != 2) continue;
            Map<String, Double> bonus = new LinkedHashMap<>();
            ConfigurationSection bs = s.getConfigurationSection("stat-bonus");
            if (bs != null) for (String k : bs.getKeys(false)) bonus.put(k, bs.getDouble(k));
            synergies.add(new Synergy(id, s.getString("name", Text.pretty(id)), pair.get(0).toLowerCase(Locale.ROOT),
                    pair.get(1).toLowerCase(Locale.ROOT), bonus));
        }
    }

    public Map<String, Def> defs() { return defs; }

    public Def def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public List<Synergy> synergies() { return synergies; }

    public int slots(PlayerProfile p) {
        int s = baseSlots;
        for (int lvl : extraSlotLevels) if (p.level >= lvl) s++;
        return s;
    }

    /** Earns every trait whose requirements are met. New traits auto-activate when a slot is free. */
    public void check(PlayerProfile prof, Player player) {
        for (Def d : defs.values()) {
            if (prof.traits.contains(d.id) || !d.requires.met(prof)) continue;
            prof.traits.add(d.id);
            boolean activated = toggle(prof, d.id, true) == Result.OK;
            WB.discoveries.discover(prof, player, "hidden:trait_" + d.id, "Trait: " + d.name, "TRAIT");
            if (player != null) {
                Fx.discovery(player);
                Text.title(player, "&d특성 획득", "&f" + d.name + " &7(" + d.koreanName + ")");
                Text.send(player, "&d새로운 특성 &f" + d.name + "&d을(를) 얻었습니다!" + (activated ? " &7(자동 활성화)" : " &7(/menu → 특성에서 활성화)"));
            }
        }
    }

    public Result toggle(PlayerProfile prof, String id, boolean activate) {
        Def d = def(id);
        if (d == null) return Result.UNKNOWN;
        if (!prof.traits.contains(d.id)) return Result.NOT_EARNED;
        if (!activate) {
            prof.activeTraits.remove(d.id);
            WB.stats.invalidate(prof);
            return Result.OK;
        }
        if (prof.activeTraits.contains(d.id)) return Result.OK;
        if (prof.activeTraits.size() >= slots(prof)) return Result.NO_SLOT;
        if (d.group != null) {
            for (String other : prof.activeTraits) {
                Def o = defs.get(other);
                if (o != null && d.group.equals(o.group)) return Result.CONFLICT;
            }
        }
        prof.activeTraits.add(d.id);
        WB.stats.invalidate(prof);
        return Result.OK;
    }

    public List<Synergy> activeSynergies(PlayerProfile p) {
        List<Synergy> out = new ArrayList<>();
        for (Synergy s : synergies) if (p.activeTraits.contains(s.a()) && p.activeTraits.contains(s.b())) out.add(s);
        return out;
    }

    @Override
    public void contribute(PlayerProfile p, StatSheet.Builder b) {
        for (String id : p.activeTraits) {
            Def d = defs.get(id);
            if (d == null) continue;
            // Traits related to one of the player's professions are 25% stronger.
            double m = 1.0;
            for (String prof : d.relatedProfessions) if (p.hasProfession(prof)) m = 1.25;
            for (Map.Entry<String, Double> e : d.statBonus.entrySet()) b.add(e.getKey(), e.getValue() * m, d.name);
            for (Map.Entry<String, Map<String, Double>> c : d.conditional.entrySet())
                for (Map.Entry<String, Double> e : c.getValue().entrySet()) b.conditional(c.getKey(), e.getKey(), e.getValue() * m, d.name);
            for (String f : d.flags) b.flag(f);
        }
        for (Synergy s : activeSynergies(p)) s.bonus().forEach((k, v) -> b.add(k, v, s.name()));
    }
}
