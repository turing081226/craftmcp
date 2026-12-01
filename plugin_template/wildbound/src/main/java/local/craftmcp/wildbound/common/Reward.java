package local.craftmcp.wildbound.common;

import local.craftmcp.wildbound.core.Text;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A declarative reward bundle used by quests, achievements, discoveries and world events. */
public final class Reward {
    public double xp;
    public long gold;
    public final Map<String, Double> proficiency = new LinkedHashMap<>();
    public final List<String> items = new ArrayList<>();
    public final Map<String, Integer> reputation = new LinkedHashMap<>();
    public final Map<String, Integer> npcRelation = new LinkedHashMap<>();
    public final List<String> skills = new ArrayList<>();
    public final List<String> spells = new ArrayList<>();
    public int skillPoints;
    public int attributePoints;
    public double guildXp;
    public double masteryXp;
    public String message;

    public static final Reward NONE = new Reward();

    public static Reward parse(ConfigurationSection s) {
        Reward r = new Reward();
        if (s == null) return r;
        r.xp = s.getDouble("xp", 0);
        r.gold = s.getLong("gold", 0);
        ConfigurationSection p = s.getConfigurationSection("proficiency");
        if (p != null) for (String k : p.getKeys(false)) r.proficiency.put(k.toUpperCase(Locale.ROOT), p.getDouble(k));
        r.items.addAll(s.getStringList("items"));
        ConfigurationSection rep = s.getConfigurationSection("reputation");
        if (rep != null) for (String k : rep.getKeys(false)) r.reputation.put(k.toUpperCase(Locale.ROOT), rep.getInt(k));
        ConfigurationSection npc = s.getConfigurationSection("npc-relation");
        if (npc != null) for (String k : npc.getKeys(false)) r.npcRelation.put(k, npc.getInt(k));
        for (String k : s.getStringList("skills")) r.skills.add(k.toLowerCase(Locale.ROOT));
        for (String k : s.getStringList("spells")) r.spells.add(k.toLowerCase(Locale.ROOT));
        r.skillPoints = s.getInt("skill-points", 0);
        r.attributePoints = s.getInt("attribute-points", 0);
        r.guildXp = s.getDouble("guild-xp", 0);
        r.masteryXp = s.getDouble("mastery-xp", 0);
        r.message = s.getString("message");
        return r;
    }

    public Reward scaled(double factor) {
        Reward r = new Reward();
        r.xp = xp * factor;
        r.gold = Math.round(gold * factor);
        proficiency.forEach((k, v) -> r.proficiency.put(k, v * factor));
        r.items.addAll(items);
        r.reputation.putAll(reputation);
        r.npcRelation.putAll(npcRelation);
        r.skills.addAll(skills);
        r.spells.addAll(spells);
        r.skillPoints = skillPoints;
        r.attributePoints = attributePoints;
        r.guildXp = guildXp * factor;
        r.masteryXp = masteryXp * factor;
        r.message = message;
        return r;
    }

    public boolean isEmpty() {
        return xp <= 0 && gold <= 0 && proficiency.isEmpty() && items.isEmpty() && reputation.isEmpty()
                && npcRelation.isEmpty() && skills.isEmpty() && spells.isEmpty() && skillPoints == 0
                && attributePoints == 0 && guildXp <= 0 && masteryXp <= 0;
    }

    public List<String> describe() {
        List<String> out = new ArrayList<>();
        if (xp > 0) out.add("&b+" + Text.num(xp) + " XP");
        if (gold > 0) out.add("&6+" + Text.num(gold) + " Gold");
        proficiency.forEach((k, v) -> out.add("&a+" + Text.num(v) + " " + Text.pretty(k) + " 숙련도"));
        for (String it : items) {
            String[] parts = it.split(":");
            String nm = parts[0].startsWith("wildbound") && parts.length > 1 ? Text.pretty(parts[1]) : Text.pretty(parts[0]);
            String amt = parts.length > 1 && !parts[0].startsWith("wildbound") ? parts[1] : (parts.length > 2 ? parts[2] : "1");
            out.add("&f+ " + nm + " x" + amt);
        }
        reputation.forEach((k, v) -> out.add((v >= 0 ? "&d+" : "&c") + v + " " + Text.pretty(k)));
        for (String s : skills) out.add("&e스킬 해금: " + Text.pretty(s));
        for (String s : spells) out.add("&5주문 해금: " + Text.pretty(s));
        if (skillPoints > 0) out.add("&e+" + skillPoints + " 스킬 포인트");
        if (attributePoints > 0) out.add("&e+" + attributePoints + " 능력치 포인트");
        if (guildXp > 0) out.add("&3+" + Text.num(guildXp) + " 길드 경험치");
        if (masteryXp > 0) out.add("&5+" + Text.num(masteryXp) + " 마법 숙달");
        return out;
    }
}
