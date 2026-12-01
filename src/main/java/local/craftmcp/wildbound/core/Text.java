package local.craftmcp.wildbound.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Text helpers: colour codes, formatting, progress bars. */
public final class Text {
    public static String PREFIX = "&8[&6Wildbound&8]&r ";
    private static final DecimalFormat INT = new DecimalFormat("#,##0");
    private static final DecimalFormat ONE = new DecimalFormat("#,##0.#");

    private Text() {}

    public static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    public static List<String> c(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        for (String l : lines) out.add(c(l));
        return out;
    }

    public static String strip(String s) {
        return ChatColor.stripColor(c(s));
    }

    public static void send(CommandSender to, String msg) {
        to.sendMessage(c(PREFIX + msg));
    }

    public static void raw(CommandSender to, String msg) {
        to.sendMessage(c(msg));
    }

    public static Component comp(String legacy) {
        return LegacyComponentSerializer.legacySection().deserialize(c(legacy));
    }

    public static void actionBar(Player p, String msg) {
        p.sendActionBar(comp(msg));
    }

    public static void title(Player p, String title, String sub) {
        p.sendTitle(c(title), c(sub), 8, 50, 14);
    }

    public static String bar(double ratio, int len, String full, String empty) {
        ratio = Math.max(0, Math.min(1, Double.isNaN(ratio) ? 0 : ratio));
        int filled = (int) Math.round(ratio * len);
        StringBuilder sb = new StringBuilder(full);
        for (int i = 0; i < len; i++) {
            if (i == filled) sb.append(empty);
            sb.append('|');
        }
        return sb.toString();
    }

    public static String num(long n) {
        synchronized (INT) { return INT.format(n); }
    }

    public static String num(double n) {
        synchronized (ONE) { return ONE.format(n); }
    }

    public static String pct(double ratio) {
        return num(ratio * 100) + "%";
    }

    /** "TREASURE_HUNTER" / "treasure_hunter" -> "Treasure Hunter". */
    public static String pretty(String id) {
        if (id == null || id.isEmpty()) return "";
        String[] parts = id.replace('-', '_').toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    public static String duration(long seconds) {
        if (seconds < 0) seconds = 0;
        long d = seconds / 86400, h = (seconds % 86400) / 3600, m = (seconds % 3600) / 60, s = seconds % 60;
        if (d > 0) return d + "일 " + h + "시간";
        if (h > 0) return h + "시간 " + m + "분";
        if (m > 0) return m + "분 " + s + "초";
        return s + "초";
    }

    /** Wraps a long description into lore lines of about {@code width} visible characters. */
    public static List<String> wrap(String text, int width, String colour) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String para : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.split(" ")) {
                if (line.length() + word.length() + 1 > width && line.length() > 0) {
                    out.add(colour + line);
                    line = new StringBuilder();
                }
                if (line.length() > 0) line.append(' ');
                line.append(word);
            }
            if (line.length() > 0) out.add(colour + line);
        }
        return out;
    }
}
