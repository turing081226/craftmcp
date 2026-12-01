package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.skill.SkillService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Skill tree: learn with skill points, upgrade ranks, use active skills and manage the ability hotbar.
 * Left = learn / upgrade, Right = use, Shift+Left = bind / unbind.
 */
public final class SkillMenu extends Menu {
    public SkillMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8스킬 &7(포인트 " + prof.skillPoints + ")"; }

    @Override
    protected void build() {
        border();
        set(3, Items.of(Material.EXPERIENCE_BOTTLE).amount(Math.max(1, Math.min(64, prof.skillPoints))).name("&e스킬 포인트: &a" + prof.skillPoints)
                .lore("&7" + WB.leveling.skillPointEvery + "레벨마다 1 포인트, 퀘스트 보상으로도 획득").build(), null);
        List<String> hb = new ArrayList<>();
        for (int i = 0; i < prof.hotbar.size(); i++) hb.add((i == prof.selectedSlot ? "&a▶ " : "&7  ") + (i + 1) + ". " + WB.skills.label(prof.hotbar.get(i)));
        if (hb.isEmpty()) hb.add("&7비어 있음");
        hb.add("");
        hb.add("&7시전: &fShift + F &7(웅크리고 손 바꾸기)");
        hb.add("&7또는 Arcane Focus 우클릭 / /cast <id>");
        hb.add("&e클릭: 다음 능력 선택");
        set(5, Items.of(Material.BLAZE_ROD).name("&6능력 단축 슬롯 (" + prof.hotbar.size() + "/" + SkillService.HOTBAR_SIZE + ")").lore(hb).build(), c -> {
            WB.skills.cycle(player, prof);
            refresh();
        });
        List<SkillService.Def> list = new ArrayList<>(WB.skills.defs().values());
        list.sort((a, b) -> Integer.compare(prof.skillRank(b.id) > 0 ? 1 : 0, prof.skillRank(a.id) > 0 ? 1 : 0));
        paginate(list, CONTENT, this::icon, this::click);
    }

    private org.bukkit.inventory.ItemStack icon(SkillService.Def d) {
        int rank = prof.skillRank(d.id);
        List<String> lore = new ArrayList<>();
        lore.add("&8" + d.koreanName + " · " + SkillService.typeName(d.type));
        for (String l : d.description) lore.add("&7" + l);
        lore.add("");
        int r = Math.max(1, rank);
        if (!d.cooldown.isEmpty()) lore.add("&7재사용 대기: &f" + Text.num(SkillService.rankValue(d.cooldown, r, 0)) + "초");
        if (!d.mana.isEmpty() && SkillService.rankValue(d.mana, r, 0) > 0) lore.add("&7마나: &b" + Text.num(SkillService.rankValue(d.mana, r, 0)));
        for (Map.Entry<String, java.util.List<Double>> e : d.params.entrySet())
            lore.add("&7" + Text.pretty(e.getKey()) + ": &f" + Text.num(SkillService.rankValue(e.getValue(), r, 0))
                    + (rank > 0 && rank < d.maxRank ? " &8→ " + Text.num(SkillService.rankValue(e.getValue(), rank + 1, 0)) : ""));
        for (Map.Entry<String, java.util.List<Double>> e : d.passiveStats.entrySet())
            lore.add("&7" + AttributeMenu.statLabel(e.getKey()) + ": &a+" + AttributeMenu.fmt(e.getKey(), SkillService.rankValue(e.getValue(), r, 0)));
        lore.add("");
        if (rank > 0) {
            lore.add("&a✔ 습득 &7(랭크 " + rank + "/" + d.maxRank + ")");
            if (rank < d.maxRank) lore.add("&e좌클릭: 랭크 업 &7(포인트 " + (rank + 1) + ")");
            if (d.type == SkillService.Type.ACTIVE || d.type == SkillService.Type.UTILITY) {
                lore.add("&e우클릭: 사용");
                lore.add(prof.hotbar.contains("skill:" + d.id) ? "&eShift+좌클릭: 단축 슬롯 해제" : "&eShift+좌클릭: 단축 슬롯 등록");
            }
        } else {
            lore.add("&6습득 방법: &f" + acquire(d));
            List<String> req = new ArrayList<>();
            d.requires.check(prof, req);
            lore.addAll(req);
            if (d.acquire == SkillService.Acquire.POINTS) lore.add("&e좌클릭: 습득 &7(포인트 " + d.pointCost + ")");
        }
        Material m = rank > 0 ? Items.material(d.icon, Material.BOOK) : Material.GRAY_DYE;
        return Items.of(m, Math.max(1, rank)).name((rank > 0 ? "&e" : "&7") + d.name).lore(lore).glow(prof.hotbar.contains("skill:" + d.id)).hideAll().build();
    }

    private static String acquire(SkillService.Def d) {
        return switch (d.acquire) {
            case AUTO -> d.source.isEmpty() ? "조건 달성 시 자동" : d.source;
            case POINTS -> "스킬 포인트";
            case NPC -> d.source.isEmpty() ? "NPC에게 배우기" : d.source;
            case QUEST -> d.source.isEmpty() ? "퀘스트 보상" : d.source;
        };
    }

    private void click(SkillService.Def d, Click c) {
        int rank = prof.skillRank(d.id);
        if (c.shift() && c.left() && rank > 0) {
            String ref = "skill:" + d.id;
            if (prof.hotbar.contains(ref)) WB.skills.unbind(prof, ref);
            else if (!WB.skills.bind(prof, ref)) message("&c단축 슬롯이 가득 찼습니다 (최대 " + SkillService.HOTBAR_SIZE + ").");
            refresh();
            return;
        }
        if (c.right() && rank > 0) {
            player.closeInventory();
            WB.skills.use(player, d.id);
            return;
        }
        SkillService.LearnResult r = WB.skills.spendPoint(prof, player, d.id);
        switch (r) {
            case NO_POINTS -> message("&c스킬 포인트가 부족합니다.");
            case REQUIREMENTS -> message("&c습득 조건을 충족하지 못했습니다.");
            case MAX_RANK -> message("&7이미 최고 랭크입니다.");
            case NOT_LEARNABLE -> message("&7이 스킬은 " + acquire(d) + "(으)로 얻을 수 있습니다.");
            default -> { }
        }
        refresh();
    }
}
