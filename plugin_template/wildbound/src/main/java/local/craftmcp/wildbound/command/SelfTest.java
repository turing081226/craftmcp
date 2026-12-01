package local.craftmcp.wildbound.command;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.AttributeAllocator;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.MailboxService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.player.ProfileService;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.quest.QuestService;
import org.bukkit.command.CommandSender;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * In-server integration test (/rpg selftest). Drives the real services on the live server with two
 * synthetic profiles (never real players) through the end-to-end scenario, verifies persistence by
 * saving, reloading from SQLite and comparing, then deletes every row it created.
 */
public final class SelfTest {
    private final CommandSender out;
    private final List<String> failures = new ArrayList<>();
    private int passed;

    public SelfTest(CommandSender out) {
        this.out = out;
    }

    private void check(String name, boolean ok, String detail) {
        if (ok) {
            passed++;
            Text.raw(out, "&a[PASS] &f" + name + (detail == null ? "" : " &7" + detail));
        } else {
            failures.add(name);
            Text.raw(out, "&c[FAIL] &f" + name + (detail == null ? "" : " &7" + detail));
        }
        WB.plugin.getLogger().info("[SelfTest] " + (ok ? "PASS " : "FAIL ") + name + (detail == null ? "" : " " + detail));
    }

    public boolean run() {
        UUID a = UUID.fromString("00000000-0000-4000-8000-00000000a001");
        UUID b = UUID.fromString("00000000-0000-4000-8000-00000000b002");
        PlayerProfile pa = new PlayerProfile(a, "SelfTestA").normalize();
        PlayerProfile pb = new PlayerProfile(b, "SelfTestB").normalize();
        try {
            scenario(pa, pb);
        } catch (Throwable t) {
            check("no exception", false, t.toString());
            t.printStackTrace();
        } finally {
            cleanup(a, b);
        }
        String summary = "SelfTest result: " + passed + " passed, " + failures.size() + " failed" + (failures.isEmpty() ? "" : " " + failures);
        Text.raw(out, (failures.isEmpty() ? "&a" : "&c") + summary);
        WB.plugin.getLogger().info("[SelfTest] " + summary);
        return failures.isEmpty();
    }

    private void scenario(PlayerProfile pa, PlayerProfile pb) throws Exception {
        // 1-2. exploration activity -> XP + proficiency
        for (int i = 0; i < 12; i++) WB.activity.record(pa, null, Activity.of(ActivityType.EXPLORE, "NORMAL"), 1.0);
        check("exploration grants proficiency xp", pa.prof("EXPLORATION").xp > 0 || pa.profLevel("EXPLORATION") > 1,
                "lvl=" + pa.profLevel("EXPLORATION") + " xp=" + Text.num(pa.prof("EXPLORATION").xp));
        check("exploration grants character xp", pa.totalXp > 0, "totalXp=" + Text.num(pa.totalXp));
        check("statistic recorded", pa.stat("cells_explored") == 12, "cells=" + pa.stat("cells_explored"));

        // 3-4. level up -> attribute points
        int lvlBefore = pa.level;
        WB.progression.grantXp(pa, null, 2000, "selftest");
        check("level up", pa.level > lvlBefore, lvlBefore + " -> " + pa.level);
        check("attribute points granted", pa.attributePoints >= 3, "points=" + pa.attributePoints);

        // 5. invest PER (central stat calc)
        double oreBefore = WB.stats.sheet(pa).get("ore_double_chance");
        AttributeAllocator.Result ar = WB.attributes.allocate(null, pa, "PER", 3);
        double oreAfter = WB.stats.sheet(pa).get("ore_double_chance");
        check("invest PER", ar == AttributeAllocator.Result.OK && pa.attr("PER") == 3, "result=" + ar);
        check("PER changes stat sheet", oreAfter > oreBefore, Text.pct(oreBefore) + " -> " + Text.pct(oreAfter));
        AttributeAllocator.Result over = WB.attributes.allocate(null, pa, "STR", 9999);
        check("over-allocation rejected", over != AttributeAllocator.Result.OK, "result=" + over);

        // 6-8. exploration profession discovered + accepted + unique ability unlocked
        for (int i = 0; i < 6; i++) WB.progression.grantProficiency(pa, null, "EXPLORATION", 400);
        pa.stats.put("cells_explored", 200L);
        pa.stats.put("biomes_found", 6L);
        WB.activity.evaluate(pa, null);
        boolean offered = pa.professionOffers.containsKey("pathfinder");
        check("profession discovered (Pathfinder)", offered, "offers=" + pa.professionOffers.keySet());
        ProfessionService.Result pr = WB.professions.accept(pa, null, "pathfinder", false);
        check("profession accepted", pr == ProfessionService.Result.OK && pa.hasProfession("pathfinder"), "result=" + pr);
        check("profession ability unlocked (Trail Sense)", pa.skillRank("trail_sense") > 0, "skills=" + pa.skills.keySet());
        check("profession stat bonus applied", WB.stats.sheet(pa).get("move_speed") > 0, "move_speed=" + Text.pct(WB.stats.sheet(pa).get("move_speed")));

        // 9-10. rare ore discovery -> journal + achievement
        boolean disc = WB.discoveries.discover(pa, null, "item:diamond", "Diamond", "RARE_ITEM");
        check("discovery recorded", disc && pa.discoveries.containsKey("item:diamond"), null);
        check("discovery is not duplicated", !WB.discoveries.discover(pa, null, "item:diamond", "Diamond", "RARE_ITEM"), null);
        WB.activity.evaluate(pa, null);
        check("achievement unlocked (First Steps)", pa.achievements.containsKey("first_steps"), "achievements=" + pa.achievements.keySet());

        // 11-12. quest progress and exactly-once reward
        QuestService.AcceptResult qa = WB.quests.accept(pa, null, "prospectors_survey", null);
        check("quest accepted", qa == QuestService.AcceptResult.OK, "result=" + qa);
        long goldBefore = pa.gold;
        for (int i = 0; i < 10; i++) WB.activity.record(pa, null, Activity.of(ActivityType.MINE, "IRON_ORE", 1, Set.of("#ores")), 1.0);
        check("quest completed and removed", !pa.activeQuests.containsKey("prospectors_survey") && pa.questCompletions.getOrDefault("prospectors_survey", 0) == 1,
                "completions=" + pa.questCompletions);
        check("quest reward paid", pa.gold > goldBefore, goldBefore + " -> " + pa.gold);
        boolean again = WB.quests.complete(pa, null, "prospectors_survey");
        check("quest reward not paid twice", !again, null);

        // 13-14. economy: sale proceeds, transfer, no overdraft
        long g0 = pa.gold;
        check("deposit", WB.economy.deposit(pa, 500, "selftest-sale"), null);
        check("withdraw overdraft rejected", !WB.economy.withdraw(pb, 1, "selftest"), "b.gold=" + pb.gold);
        check("negative amount rejected", !WB.economy.deposit(pa, -5, "selftest"), null);
        check("transfer", WB.economy.transfer(pa, pb, 200, "selftest") && pb.gold == 200 && pa.gold == g0 + 300, "a=" + pa.gold + " b=" + pb.gold);
        check("transfer overdraft rejected", !WB.economy.transfer(pb, pa, 999_999, "selftest"), null);

        // mailbox durability (offline delivery)
        Long mailId = WB.mailbox.store(pb.uuid, 77, null, "selftest mail").get(10, TimeUnit.SECONDS);
        List<MailboxService.Mail> mail = WB.mailbox.list(pb.uuid).get(10, TimeUnit.SECONDS);
        check("mailbox stores offline gold", mailId != null && mailId > 0 && mail.stream().anyMatch(m -> m.gold() == 77), "rows=" + mail.size());

        // 15. reputation with daily cap
        int t0 = pa.rep("TRUST");
        WB.reputation.change(pa, null, "TRUST", 5, "selftest", false);
        check("reputation changed", pa.rep("TRUST") == t0 + 5, "trust=" + pa.rep("TRUST"));
        for (int i = 0; i < 50; i++) WB.reputation.change(pa, null, "TRUST", 10, "selftest", false);
        check("reputation daily cap", pa.rep("TRUST") < t0 + 505, "trust=" + pa.rep("TRUST"));

        // 16. guild contribution (pure path through guild xp)
        check("guild types loaded", WB.guilds.types().size() >= 6, "types=" + WB.guilds.types().keySet());

        // skills + spells
        pa.attributes.put("INT", 4);
        WB.stats.invalidate(pa);
        WB.activity.evaluate(pa, null);
        check("spell auto-learned with INT (Arcane Bolt)", pa.spells.contains("arcane_bolt"), "spells=" + pa.spells);
        check("max mana scales with INT", WB.magic.maxMana(pa) > 50, "max=" + WB.magic.maxMana(pa));

        // traits: behaviour-based earning, auto-activation and situational stats
        pa.stats.put("time_night", 5000L);
        WB.activity.evaluate(pa, null);
        check("trait earned from behaviour (Night Owl)", pa.traits.contains("night_owl") && pa.activeTraits.contains("night_owl"), "traits=" + pa.traits);
        double day = WB.stats.sheet(pa).get("crit_chance", java.util.Set.of());
        double night = WB.stats.sheet(pa).get("crit_chance", java.util.Set.of("NIGHT"));
        check("trait conditional bonus only at night", night > day, Text.pct(day) + " -> " + Text.pct(night));

        // anti-abuse
        double m1 = WB.activity.guard().hit("selftest-x", Activity.of(ActivityType.MINE, "STONE"), System.currentTimeMillis());
        double m = m1;
        for (int i = 0; i < 300; i++) m = WB.activity.guard().hit("selftest-x", Activity.of(ActivityType.MINE, "STONE"), System.currentTimeMillis());
        check("anti-abuse diminishing returns", m1 == 1.0 && m < 0.5, "first=" + m1 + " after300=" + m);
        WB.activity.guard().forget("selftest-x");

        // 17-18. persistence: save, reload, compare
        pa.revision = 0;
        String json = ProfileService.GSON.toJson(pa);
        WB.db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(pa), json));
        PlayerProfile loaded = WB.db.sync(c -> ProfileService.read(c, pa.uuid));
        check("profile persisted", loaded != null, null);
        if (loaded != null) {
            check("reload: level/xp", loaded.level == pa.level && Math.abs(loaded.totalXp - pa.totalXp) < 1e-6, "lvl=" + loaded.level);
            check("reload: attributes", loaded.attr("PER") == 3 && loaded.attr("INT") == 4, null);
            check("reload: profession", loaded.hasProfession("pathfinder"), null);
            check("reload: skills/spells", loaded.skillRank("trail_sense") > 0 && loaded.spells.contains("arcane_bolt"), null);
            check("reload: discoveries/achievements", loaded.discoveries.containsKey("item:diamond") && loaded.achievements.containsKey("first_steps"), null);
            check("reload: quests", loaded.questCompletions.getOrDefault("prospectors_survey", 0) == 1, null);
            check("reload: gold/reputation", loaded.gold == pa.gold && loaded.rep("TRUST") == pa.rep("TRUST"), "gold=" + loaded.gold);
            check("reload: proficiency", loaded.profLevel("EXPLORATION") == pa.profLevel("EXPLORATION"), null);
        }
        // stale snapshot must not overwrite newer data
        PlayerProfile stale = ProfileService.GSON.fromJson(json, PlayerProfile.class);
        stale.normalize();
        stale.gold = 1;
        stale.revision = 0;
        int rows = WB.db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(stale), ProfileService.GSON.toJson(stale)));
        PlayerProfile after = WB.db.sync(c -> ProfileService.read(c, pa.uuid));
        check("stale save rejected (revision guard)", rows == 0 && after != null && after.gold == pa.gold, "rows=" + rows);
        check("schema version", WB.db.schemaVersion() == local.craftmcp.wildbound.storage.Database.latestVersion(), "v=" + WB.db.schemaVersion());
    }

    private void cleanup(UUID a, UUID b) {
        try {
            WB.db.sync(c -> {
                for (String table : new String[]{"profiles", "transactions", "world_discoveries"}) {
                    try (PreparedStatement ps = c.prepareStatement("DELETE FROM " + table + " WHERE uuid IN (?, ?)")) {
                        ps.setString(1, a.toString());
                        ps.setString(2, b.toString());
                        ps.executeUpdate();
                    }
                }
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM mailbox WHERE owner IN (?, ?)")) {
                    ps.setString(1, a.toString());
                    ps.setString(2, b.toString());
                    ps.executeUpdate();
                }
                return null;
            });
            WB.stats.forget(a);
            WB.stats.forget(b);
        } catch (RuntimeException e) {
            Text.raw(out, "&c[WARN] cleanup failed: " + e);
        }
    }
}
