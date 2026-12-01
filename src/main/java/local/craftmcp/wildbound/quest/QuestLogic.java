package local.craftmcp.wildbound.quest;

import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.TargetMatcher;

/** Pure quest progress rules (unit tested). */
public final class QuestLogic {
    private QuestLogic() {}

    /** Applies an activity; returns true if any objective advanced. */
    public static boolean apply(QuestDef def, PlayerProfile.QuestProgress qp, Activity a) {
        boolean changed = false;
        for (int i = 0; i < def.objectives.size(); i++) {
            QuestDef.Objective o = def.objectives.get(i);
            if (o.deliver || o.type != a.type()) continue;
            if (!TargetMatcher.matches(o.target, a)) continue;
            String k = String.valueOf(i);
            int cur = qp.progress.getOrDefault(k, 0);
            if (cur >= o.amount) continue;
            qp.progress.put(k, Math.min(o.amount, cur + a.amount()));
            changed = true;
        }
        return changed;
    }

    public static boolean objectiveDone(QuestDef def, PlayerProfile.QuestProgress qp, int i) {
        return qp.progress.getOrDefault(String.valueOf(i), 0) >= def.objectives.get(i).amount;
    }

    /** All non-deliver objectives complete (deliveries are checked at the NPC). */
    public static boolean activitiesDone(QuestDef def, PlayerProfile.QuestProgress qp) {
        for (int i = 0; i < def.objectives.size(); i++) {
            if (def.objectives.get(i).deliver) continue;
            if (!objectiveDone(def, qp, i)) return false;
        }
        return true;
    }

    public static boolean allDone(QuestDef def, PlayerProfile.QuestProgress qp) {
        for (int i = 0; i < def.objectives.size(); i++) if (!objectiveDone(def, qp, i)) return false;
        return true;
    }

    public static boolean hasDelivery(QuestDef def) {
        for (QuestDef.Objective o : def.objectives) if (o.deliver) return true;
        return false;
    }

    public static double progress(QuestDef def, PlayerProfile.QuestProgress qp) {
        if (def.objectives.isEmpty()) return 1;
        double sum = 0;
        for (int i = 0; i < def.objectives.size(); i++) {
            sum += Math.min(1.0, qp.progress.getOrDefault(String.valueOf(i), 0) / (double) def.objectives.get(i).amount);
        }
        return sum / def.objectives.size();
    }

    /** Cooldown / repeatability gate. */
    public static boolean onCooldown(QuestDef def, PlayerProfile p, long now) {
        Long last = p.questLastCompleted.get(def.id);
        if (last == null) return false;
        if (!def.repeatable) return true;
        return now - last < def.cooldownMs;
    }
}
