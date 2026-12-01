package local.craftmcp.wildbound.skill;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Common skill framework: definitions (skills.yml), learning (auto / skill points / NPC / quest),
 * rank upgrades, cooldowns, mana cost and activation. Also owns the ability hotbar shared with spells.
 */
public final class SkillService implements StatCalculator.Source {
    public enum Type { ACTIVE, PASSIVE, TRIGGERED, UTILITY }

    public enum Acquire { AUTO, POINTS, NPC, QUEST }

    public static final class Def {
        public String id, name, koreanName, icon;
        public Type type;
        public Acquire acquire;
        public int pointCost = 1;
        public int maxRank = 3;
        public List<String> description = new ArrayList<>();
        public Requirements requires = new Requirements();
        public final List<Double> cooldown = new ArrayList<>();
        public final List<Double> mana = new ArrayList<>();
        public final Map<String, List<Double>> params = new LinkedHashMap<>();
        public final Map<String, List<Double>> passiveStats = new LinkedHashMap<>();
        public String source = "";
    }

    public static final int HOTBAR_SIZE = 5;

    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Long>> readyAt = new HashMap<>();
    private final Map<UUID, Long> lastUse = new HashMap<>();
    public boolean pvp = false;

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        pvp = root.getBoolean("pvp", false);
        ConfigurationSection ss = root.getConfigurationSection("skills");
        if (ss == null) return;
        for (String id : ss.getKeys(false)) {
            ConfigurationSection s = ss.getConfigurationSection(id);
            if (s == null) continue;
            Def d = new Def();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.koreanName = s.getString("korean", d.name);
            d.icon = s.getString("icon", "BOOK");
            d.type = enumOr(Type.class, s.getString("type"), Type.ACTIVE);
            d.acquire = enumOr(Acquire.class, s.getString("acquire"), Acquire.POINTS);
            d.pointCost = s.getInt("point-cost", 1);
            d.maxRank = Math.max(1, s.getInt("max-rank", 3));
            d.description = s.getStringList("description");
            d.requires = Requirements.parse(s.getConfigurationSection("requires"));
            d.cooldown.addAll(doubles(s, "cooldown"));
            d.mana.addAll(doubles(s, "mana"));
            d.source = s.getString("source", "");
            ConfigurationSection ps = s.getConfigurationSection("params");
            if (ps != null) for (String k : ps.getKeys(false)) d.params.put(k, doubles(ps, k));
            ConfigurationSection st = s.getConfigurationSection("passive-stats");
            if (st != null) for (String k : st.getKeys(false)) d.passiveStats.put(k, doubles(st, k));
            defs.put(d.id, d);
        }
    }

    private static List<Double> doubles(ConfigurationSection s, String key) {
        List<Double> out = new ArrayList<>();
        if (s.isList(key)) for (Object o : s.getList(key, List.of())) {
            if (o instanceof Number n) out.add(n.doubleValue());
        }
        else if (s.contains(key)) out.add(s.getDouble(key));
        return out;
    }

    private static <E extends Enum<E>> E enumOr(Class<E> c, String v, E def) {
        if (v == null) return def;
        try {
            return Enum.valueOf(c, v.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return def;
        }
    }

    public Map<String, Def> defs() { return defs; }

    public Def def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public static double rankValue(List<Double> list, int rank, double def) {
        if (list == null || list.isEmpty()) return def;
        return list.get(Math.max(0, Math.min(list.size() - 1, rank - 1)));
    }

    public double param(Def d, String key, int rank, double def) {
        return rankValue(d.params.get(key), rank, def);
    }

    // ---- learning ---------------------------------------------------------------------------------

    /** Learns rank 1 (no cost) - used by auto unlocks, professions, NPC teaching and quest rewards. */
    public boolean learn(PlayerProfile prof, Player player, String id, String source, boolean announce) {
        Def d = def(id);
        if (d == null || prof.skillRank(d.id) > 0) return false;
        prof.skills.put(d.id, 1);
        WB.stats.invalidate(prof);
        WB.activity.markDirty(prof.uuid);
        if (d.type != Type.PASSIVE && d.type != Type.TRIGGERED && prof.hotbar.size() < HOTBAR_SIZE
                && !prof.hotbar.contains("skill:" + d.id)) prof.hotbar.add("skill:" + d.id);
        if (player != null && announce) {
            Fx.sound(player, Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
            Fx.sound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.8f);
            Text.send(player, "&e스킬 습득: &6" + d.name + " &7(" + d.koreanName + ", " + typeName(d.type) + ")");
        }
        return true;
    }

    public void checkAuto(PlayerProfile prof, Player player) {
        for (Def d : defs.values()) {
            if (d.acquire == Acquire.AUTO && prof.skillRank(d.id) == 0 && d.requires.met(prof)) {
                learn(prof, player, d.id, "auto", true);
            }
        }
    }

    public enum LearnResult { OK, UNKNOWN, REQUIREMENTS, NO_POINTS, MAX_RANK, NOT_LEARNABLE }

    /** Spends skill points: learns a POINTS skill, or upgrades any learned skill's rank. */
    public LearnResult spendPoint(PlayerProfile prof, Player player, String id) {
        Def d = def(id);
        if (d == null) return LearnResult.UNKNOWN;
        int rank = prof.skillRank(d.id);
        if (rank == 0) {
            if (d.acquire != Acquire.POINTS) return LearnResult.NOT_LEARNABLE;
            if (!d.requires.met(prof)) return LearnResult.REQUIREMENTS;
            if (prof.skillPoints < d.pointCost) return LearnResult.NO_POINTS;
            prof.skillPoints -= d.pointCost;
            learn(prof, player, d.id, "points", true);
            return LearnResult.OK;
        }
        if (rank >= d.maxRank) return LearnResult.MAX_RANK;
        int cost = rank + 1;
        if (prof.skillPoints < cost) return LearnResult.NO_POINTS;
        prof.skillPoints -= cost;
        prof.skills.put(d.id, rank + 1);
        WB.stats.invalidate(prof);
        if (player != null) {
            Fx.sound(player, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
            Text.send(player, "&6" + d.name + " &e랭크 " + (rank + 1) + " &a달성!");
        }
        return LearnResult.OK;
    }

    // ---- cooldowns ---------------------------------------------------------------------------------

    public long remainingMs(UUID id, String key) {
        Map<String, Long> m = readyAt.get(id);
        if (m == null) return 0;
        return Math.max(0, m.getOrDefault(key, 0L) - System.currentTimeMillis());
    }

    public void setCooldown(Player p, String key, double seconds) {
        double cdr = WB.stats.get(p, "cooldown_reduction");
        long ms = (long) (seconds * 1000 * (1 - Math.max(0, Math.min(0.6, cdr))));
        readyAt.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, System.currentTimeMillis() + ms);
    }

    public void clearCooldowns(UUID id) { readyAt.remove(id); }

    public void forget(UUID id) {
        readyAt.remove(id);
        lastUse.remove(id);
    }

    /** For triggered skills: returns the rank if learned and off cooldown, then starts the cooldown. */
    public int tryTrigger(Player p, PlayerProfile prof, String id) {
        Def d = def(id);
        if (d == null) return 0;
        int rank = prof.skillRank(d.id);
        if (rank == 0 || remainingMs(p.getUniqueId(), "skill:" + d.id) > 0) return 0;
        setCooldown(p, "skill:" + d.id, rankValue(d.cooldown, rank, 10));
        prof.addStat("skills_used", 1);
        return rank;
    }

    // ---- activation ----------------------------------------------------------------------------------

    public boolean use(Player p, String id) {
        PlayerProfile prof = WB.profiles.get(p);
        Def d = def(id);
        if (prof == null || d == null) {
            Text.send(p, "&c알 수 없는 스킬입니다.");
            return false;
        }
        int rank = prof.skillRank(d.id);
        if (rank == 0) {
            Text.send(p, "&c아직 배우지 않은 스킬입니다: " + d.name);
            return false;
        }
        if (d.type == Type.PASSIVE || d.type == Type.TRIGGERED) {
            Text.send(p, "&7" + d.name + "은(는) " + typeName(d.type) + " 스킬로 자동 발동됩니다.");
            return false;
        }
        if (p.isDead() || !p.isValid()) return false;
        long now = System.currentTimeMillis();
        Long last = lastUse.get(p.getUniqueId());
        if (last != null && now - last < 150) return false; // double-input guard
        lastUse.put(p.getUniqueId(), now);
        long rem = remainingMs(p.getUniqueId(), "skill:" + d.id);
        if (rem > 0) {
            feedback(p, "&c" + d.name + " 재사용 대기: " + String.format("%.1f", rem / 1000.0) + "초");
            return false;
        }
        double mana = rankValue(d.mana, rank, 0);
        if (prof.mana < mana) {
            feedback(p, "&c마나 부족 (" + (int) prof.mana + "/" + (int) mana + ")");
            Fx.error(p);
            return false;
        }
        boolean ok;
        try {
            ok = SkillEffects.activate(p, prof, d, rank);
        } catch (RuntimeException ex) {
            WB.plugin.getLogger().warning("Skill " + d.id + " failed: " + ex);
            ok = false;
        }
        if (!ok) return false;
        prof.mana = Math.max(0, prof.mana - mana);
        setCooldown(p, "skill:" + d.id, rankValue(d.cooldown, rank, 5));
        WB.activity.record(p, Activity.of(ActivityType.SKILL, d.id));
        return true;
    }

    public void feedback(Player p, String msg) {
        WB.hud.hold(p, 1500);
        Text.actionBar(p, msg);
    }

    public static String typeName(Type t) {
        return switch (t) {
            case ACTIVE -> "액티브";
            case PASSIVE -> "패시브";
            case TRIGGERED -> "조건 발동";
            case UTILITY -> "유틸리티";
        };
    }

    // ---- hotbar (skills + spells) -----------------------------------------------------------------------

    public boolean bind(PlayerProfile prof, String ref) {
        if (prof.hotbar.contains(ref)) return true;
        if (prof.hotbar.size() >= HOTBAR_SIZE) return false;
        prof.hotbar.add(ref);
        return true;
    }

    public void unbind(PlayerProfile prof, String ref) {
        prof.hotbar.remove(ref);
        if (prof.selectedSlot >= prof.hotbar.size()) prof.selectedSlot = 0;
    }

    public void cycle(Player p, PlayerProfile prof) {
        if (prof.hotbar.isEmpty()) {
            feedback(p, "&7등록된 능력이 없습니다. /skills 또는 /menu에서 등록하세요.");
            return;
        }
        prof.selectedSlot = (prof.selectedSlot + 1) % prof.hotbar.size();
        Fx.click(p);
        feedback(p, "&e선택: " + label(prof.hotbar.get(prof.selectedSlot)));
    }

    public void castSelected(Player p) {
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        if (prof.hotbar.isEmpty()) {
            feedback(p, "&7등록된 능력이 없습니다. /skills 또는 /menu에서 등록하세요.");
            return;
        }
        if (prof.selectedSlot >= prof.hotbar.size()) prof.selectedSlot = 0;
        activate(p, prof.hotbar.get(prof.selectedSlot));
    }

    public boolean activate(Player p, String ref) {
        if (ref.startsWith("spell:")) return WB.magic.cast(p, ref.substring(6));
        if (ref.startsWith("skill:")) return use(p, ref.substring(6));
        return false;
    }

    public String label(String ref) {
        if (ref.startsWith("spell:")) {
            MagicService.SpellDef s = WB.magic.def(ref.substring(6));
            return s == null ? ref : "&d" + s.name;
        }
        Def d = def(ref.substring(ref.indexOf(':') + 1));
        return d == null ? ref : "&e" + d.name;
    }

    public String selectedAbilityLabel(Player p, PlayerProfile prof) {
        if (prof.hotbar.isEmpty()) return null;
        if (prof.selectedSlot >= prof.hotbar.size()) prof.selectedSlot = 0;
        String ref = prof.hotbar.get(prof.selectedSlot);
        long rem = remainingMs(p.getUniqueId(), ref);
        return "[" + (prof.selectedSlot + 1) + "] " + label(ref) + (rem > 0 ? " &c" + String.format("%.1f", rem / 1000.0) + "s" : " &a✔");
    }

    @Override
    public void contribute(PlayerProfile p, StatSheet.Builder b) {
        for (Map.Entry<String, Integer> e : p.skills.entrySet()) {
            Def d = defs.get(e.getKey());
            if (d == null || d.passiveStats.isEmpty()) continue;
            for (Map.Entry<String, List<Double>> s : d.passiveStats.entrySet())
                b.add(s.getKey(), rankValue(s.getValue(), e.getValue(), 0), d.name);
        }
    }
}
