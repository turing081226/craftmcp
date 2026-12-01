package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.stats.LeaderboardService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;

/** Leaderboards by category, including guild ranking. */
public final class LeaderboardMenu extends Menu {
    private static final Material[] ICONS = {Material.EXPERIENCE_BOTTLE, Material.GOLD_BLOCK, Material.WRITABLE_BOOK, Material.GOLD_INGOT,
            Material.FILLED_MAP, Material.CLOCK};
    private LeaderboardService.Category cat = LeaderboardService.Category.LEVEL;

    public LeaderboardMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8랭킹"; }

    @Override
    protected void build() {
        border();
        LeaderboardService.Category[] cats = LeaderboardService.Category.values();
        for (int i = 0; i < cats.length; i++) {
            LeaderboardService.Category c0 = cats[i];
            set(1 + i, Items.of(ICONS[i]).name((c0 == cat ? "&a▶ " : "&7") + LeaderboardService.label(c0)).glow(c0 == cat).hideAll().build(), c -> {
                cat = c0;
                refresh();
            });
        }
        set(7, Items.of(Material.WHITE_BANNER).name("&7길드 랭킹").build(), c -> new GuildMenu(player, this).open());
        List<LeaderboardService.Entry> top = WB.leaderboard.top(cat, 21);
        for (int i = 0; i < top.size() && i < 21; i++) {
            LeaderboardService.Entry e = top.get(i);
            String val = cat == LeaderboardService.Category.PLAYTIME ? Text.duration(e.value()) : Text.num(e.value());
            Material m = i == 0 ? Material.GOLD_BLOCK : i == 1 ? Material.IRON_BLOCK : i == 2 ? Material.COPPER_BLOCK : Material.PAPER;
            set(CONTENT[i], Items.of(m, Math.min(64, i + 1)).name("&e#" + (i + 1) + " &f" + e.name())
                    .lore("&7" + LeaderboardService.label(cat) + ": &f" + val, "&7Lv." + e.level()).glow(e.name().equals(player.getName())).build(), null);
        }
        int rank = WB.leaderboard.rankOf(cat, player.getName());
        set(4, Items.of(Material.PLAYER_HEAD).name("&a내 순위: " + (rank < 0 ? "-" : "#" + rank)).build(), null);
    }
}
