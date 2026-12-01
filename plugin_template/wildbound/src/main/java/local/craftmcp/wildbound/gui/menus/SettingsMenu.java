package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Per-player settings stored in the profile. */
public final class SettingsMenu extends Menu {
    public SettingsMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8설정"; }

    @Override
    protected int rows() { return 3; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        toggle(10, "hud", true, Material.NAME_TAG, "액션바 HUD", "레벨·경험치·마나·선택 능력 표시");
        toggle(12, "sneak_cast", true, Material.BLAZE_ROD, "Shift+F 시전", "웅크리고 손 바꾸기로 선택 능력 시전");
        toggle(14, "event_alerts", true, Material.BELL, "이벤트 알림", "월드 이벤트 보스바 표시");
        toggle(16, "auto_quest_board", true, Material.CLOCK, "일일 퀘스트 알림", "접속 시 새 일일 퀘스트 안내");
    }

    private void toggle(int slot, String key, boolean def, Material m, String name, String desc) {
        boolean on = prof.setting(key, def);
        set(slot, Items.of(on ? m : Material.GRAY_DYE).name((on ? "&a● " : "&c○ ") + name).lore("&7" + desc, "&e클릭: " + (on ? "끄기" : "켜기")).glow(on).build(), c -> {
            prof.settings.put(key, !on);
            refresh();
        });
    }
}
