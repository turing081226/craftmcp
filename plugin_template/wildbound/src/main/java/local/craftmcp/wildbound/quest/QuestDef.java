package local.craftmcp.wildbound.quest;

import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Data-driven quest definition (quests.yml). */
public final class QuestDef {
    public enum Type { STORY, DAILY, WEEKLY, EXPLORATION, PROFESSION, CONTRACT, CHALLENGE, HIDDEN, GUILD }

    public static final class Objective {
        public ActivityType type;      // null for DELIVER
        public boolean deliver;
        public String target = "*";
        public int amount = 1;
        public String description;
    }

    public String id, name, giver, turnIn, icon;
    public Type type = Type.STORY;
    public List<String> description = new ArrayList<>();
    public Requirements requires = new Requirements();
    public boolean repeatable;
    public long cooldownMs;
    public long timeLimitMs;
    public final List<Objective> objectives = new ArrayList<>();
    public Reward reward = new Reward();
    public Reward failPenalty = new Reward();
    public String trigger;  // hidden quests: "TYPE:pattern"

    public static QuestDef parse(String id, ConfigurationSection s) {
        QuestDef q = new QuestDef();
        q.id = id.toLowerCase(Locale.ROOT);
        q.name = s.getString("name", Text.pretty(id));
        try {
            q.type = Type.valueOf(s.getString("type", "STORY").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            q.type = Type.STORY;
        }
        q.icon = s.getString("icon", defaultIcon(q.type));
        q.giver = lower(s.getString("giver"));
        q.turnIn = lower(s.getString("turn-in"));
        q.description = s.getStringList("description");
        q.requires = Requirements.parse(s.getConfigurationSection("requires"));
        q.repeatable = s.getBoolean("repeatable", q.type == Type.DAILY || q.type == Type.WEEKLY);
        q.cooldownMs = (long) (s.getDouble("cooldown-hours", q.type == Type.DAILY ? 20 : q.type == Type.WEEKLY ? 144 : 0) * 3_600_000L);
        q.timeLimitMs = (long) (s.getDouble("time-limit-minutes", 0) * 60_000L);
        for (Map<?, ?> m : s.getMapList("objectives")) {
            Objective o = new Objective();
            String type = String.valueOf(m.get("type"));
            if (type.equalsIgnoreCase("DELIVER")) o.deliver = true;
            else {
                o.type = ActivityType.parse(type);
                if (o.type == null) continue;
            }
            Object target = m.get("target");
            o.target = target == null ? "*" : String.valueOf(target);
            Object amt = m.get("amount");
            o.amount = amt instanceof Number n ? Math.max(1, n.intValue()) : 1;
            Object desc = m.get("description");
            o.description = desc == null ? Text.pretty(type) + " " + Text.pretty(o.target) + " x" + o.amount : String.valueOf(desc);
            q.objectives.add(o);
        }
        q.reward = Reward.parse(s.getConfigurationSection("rewards"));
        q.failPenalty = Reward.parse(s.getConfigurationSection("fail-penalty"));
        q.trigger = s.getString("trigger");
        return q;
    }

    private static String lower(String s) { return s == null ? null : s.toLowerCase(Locale.ROOT); }

    private static String defaultIcon(Type t) {
        return switch (t) {
            case DAILY -> "CLOCK";
            case WEEKLY -> "COMPASS";
            case EXPLORATION -> "FILLED_MAP";
            case PROFESSION -> "IRON_PICKAXE";
            case CONTRACT -> "PAPER";
            case CHALLENGE -> "BLAZE_POWDER";
            case HIDDEN -> "ENDER_EYE";
            case GUILD -> "WHITE_BANNER";
            default -> "WRITABLE_BOOK";
        };
    }

    public static String typeName(Type t) {
        return switch (t) {
            case STORY -> "이야기";
            case DAILY -> "일일";
            case WEEKLY -> "주간";
            case EXPLORATION -> "탐험";
            case PROFESSION -> "직업";
            case CONTRACT -> "계약";
            case CHALLENGE -> "도전";
            case HIDDEN -> "숨겨진";
            case GUILD -> "길드";
        };
    }
}
