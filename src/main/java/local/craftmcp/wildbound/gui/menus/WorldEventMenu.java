package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.worldevent.WorldEventService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Running world events (distance and direction) and the event catalogue; admins can start events here. */
public final class WorldEventMenu extends Menu {
    public WorldEventMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8월드 이벤트"; }

    @Override
    protected void build() {
        border();
        int i = 0;
        int[] activeSlots = {10, 11, 12, 13, 14, 15, 16};
        for (WorldEventService.Active a : WB.events.active()) {
            if (i >= activeSlots.length) break;
            List<String> lore = new ArrayList<>();
            for (String l : a.def.description) lore.add("&7" + l);
            lore.add("");
            lore.add("&7진행: &f" + a.progressText());
            lore.add("&7남은 시간: &f" + Text.duration((a.end - System.currentTimeMillis()) / 1000));
            lore.add("&7참여자: &f" + a.participants.size());
            if (a.center != null && a.center.getWorld() == player.getWorld()) {
                lore.add("&7위치: &f" + a.center.getBlockX() + ", " + a.center.getBlockZ() + " &7(" + (int) a.center.distance(player.getLocation()) + "m)");
            } else if (a.center == null) lore.add("&7범위: &f서버 전체");
            set(activeSlots[i++], Items.of(Items.material(a.def.icon, Material.BEACON)).name("&a● " + a.def.name).lore(lore).glow(true).hideAll().build(), null);
        }
        if (i == 0) set(13, Items.of(Material.GRAY_DYE).name("&7진행 중인 이벤트가 없습니다").lore("&7이벤트는 " + WB.events.intervalMinutes + "분마다 무작위로 발생합니다.").build(), null);
        boolean admin = player.hasPermission("wildbound.admin");
        int[] slots = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
        int j = 0;
        for (WorldEventService.Def d : WB.events.defs().values()) {
            if (j >= slots.length) break;
            List<String> lore = new ArrayList<>();
            lore.add("&8" + (d.scope.equals("GLOBAL") ? "서버 전체" : "지역") + " 이벤트 · " + Text.duration(d.durationSeconds));
            for (String l : d.description) lore.add("&7" + l);
            if (!d.participant.isEmpty()) {
                lore.add("&6참여 보상:");
                for (String r : d.participant.describe()) lore.add("  " + r);
            }
            if (!d.winner.isEmpty()) {
                lore.add("&6우승 보상:");
                for (String r : d.winner.describe()) lore.add("  " + r);
            }
            if (admin) lore.add("&c[관리자] 클릭: 지금 시작");
            set(slots[j++], Items.of(Items.material(d.icon, Material.BEACON)).name("&e" + d.name).lore(lore).hideAll().build(), admin ? c -> {
                if (WB.events.start(d.id, player) == null) message("&c시작할 수 없습니다 (이미 진행 중이거나 조건 불충족).");
                refresh();
            } : null);
        }
    }
}
