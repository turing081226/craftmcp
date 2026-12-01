package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.achievement.AchievementService;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Achievements by category with live progress; hidden ones stay secret until earned. */
public final class AchievementMenu extends Menu {
    private static final Material[] ICONS = {Material.FILLED_MAP, Material.IRON_SWORD, Material.IRON_PICKAXE, Material.CRAFTING_TABLE,
            Material.COOKED_BEEF, Material.PLAYER_HEAD, Material.ENDER_EYE, Material.NETHER_STAR};
    private String category = null;

    public AchievementMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8업적 &7(" + prof.achievements.size() + "/" + WB.achievements.defs().size() + ")"; }

    @Override
    protected void build() {
        border();
        set(0, Items.of(Material.BOOK).name((category == null ? "&a▶ " : "&7") + "전체").build(), c -> {
            category = null;
            page = 0;
            refresh();
        });
        for (int i = 0; i < AchievementService.CATEGORIES.size(); i++) {
            String cat = AchievementService.CATEGORIES.get(i);
            long have = WB.achievements.defs().values().stream().filter(d -> d.category.equals(cat) && prof.achievements.containsKey(d.id)).count();
            long total = WB.achievements.defs().values().stream().filter(d -> d.category.equals(cat)).count();
            set(1 + i, Items.of(ICONS[i]).name((cat.equals(category) ? "&a▶ " : "&7") + Text.pretty(cat) + " &8(" + have + "/" + total + ")")
                    .glow(cat.equals(category)).hideAll().build(), c -> {
                category = cat;
                page = 0;
                refresh();
            });
        }
        List<AchievementService.Def> list = new ArrayList<>();
        for (AchievementService.Def d : WB.achievements.defs().values()) if (category == null || d.category.equals(category)) list.add(d);
        list.sort((a, b) -> Boolean.compare(!prof.achievements.containsKey(a.id), !prof.achievements.containsKey(b.id)));
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        paginate(list, CONTENT, d -> {
            boolean done = prof.achievements.containsKey(d.id);
            if (d.hidden && !done) {
                return Items.of(Material.GRAY_STAINED_GLASS).name("&8??? &7(숨겨진 업적)").lore("&8힌트: " + d.hint).build();
            }
            List<String> lore = new ArrayList<>();
            lore.add("&8" + Text.pretty(d.category));
            for (String l : d.description) lore.add("&7" + l);
            lore.add("");
            if (done) lore.add("&a✔ 달성 &7" + fmt.format(new Date(prof.achievements.get(d.id))));
            else {
                List<String> req = new ArrayList<>();
                double pr = d.criteria.check(prof, req);
                lore.add("&7진행도 " + Text.bar(pr, 20, "&e", "&8") + " &f" + Text.pct(pr));
                lore.addAll(req);
            }
            if (!d.reward.isEmpty()) {
                lore.add("&6보상:");
                for (String r : d.reward.describe()) lore.add("  " + r);
            }
            return Items.of(done ? Items.material(d.icon, Material.GOLD_INGOT) : Material.GRAY_DYE).name((done ? "&e" : "&7") + d.name)
                    .lore(lore).glow(done && d.category.equals("LEGENDARY")).hideAll().build();
        }, null);
    }
}
