package local.craftmcp.wildbound.achievement;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.Requirements;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Criteria-based achievements (achievements.yml) with categories, hidden entries and rewards. */
public final class AchievementService {
    public static final List<String> CATEGORIES = List.of("EXPLORATION", "COMBAT", "GATHERING", "CRAFTING", "SURVIVAL",
            "SOCIAL", "HIDDEN", "LEGENDARY");

    public static final class Def {
        public String id, name, category, icon, hint;
        public boolean hidden;
        public List<String> description = new ArrayList<>();
        public Requirements criteria = new Requirements();
        public Reward reward = new Reward();
    }

    private final Map<String, Def> defs = new LinkedHashMap<>();

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        ConfigurationSection as = root.getConfigurationSection("achievements");
        if (as == null) return;
        for (String id : as.getKeys(false)) {
            ConfigurationSection s = as.getConfigurationSection(id);
            if (s == null) continue;
            Def d = new Def();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.category = s.getString("category", "EXPLORATION").toUpperCase(Locale.ROOT);
            d.icon = s.getString("icon", "GOLD_INGOT");
            d.hidden = s.getBoolean("hidden", d.category.equals("HIDDEN"));
            d.hint = s.getString("hint", "???");
            d.description = s.getStringList("description");
            d.criteria = Requirements.parse(s.getConfigurationSection("criteria"));
            d.reward = Reward.parse(s.getConfigurationSection("rewards"));
            if (d.criteria.isEmpty()) {
                WB.config.warn("achievements.yml: '" + id + "' has no criteria - skipped");
                continue;
            }
            defs.put(d.id, d);
        }
    }

    public Map<String, Def> defs() { return defs; }

    public Def def(String id) { return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT)); }

    public void check(PlayerProfile p, Player pl) {
        // loop until stable: one achievement can satisfy another (e.g. "earn 10 achievements")
        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 5) {
            changed = false;
            for (Def d : defs.values()) {
                if (p.achievements.containsKey(d.id) || !d.criteria.met(p)) continue;
                unlock(p, pl, d);
                changed = true;
            }
        }
    }

    public boolean unlock(PlayerProfile p, Player pl, Def d) {
        if (p.achievements.containsKey(d.id)) return false;
        p.achievements.put(d.id, System.currentTimeMillis());
        if (pl != null) {
            Fx.sound(pl, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            Text.title(pl, (d.category.equals("LEGENDARY") ? "&6&l" : "&e") + "업적 달성!", "&f" + d.name);
            Text.send(pl, "&e업적 달성: &6" + d.name + " &7[" + Text.pretty(d.category) + "]");
            for (String line : d.reward.describe()) Text.raw(pl, "  " + line);
            if (d.category.equals("LEGENDARY") || d.hidden) {
                Bukkit.broadcastMessage(Text.c(Text.PREFIX + "&e" + pl.getName() + "&7님이 "
                        + (d.hidden ? "숨겨진 " : "전설 ") + "업적 &6" + d.name + "&7을(를) 달성했습니다!"));
                firework(pl);
            }
        }
        WB.rewards.grant(p, pl, d.reward, "achievement:" + d.id);
        return true;
    }

    private static void firework(Player pl) {
        Firework fw = pl.getWorld().spawn(pl.getLocation().add(0, 1, 0), Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder().withColor(Color.ORANGE, Color.YELLOW).withFade(Color.WHITE)
                .with(FireworkEffect.Type.STAR).trail(true).build());
        meta.setPower(0);
        fw.setFireworkMeta(meta);
        fw.getPersistentDataContainer().set(local.craftmcp.wildbound.core.Keys.EVENT_ENTITY,
                org.bukkit.persistence.PersistentDataType.STRING, "firework");
        Bukkit.getScheduler().runTaskLater(WB.plugin, fw::detonate, 2);
    }
}
