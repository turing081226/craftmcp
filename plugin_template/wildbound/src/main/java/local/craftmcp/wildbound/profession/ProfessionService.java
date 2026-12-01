package local.craftmcp.wildbound.profession;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.ActivityType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Dynamic professions: discovered from proficiencies, attributes and activity history, offered to the
 * player, and accepted or declined. Accepted professions grow in rank through related activity and
 * contribute stat bonuses, unique flags (implemented in {@link ProfessionListener}) and unlocks.
 */
public final class ProfessionService implements ActivityService.Subscriber, StatCalculator.Source {
    public static final class Def {
        public String id, name, category, icon, koreanName;
        public List<String> description = new ArrayList<>();
        public List<String> perksText = new ArrayList<>();
        public Requirements requires = new Requirements();
        public final Map<String, Double> statBonus = new LinkedHashMap<>();
        public final Set<String> flags = new LinkedHashSet<>();
        public final List<String> unlockSkills = new ArrayList<>();
        public final List<String> unlockSpells = new ArrayList<>();
        public final Map<ActivityType, Double> xpFrom = new EnumMap<>(ActivityType.class);
    }

    public enum Result { OK, NOT_OFFERED, FULL, ALREADY, UNKNOWN, REQUIREMENTS }

    private final Map<String, Def> defs = new LinkedHashMap<>();
    private int maxProfessions = 2;
    private long declineCooldownMs = 3_600_000;
    private double[] rankXp = {0, 300, 1200, 4000};
    private String[] rankNames = {"Novice", "Adept", "Expert", "Master"};
    private double[] rankMult = {1.0, 1.25, 1.5, 2.0};

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        maxProfessions = root.getInt("max-professions", 2);
        declineCooldownMs = root.getLong("decline-cooldown-minutes", 60) * 60_000L;
        ConfigurationSection ranks = root.getConfigurationSection("ranks");
        if (ranks != null) {
            List<String> keys = new ArrayList<>(ranks.getKeys(false));
            rankXp = new double[keys.size()];
            rankNames = new String[keys.size()];
            rankMult = new double[keys.size()];
            for (int i = 0; i < keys.size(); i++) {
                ConfigurationSection r = ranks.getConfigurationSection(keys.get(i));
                rankNames[i] = keys.get(i);
                rankXp[i] = r == null ? 0 : r.getDouble("xp", 0);
                rankMult[i] = r == null ? 1 : r.getDouble("multiplier", 1);
            }
        }
        ConfigurationSection ps = root.getConfigurationSection("professions");
        if (ps == null) return;
        for (String id : ps.getKeys(false)) {
            ConfigurationSection s = ps.getConfigurationSection(id);
            if (s == null) continue;
            Def d = new Def();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.koreanName = s.getString("korean", d.name);
            d.category = s.getString("category", "GENERAL").toUpperCase(Locale.ROOT);
            d.icon = s.getString("icon", "BOOK");
            d.description = s.getStringList("description");
            d.perksText = s.getStringList("perks");
            d.requires = Requirements.parse(s.getConfigurationSection("requires"));
            ConfigurationSection sb = s.getConfigurationSection("stat-bonus");
            if (sb != null) for (String k : sb.getKeys(false)) d.statBonus.put(k, sb.getDouble(k));
            for (String f : s.getStringList("flags")) d.flags.add(f.toLowerCase(Locale.ROOT));
            for (String k : s.getStringList("unlock-skills")) d.unlockSkills.add(k.toLowerCase(Locale.ROOT));
            for (String k : s.getStringList("unlock-spells")) d.unlockSpells.add(k.toLowerCase(Locale.ROOT));
            ConfigurationSection xf = s.getConfigurationSection("xp-from");
            if (xf != null) for (String k : xf.getKeys(false)) {
                ActivityType t = ActivityType.parse(k);
                if (t != null) d.xpFrom.put(t, xf.getDouble(k));
            }
            defs.put(d.id, d);
        }
    }

    public Map<String, Def> defs() { return defs; }

    public Def def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public int maxProfessions() { return maxProfessions; }

    // ---- discovery ------------------------------------------------------------------------------

    /** Offers every profession whose requirements are now met. */
    public void checkOffers(PlayerProfile prof, Player player) {
        long now = System.currentTimeMillis();
        for (Def d : defs.values()) {
            if (prof.hasProfession(d.id) || prof.professionOffers.containsKey(d.id)) continue;
            Long declined = prof.declinedProfessions.get(d.id);
            if (declined != null && now - declined < declineCooldownMs) continue;
            if (!d.requires.met(prof)) continue;
            prof.professionOffers.put(d.id, now);
            WB.discoveries.discover(prof, player, "profession:" + d.id, d.name, "PROFESSION");
            if (player != null) notifyOffer(player, d);
        }
    }

    private void notifyOffer(Player player, Def d) {
        Fx.sound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.1f);
        Text.title(player, "&6새로운 길이 열렸다", "&e" + d.name + " &7(" + d.koreanName + ")");
        Text.send(player, "&e당신의 행동이 &6" + d.name + "&e의 자질을 드러냈습니다!");
        Component accept = Text.comp("&a&l[수락]").clickEvent(ClickEvent.runCommand("/profession accept " + d.id))
                .hoverEvent(HoverEvent.showText(Text.comp("&7" + d.name + " 직업을 수락합니다")));
        Component decline = Text.comp("&c&l[거절]").clickEvent(ClickEvent.runCommand("/profession decline " + d.id))
                .hoverEvent(HoverEvent.showText(Text.comp("&7지금은 거절합니다 (나중에 다시 제안됨)")));
        Component info = Text.comp("&b&l[정보]").clickEvent(ClickEvent.runCommand("/profession"));
        player.sendMessage(Text.comp("  ").append(accept).append(Text.comp(" ")).append(decline).append(Text.comp(" ")).append(info));
    }

    public Result accept(PlayerProfile prof, Player player, String id, boolean force) {
        Def d = def(id);
        if (d == null) return Result.UNKNOWN;
        if (prof.hasProfession(d.id)) return Result.ALREADY;
        if (!force && !prof.professionOffers.containsKey(d.id)) return d.requires.met(prof) ? Result.NOT_OFFERED : Result.REQUIREMENTS;
        if (prof.professions.size() >= maxProfessions) return Result.FULL;
        prof.professionOffers.remove(d.id);
        prof.declinedProfessions.remove(d.id);
        prof.professions.add(d.id);
        prof.professionXp.putIfAbsent(d.id, 0.0);
        for (String s : d.unlockSkills) WB.skills.learn(prof, player, s, "profession:" + d.id, true);
        for (String s : d.unlockSpells) WB.magic.learn(prof, player, s, "profession:" + d.id);
        WB.stats.invalidate(prof);
        WB.activity.markDirty(prof.uuid);
        if (player != null) {
            Fx.levelUp(player);
            Text.title(player, "&6" + d.name, "&e새로운 직업을 받아들였다");
            Text.send(player, "&a직업 &6" + d.name + "&a을(를) 수락했습니다. 고유 능력이 활성화됩니다.");
            for (String perk : d.perksText) Text.raw(player, "  &7• " + perk);
        }
        return Result.OK;
    }

    public boolean decline(PlayerProfile prof, Player player, String id) {
        Def d = def(id);
        if (d == null || prof.professionOffers.remove(d.id) == null) return false;
        prof.declinedProfessions.put(d.id, System.currentTimeMillis());
        if (player != null) Text.send(player, "&7" + d.name + " 제안을 거절했습니다. 나중에 다시 제안될 수 있습니다.");
        return true;
    }

    /** Leaves an active profession. Rank progress and all proficiency / history data are kept. */
    public boolean leave(PlayerProfile prof, Player player, String id) {
        Def d = def(id);
        if (d == null || !prof.professions.remove(d.id)) return false;
        prof.declinedProfessions.put(d.id, 0L); // re-offer immediately if still qualified
        WB.stats.invalidate(prof);
        if (player != null) Text.send(player, "&e" + d.name + " 직업을 내려놓았습니다. &7(랭크 기록은 유지됩니다)");
        return true;
    }

    public boolean setPrimary(PlayerProfile prof, String id) {
        Def d = def(id);
        if (d == null || !prof.professions.remove(d.id)) return false;
        prof.professions.add(0, d.id);
        WB.stats.invalidate(prof);
        return true;
    }

    // ---- rank ------------------------------------------------------------------------------------

    public int rank(PlayerProfile prof, String id) {
        double xp = prof.professionXp.getOrDefault(id, 0.0);
        int r = 0;
        for (int i = 0; i < rankXp.length; i++) if (xp >= rankXp[i]) r = i;
        return r;
    }

    public String rankName(int r) { return rankNames[Math.max(0, Math.min(rankNames.length - 1, r))]; }

    public double rankProgress(PlayerProfile prof, String id) {
        int r = rank(prof, id);
        if (r >= rankXp.length - 1) return 1;
        double xp = prof.professionXp.getOrDefault(id, 0.0);
        return (xp - rankXp[r]) / (rankXp[r + 1] - rankXp[r]);
    }

    public double nextRankXp(PlayerProfile prof, String id) {
        int r = rank(prof, id);
        return r >= rankXp.length - 1 ? rankXp[rankXp.length - 1] : rankXp[r + 1];
    }

    public double rankMultiplier(PlayerProfile prof, String id) {
        return rankMult[Math.max(0, Math.min(rankMult.length - 1, rank(prof, id)))];
    }

    @Override
    public void onActivity(Player player, PlayerProfile prof, Activity a) {
        for (String id : prof.professions) {
            Def d = defs.get(id);
            if (d == null) continue;
            Double per = d.xpFrom.get(a.type());
            if (per == null || per <= 0) continue;
            int before = rank(prof, id);
            prof.professionXp.merge(id, per * a.amount(), Double::sum);
            int after = rank(prof, id);
            if (after > before) {
                WB.stats.invalidate(prof);
                if (player != null) {
                    Fx.levelUp(player);
                    Text.send(player, "&6" + d.name + " &e랭크 상승: &6" + rankName(after) + " &7(보너스 x" + rankMult[after] + ")");
                }
            }
        }
    }

    @Override
    public void contribute(PlayerProfile p, StatSheet.Builder b) {
        for (String id : p.professions) {
            Def d = defs.get(id);
            if (d == null) continue;
            double m = rankMultiplier(p, id);
            for (Map.Entry<String, Double> e : d.statBonus.entrySet()) b.add(e.getKey(), e.getValue() * m, d.name);
            for (String f : d.flags) b.flag(f);
        }
    }
}
