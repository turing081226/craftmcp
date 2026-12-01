package local.craftmcp.wildbound.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Everything Wildbound knows about one player. Pure data (serialised to JSON with Gson) so it can be
 * unit tested and safely snapshotted on the main thread before an asynchronous save.
 */
public class PlayerProfile {
    public static final int DATA_VERSION = 1;

    public int dataVersion = DATA_VERSION;
    public long revision = 0;
    public UUID uuid;
    public String name = "";

    // progression
    public int level = 1;
    public double xp = 0;
    public double totalXp = 0;
    public int attributePoints = 0;
    public int skillPoints = 0;
    public Map<String, Integer> attributes = new LinkedHashMap<>();
    public Map<String, ProfProgress> proficiencies = new LinkedHashMap<>();

    // identity
    public List<String> professions = new ArrayList<>();
    public Map<String, Long> professionOffers = new LinkedHashMap<>();
    public Map<String, Long> declinedProfessions = new LinkedHashMap<>();
    public Map<String, Double> professionXp = new LinkedHashMap<>();
    public Set<String> traits = new LinkedHashSet<>();
    public Set<String> activeTraits = new LinkedHashSet<>();

    // abilities
    public Map<String, Integer> skills = new LinkedHashMap<>();
    public Set<String> spells = new LinkedHashSet<>();
    public Map<String, Double> masteryXp = new LinkedHashMap<>();
    public double mana = 0;
    public List<String> hotbar = new ArrayList<>();
    public int selectedSlot = 0;

    // quests / achievements / discoveries
    public Map<String, QuestProgress> activeQuests = new LinkedHashMap<>();
    public Map<String, Long> questLastCompleted = new LinkedHashMap<>();
    public Map<String, Integer> questCompletions = new LinkedHashMap<>();
    public String dailyBoardKey = "";
    public List<String> dailyBoard = new ArrayList<>();
    public String weeklyBoardKey = "";
    public List<String> weeklyBoard = new ArrayList<>();
    public Map<String, Long> achievements = new LinkedHashMap<>();
    public Map<String, Long> discoveries = new LinkedHashMap<>();
    public Map<String, Long> stats = new LinkedHashMap<>();
    public Set<String> exploredCells = new LinkedHashSet<>();

    // social / economy
    public Map<String, Integer> reputation = new LinkedHashMap<>();
    public Map<String, Integer> npcRelations = new LinkedHashMap<>();
    public long gold = 0;
    public long bank = 0;
    public String guildId;

    // misc
    public long playtimeSeconds = 0;
    public long firstJoin = 0;
    public long lastSeen = 0;
    public Map<String, Boolean> settings = new LinkedHashMap<>();
    public String counterDay = "";
    public Map<String, Double> dailyCounters = new LinkedHashMap<>();

    public static class ProfProgress {
        public int level = 1;
        public double xp = 0;

        public ProfProgress() {}

        public ProfProgress(int level, double xp) {
            this.level = level;
            this.xp = xp;
        }
    }

    public static class QuestProgress {
        public String id;
        public long accepted;
        public long expires;
        public Map<String, Integer> progress = new LinkedHashMap<>();
        public boolean complete;

        public QuestProgress() {}

        public QuestProgress(String id, long accepted, long expires) {
            this.id = id;
            this.accepted = accepted;
            this.expires = expires;
        }
    }

    public PlayerProfile() {}

    public PlayerProfile(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
        long now = System.currentTimeMillis();
        this.firstJoin = now;
        this.lastSeen = now;
    }

    /** Repairs nulls left by older or hand-edited JSON. */
    public PlayerProfile normalize() {
        if (attributes == null) attributes = new LinkedHashMap<>();
        if (proficiencies == null) proficiencies = new LinkedHashMap<>();
        if (professions == null) professions = new ArrayList<>();
        if (professionOffers == null) professionOffers = new LinkedHashMap<>();
        if (declinedProfessions == null) declinedProfessions = new LinkedHashMap<>();
        if (professionXp == null) professionXp = new LinkedHashMap<>();
        if (traits == null) traits = new LinkedHashSet<>();
        if (activeTraits == null) activeTraits = new LinkedHashSet<>();
        if (skills == null) skills = new LinkedHashMap<>();
        if (spells == null) spells = new LinkedHashSet<>();
        if (masteryXp == null) masteryXp = new LinkedHashMap<>();
        if (hotbar == null) hotbar = new ArrayList<>();
        if (activeQuests == null) activeQuests = new LinkedHashMap<>();
        if (questLastCompleted == null) questLastCompleted = new LinkedHashMap<>();
        if (questCompletions == null) questCompletions = new LinkedHashMap<>();
        if (dailyBoard == null) dailyBoard = new ArrayList<>();
        if (weeklyBoard == null) weeklyBoard = new ArrayList<>();
        if (dailyBoardKey == null) dailyBoardKey = "";
        if (weeklyBoardKey == null) weeklyBoardKey = "";
        if (achievements == null) achievements = new LinkedHashMap<>();
        if (discoveries == null) discoveries = new LinkedHashMap<>();
        if (stats == null) stats = new LinkedHashMap<>();
        if (exploredCells == null) exploredCells = new LinkedHashSet<>();
        if (reputation == null) reputation = new LinkedHashMap<>();
        if (npcRelations == null) npcRelations = new LinkedHashMap<>();
        if (settings == null) settings = new LinkedHashMap<>();
        if (dailyCounters == null) dailyCounters = new LinkedHashMap<>();
        if (counterDay == null) counterDay = "";
        if (name == null) name = "";
        for (QuestProgress q : activeQuests.values()) if (q.progress == null) q.progress = new LinkedHashMap<>();
        if (level < 1) level = 1;
        if (gold < 0) gold = 0;
        if (bank < 0) bank = 0;
        if (Double.isNaN(mana) || mana < 0) mana = 0;
        return this;
    }

    // ---- convenience accessors ------------------------------------------------------------

    public int attr(String key) { return attributes.getOrDefault(key, 0); }

    public ProfProgress prof(String key) {
        return proficiencies.computeIfAbsent(key, k -> new ProfProgress());
    }

    public int profLevel(String key) {
        ProfProgress p = proficiencies.get(key);
        return p == null ? 1 : p.level;
    }

    public long stat(String key) { return stats.getOrDefault(key, 0L); }

    public long addStat(String key, long delta) {
        long v = stat(key) + delta;
        stats.put(key, v);
        return v;
    }

    public void maxStat(String key, long value) {
        if (value > stat(key)) stats.put(key, value);
    }

    public int rep(String key) { return reputation.getOrDefault(key, 0); }

    public boolean setting(String key, boolean def) { return settings.getOrDefault(key, def); }

    public boolean hasProfession(String id) { return professions.contains(id); }

    public int skillRank(String id) { return skills.getOrDefault(id, 0); }

    /** Daily counters reset when the calendar day key changes. */
    public double counter(String day, String key) {
        if (!day.equals(counterDay)) {
            counterDay = day;
            dailyCounters.clear();
        }
        return dailyCounters.getOrDefault(key, 0.0);
    }

    public void addCounter(String day, String key, double delta) {
        double v = counter(day, key) + delta;
        dailyCounters.put(key, v);
    }
}
