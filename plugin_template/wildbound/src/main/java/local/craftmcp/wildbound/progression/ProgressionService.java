package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Applies character and proficiency XP with level-up feedback. */
public final class ProgressionService {
    private final Leveling leveling;
    public double globalMultiplier = 1.0;
    public int broadcastEvery = 10;

    public ProgressionService(Leveling leveling) {
        this.leveling = leveling;
    }

    public Leveling leveling() { return leveling; }

    /** Grants character XP (multipliers must already be applied by the caller). */
    public int grantXp(PlayerProfile prof, Player player, double amount, String source) {
        if (amount <= 0) return 0;
        amount *= globalMultiplier;
        int before = prof.level;
        int gained = leveling.addXp(prof, amount);
        if (player != null) WB.hud.flash(player, "&b+" + Text.num(amount) + " XP" + (source == null ? "" : " &7(" + source + ")"));
        if (gained > 0) {
            onLevelUp(prof, player, before);
        }
        return gained;
    }

    private void onLevelUp(PlayerProfile prof, Player player, int before) {
        WB.stats.invalidate(prof);
        WB.activity.markDirty(prof.uuid);
        if (player == null) return;
        Fx.levelUp(player);
        Text.title(player, "&6&lLEVEL UP!", "&eLv." + before + " &7→ &eLv." + prof.level);
        Text.send(player, "&6레벨 업! &eLv." + prof.level + " &7| 능력치 포인트 &a" + prof.attributePoints
                + "&7, 스킬 포인트 &a" + prof.skillPoints + " &8(/menu → 능력치)");
        if (broadcastEvery > 0 && prof.level % broadcastEvery == 0) {
            Bukkit.broadcastMessage(Text.c(Text.PREFIX + "&e" + player.getName() + "&7님이 &6Lv." + prof.level + "&7에 도달했습니다!"));
        }
    }

    public int grantProficiency(PlayerProfile prof, Player player, String key, double amount) {
        if (key == null || amount <= 0) return 0;
        PlayerProfile.ProfProgress pp = prof.prof(key);
        int gained = leveling.addProfXp(pp, amount);
        if (gained > 0) {
            WB.activity.markDirty(prof.uuid);
            WB.stats.invalidate(prof);
            if (player != null) {
                Fx.sound(player, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.5f);
                Text.send(player, "&a" + Text.pretty(key) + " 숙련도 &2Lv." + pp.level + "&a 달성!");
            }
        }
        return gained;
    }
}
