package local.craftmcp.wildbound;

import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.AbuseGuard;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityRules;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.Leveling;
import local.craftmcp.wildbound.progression.StatTracker;
import local.craftmcp.wildbound.progression.TargetMatcher;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ProgressionTest {
    static YamlConfiguration exp;

    @BeforeAll
    static void load() {
        exp = ConfigManager.fromResource("experience.yml");
        assertNotNull(exp);
        TargetMatcher.clearTags();
        var tags = exp.getConfigurationSection("tags");
        for (String t : tags.getKeys(false)) TargetMatcher.defineTag(t, tags.getStringList(t));
    }

    static PlayerProfile profile() {
        return new PlayerProfile(UUID.randomUUID(), "Tester").normalize();
    }

    @Test
    void levelCurveIsIncreasing() {
        Leveling l = new Leveling();
        double prev = 0;
        for (int lvl = 1; lvl < 100; lvl++) {
            double need = l.xpToNext(lvl);
            assertTrue(need > prev, "curve must increase at " + lvl);
            prev = need;
        }
        assertEquals(60, l.xpToNext(1), 1e-9);
    }

    @Test
    void levelUpGrantsAttributeAndSkillPoints() {
        Leveling l = new Leveling();
        PlayerProfile p = profile();
        int gained = l.addXp(p, l.xpToNext(1) + l.xpToNext(2) + 1);
        assertEquals(2, gained);
        assertEquals(3, p.level);
        assertEquals(6, p.attributePoints);
        assertEquals(1, p.skillPoints, "skill point every 2nd level (level 2)");
        assertTrue(p.xp >= 0 && p.xp < l.xpToNext(3));
    }

    @Test
    void invalidXpIsIgnoredAndMaxLevelClamps() {
        Leveling l = new Leveling();
        PlayerProfile p = profile();
        assertEquals(0, l.addXp(p, -5));
        assertEquals(0, l.addXp(p, Double.NaN));
        assertEquals(0, l.addXp(p, Double.POSITIVE_INFINITY));
        l.addXp(p, 1e12);
        assertEquals(l.maxLevel, p.level);
        assertEquals(0, p.xp);
        assertEquals(0, l.addXp(p, 100), "no more levels past max");
    }

    @Test
    void proficiencyLevels() {
        Leveling l = new Leveling();
        PlayerProfile.ProfProgress pp = new PlayerProfile.ProfProgress();
        assertEquals(1, l.addProfXp(pp, l.profXpToNext(1)));
        assertEquals(2, pp.level);
        l.addProfXp(pp, 1e9);
        assertEquals(l.profMaxLevel, pp.level);
    }

    @Test
    void targetMatcherPatterns() {
        assertTrue(TargetMatcher.matches("*", "ANYTHING", Set.of()));
        assertTrue(TargetMatcher.matches("#ores", "DEEPSLATE_DIAMOND_ORE", Set.of()));
        assertTrue(TargetMatcher.matches("#logs", "OAK_LOG", Set.of()));
        assertTrue(TargetMatcher.matches("#logs", "CRIMSON_STEM", Set.of()));
        assertFalse(TargetMatcher.matches("#ores", "STONE", Set.of()));
        assertTrue(TargetMatcher.matches("DEEPSLATE*", "DEEPSLATE_TILES", Set.of()));
        assertTrue(TargetMatcher.matches("SPIDER|CAVE_SPIDER", "cave_spider", Set.of()));
        assertTrue(TargetMatcher.matches("#hostile", "ZOMBIE", Set.of("#hostile")));
        assertFalse(TargetMatcher.matches("#hostile", "COW", Set.of("#animal")));
        assertTrue(TargetMatcher.matches("STRUCTURE:*", "structure:desert_pyramid", Set.of()));
    }

    @Test
    void activityRulesFromConfig() {
        ActivityRules r = ActivityRules.parse(exp.getConfigurationSection("activities"));
        ActivityRules.Result diamond = r.evaluate(Activity.of(ActivityType.MINE, "DEEPSLATE_DIAMOND_ORE", 1, Set.of("#ores")));
        ActivityRules.Result stone = r.evaluate(Activity.of(ActivityType.MINE, "STONE"));
        assertNotNull(diamond);
        assertNotNull(stone);
        assertEquals("MINING", diamond.proficiency());
        assertTrue(diamond.xp() > stone.xp() * 10, "rare ores are worth much more than stone");
        ActivityRules.Result two = r.evaluate(Activity.of(ActivityType.MINE, "STONE", 2));
        assertEquals(stone.xp() * 2, two.xp(), 1e-9);
        ActivityRules.Result zombie = r.evaluate(Activity.of(ActivityType.KILL, "ZOMBIE", 1, Set.of("#hostile")));
        ActivityRules.Result cow = r.evaluate(Activity.of(ActivityType.KILL, "COW", 1, Set.of("#animal")));
        assertTrue(zombie.xp() > cow.xp());
        assertEquals("COMBAT", zombie.proficiency());
    }

    @Test
    void antiAbuseDiminishesRepeatedActions() {
        AbuseGuard g = new AbuseGuard(60_000, new AbuseGuard.Limits(10, 0.1, 0.2));
        long now = 1_000_000;
        Activity a = Activity.of(ActivityType.KILL, "ZOMBIE");
        for (int i = 0; i < 10; i++) assertEquals(1.0, g.hit("p", a, now));
        double m = g.hit("p", a, now);
        assertTrue(m < 1.0);
        for (int i = 0; i < 50; i++) m = g.hit("p", a, now);
        assertEquals(0.2, m, 1e-9, "never below the floor");
        assertEquals(1.0, g.hit("other", a, now), "independent per player");
        assertEquals(1.0, g.hit("p", Activity.of(ActivityType.KILL, "SKELETON"), now), "independent per target");
        assertEquals(1.0, g.hit("p", a, now + 61_000), "window expires");
        g.cleanup(now + 200_000);
        assertEquals(0, g.trackedKeys());
    }

    @Test
    void statTrackerCountsActivities() {
        PlayerProfile p = profile();
        StatTracker.apply(p, Activity.of(ActivityType.MINE, "IRON_ORE", 1, Set.of("#ores")));
        StatTracker.apply(p, Activity.of(ActivityType.MINE, "STONE", 3));
        StatTracker.apply(p, Activity.of(ActivityType.KILL, "ZOMBIE", 1, Set.of("#hostile")));
        StatTracker.apply(p, Activity.of(ActivityType.KILL, "COW", 1, Set.of("#animal")));
        assertEquals(4, p.stat("blocks_mined"));
        assertEquals(1, p.stat("ores_mined"));
        assertEquals(2, p.stat("mobs_killed"));
        assertEquals(1, p.stat("hostiles_killed"));
        assertEquals(1, p.stat("animals_killed"));
    }
}
