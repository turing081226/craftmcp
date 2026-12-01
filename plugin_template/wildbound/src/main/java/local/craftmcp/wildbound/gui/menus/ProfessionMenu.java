package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.profession.ProfessionService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Professions: active ones with rank progress, pending offers (accept / decline) and every other
 * profession with its discovery checklist. Uses ProfessionService (same as /profession).
 */
public final class ProfessionMenu extends Menu {
    private String category = null;

    public ProfessionMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8직업 &7(" + prof.professions.size() + "/" + WB.professions.maxProfessions() + ")"; }

    @Override
    protected void build() {
        border();
        String[] cats = {null, "COMBAT", "EXPLORATION", "MINING", "PRODUCTION", "SOCIAL"};
        String[] names = {"전체", "전투", "탐험", "채광", "생산", "사회·경제"};
        Material[] icons = {Material.COMPASS, Material.IRON_SWORD, Material.FILLED_MAP, Material.IRON_PICKAXE, Material.ANVIL, Material.EMERALD};
        for (int i = 0; i < cats.length; i++) {
            final String cat = cats[i];
            boolean sel = cat == null ? category == null : cat.equals(category);
            set(1 + i, Items.of(icons[i]).name((sel ? "&a▶ " : "&7") + names[i]).glow(sel).hideAll().build(), c -> {
                category = cat;
                page = 0;
                refresh();
            });
        }
        List<ProfessionService.Def> list = new ArrayList<>();
        for (ProfessionService.Def d : WB.professions.defs().values()) {
            if (category == null || d.category.equals(category)) list.add(d);
        }
        // active first, then offers, then rest
        list.sort((a, b) -> Integer.compare(order(a), order(b)));
        paginate(list, CONTENT, this::icon, (d, c) -> click(d, c));
    }

    private int order(ProfessionService.Def d) {
        if (prof.hasProfession(d.id)) return 0;
        if (prof.professionOffers.containsKey(d.id)) return 1;
        return d.requires.met(prof) ? 2 : 3;
    }

    private org.bukkit.inventory.ItemStack icon(ProfessionService.Def d) {
        List<String> lore = new ArrayList<>();
        lore.add("&8" + Text.pretty(d.category) + " · " + d.koreanName);
        for (String l : d.description) lore.add("&7" + l);
        lore.add("");
        lore.add("&6고유 능력:");
        for (String perk : d.perksText) lore.add("&7 • " + perk);
        boolean active = prof.hasProfession(d.id);
        boolean offered = prof.professionOffers.containsKey(d.id);
        double xp = prof.professionXp.getOrDefault(d.id, 0.0);
        if (active || xp > 0) {
            int r = WB.professions.rank(prof, d.id);
            lore.add("");
            lore.add("&7랭크: &e" + WB.professions.rankName(r) + " &7(보너스 x" + WB.professions.rankMultiplier(prof, d.id) + ")");
            lore.add("&7" + Text.bar(WB.professions.rankProgress(prof, d.id), 20, "&6", "&8") + " &f" + Text.num(xp) + "/" + Text.num(WB.professions.nextRankXp(prof, d.id)));
        }
        lore.add("");
        if (active) {
            boolean primary = !prof.professions.isEmpty() && prof.professions.get(0).equals(d.id);
            lore.add(primary ? "&a★ 주 직업" : "&a✔ 활동 중");
            if (!primary) lore.add("&e좌클릭: 주 직업으로 설정");
            lore.add("&cShift+우클릭: 직업 내려놓기 &8(기록 유지)");
        } else if (offered) {
            lore.add("&a&l새로운 제안!");
            lore.add("&e좌클릭: 수락  &c우클릭: 거절");
        } else {
            lore.add("&6발견 조건:");
            List<String> req = new ArrayList<>();
            d.requires.check(prof, req);
            lore.addAll(req);
        }
        Material m = Items.material(d.icon, Material.BOOK);
        return Items.of(active || offered ? m : (d.requires.met(prof) ? m : Material.GRAY_DYE))
                .name((active ? "&a" : offered ? "&e" : "&7") + d.name).lore(lore).glow(offered).hideAll().build();
    }

    private void click(ProfessionService.Def d, Click c) {
        if (prof.professionOffers.containsKey(d.id)) {
            if (c.right()) WB.professions.decline(prof, player, d.id);
            else {
                ProfessionService.Result r = WB.professions.accept(prof, player, d.id, false);
                if (r == ProfessionService.Result.FULL)
                    message("&c직업 슬롯이 가득 찼습니다 (" + WB.professions.maxProfessions() + "개). 기존 직업을 내려놓으세요.");
            }
        } else if (prof.hasProfession(d.id)) {
            if (c.shift() && c.right()) WB.professions.leave(prof, player, d.id);
            else if (c.left()) {
                WB.professions.setPrimary(prof, d.id);
                message("&a" + d.name + "을(를) 주 직업으로 설정했습니다.");
            }
        } else {
            message("&7아직 이 직업의 자질이 드러나지 않았습니다. 조건을 충족하면 제안이 옵니다.");
        }
        refresh();
    }
}
