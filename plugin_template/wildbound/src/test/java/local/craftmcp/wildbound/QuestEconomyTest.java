package local.craftmcp.wildbound;

import local.craftmcp.wildbound.config.ConfigManager;
import local.craftmcp.wildbound.economy.EconomyService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.TargetMatcher;
import local.craftmcp.wildbound.quest.QuestDef;
import local.craftmcp.wildbound.quest.QuestLogic;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class QuestEconomyTest {
    static YamlConfiguration quests;

    @BeforeAll
    static void load() {
        quests = ConfigManager.fromResource("quests.yml");
        YamlConfiguration exp = ConfigManager.fromResource("experience.yml");
        TargetMatcher.clearTags();
        var tags = exp.getConfigurationSection("tags");
        for (String t : tags.getKeys(false)) TargetMatcher.defineTag(t, tags.getStringList(t));
    }

    static QuestDef quest(String id) {
        return QuestDef.parse(id, quests.getConfigurationSection("quests." + id));
    }

    @Test
    void allQuestsParseWithObjectives() {
        var qs = quests.getConfigurationSection("quests");
        int n = 0;
        Set<QuestDef.Type> types = new java.util.HashSet<>();
        for (String id : qs.getKeys(false)) {
            QuestDef q = quest(id);
            assertFalse(q.objectives.isEmpty(), id + " has objectives");
            assertFalse(q.reward.isEmpty(), id + " has rewards");
            types.add(q.type);
            n++;
        }
        assertTrue(n >= 25);
        for (QuestDef.Type t : List.of(QuestDef.Type.DAILY, QuestDef.Type.WEEKLY, QuestDef.Type.EXPLORATION, QuestDef.Type.PROFESSION,
                QuestDef.Type.CONTRACT, QuestDef.Type.CHALLENGE, QuestDef.Type.HIDDEN, QuestDef.Type.GUILD))
            assertTrue(types.contains(t), "quest type present: " + t);
    }

    @Test
    void progressIsCappedAndFiltered() {
        QuestDef q = quest("into_the_wild");
        PlayerProfile.QuestProgress qp = new PlayerProfile.QuestProgress(q.id, 0, 0);
        assertFalse(QuestLogic.apply(q, qp, Activity.of(ActivityType.MINE, "STONE")));
        for (int i = 0; i < 20; i++) QuestLogic.apply(q, qp, Activity.of(ActivityType.EXPLORE, "NORMAL"));
        assertEquals(8, qp.progress.get("0"), "capped at amount");
        assertFalse(QuestLogic.activitiesDone(q, qp));
        QuestLogic.apply(q, qp, Activity.of(ActivityType.BIOME, "PLAINS"));
        QuestLogic.apply(q, qp, Activity.of(ActivityType.BIOME, "FOREST"));
        assertTrue(QuestLogic.activitiesDone(q, qp));
        assertEquals(1.0, QuestLogic.progress(q, qp), 1e-9);
    }

    @Test
    void tagTargetsAndDeliveries() {
        QuestDef q = quest("bounty_undead");
        PlayerProfile.QuestProgress qp = new PlayerProfile.QuestProgress(q.id, 0, 0);
        QuestLogic.apply(q, qp, Activity.of(ActivityType.KILL, "CREEPER", 1, Set.of("#hostile")));
        assertEquals(0, qp.progress.getOrDefault("0", 0), "creeper is not undead");
        QuestLogic.apply(q, qp, Activity.of(ActivityType.KILL, "ZOMBIE", 1, Set.of("#hostile")));
        assertEquals(1, qp.progress.get("0"));
        QuestDef d = quest("blacksmith_ore_order");
        assertTrue(QuestLogic.hasDelivery(d));
        assertTrue(QuestLogic.activitiesDone(d, new PlayerProfile.QuestProgress(d.id, 0, 0)), "delivery-only quests are checked at the NPC");
        assertTrue(d.timeLimitMs == 0);
        assertTrue(quest("merchant_supply_run").timeLimitMs > 0);
        assertFalse(quest("merchant_supply_run").failPenalty.isEmpty(), "contracts have fail penalties");
    }

    @Test
    void cooldownAndRepeatability() {
        PlayerProfile p = new PlayerProfile(UUID.randomUUID(), "T").normalize();
        QuestDef story = quest("prospectors_survey");
        QuestDef daily = quest("daily_miner");
        long now = 10_000_000_000L;
        assertFalse(QuestLogic.onCooldown(story, p, now));
        p.questLastCompleted.put(story.id, now);
        assertTrue(QuestLogic.onCooldown(story, p, now + 999_999_999L), "non-repeatable stays done");
        p.questLastCompleted.put(daily.id, now);
        assertTrue(QuestLogic.onCooldown(daily, p, now + 1000));
        assertFalse(QuestLogic.onCooldown(daily, p, now + 21L * 3_600_000L), "daily resets after cooldown");
    }

    @Test
    void economyIntegrity() {
        List<String> ledger = new ArrayList<>();
        EconomyService eco = new EconomyService((id, amount, after, reason) -> ledger.add(amount + ":" + after + ":" + reason));
        PlayerProfile a = new PlayerProfile(UUID.randomUUID(), "A").normalize();
        PlayerProfile b = new PlayerProfile(UUID.randomUUID(), "B").normalize();
        assertTrue(eco.deposit(a, 100, "test"));
        assertFalse(eco.deposit(a, 0, "zero"));
        assertFalse(eco.deposit(a, -10, "negative"));
        assertFalse(eco.withdraw(a, 101, "overdraft"));
        assertFalse(eco.withdraw(a, -1, "negative"));
        assertTrue(eco.withdraw(a, 40, "buy"));
        assertEquals(60, a.gold);
        assertFalse(eco.transfer(a, b, 61, "too much"));
        assertFalse(eco.transfer(a, a, 10, "self"));
        assertTrue(eco.transfer(a, b, 60, "pay"));
        assertEquals(0, a.gold);
        assertEquals(60, b.gold);
        assertEquals(a.gold + b.gold, 60, "transfer conserves gold");
        b.gold = EconomyService.MAX_BALANCE;
        assertFalse(eco.deposit(b, 1, "overflow"));
        assertTrue(eco.bankDeposit(a, 0) == false);
        a.gold = 50;
        assertTrue(eco.bankDeposit(a, 30));
        assertEquals(20, a.gold);
        assertEquals(30, a.bank);
        assertFalse(eco.bankWithdraw(a, 31));
        assertTrue(eco.bankWithdraw(a, 30));
        assertEquals(50, a.gold);
        assertEquals(6, ledger.size(), "every successful change (and only those) is ledgered: " + ledger);
    }
}
