package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.trait.TraitService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Traits: earned / active state, slot management, conditions and synergies. */
public final class TraitMenu extends Menu {
    public TraitMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8특성 &7(활성 " + prof.activeTraits.size() + "/" + WB.traits.slots(prof) + ")"; }

    @Override
    protected void build() {
        border();
        List<String> syn = new ArrayList<>();
        for (TraitService.Synergy s : WB.traits.synergies()) {
            boolean on = prof.activeTraits.contains(s.a()) && prof.activeTraits.contains(s.b());
            syn.add((on ? "&a✔ " : "&8✘ ") + "&f" + s.name() + " &7(" + Text.pretty(s.a()) + " + " + Text.pretty(s.b()) + ")");
        }
        set(4, Items.of(Material.END_CRYSTAL).name("&d시너지").lore(syn).build(), null);
        List<TraitService.Def> list = new ArrayList<>(WB.traits.defs().values());
        list.sort((a, b) -> Boolean.compare(!prof.traits.contains(a.id), !prof.traits.contains(b.id)));
        paginate(list, CONTENT, d -> {
            boolean earned = prof.traits.contains(d.id), active = prof.activeTraits.contains(d.id);
            List<String> lore = new ArrayList<>();
            lore.add("&8" + d.koreanName);
            for (String l : d.description) lore.add("&7" + l);
            lore.add("");
            if (!d.statBonus.isEmpty() || !d.conditional.isEmpty()) {
                lore.add("&6효과:");
                for (Map.Entry<String, Double> e : d.statBonus.entrySet())
                    lore.add("&7 • " + AttributeMenu.statLabel(e.getKey()) + " &a+" + AttributeMenu.fmt(e.getKey(), e.getValue()));
                for (Map.Entry<String, Map<String, Double>> c : d.conditional.entrySet())
                    for (Map.Entry<String, Double> e : c.getValue().entrySet())
                        lore.add("&7 • [" + cond(c.getKey()) + "] " + AttributeMenu.statLabel(e.getKey()) + " &a+" + AttributeMenu.fmt(e.getKey(), e.getValue()));
            }
            if (!d.relatedProfessions.isEmpty()) lore.add("&7관련 직업 보유 시 효과 +25%: &f" + String.join(", ", d.relatedProfessions));
            if (d.group != null) lore.add("&8배타 그룹: " + d.group);
            lore.add("");
            if (earned) lore.add(active ? "&a● 활성 &7(클릭: 비활성화)" : "&7○ 비활성 &e(클릭: 활성화)");
            else {
                lore.add("&6획득 조건:");
                List<String> req = new ArrayList<>();
                d.requires.check(prof, req);
                lore.addAll(req);
            }
            Material m = earned ? Items.material(d.icon, Material.PAPER) : Material.GRAY_DYE;
            return Items.of(m).name((active ? "&a" : earned ? "&f" : "&7") + d.name).lore(lore).glow(active).hideAll().build();
        }, (d, c) -> {
            if (!prof.traits.contains(d.id)) {
                message("&7아직 획득하지 못한 특성입니다.");
                return;
            }
            TraitService.Result r = WB.traits.toggle(prof, d.id, !prof.activeTraits.contains(d.id));
            switch (r) {
                case NO_SLOT -> message("&c특성 슬롯이 가득 찼습니다. 다른 특성을 먼저 비활성화하세요.");
                case CONFLICT -> message("&c같은 그룹의 특성과 함께 활성화할 수 없습니다.");
                default -> { }
            }
            refresh();
        });
    }

    static String cond(String c) {
        return switch (c) {
            case "NIGHT" -> "밤";
            case "UNDERGROUND" -> "지하";
            case "UNDERWATER" -> "수중";
            case "IN_COMBAT" -> "전투 중";
            case "OUT_OF_COMBAT" -> "비전투";
            case "LOW_HEALTH" -> "빈사";
            case "DEEP" -> "심층";
            case "ECLIPSE" -> "일식";
            default -> c;
        };
    }
}
