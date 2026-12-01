package local.craftmcp.wildbound.common;

import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A declarative set of conditions on a profile. Shared by professions, traits, skills, spells, quests,
 * NPC services and achievements so every system checks conditions the same way.
 */
public final class Requirements {
    public int level;
    public final Map<String, Integer> attributes = new LinkedHashMap<>();
    public final Map<String, Integer> proficiency = new LinkedHashMap<>();
    public int allProficiencies;
    public final Map<String, Long> stats = new LinkedHashMap<>();
    public final List<String> anyProfession = new ArrayList<>();
    public final List<String> traits = new ArrayList<>();
    public final List<String> skills = new ArrayList<>();
    public final List<String> spells = new ArrayList<>();
    public final List<String> achievementIds = new ArrayList<>();
    public final List<String> discoveryIds = new ArrayList<>();
    public final Map<String, Integer> reputationMin = new LinkedHashMap<>();
    public final Map<String, Integer> reputationMax = new LinkedHashMap<>();
    public int discoveries;
    public int achievements;
    public int questsCompleted;
    public int professionsCount;
    public int traitsCount;
    public int spellsCount;
    public int masteryAny;
    public boolean guild;
    public long gold;

    public static final Requirements NONE = new Requirements();

    public static Requirements parse(ConfigurationSection s) {
        Requirements r = new Requirements();
        if (s == null) return r;
        r.level = s.getInt("level", 0);
        intMap(s.getConfigurationSection("attributes"), r.attributes, true);
        intMap(s.getConfigurationSection("proficiency"), r.proficiency, true);
        r.allProficiencies = s.getInt("all-proficiencies", 0);
        ConfigurationSection st = s.getConfigurationSection("stats");
        if (st != null) for (String k : st.getKeys(false)) r.stats.put(k, st.getLong(k));
        r.anyProfession.addAll(lower(s.getStringList("profession")));
        if (s.isString("profession")) r.anyProfession.add(s.getString("profession").toLowerCase(Locale.ROOT));
        r.traits.addAll(lower(s.getStringList("traits")));
        r.skills.addAll(lower(s.getStringList("skills")));
        r.spells.addAll(lower(s.getStringList("spells")));
        r.achievementIds.addAll(lower(s.getStringList("achievement-ids")));
        r.discoveryIds.addAll(s.getStringList("discovery-ids"));
        intMap(s.getConfigurationSection("reputation"), r.reputationMin, true);
        intMap(s.getConfigurationSection("reputation-max"), r.reputationMax, true);
        r.discoveries = s.getInt("discoveries", 0);
        r.achievements = s.getInt("achievements", 0);
        r.questsCompleted = s.getInt("quests-completed", 0);
        r.professionsCount = s.getInt("professions", 0);
        r.traitsCount = s.getInt("traits-count", 0);
        r.spellsCount = s.getInt("spells-count", 0);
        r.masteryAny = s.getInt("mastery-any", 0);
        r.guild = s.getBoolean("guild", false);
        r.gold = s.getLong("gold", 0);
        return r;
    }

    private static List<String> lower(List<String> in) {
        List<String> out = new ArrayList<>();
        for (String s : in) out.add(s.toLowerCase(Locale.ROOT));
        return out;
    }

    private static void intMap(ConfigurationSection s, Map<String, Integer> into, boolean upper) {
        if (s == null) return;
        for (String k : s.getKeys(false)) into.put(upper ? k.toUpperCase(Locale.ROOT) : k, s.getInt(k));
    }

    public boolean isEmpty() {
        return conditionCount() == 0;
    }

    private int conditionCount() {
        int n = 0;
        if (level > 0) n++;
        n += attributes.size() + proficiency.size() + stats.size() + traits.size() + skills.size() + spells.size()
                + achievementIds.size() + discoveryIds.size() + reputationMin.size() + reputationMax.size();
        if (!anyProfession.isEmpty()) n++;
        if (allProficiencies > 0) n++;
        if (discoveries > 0) n++;
        if (achievements > 0) n++;
        if (questsCompleted > 0) n++;
        if (professionsCount > 0) n++;
        if (traitsCount > 0) n++;
        if (spellsCount > 0) n++;
        if (masteryAny > 0) n++;
        if (guild) n++;
        if (gold > 0) n++;
        return n;
    }

    public boolean met(PlayerProfile p) {
        return check(p, null) >= 1.0 - 1e-9;
    }

    /**
     * Returns the fraction (0..1) of conditions satisfied; partial credit for numeric goals so it can
     * drive progress bars. If {@code lines} is non-null, a human readable checklist is appended.
     */
    public double check(PlayerProfile p, List<String> lines) {
        int total = conditionCount();
        if (total == 0) return 1.0;
        double score = 0;
        if (level > 0) score += num(lines, "레벨 " + level, p.level, level);
        for (Map.Entry<String, Integer> e : attributes.entrySet())
            score += num(lines, e.getKey() + " " + e.getValue(), p.attr(e.getKey()), e.getValue());
        for (Map.Entry<String, Integer> e : proficiency.entrySet())
            score += num(lines, Text.pretty(e.getKey()) + " 숙련도 " + e.getValue(), p.profLevel(e.getKey()), e.getValue());
        if (allProficiencies > 0) {
            int min = Integer.MAX_VALUE;
            for (String k : ProficiencyKeys.ALL) min = Math.min(min, p.profLevel(k));
            score += num(lines, "모든 숙련도 " + allProficiencies, min, allProficiencies);
        }
        for (Map.Entry<String, Long> e : stats.entrySet())
            score += num(lines, StatNames.name(e.getKey()) + " " + Text.num(e.getValue()), p.stat(e.getKey()), e.getValue());
        if (!anyProfession.isEmpty()) {
            boolean ok = false;
            for (String id : anyProfession) if (p.hasProfession(id)) ok = true;
            score += bool(lines, "직업: " + prettyList(anyProfession), ok);
        }
        for (String t : traits) score += bool(lines, "특성: " + Text.pretty(t), p.traits.contains(t));
        for (String s : skills) score += bool(lines, "스킬: " + Text.pretty(s), p.skillRank(s) > 0);
        for (String s : spells) score += bool(lines, "주문: " + Text.pretty(s), p.spells.contains(s));
        for (String a : achievementIds) score += bool(lines, "업적: " + Text.pretty(a), p.achievements.containsKey(a));
        for (String d : discoveryIds) score += bool(lines, "발견: " + Text.pretty(d.substring(d.indexOf(':') + 1)), p.discoveries.containsKey(d));
        for (Map.Entry<String, Integer> e : reputationMin.entrySet())
            score += num(lines, Text.pretty(e.getKey()) + " ≥ " + e.getValue(), p.rep(e.getKey()), e.getValue());
        for (Map.Entry<String, Integer> e : reputationMax.entrySet())
            score += bool(lines, Text.pretty(e.getKey()) + " ≤ " + e.getValue(), p.rep(e.getKey()) <= e.getValue());
        if (discoveries > 0) score += num(lines, "발견 " + discoveries + "개", p.discoveries.size(), discoveries);
        if (achievements > 0) score += num(lines, "업적 " + achievements + "개", p.achievements.size(), achievements);
        if (questsCompleted > 0) score += num(lines, "퀘스트 완료 " + questsCompleted + "회", p.stat("quests_completed"), questsCompleted);
        if (professionsCount > 0) score += num(lines, "직업 " + professionsCount + "개", p.professions.size(), professionsCount);
        if (traitsCount > 0) score += num(lines, "특성 " + traitsCount + "개", p.traits.size(), traitsCount);
        if (spellsCount > 0) score += num(lines, "주문 " + spellsCount + "개", p.spells.size(), spellsCount);
        if (masteryAny > 0) {
            int best = 0;
            for (double xp : p.masteryXp.values()) best = Math.max(best, MasteryMath.level(xp));
            score += num(lines, "마법 숙달 " + masteryAny, best, masteryAny);
        }
        if (guild) score += bool(lines, "길드 소속", p.guildId != null);
        if (gold > 0) score += num(lines, "보유 Gold " + Text.num(gold), p.gold, gold);
        return score / total;
    }

    private static String prettyList(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String s : ids) {
            if (sb.length() > 0) sb.append(" / ");
            sb.append(Text.pretty(s));
        }
        return sb.toString();
    }

    private static double num(List<String> lines, String label, double have, double need) {
        boolean ok = have >= need;
        if (lines != null) lines.add((ok ? "&a✔ " : "&c✘ ") + "&7" + label + (ok ? "" : " &8(" + Text.num(have) + "/" + Text.num(need) + ")"));
        if (need <= 0) return 1;
        return Math.max(0, Math.min(1, have / need));
    }

    private static double bool(List<String> lines, String label, boolean ok) {
        if (lines != null) lines.add((ok ? "&a✔ " : "&c✘ ") + "&7" + label);
        return ok ? 1 : 0;
    }
}
