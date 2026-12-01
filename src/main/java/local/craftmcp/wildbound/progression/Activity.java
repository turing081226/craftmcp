package local.craftmcp.wildbound.progression;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;

/**
 * One meaningful thing a player did. Every gameplay listener translates Bukkit events into activities
 * and the {@link ActivityService} fans them out to XP, proficiency, quests, guilds, events and stats.
 *
 * @param type   what kind of activity
 * @param target material / entity / id string (upper case for vanilla ids)
 * @param amount how many times
 * @param tags   extra classification tags such as "#hostile" or "#ores"
 */
public record Activity(ActivityType type, String target, int amount, Set<String> tags) {
    public Activity {
        target = target == null ? "*" : target;
        tags = tags == null ? Collections.emptySet() : tags;
        amount = Math.max(1, amount);
    }

    public static Activity of(ActivityType type, String target) {
        return new Activity(type, target, 1, null);
    }

    public static Activity of(ActivityType type, String target, int amount) {
        return new Activity(type, target, amount, null);
    }

    public static Activity of(ActivityType type, String target, int amount, Set<String> tags) {
        return new Activity(type, target, amount, tags);
    }

    public String key() {
        return type.name() + ":" + target.toUpperCase(Locale.ROOT);
    }
}
