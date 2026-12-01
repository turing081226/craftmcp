package local.craftmcp.wildbound.discovery;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Discovery journal: biomes, structures, rare items, regions, events, hidden actions, magic, NPCs and
 * professions. Each first discovery grants category rewards; the first player on the server to find
 * something is recorded as its pioneer.
 */
public final class DiscoveryService {
    public static final List<String> CATEGORIES = List.of("BIOME", "STRUCTURE", "RARE_ITEM", "REGION", "EVENT",
            "HIDDEN", "MAGIC", "NPC", "PROFESSION", "TRAIT");

    public record Region(String id, String name, String environment, Double maxY, Double minY, Double minDistance) {}

    public record Hidden(String id, String name, String description) {}

    private final Map<String, Reward> categoryRewards = new LinkedHashMap<>();
    private final Map<String, String> structures = new LinkedHashMap<>();
    private final Set<Material> rareItems = new LinkedHashSet<>();
    private final List<Region> regions = new ArrayList<>();
    private final Map<String, Hidden> hidden = new LinkedHashMap<>();
    private final Map<String, String> names = new LinkedHashMap<>();

    public void load(ConfigurationSection root) {
        categoryRewards.clear();
        structures.clear();
        rareItems.clear();
        regions.clear();
        hidden.clear();
        if (root == null) return;
        ConfigurationSection cr = root.getConfigurationSection("category-rewards");
        if (cr != null) for (String k : cr.getKeys(false)) categoryRewards.put(k.toUpperCase(Locale.ROOT), Reward.parse(cr.getConfigurationSection(k)));
        ConfigurationSection st = root.getConfigurationSection("structures");
        if (st != null) for (String k : st.getKeys(false)) structures.put(k, st.getString(k));
        for (String m : root.getStringList("rare-items")) {
            Material mat = Material.matchMaterial(m);
            if (mat != null) rareItems.add(mat);
        }
        ConfigurationSection rg = root.getConfigurationSection("regions");
        if (rg != null) for (String k : rg.getKeys(false)) {
            ConfigurationSection s = rg.getConfigurationSection(k);
            if (s == null) continue;
            regions.add(new Region(k, s.getString("name", Text.pretty(k)), s.getString("environment", "NORMAL").toUpperCase(Locale.ROOT),
                    s.contains("max-y") ? s.getDouble("max-y") : null, s.contains("min-y") ? s.getDouble("min-y") : null,
                    s.contains("min-distance") ? s.getDouble("min-distance") : null));
        }
        ConfigurationSection hd = root.getConfigurationSection("hidden");
        if (hd != null) for (String k : hd.getKeys(false)) {
            ConfigurationSection s = hd.getConfigurationSection(k);
            if (s == null) continue;
            hidden.put(k, new Hidden(k, s.getString("name", Text.pretty(k)), s.getString("description", "")));
        }
    }

    public Map<String, String> structures() { return structures; }

    public Set<Material> rareItems() { return rareItems; }

    public List<Region> regions() { return regions; }

    public Map<String, Hidden> hidden() { return hidden; }

    public static String category(String key) {
        int i = key.indexOf(':');
        String c = i < 0 ? key : key.substring(0, i);
        return switch (c) {
            case "biome" -> "BIOME";
            case "structure" -> "STRUCTURE";
            case "item" -> "RARE_ITEM";
            case "region" -> "REGION";
            case "event" -> "EVENT";
            case "magic" -> "MAGIC";
            case "npc" -> "NPC";
            case "profession" -> "PROFESSION";
            default -> "HIDDEN";
        };
    }

    public String displayName(String key) {
        String n = names.get(key);
        if (n != null) return n;
        if (key.startsWith("hidden:") && hidden.containsKey(key.substring(7))) return hidden.get(key.substring(7)).name();
        return Text.pretty(key.substring(key.indexOf(':') + 1));
    }

    /** Records a discovery; returns true if it was new. Safe with a null player. */
    public boolean discover(PlayerProfile p, Player pl, String key, String name, String categoryOverride) {
        if (p.discoveries.containsKey(key)) return false;
        p.discoveries.put(key, System.currentTimeMillis());
        names.putIfAbsent(key, name);
        String cat = categoryOverride != null ? categoryOverride : category(key);
        switch (cat) {
            case "BIOME" -> p.addStat("biomes_found", 1);
            case "STRUCTURE" -> p.addStat("structures_found", 1);
            case "RARE_ITEM" -> p.addStat("rare_items_found", 1);
            default -> { }
        }
        boolean quiet = cat.equals("PROFESSION") || cat.equals("MAGIC") || cat.equals("TRAIT");
        if (pl != null && !quiet) {
            Fx.discovery(pl);
            Text.title(pl, "&b발견!", "&f" + name);
            Text.send(pl, "&b새로운 발견 &7[" + Text.pretty(cat) + "]&b: &f" + name + " &8(/journal)");
        }
        Reward r = categoryRewards.get(cat);
        if (r != null && !r.isEmpty()) {
            double mult = 1 + WB.stats.sheet(p).get("discovery_bonus");
            WB.rewards.grant(p, pl, r.scaled(mult), "discovery");
        }
        WB.activity.record(p, pl, Activity.of(ActivityType.DISCOVER, key, 1, java.util.Set.of("#" + cat.toLowerCase(Locale.ROOT))), 1.0);
        claimPioneer(p, key, name);
        return true;
    }

    private void claimPioneer(PlayerProfile p, String key, String name) {
        if (key.startsWith("profession:") || key.startsWith("hidden:trait_")) return;
        final String who = p.name;
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT OR IGNORE INTO world_discoveries(dkey,uuid,name,ts) VALUES (?,?,?,?)")) {
                ps.setString(1, key);
                ps.setString(2, p.uuid.toString());
                ps.setString(3, who);
                ps.setLong(4, System.currentTimeMillis());
                return ps.executeUpdate();
            }
        }).thenAccept(rows -> {
            if (rows == null || rows == 0) return;
            Bukkit.getScheduler().runTask(WB.plugin, () -> {
                PlayerProfile live = WB.profiles.get(p.uuid);
                PlayerProfile target = live != null ? live : p;
                target.addStat("first_discoveries", 1);
                WB.activity.markDirty(target.uuid);
                Player pl = Bukkit.getPlayer(p.uuid);
                if (pl != null && !key.startsWith("npc:") && !key.startsWith("magic:")) {
                    Text.send(pl, "&6서버 최초 발견! &e" + name + "&7 - 개척자로 기록되었습니다.");
                }
            });
        });
    }

    public Reward categoryReward(String cat) { return categoryRewards.get(cat); }
}
