package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.common.StatNames;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Full statistics list. */
public final class StatsMenu extends Menu {
    public StatsMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8통계"; }

    @Override
    protected void build() {
        border();
        List<String> keys = new ArrayList<>(StatNames.NAMES.keySet());
        for (String k : prof.stats.keySet()) if (!keys.contains(k) && !k.startsWith("kill_streak") && !k.equals("alive_since")) keys.add(k);
        paginate(keys, CONTENT, k -> Items.of(Material.PAPER).name("&f" + StatNames.name(k)).lore("&e" + Text.num(prof.stat(k))).build(), null);
    }
}
