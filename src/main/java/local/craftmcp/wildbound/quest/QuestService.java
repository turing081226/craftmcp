package local.craftmcp.wildbound.quest;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.progression.TargetMatcher;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Quest lifecycle: boards (daily / weekly rotation), acceptance with requirement checks, progress
 * from activities, NPC deliveries and turn-ins, expiry with penalties, and exactly-once rewards.
 */
public final class QuestService implements ActivityService.Subscriber {
    public enum AcceptResult { OK, UNKNOWN, ACTIVE, REQUIREMENTS, COOLDOWN, NOT_OFFERED, LIMIT, WRONG_NPC }

    private final Map<String, QuestDef> defs = new LinkedHashMap<>();
    private int maxActive = 8;
    private int dailyCount = 3;
    private int weeklyCount = 2;

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        maxActive = root.getInt("max-active", 8);
        dailyCount = root.getInt("daily-board-size", 3);
        weeklyCount = root.getInt("weekly-board-size", 2);
        ConfigurationSection qs = root.getConfigurationSection("quests");
        if (qs == null) return;
        for (String id : qs.getKeys(false)) {
            ConfigurationSection s = qs.getConfigurationSection(id);
            if (s == null) continue;
            QuestDef q = QuestDef.parse(id, s);
            if (q.objectives.isEmpty()) {
                WB.config.warn("quests.yml: '" + id + "' has no valid objectives - skipped");
                continue;
            }
            defs.put(q.id, q);
        }
    }

    public Map<String, QuestDef> defs() { return defs; }

    public QuestDef def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public int maxActive() { return maxActive; }

    // ---- boards -----------------------------------------------------------------------------------

    public static String dayKey() { return LocalDate.now().toString(); }

    public static String weekKey() {
        LocalDate d = LocalDate.now();
        return d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    public void refreshBoards(PlayerProfile p) {
        String day = dayKey();
        if (!day.equals(p.dailyBoardKey)) {
            p.dailyBoardKey = day;
            p.dailyBoard = pick(p, QuestDef.Type.DAILY, dailyCount, day);
        }
        String week = weekKey();
        if (!week.equals(p.weeklyBoardKey)) {
            p.weeklyBoardKey = week;
            p.weeklyBoard = pick(p, QuestDef.Type.WEEKLY, weeklyCount, week);
        }
    }

    private List<String> pick(PlayerProfile p, QuestDef.Type type, int n, String seed) {
        List<String> pool = new ArrayList<>();
        for (QuestDef q : defs.values()) if (q.type == type && q.requires.met(p)) pool.add(q.id);
        if (pool.size() < n) for (QuestDef q : defs.values()) if (q.type == type && !pool.contains(q.id)) pool.add(q.id);
        Collections.shuffle(pool, new Random((p.uuid.toString() + seed).hashCode()));
        return new ArrayList<>(pool.subList(0, Math.min(n, pool.size())));
    }

    /** Quests the player could accept right now (optionally only those given by one NPC). */
    public List<QuestDef> available(PlayerProfile p, String npcId) {
        refreshBoards(p);
        long now = System.currentTimeMillis();
        List<QuestDef> out = new ArrayList<>();
        for (QuestDef q : defs.values()) {
            if (q.type == QuestDef.Type.HIDDEN || p.activeQuests.containsKey(q.id)) continue;
            if (npcId != null && !npcId.equals(q.giver)) continue;
            if (npcId == null && q.giver != null) continue;
            if (q.type == QuestDef.Type.DAILY && !p.dailyBoard.contains(q.id)) continue;
            if (q.type == QuestDef.Type.WEEKLY && !p.weeklyBoard.contains(q.id)) continue;
            if (QuestLogic.onCooldown(q, p, now)) continue;
            if (!q.requires.met(p)) continue;
            out.add(q);
        }
        return out;
    }

    /** Quests with unmet requirements that the player can see as goals (no hidden, no cooldown). */
    public List<QuestDef> locked(PlayerProfile p, String npcId) {
        long now = System.currentTimeMillis();
        List<QuestDef> out = new ArrayList<>();
        for (QuestDef q : defs.values()) {
            if (q.type == QuestDef.Type.HIDDEN || q.type == QuestDef.Type.DAILY || q.type == QuestDef.Type.WEEKLY) continue;
            if (p.activeQuests.containsKey(q.id) || QuestLogic.onCooldown(q, p, now)) continue;
            if (npcId != null ? !npcId.equals(q.giver) : q.giver != null) continue;
            if (!q.requires.met(p)) out.add(q);
        }
        return out;
    }

    // ---- lifecycle ---------------------------------------------------------------------------------

    public AcceptResult accept(PlayerProfile p, Player pl, String id, String atNpc) {
        QuestDef q = def(id);
        if (q == null) return AcceptResult.UNKNOWN;
        if (p.activeQuests.containsKey(q.id)) return AcceptResult.ACTIVE;
        if (p.activeQuests.size() >= maxActive) return AcceptResult.LIMIT;
        if (q.giver != null && !q.giver.equals(atNpc)) return AcceptResult.WRONG_NPC;
        if (QuestLogic.onCooldown(q, p, System.currentTimeMillis())) return AcceptResult.COOLDOWN;
        if (!q.requires.met(p)) return AcceptResult.REQUIREMENTS;
        refreshBoards(p);
        if (q.type == QuestDef.Type.DAILY && !p.dailyBoard.contains(q.id)) return AcceptResult.NOT_OFFERED;
        if (q.type == QuestDef.Type.WEEKLY && !p.weeklyBoard.contains(q.id)) return AcceptResult.NOT_OFFERED;
        start(p, pl, q, false);
        return AcceptResult.OK;
    }

    private void start(PlayerProfile p, Player pl, QuestDef q, boolean hidden) {
        long now = System.currentTimeMillis();
        long expires = q.timeLimitMs > 0 ? now + q.timeLimitMs : (q.type == QuestDef.Type.DAILY ? endOfDay() : 0);
        p.activeQuests.put(q.id, new PlayerProfile.QuestProgress(q.id, now, expires));
        if (pl != null) {
            Fx.sound(pl, Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
            if (hidden) {
                Fx.discovery(pl);
                Text.title(pl, "&5숨겨진 퀘스트", "&d" + q.name);
            }
            Text.send(pl, (hidden ? "&5숨겨진 퀘스트 발견! " : "&a퀘스트 수락: ") + "&f" + q.name);
            for (QuestDef.Objective o : q.objectives) Text.raw(pl, "  &7▸ " + o.description);
        }
    }

    private static long endOfDay() {
        return LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    public boolean abandon(PlayerProfile p, Player pl, String id) {
        QuestDef q = def(id);
        PlayerProfile.QuestProgress qp = q == null ? null : p.activeQuests.remove(q.id);
        if (qp == null) return false;
        if (q.type == QuestDef.Type.CONTRACT && !q.failPenalty.isEmpty()) {
            WB.rewards.grant(p, pl, q.failPenalty, "contract-abandon");
            if (pl != null) Text.send(pl, "&c계약을 파기하여 평판이 하락했습니다.");
        }
        if (pl != null) Text.send(pl, "&7퀘스트를 포기했습니다: " + q.name);
        return true;
    }

    @Override
    public void onActivity(Player pl, PlayerProfile p, Activity a) {
        // hidden quest triggers
        for (QuestDef q : defs.values()) {
            if (q.trigger == null || p.activeQuests.containsKey(q.id) || p.questLastCompleted.containsKey(q.id)) continue;
            int idx = q.trigger.indexOf(':');
            ActivityType t = ActivityType.parse(idx < 0 ? q.trigger : q.trigger.substring(0, idx));
            String pattern = idx < 0 ? "*" : q.trigger.substring(idx + 1);
            if (t == a.type() && TargetMatcher.matches(pattern, a) && q.requires.met(p)) start(p, pl, q, true);
        }
        if (p.activeQuests.isEmpty()) return;
        for (PlayerProfile.QuestProgress qp : new ArrayList<>(p.activeQuests.values())) {
            QuestDef q = defs.get(qp.id);
            if (q == null || qp.complete) continue;
            if (!QuestLogic.apply(q, qp, a)) continue;
            if (pl != null) {
                WB.hud.flash(pl, "&e" + q.name + " " + Text.pct(QuestLogic.progress(q, qp)));
            }
            if (QuestLogic.activitiesDone(q, qp)) objectivesFinished(p, pl, q, qp);
        }
    }

    private void objectivesFinished(PlayerProfile p, Player pl, QuestDef q, PlayerProfile.QuestProgress qp) {
        if (q.turnIn == null && !QuestLogic.hasDelivery(q)) {
            complete(p, pl, q.id);
        } else {
            qp.complete = !QuestLogic.hasDelivery(q);
            if (pl != null) {
                Fx.sound(pl, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.8f);
                String npc = q.turnIn != null ? WB.npcs.displayName(q.turnIn) : "의뢰인";
                Text.send(pl, "&a" + q.name + " &7목표 달성! &e" + npc + "&7에게 돌아가 보고하세요.");
            }
        }
    }

    /** Called at an NPC: removes delivery items (only when all are present) and turns in. */
    public boolean turnIn(PlayerProfile p, Player pl, String questId, String npcId) {
        QuestDef q = def(questId);
        PlayerProfile.QuestProgress qp = q == null ? null : p.activeQuests.get(q.id);
        if (qp == null) return false;
        if (q.turnIn != null && !q.turnIn.equals(npcId)) return false;
        if (!QuestLogic.activitiesDone(q, qp)) {
            Text.send(pl, "&c아직 목표를 달성하지 못했습니다.");
            return false;
        }
        List<ItemStack> deliveries = new ArrayList<>();
        for (QuestDef.Objective o : q.objectives) {
            if (!o.deliver) continue;
            ItemStack it = RewardService.parseItem(o.target + ":" + o.amount);
            if (it == null) continue;
            if (!MagicService.hasItem(pl, it)) {
                Text.send(pl, "&c전달할 물품이 부족합니다: " + o.description);
                return false;
            }
            deliveries.add(it);
        }
        for (ItemStack it : deliveries) MagicService.removeItem(pl, it);
        for (int i = 0; i < q.objectives.size(); i++) {
            if (q.objectives.get(i).deliver) qp.progress.put(String.valueOf(i), q.objectives.get(i).amount);
        }
        WB.activity.record(pl, Activity.of(ActivityType.DELIVER, q.id));
        return complete(p, pl, q.id);
    }

    /** Exactly-once completion: the quest is removed from the active map before rewards are granted. */
    public boolean complete(PlayerProfile p, Player pl, String id) {
        QuestDef q = def(id);
        if (q == null) return false;
        PlayerProfile.QuestProgress qp = p.activeQuests.remove(q.id);
        if (qp == null) return false;
        p.questLastCompleted.put(q.id, System.currentTimeMillis());
        p.questCompletions.merge(q.id, 1, Integer::sum);
        if (pl != null) {
            Fx.sound(pl, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
            Text.title(pl, "&a퀘스트 완료", "&f" + q.name);
            Text.send(pl, "&a퀘스트 완료: &f" + q.name);
            for (String line : q.reward.describe()) Text.raw(pl, "  " + line);
        }
        WB.rewards.grant(p, pl, q.reward, "quest:" + q.id);
        if (q.type == QuestDef.Type.GUILD && p.guildId != null) WB.guilds.recordGuildQuest(p.guildId, p);
        WB.activity.record(p, pl, Activity.of(ActivityType.QUEST, q.id, 1, java.util.Set.of("#" + q.type.name().toLowerCase(Locale.ROOT))), 1.0);
        if (pl != null) WB.profiles.save(p);
        return true;
    }

    /** Every 30 seconds: expire timed quests. */
    public void expiryTick() {
        long now = System.currentTimeMillis();
        for (PlayerProfile p : WB.profiles.all()) {
            for (PlayerProfile.QuestProgress qp : new ArrayList<>(p.activeQuests.values())) {
                if (qp.expires <= 0 || qp.expires > now) continue;
                QuestDef q = defs.get(qp.id);
                p.activeQuests.remove(qp.id);
                Player pl = Bukkit.getPlayer(p.uuid);
                if (q != null && !q.failPenalty.isEmpty()) WB.rewards.grant(p, pl, q.failPenalty, "quest-failed");
                if (pl != null) {
                    Fx.error(pl);
                    Text.send(pl, "&c퀘스트 시간 초과: &f" + (q == null ? qp.id : q.name));
                }
            }
        }
    }

    public String remaining(PlayerProfile.QuestProgress qp) {
        if (qp.expires <= 0) return null;
        return Text.duration((qp.expires - System.currentTimeMillis()) / 1000);
    }
}
