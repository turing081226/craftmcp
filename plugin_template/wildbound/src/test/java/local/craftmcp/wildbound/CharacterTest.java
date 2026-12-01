package local.craftmcp.wildbound;

import local.craftmcp.wildbound.attribute.AttributeAllocator;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.trait.TraitService;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CharacterTest {
    static PlayerProfile profile() {
        return new PlayerProfile(UUID.randomUUID(), "Tester").normalize();
    }

    static StatCalculator calc() {
        StatCalculator c = new StatCalculator();
        c.load(ConfigManager.fromResource("attributes.yml"));
        return c;
    }

    @Test
    void sixAttributesWithEffects() {
        StatCalculator c = calc();
        assertEquals(Set.of("STR", "DEX", "VIT", "INT", "PER", "WIL"), c.attributes().keySet());
        for (StatCalculator.AttributeDef d : c.attributes().values()) assertFalse(d.perPoint.isEmpty(), d.id + " must have effects");
    }

    @Test
    void allocationRules() {
        StatCalculator c = calc();
        PlayerProfile p = profile();
        assertEquals(AttributeAllocator.Result.NO_POINTS, AttributeAllocator.allocate(p, c, "STR", 1));
        p.attributePoints = 5;
        assertEquals(AttributeAllocator.Result.INVALID, AttributeAllocator.allocate(p, c, "LUCK", 1));
        assertEquals(AttributeAllocator.Result.INVALID, AttributeAllocator.allocate(p, c, "STR", -1));
        assertEquals(AttributeAllocator.Result.OK, AttributeAllocator.allocate(p, c, "STR", 3));
        assertEquals(3, p.attr("STR"));
        assertEquals(2, p.attributePoints);
        p.attributePoints = 100;
        assertEquals(AttributeAllocator.Result.MAXED, AttributeAllocator.allocate(p, c, "STR", c.maxPerAttribute()));
        assertEquals(3, AttributeAllocator.reset(p));
        assertEquals(103, p.attributePoints);
        assertEquals(0, p.attr("STR"));
    }

    @Test
    void centralStatsFromAttributesWithCaps() {
        StatCalculator c = calc();
        PlayerProfile p = profile();
        StatSheet base = c.compute(p);
        assertEquals(50, base.get("mana_max"), 1e-9);
        p.attributes.put("INT", 10);
        p.attributes.put("DEX", 50);
        StatSheet s = c.compute(p);
        assertEquals(110, s.get("mana_max"), 1e-9);
        assertTrue(s.get("crit_chance") <= c.cap("crit_chance"));
        assertEquals(0.2, s.get("move_speed"), 1e-9, "DEX 50 x 0.4%");
        c.addSource((pp, b) -> b.add("move_speed", 1.0, "huge"));
        assertEquals(c.cap("move_speed"), c.compute(p).get("move_speed"), 1e-9, "move speed capped");
    }

    @Test
    void sourcesAndConditionalStats() {
        StatCalculator c = calc();
        c.addSource((p, b) -> b.add("melee_damage", 0.1, "test").conditional("NIGHT", "crit_chance", 0.05, "night").flag("deep_miner"));
        StatSheet s = c.compute(profile());
        assertEquals(0.1, s.get("melee_damage"), 1e-9);
        assertEquals(s.get("crit_chance") + 0.05, s.get("crit_chance", Set.of("NIGHT")), 1e-9);
        assertTrue(s.flag("deep_miner"));
        assertFalse(s.breakdown("melee_damage").isEmpty());
    }

    @Test
    void requirementsChecklistAndProgress() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("r.level", 5);
        y.set("r.attributes.PER", 4);
        y.set("r.stats.ores_mined", 10);
        y.set("r.profession", List.of("prospector"));
        Requirements r = Requirements.parse(y.getConfigurationSection("r"));
        PlayerProfile p = profile();
        List<String> lines = new ArrayList<>();
        double prog = r.check(p, lines);
        assertEquals(4, lines.size());
        assertTrue(prog > 0 && prog < 1, "partial credit for level 1/5");
        assertFalse(r.met(p));
        p.level = 5;
        p.attributes.put("PER", 4);
        p.stats.put("ores_mined", 10L);
        p.professions.add("prospector");
        assertTrue(r.met(p));
        assertTrue(Requirements.NONE.met(p));
    }

    @Test
    void rewardParseAndScale() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("r.xp", 100);
        y.set("r.gold", 50);
        y.set("r.proficiency.MINING", 20);
        y.set("r.items", List.of("DIAMOND:2"));
        y.set("r.reputation.FAME", 5);
        Reward r = Reward.parse(y.getConfigurationSection("r"));
        assertFalse(r.isEmpty());
        Reward h = r.scaled(0.5);
        assertEquals(50, h.xp, 1e-9);
        assertEquals(25, h.gold);
        assertEquals(10, h.proficiency.get("MINING"), 1e-9);
        assertEquals(5, h.reputation.get("FAME"));
        assertTrue(r.describe().size() >= 5);
    }

    @Test
    void professionsDiscoverableAndRankScaled() {
        ProfessionService ps = new ProfessionService();
        ps.load(ConfigManager.fromResource("professions.yml"));
        assertTrue(ps.defs().size() >= 17, "17+ professions");
        for (String id : List.of("warrior", "duelist", "defender", "hunter", "pathfinder", "scout", "treasure_hunter", "cartographer",
                "prospector", "deep_miner", "ore_specialist", "farmer", "herbalist", "blacksmith", "engineer", "artisan", "merchant", "trader", "negotiator"))
            assertNotNull(ps.def(id), "missing profession " + id);
        PlayerProfile p = profile();
        p.professions.add("warrior");
        assertEquals(0, ps.rank(p, "warrior"));
        p.professionXp.put("warrior", 1300.0);
        assertEquals(2, ps.rank(p, "warrior"));
        assertEquals(1.5, ps.rankMultiplier(p, "warrior"), 1e-9);
        StatCalculator c = calc();
        c.addSource(ps);
        assertEquals(0.15, c.compute(p).get("melee_damage") - c.compute(profile()).get("melee_damage"), 1e-9, "10% x Expert 1.5");
    }

    @Test
    void traitsSlotsGroupsAndSynergy() {
        TraitService ts = new TraitService();
        ts.load(ConfigManager.fromResource("traits.yml"));
        assertTrue(ts.defs().size() >= 10);
        PlayerProfile p = profile();
        assertEquals(2, ts.slots(p));
        p.level = 30;
        assertEquals(4, ts.slots(p));
        // traits share the exclusive "environment" group
        assertEquals("environment", ts.def("cave_dweller").group);
        assertEquals("environment", ts.def("wanderer").group);
        assertFalse(ts.synergies().isEmpty());
    }
}
