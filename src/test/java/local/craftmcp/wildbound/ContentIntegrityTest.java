package local.craftmcp.wildbound;

import local.craftmcp.wildbound.achievement.AchievementService;
import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.npc.NpcDef;
import local.craftmcp.wildbound.npc.NpcService;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.skill.SkillService;
import local.craftmcp.wildbound.trait.TraitService;
import local.craftmcp.wildbound.worldevent.WorldEventService;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Validates that bundled content is complete and cross-references resolve. */
class ContentIntegrityTest {

    @Test
    void everyConfigFileParses() {
        for (String f : ConfigManager.FILES) {
            YamlConfiguration y = ConfigManager.fromResource(f);
            assertNotNull(y, f + " missing from jar");
            assertFalse(y.getKeys(false).isEmpty(), f + " is empty");
        }
    }

    @Test
    void crossReferencesResolve() {
        SkillService skills = new SkillService();
        skills.load(ConfigManager.fromResource("skills.yml"));
        MagicService magic = new MagicService();
        magic.load(ConfigManager.fromResource("magic.yml"));
        ProfessionService profs = new ProfessionService();
        profs.load(ConfigManager.fromResource("professions.yml"));
        NpcService npcs = new NpcService();
        npcs.load(ConfigManager.fromResource("npcs.yml"));

        for (ProfessionService.Def d : profs.defs().values()) {
            for (String s : d.unlockSkills) assertNotNull(skills.def(s), d.id + " -> skill " + s);
            for (String s : d.unlockSpells) assertNotNull(magic.def(s), d.id + " -> spell " + s);
            assertFalse(d.requires.isEmpty(), d.id + " needs discovery conditions");
            assertFalse(d.perksText.isEmpty(), d.id + " needs perks");
            assertNotNull(Items.material(d.icon, null), d.id + " icon " + d.icon);
        }
        YamlConfiguration q = ConfigManager.fromResource("quests.yml");
        for (String id : q.getConfigurationSection("quests").getKeys(false)) {
            QuestDef def = QuestDef.parse(id, q.getConfigurationSection("quests." + id));
            if (def.giver != null) assertNotNull(npcs.def(def.giver), id + " giver " + def.giver);
            if (def.turnIn != null) assertNotNull(npcs.def(def.turnIn), id + " turn-in " + def.turnIn);
            for (String s : def.reward.spells) assertNotNull(magic.def(s), id + " reward spell " + s);
            for (String s : def.reward.skills) assertNotNull(skills.def(s), id + " reward skill " + s);
            assertEquals(def.objectives.size(), q.getMapList("quests." + id + ".objectives").size(), id + " has an invalid objective type");
        }
        for (NpcDef n : npcs.defs().values()) {
            for (NpcDef.Teach t : n.teaches) {
                if (t.kind().equals("spell")) assertNotNull(magic.def(t.id()), n.id + " teaches " + t.id());
                else assertNotNull(skills.def(t.id()), n.id + " teaches " + t.id());
            }
            for (NpcDef.ShopEntry e : n.sells) checkItem(n.id, e.item());
            for (NpcDef.ShopEntry e : n.buys) checkItem(n.id, e.item());
        }
    }

    private static void checkItem(String npc, String item) {
        if (item.startsWith("wildbound:")) {
            assertTrue(Set.of("arcane_focus", "mana_tonic", "meteorite_fragment", "ancient_relic", "bounty_token", "explorer_ration")
                    .contains(item.substring(10)), npc + " custom item " + item);
        } else {
            Material m = Items.material(item, null);
            assertNotNull(m, npc + " item " + item);
            assertTrue(m.isItem(), npc + " item " + item);
        }
    }

    @Test
    void requiredContentPresent() {
        SkillService skills = new SkillService();
        skills.load(ConfigManager.fromResource("skills.yml"));
        for (String s : List.of("dash", "counterattack", "heavy_strike", "trail_sense", "ore_sense", "efficient_mining", "combat_reflex",
                "field_cooking", "tracking", "treasure_instinct", "quick_harvest")) assertNotNull(skills.def(s), "skill " + s);
        Set<SkillService.Type> types = new java.util.HashSet<>();
        skills.defs().values().forEach(d -> types.add(d.type));
        assertEquals(Set.of(SkillService.Type.values()), types, "all four skill types used");

        MagicService magic = new MagicService();
        magic.load(ConfigManager.fromResource("magic.yml"));
        for (String s : List.of("arcane_bolt", "blink", "fireburst", "frost_nova", "natures_embrace", "chain_lightning"))
            assertNotNull(magic.def(s), "spell " + s);
        Set<String> schools = new java.util.HashSet<>();
        magic.defs().values().forEach(d -> schools.add(d.school));
        assertEquals(Set.copyOf(MagicService.SCHOOLS), schools, "every school has a spell");

        TraitService traits = new TraitService();
        traits.load(ConfigManager.fromResource("traits.yml"));
        for (String t : List.of("night_owl", "deep_lungs", "light_footed", "keen_eye", "pack_mule", "beast_friend", "iron_will", "cave_dweller",
                "wanderer", "opportunist")) assertNotNull(traits.def(t), "trait " + t);

        NpcService npcs = new NpcService();
        npcs.load(ConfigManager.fromResource("npcs.yml"));
        Set<NpcDef.Role> roles = new java.util.HashSet<>();
        npcs.defs().values().forEach(d -> roles.add(d.role));
        for (NpcDef.Role r : List.of(NpcDef.Role.MERCHANT, NpcDef.Role.BLACKSMITH, NpcDef.Role.EXPLORER, NpcDef.Role.BOUNTY_HUNTER,
                NpcDef.Role.HERBALIST, NpcDef.Role.COLLECTOR, NpcDef.Role.INNKEEPER, NpcDef.Role.GUILDMASTER, NpcDef.Role.BANKER))
            assertTrue(roles.contains(r), "npc role " + r);

        GuildService guilds = new GuildService();
        guilds.load(ConfigManager.fromResource("guilds.yml"));
        assertEquals(Set.of("adventurer", "mining", "builders", "hunters", "merchants", "research"), guilds.types().keySet());
        guilds.types().values().forEach(t -> assertFalse(t.projects.isEmpty(), t.id + " has projects"));

        WorldEventService events = new WorldEventService();
        events.load(ConfigManager.fromResource("world-events.yml"));
        assertEquals(Set.of("meteor_fall", "treasure_hunt", "caravan", "monster_hunt", "supply_drop", "double_harvest", "ancient_ruins",
                "bounty_target", "eclipse", "lost_expedition"), events.defs().keySet());

        AchievementService ach = new AchievementService();
        ach.load(ConfigManager.fromResource("achievements.yml"));
        Set<String> cats = new java.util.HashSet<>();
        ach.defs().values().forEach(d -> cats.add(d.category));
        assertEquals(Set.copyOf(AchievementService.CATEGORIES), cats, "every achievement category used");
        for (String a : List.of("first_steps", "into_the_unknown", "deepest_point", "untouched", "collector", "the_long_road", "master_of_all",
                "lone_survivor", "pioneer", "treasure_hunter")) assertNotNull(ach.def(a), "achievement " + a);

        DiscoveryService disc = new DiscoveryService();
        disc.load(ConfigManager.fromResource("discoveries.yml"));
        assertFalse(disc.structures().isEmpty());
        assertFalse(disc.rareItems().isEmpty());
        assertFalse(disc.regions().isEmpty());
        assertFalse(disc.hidden().isEmpty());
    }
}
