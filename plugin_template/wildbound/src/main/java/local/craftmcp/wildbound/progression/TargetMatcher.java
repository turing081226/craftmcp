package local.craftmcp.wildbound.progression;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Matches activity targets against config patterns. Pattern syntax (alternatives separated by '|'):
 * {@code *} anything, {@code #tag} named tag, {@code *_ORE} suffix, {@code DEEPSLATE_*} prefix, or an
 * exact (case-insensitive) id.
 */
public final class TargetMatcher {
    private static final Map<String, Set<String>> TAGS = new HashMap<>();

    private TargetMatcher() {}

    public static void clearTags() { TAGS.clear(); }

    public static void defineTag(String tag, List<String> members) {
        Set<String> set = new HashSet<>();
        for (String m : members) set.add(m.toUpperCase(Locale.ROOT));
        String key = (tag.startsWith("#") ? tag : "#" + tag).toLowerCase(Locale.ROOT);
        TAGS.put(key, set);
    }

    public static boolean inTag(String tag, String target) {
        Set<String> s = TAGS.get(tag.toLowerCase(Locale.ROOT));
        if (s == null) return false;
        String t = target.toUpperCase(Locale.ROOT);
        for (String m : s) if (single(m, t, Set.of())) return true;
        return false;
    }

    public static boolean matches(String pattern, Activity a) {
        return matches(pattern, a.target(), a.tags());
    }

    public static boolean matches(String pattern, String target, Set<String> tags) {
        if (pattern == null || pattern.isEmpty() || pattern.equals("*")) return true;
        String t = target == null ? "" : target.toUpperCase(Locale.ROOT);
        for (String alt : pattern.split("\\|")) {
            if (single(alt.trim().toUpperCase(Locale.ROOT), t, tags)) return true;
        }
        return false;
    }

    private static boolean single(String p, String t, Set<String> tags) {
        if (p.isEmpty()) return false;
        if (p.equals("*")) return true;
        if (p.startsWith("#")) {
            String tag = p.toLowerCase(Locale.ROOT);
            if (tags != null) for (String x : tags) if (x.equalsIgnoreCase(tag)) return true;
            return inTag(tag, t);
        }
        if (p.startsWith("*")) return t.endsWith(p.substring(1));
        if (p.endsWith("*")) return t.startsWith(p.substring(0, p.length() - 1));
        return p.equals(t);
    }
}
