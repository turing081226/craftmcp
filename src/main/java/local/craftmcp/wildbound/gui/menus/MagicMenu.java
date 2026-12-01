package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.MasteryMath;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.magic.MagicService;
import local.craftmcp.wildbound.skill.SkillService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Spellbook: mastery per school, learned spells (cast / bind) and research. */
public final class MagicMenu extends Menu {
    private static final Map<String, Material> SCHOOL_ICONS = Map.of("ARCANE", Material.AMETHYST_SHARD, "FIRE", Material.BLAZE_POWDER,
            "FROST", Material.SNOWBALL, "NATURE", Material.OAK_SAPLING, "STORM", Material.LIGHTNING_ROD, "EARTH", Material.COBBLESTONE,
            "RADIANCE", Material.GLOWSTONE_DUST, "SHADOW", Material.INK_SAC);
    private static final int[] SPELL_SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};

    public MagicMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8마법서 &7(마나 " + (int) prof.mana + "/" + (int) WB.magic.maxMana(prof) + ")"; }

    @Override
    protected void build() {
        fill(Material.PURPLE_STAINED_GLASS_PANE);
        for (int i = 0; i < MagicService.SCHOOLS.size(); i++) {
            String s = MagicService.SCHOOLS.get(i);
            double xp = prof.masteryXp.getOrDefault(s, 0.0);
            int lvl = MasteryMath.level(xp);
            set(i < 4 ? i : i + 1, Items.of(SCHOOL_ICONS.getOrDefault(s, Material.BOOK), Math.max(1, lvl)).name("&d" + Text.pretty(s) + " &7숙달 Lv." + lvl)
                    .lore("&7" + Text.bar(MasteryMath.progress(xp), 15, "&d", "&8"), "&7주문 위력 +" + Text.pct(lvl * WB.magic.powerPerMastery),
                            "&8숙달 레벨이 높을수록 불안정(실패) 확률 감소").build(), null);
        }
        set(4, Items.of(Material.LAPIS_LAZULI).name("&b마나").lore("&7현재 &b" + (int) prof.mana + " / " + (int) WB.magic.maxMana(prof),
                "&7재생 &b" + Text.num(WB.magic.regen(player, prof)) + "/초", "&7INT: 최대 마나·주문 위력", "&7WIL: 마나 재생·주문 안정성",
                "&7보조손 촉매: 위력 보너스 &d+" + Text.pct(WB.magic.catalystBonus(player, "ARCANE"))).build(), null);

        List<MagicService.SpellDef> list = new ArrayList<>(WB.magic.defs().values());
        list.sort((a, b) -> Integer.compare(prof.spells.contains(b.id) ? 1 : 0, prof.spells.contains(a.id) ? 1 : 0));
        paginate(list, SPELL_SLOTS, this::icon, this::click);
    }

    private org.bukkit.inventory.ItemStack icon(MagicService.SpellDef d) {
        boolean known = prof.spells.contains(d.id);
        List<String> lore = new ArrayList<>();
        lore.add("&8" + d.koreanName + " · " + Text.pretty(d.school) + " · " + d.tier + "단계");
        for (String l : d.description) lore.add("&7" + l);
        lore.add("");
        lore.add("&7마나 &b" + Text.num(d.mana) + " &7/ 재사용 &f" + Text.num(d.cooldown) + "초");
        if (d.stability > 0) lore.add("&7안정성 요구 WIL &f" + d.stability + " &8(숙달 2당 1 경감)");
        if (known) {
            lore.add("");
            lore.add("&a✔ 습득");
            lore.add("&e좌클릭: 시전");
            lore.add(prof.hotbar.contains("spell:" + d.id) ? "&eShift+좌클릭: 단축 슬롯 해제" : "&eShift+좌클릭: 단축 슬롯 등록");
        } else {
            lore.add("");
            lore.add("&6습득: &f" + switch (d.learn) {
                case AUTO -> "조건 달성 시 자동";
                case RESEARCH -> "연구";
                case NPC -> "NPC에게 배우기";
                case QUEST -> "퀘스트 보상";
            });
            List<String> req = new ArrayList<>();
            d.requires.check(prof, req);
            lore.addAll(req);
            if (d.masteryRequired > 0) lore.add((WB.magic.mastery(prof, d.school) >= d.masteryRequired ? "&a✔ " : "&c✘ ")
                    + "&7" + Text.pretty(d.school) + " 숙달 " + d.masteryRequired);
            if (d.learn == MagicService.Learn.RESEARCH) {
                lore.add("&6연구 재료:");
                if (d.researchGold > 0) lore.add("&7 • &6" + Text.num(d.researchGold) + " Gold");
                for (String it : d.researchItems) lore.add("&7 • " + it.replace("wildbound:", ""));
                lore.add("&e좌클릭: 연구");
            }
        }
        Material m = known ? Items.material(d.icon, Material.BOOK) : Material.BOOK;
        return Items.of(m).name((known ? "&d" : "&7") + d.name).lore(lore).glow(known).hideAll().build();
    }

    private void click(MagicService.SpellDef d, Click c) {
        if (prof.spells.contains(d.id)) {
            if (c.shift()) {
                String ref = "spell:" + d.id;
                if (prof.hotbar.contains(ref)) WB.skills.unbind(prof, ref);
                else if (!WB.skills.bind(prof, ref)) message("&c단축 슬롯이 가득 찼습니다 (최대 " + SkillService.HOTBAR_SIZE + ").");
                refresh();
            } else {
                player.closeInventory();
                WB.magic.cast(player, d.id);
            }
            return;
        }
        if (d.learn != MagicService.Learn.RESEARCH) {
            message("&7이 주문은 연구로 얻을 수 없습니다.");
            return;
        }
        MagicService.ResearchResult r = WB.magic.research(player, prof, d.id);
        switch (r) {
            case REQUIREMENTS -> message("&c연구 조건(능력치/레벨)을 충족하지 못했습니다.");
            case MASTERY -> message("&c" + Text.pretty(d.school) + " 숙달이 부족합니다.");
            case GOLD -> message("&cGold가 부족합니다.");
            case ITEMS -> message("&c연구 재료가 부족합니다.");
            default -> { }
        }
        refresh();
    }
}
