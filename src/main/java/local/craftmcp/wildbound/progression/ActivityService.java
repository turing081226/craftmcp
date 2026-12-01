package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The integration backbone. Every gameplay listener reports {@link Activity activities} here; this
 * service applies anti-abuse, awards XP / proficiency / gold from experience.yml, updates statistics
 * and notifies every subscriber (quests, guilds, world events, professions). Condition-based systems
 * (achievements, traits, profession discovery, auto-unlocked skills and spells) are re-evaluated once
 * per second for players that changed, instead of on every event.
 */
public final class ActivityService {
    public interface Subscriber {
        void onActivity(Player player, PlayerProfile prof, Activity a);
    }

    private ActivityRules rules = new ActivityRules();
    private AbuseGuard guard = new AbuseGuard(60_000, new AbuseGuard.Limits(40, 0.03, 0.1));
    private final List<Subscriber> subscribers = new ArrayList<>();
    private final Set<UUID> dirty = new HashSet<>();
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Map<UUID, Long> restedUntil = new HashMap<>();
    private long afkMs = 120_000;
    private final Set<ActivityType> afkTypes = EnumSet.noneOf(ActivityType.class);
    public double spawnerMultiplier = 0.2;
    public double restedBonus = 0.1;

    public void load(ConfigurationSection exp) {
        if (exp == null) return;
        TargetMatcher.clearTags();
        ConfigurationSection tags = exp.getConfigurationSection("tags");
        if (tags != null) for (String t : tags.getKeys(false)) TargetMatcher.defineTag(t, tags.getStringList(t));
        rules = ActivityRules.parse(exp.getConfigurationSection("activities"));
        ConfigurationSection ab = exp.getConfigurationSection("anti-abuse");
        guard = AbuseGuard.fromConfig(ab);
        afkTypes.clear();
        if (ab != null) {
            afkMs = ab.getLong("afk-seconds", 120) * 1000L;
            spawnerMultiplier = ab.getDouble("spawner-mob-multiplier", 0.2);
            for (String s : ab.getStringList("afk-types")) {
                ActivityType t = ActivityType.parse(s);
                if (t != null) afkTypes.add(t);
            }
        }
    }

    public void subscribe(Subscriber s) { subscribers.add(s); }

    public ActivityRules rules() { return rules; }

    public AbuseGuard guard() { return guard; }

    public void record(Player p, Activity a) {
        record(p, a, 1.0);
    }

    public void record(Player p, Activity a, double extraMultiplier) {
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        record(prof, p, a, extraMultiplier);
    }

    /** Core pipeline; {@code player} may be null (offline simulation / self test). */
    public void record(PlayerProfile prof, Player player, Activity a, double extraMultiplier) {
        long now = System.currentTimeMillis();
        double mult = guard.hit(prof.uuid.toString(), a, now) * extraMultiplier;
        if (player != null && afkTypes.contains(a.type()) && isAfk(player)) mult = 0;

        StatTracker.apply(prof, a);
        ActivityRules.Result r = rules.evaluate(a);
        if (r != null && mult > 0) {
            double xpMult = 1.0;
            double profMult = 1.0;
            StatSheet sheet = WB.stats.sheet(prof);
            xpMult += sheet.get("xp_bonus");
            if (r.proficiency() != null) {
                double specific = sheet.get("xp_" + r.proficiency().toLowerCase(Locale.ROOT));
                xpMult += specific;
                profMult += specific;
            }
            if (WB.events != null) {
                double ev = WB.events.multiplier(a.type());
                xpMult *= ev;
                profMult *= ev;
            }
            Long rested = restedUntil.get(prof.uuid);
            if (rested != null && rested > now) xpMult += restedBonus;
            String label = r.proficiency() == null ? null : local.craftmcp.wildbound.core.Text.pretty(r.proficiency());
            if (r.xp() > 0) WB.progression.grantXp(prof, player, r.xp() * mult * xpMult, label);
            if (r.profXp() > 0) WB.progression.grantProficiency(prof, player, r.proficiency(), r.profXp() * mult * profMult);
            if (r.gold() > 0) {
                long g = Math.round(r.gold() * mult);
                if (g > 0) WB.economy.deposit(prof, g, "activity:" + a.type().name().toLowerCase(Locale.ROOT));
            }
        }
        for (Subscriber s : subscribers) {
            try {
                s.onActivity(player, prof, a);
            } catch (RuntimeException ex) {
                WB.plugin.getLogger().log(Level.WARNING, "activity subscriber failed for " + a, ex);
            }
        }
        dirty.add(prof.uuid);
    }

    public void markDirty(UUID id) { dirty.add(id); }

    /** Once per second: evaluate condition-based unlocks for players whose data changed. */
    public void tick() {
        if (dirty.isEmpty()) return;
        List<UUID> ids = new ArrayList<>(dirty);
        dirty.clear();
        for (UUID id : ids) {
            PlayerProfile prof = WB.profiles.get(id);
            if (prof == null) continue;
            Player p = Bukkit.getPlayer(id);
            evaluate(prof, p);
        }
        guard.cleanup(System.currentTimeMillis());
    }

    /** Runs every condition-based check for one profile; safe with a null player. */
    public void evaluate(PlayerProfile prof, Player p) {
        try {
            WB.skills.checkAuto(prof, p);
            WB.magic.checkAuto(prof, p);
            WB.traits.check(prof, p);
            WB.professions.checkOffers(prof, p);
            WB.achievements.check(prof, p);
        } catch (RuntimeException ex) {
            WB.plugin.getLogger().log(Level.WARNING, "evaluation failed for " + prof.name, ex);
        }
    }

    public void touch(Player p) { lastActive.put(p.getUniqueId(), System.currentTimeMillis()); }

    public boolean isAfk(Player p) {
        Long t = lastActive.get(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t > afkMs;
    }

    public void setRested(UUID id, long untilMs) { restedUntil.put(id, untilMs); }

    public long restedUntil(UUID id) { return restedUntil.getOrDefault(id, 0L); }

    public void forget(UUID id) {
        lastActive.remove(id);
        guard.forget(id.toString());
    }
}
