package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Discovery journal, filterable by category. */
public final class JournalMenu extends Menu {
    private static final Map<String, Material> ICONS = Map.of("BIOME", Material.GRASS_BLOCK, "STRUCTURE", Material.MOSSY_STONE_BRICKS,
            "RARE_ITEM", Material.DIAMOND, "REGION", Material.MAP, "EVENT", Material.BEACON, "HIDDEN", Material.ENDER_EYE,
            "MAGIC", Material.ENCHANTED_BOOK, "NPC", Material.VILLAGER_SPAWN_EGG, "PROFESSION", Material.IRON_PICKAXE, "TRAIT", Material.TOTEM_OF_UNDYING);
    private String category = null;

    public JournalMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8탐험 일지 &7(" + prof.discoveries.size() + ")"; }

    @Override
    protected void build() {
        border();
        set(0, Items.of(Material.BOOK).name((category == null ? "&a▶ " : "&7") + "전체").build(), c -> {
            category = null;
            page = 0;
            refresh();
        });
        int slot = 1;
        for (String cat : DiscoveryService.CATEGORIES) {
            if (slot > 7) break;
            if (cat.equals("TRAIT") || cat.equals("PROFESSION")) continue;
            long n = prof.discoveries.keySet().stream().filter(k -> DiscoveryService.category(k).equals(cat)).count();
            set(slot++, Items.of(ICONS.getOrDefault(cat, Material.PAPER)).name((cat.equals(category) ? "&a▶ " : "&7") + Text.pretty(cat) + " &8(" + n + ")")
                    .glow(cat.equals(category)).hideAll().build(), c -> {
                category = cat;
                page = 0;
                refresh();
            });
        }
        set(8, Items.of(Material.COMPASS).name("&b탐험 기록").lore("&7탐험한 지역: &f" + prof.exploredCells.size(),
                "&7최저 깊이: &fY " + (-prof.stat("depth_record")), "&7최고 높이: &fY " + prof.stat("height_record"),
                "&7이동 거리: &f" + Text.num(prof.stat("distance_traveled")) + "블록", "&7서버 최초 발견: &6" + prof.stat("first_discoveries")).build(), null);
        List<Map.Entry<String, Long>> list = new ArrayList<>();
        for (Map.Entry<String, Long> e : prof.discoveries.entrySet()) {
            String cat = DiscoveryService.category(e.getKey());
            if (e.getKey().startsWith("hidden:trait_") || e.getKey().startsWith("profession:")) continue;
            if (category == null || cat.equals(category)) list.add(e);
        }
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        paginate(list, CONTENT, e -> {
            String cat = DiscoveryService.category(e.getKey());
            return Items.of(ICONS.getOrDefault(cat, Material.PAPER)).name("&b" + WB.discoveries.displayName(e.getKey()))
                    .lore("&8" + Text.pretty(cat), "&7발견: " + fmt.format(new Date(e.getValue()))).hideAll().build();
        }, null);
    }
}
