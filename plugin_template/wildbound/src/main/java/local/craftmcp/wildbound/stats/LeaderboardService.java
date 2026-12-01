package local.craftmcp.wildbound.stats;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cached leaderboards. The DB summary columns are refreshed asynchronously every minute and merged
 * with live values of online players so the board is never stale for people currently playing.
 */
public final class LeaderboardService {
    public enum Category { LEVEL, GOLD, QUESTS, ACHIEVEMENTS, DISCOVERIES, PLAYTIME }

    public record Entry(String name, long value, int level) {}

    private final Map<Category, List<Entry>> cache = new HashMap<>();

    public static String column(Category c) {
        return switch (c) {
            case LEVEL -> "total_xp";
            case GOLD -> "gold";
            case QUESTS -> "quests";
            case ACHIEVEMENTS -> "achievements";
            case DISCOVERIES -> "discoveries";
            case PLAYTIME -> "playtime";
        };
    }

    public static String label(Category c) {
        return switch (c) {
            case LEVEL -> "레벨";
            case GOLD -> "재산";
            case QUESTS -> "퀘스트";
            case ACHIEVEMENTS -> "업적";
            case DISCOVERIES -> "발견";
            case PLAYTIME -> "플레이 시간";
        };
    }

    static long live(Category c, PlayerProfile p) {
        return switch (c) {
            case LEVEL -> (long) p.totalXp;
            case GOLD -> p.gold + p.bank;
            case QUESTS -> p.stat("quests_completed");
            case ACHIEVEMENTS -> p.achievements.size();
            case DISCOVERIES -> p.discoveries.size();
            case PLAYTIME -> p.playtimeSeconds;
        };
    }

    public void refresh() {
        WB.db.async(c -> {
            Map<Category, List<Entry>> out = new HashMap<>();
            for (Category cat : Category.values()) {
                List<Entry> list = new ArrayList<>();
                try (PreparedStatement ps = c.prepareStatement("SELECT name, " + column(cat) + ", level FROM profiles ORDER BY " + column(cat) + " DESC LIMIT 20")) {
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) list.add(new Entry(rs.getString(1), (long) rs.getDouble(2), rs.getInt(3)));
                    }
                }
                out.put(cat, list);
            }
            return out;
        }).thenAccept(out -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            cache.clear();
            cache.putAll(out);
        }));
    }

    public List<Entry> top(Category cat, int n) {
        Map<String, Entry> merged = new LinkedHashMap<>();
        for (Entry e : cache.getOrDefault(cat, List.of())) merged.put(e.name().toLowerCase(), e);
        for (PlayerProfile p : WB.profiles.all()) merged.put(p.name.toLowerCase(), new Entry(p.name, live(cat, p), p.level));
        List<Entry> list = new ArrayList<>(merged.values());
        list.sort(Comparator.comparingLong(Entry::value).reversed());
        return list.subList(0, Math.min(n, list.size()));
    }

    public int rankOf(Category cat, String name) {
        List<Entry> all = top(cat, 1000);
        for (int i = 0; i < all.size(); i++) if (all.get(i).name().equalsIgnoreCase(name)) return i + 1;
        return -1;
    }
}
