package local.craftmcp.wildbound.reputation;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.quest.QuestService;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Trust, Honor, Fame and Notoriety (plus per-NPC relations and guild reputation). Positive gains are
 * capped per day per type to prevent farming; notoriety decays slowly while playing peacefully.
 */
public final class ReputationService {
    public enum Tier { HOSTILE, WARY, NEUTRAL, FRIENDLY, HONORED }

    private int min = -1000, max = 1000;
    private final Map<String, Integer> dailyCaps = new HashMap<>();
    private int npcRelationCap = 500;
    private double priceSwing = 0.15;
    private int notorietyDecay = 1;

    public void load(ConfigurationSection s) {
        dailyCaps.clear();
        if (s == null) return;
        min = s.getInt("min", -1000);
        max = s.getInt("max", 1000);
        npcRelationCap = s.getInt("npc-relation-cap", 500);
        priceSwing = s.getDouble("price-swing", 0.15);
        notorietyDecay = s.getInt("notoriety-decay-per-10min", 1);
        ConfigurationSection caps = s.getConfigurationSection("daily-gain-cap");
        if (caps != null) for (String k : caps.getKeys(false)) dailyCaps.put(k.toUpperCase(Locale.ROOT), caps.getInt(k));
    }

    /** Changes a reputation type. Positive gains respect the daily cap unless {@code bypassCap}. Returns applied delta. */
    public int change(PlayerProfile p, Player pl, String type, int delta, String reason, boolean bypassCap) {
        type = type.toUpperCase(Locale.ROOT);
        if (delta == 0) return 0;
        if (delta > 0 && !type.equals("NOTORIETY")) {
            delta = (int) Math.round(delta * (1 + WB.stats.sheet(p).get("rep_gain")));
            Integer cap = dailyCaps.get(type);
            if (cap != null && !bypassCap) {
                String day = QuestService.dayKey();
                double used = p.counter(day, "rep:" + type);
                int allowed = (int) Math.max(0, cap - used);
                delta = Math.min(delta, allowed);
                if (delta <= 0) return 0;
                p.addCounter(day, "rep:" + type, delta);
            }
        }
        int before = p.rep(type);
        int after = Math.max(min, Math.min(max, before + delta));
        p.reputation.put(type, after);
        int applied = after - before;
        if (applied != 0 && pl != null) {
            String col = type.equals("NOTORIETY") ? (applied > 0 ? "&c" : "&a") : (applied > 0 ? "&d" : "&c");
            WB.hud.flash(pl, col + (applied > 0 ? "+" : "") + applied + " " + Text.pretty(type));
        }
        if (applied != 0) WB.activity.markDirty(p.uuid);
        return applied;
    }

    public void changeNpc(PlayerProfile p, String npcId, int delta) {
        int v = p.npcRelations.getOrDefault(npcId, 0) + delta;
        p.npcRelations.put(npcId, Math.max(-npcRelationCap, Math.min(npcRelationCap, v)));
    }

    /** Overall standing with one NPC: personal relation + trust/honor, minus notoriety. */
    public int standing(PlayerProfile p, String npcId) {
        return p.npcRelations.getOrDefault(npcId, 0) + p.rep("TRUST") / 2 + p.rep("HONOR") / 4 - p.rep("NOTORIETY");
    }

    public Tier tier(PlayerProfile p, String npcId) {
        int s = standing(p, npcId);
        if (s < -50) return Tier.HOSTILE;
        if (s < 0) return Tier.WARY;
        if (s < 50) return Tier.NEUTRAL;
        if (s < 150) return Tier.FRIENDLY;
        return Tier.HONORED;
    }

    public static String tierName(Tier t) {
        return switch (t) {
            case HOSTILE -> "&4적대";
            case WARY -> "&c경계";
            case NEUTRAL -> "&7중립";
            case FRIENDLY -> "&a우호";
            case HONORED -> "&6존경";
        };
    }

    /** Price multiplier when the player buys from an NPC (lower is better). */
    public double buyMultiplier(PlayerProfile p, String npcId) {
        double s = Math.max(-200, Math.min(200, standing(p, npcId))) / 200.0;
        double m = 1 - s * priceSwing - WB.stats.sheet(p).get("npc_buy_discount");
        return Math.max(0.5, m);
    }

    /** Price multiplier when the player sells to an NPC (higher is better). */
    public double sellMultiplier(PlayerProfile p, String npcId) {
        double s = Math.max(-200, Math.min(200, standing(p, npcId))) / 200.0;
        double m = 1 + s * priceSwing + WB.stats.sheet(p).get("npc_sell_bonus");
        return Math.max(0.3, Math.min(1.6, m));
    }

    /** Every 10 minutes: notoriety slowly fades for online players. */
    public void decayTick() {
        for (PlayerProfile p : WB.profiles.all()) {
            int n = p.rep("NOTORIETY");
            if (n > 0) p.reputation.put("NOTORIETY", Math.max(0, n - notorietyDecay));
            Player pl = Bukkit.getPlayer(p.uuid);
            if (pl == null) continue;
        }
    }

    public int guildReputation(PlayerProfile p) {
        return p.rep("GUILD");
    }
}
