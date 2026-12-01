package local.craftmcp.wildbound.player;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Action-bar HUD: level, XP bar, mana, selected ability and short-lived gain messages. */
public final class HudService {
    private record Flash(String text, long until) {}

    private final Map<UUID, Flash> flashes = new HashMap<>();
    private final Map<UUID, Long> overrideUntil = new HashMap<>();

    public void flash(Player p, String text) {
        Flash old = flashes.get(p.getUniqueId());
        long now = System.currentTimeMillis();
        if (old != null && old.until > now && old.text.length() < 80 && !old.text.equals(text)) text = old.text + " " + text;
        if (text.length() > 120) text = text.substring(text.length() - 120);
        flashes.put(p.getUniqueId(), new Flash(text, now + 2500));
    }

    /** Suppress the HUD for a moment so another action-bar message (e.g. skill feedback) stays visible. */
    public void hold(Player p, long ms) {
        overrideUntil.put(p.getUniqueId(), System.currentTimeMillis() + ms);
    }

    public void forget(UUID id) {
        flashes.remove(id);
        overrideUntil.remove(id);
    }

    public void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerProfile prof = WB.profiles.get(p);
            if (prof == null || !prof.setting("hud", true)) continue;
            Long hold = overrideUntil.get(p.getUniqueId());
            if (hold != null && hold > now) continue;
            StringBuilder sb = new StringBuilder();
            sb.append("&6Lv.").append(prof.level).append(' ');
            sb.append(Text.bar(WB.leveling.progress(prof), 10, "&e", "&8")).append(' ');
            double max = WB.magic.maxMana(prof);
            sb.append("&b✦").append((int) prof.mana).append("/").append((int) max);
            String sel = WB.skills.selectedAbilityLabel(p, prof);
            if (sel != null) sb.append(" &7| ").append(sel);
            Flash f = flashes.get(p.getUniqueId());
            if (f != null && f.until > now) sb.append(" &7| ").append(f.text);
            else if (f != null) flashes.remove(p.getUniqueId());
            Text.actionBar(p, sb.toString());
        }
    }
}
