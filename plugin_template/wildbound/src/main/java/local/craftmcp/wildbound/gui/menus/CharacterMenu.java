package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.ProficiencyKeys;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.profession.ProfessionService;
import local.craftmcp.wildbound.trait.TraitService;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/** Character sheet: everything about the player on one screen, linking to the detail menus. */
public final class CharacterMenu extends Menu {
    public CharacterMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8캐릭터 - " + player.getName(); }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        StatSheet sh = WB.stats.sheet(prof);
        ItemStack head = Items.of(Material.PLAYER_HEAD).name("&6" + player.getName())
                .lore("&7레벨 &eLv." + prof.level,
                        "&7경험치 &f" + Text.num(prof.xp) + "/" + Text.num(WB.leveling.xpToNext(prof.level)),
                        "&7" + Text.bar(WB.leveling.progress(prof), 25, "&e", "&8"),
                        "&7누적 경험치 &f" + Text.num(prof.totalXp),
                        "&7플레이 시간 &f" + Text.duration(prof.playtimeSeconds),
                        "&7Gold &6" + Text.num(prof.gold) + " &7(은행 " + Text.num(prof.bank) + ")").build();
        if (head.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(player);
            head.setItemMeta(sm);
        }
        set(4, head, null);

        List<String> attr = new ArrayList<>();
        for (String a : ProficiencyKeys.ATTRIBUTES) attr.add("&7" + a + " &f" + prof.attr(a));
        attr.add("");
        attr.add(prof.attributePoints > 0 ? "&a미사용 포인트 " + prof.attributePoints : "&7미사용 포인트 없음");
        attr.add("&e클릭: 능력치 투자");
        set(19, Items.of(Material.NETHER_STAR).name("&e능력치").lore(attr).glow(prof.attributePoints > 0).build(), c -> new AttributeMenu(player, this).open());

        List<String> combat = new ArrayList<>();
        combat.add("&7최대 체력 보너스 &c+" + Text.num(sh.get("max_health")));
        combat.add("&7근접 피해 &c+" + Text.pct(sh.get("melee_damage")));
        combat.add("&7원거리 피해 &c+" + Text.pct(sh.get("bow_damage")));
        combat.add("&7치명타 확률 &c" + Text.pct(sh.get("crit_chance")) + " &7(피해 +" + Text.pct(sh.get("crit_damage")) + ")");
        combat.add("&7회피 &b" + Text.pct(sh.get("dodge_chance")));
        combat.add("&7피해 감소 &b" + Text.pct(sh.get("damage_reduction")));
        combat.add("&7이동 속도 &b+" + Text.pct(sh.get("move_speed")));
        combat.add("&7최대 마나 &d" + Text.num(sh.get("mana_max")) + " &7(재생 " + Text.num(sh.get("mana_regen")) + "/초)");
        combat.add("&7주문 위력 &d+" + Text.pct(sh.get("spell_power")));
        combat.add("&7재사용 대기 감소 &d" + Text.pct(sh.get("cooldown_reduction")));
        set(20, Items.of(Material.DIAMOND_SWORD).name("&c전투 / 마법 능력").lore(combat).hideAll().build(), null);

        List<String> util = new ArrayList<>();
        util.add("&7광석 추가 획득 &e" + Text.pct(sh.get("ore_double_chance")));
        util.add("&7작물 추가 수확 &e" + Text.pct(sh.get("crop_bonus_chance")));
        util.add("&7원목 추가 획득 &e" + Text.pct(sh.get("log_bonus_chance")));
        util.add("&7낚시 보물 &e" + Text.pct(sh.get("fish_treasure_chance")));
        util.add("&7보물 상자 행운 &e" + Text.pct(sh.get("loot_bonus_chance")));
        util.add("&7경험치 보너스 &a+" + Text.pct(sh.get("xp_bonus")));
        util.add("&7NPC 판매가 &a+" + Text.pct(sh.get("npc_sell_bonus")) + " &7/ 구매 할인 &a" + Text.pct(sh.get("npc_buy_discount")));
        set(21, Items.of(Material.GOLDEN_PICKAXE).name("&e생활 능력").lore(util).hideAll().build(), null);

        List<String> profLines = new ArrayList<>();
        for (String id : prof.professions) {
            ProfessionService.Def d = WB.professions.def(id);
            if (d != null) profLines.add("&6" + d.name + " &7[" + WB.professions.rankName(WB.professions.rank(prof, id)) + "]");
        }
        if (profLines.isEmpty()) profLines.add("&7아직 직업이 없습니다 - 활동하면 발견됩니다");
        profLines.add("&e클릭: 직업");
        set(22, Items.of(Material.DIAMOND_PICKAXE).name("&6직업").lore(profLines).hideAll().build(), c -> new ProfessionMenu(player, this).open());

        List<String> traitLines = new ArrayList<>();
        for (String id : prof.activeTraits) {
            TraitService.Def d = WB.traits.def(id);
            if (d != null) traitLines.add("&d" + d.name);
        }
        if (traitLines.isEmpty()) traitLines.add("&7활성 특성 없음");
        traitLines.add("&e클릭: 특성");
        set(23, Items.of(Material.TOTEM_OF_UNDYING).name("&d특성").lore(traitLines).build(), c -> new TraitMenu(player, this).open());

        List<String> profi = new ArrayList<>();
        for (String k : ProficiencyKeys.ALL) profi.add("&7" + Text.pretty(k) + " &aLv." + prof.profLevel(k));
        profi.add("&e클릭: 숙련도");
        set(24, Items.of(Material.EXPERIENCE_BOTTLE).name("&a숙련도").lore(profi).build(), c -> new ProficiencyMenu(player, this).open());

        set(25, Items.of(Material.IRON_SWORD).name("&e스킬").lore("&7습득 " + prof.skills.size() + "/" + WB.skills.defs().size(), "&7포인트 " + prof.skillPoints, "&e클릭: 스킬")
                .hideAll().build(), c -> new SkillMenu(player, this).open());
        set(29, Items.of(Material.ENCHANTED_BOOK).name("&d마법").lore("&7주문 " + prof.spells.size() + "/" + WB.magic.defs().size(), "&e클릭: 마법").build(),
                c -> new MagicMenu(player, this).open());
        set(30, Items.of(Material.WRITABLE_BOOK).name("&b퀘스트").lore("&7진행 중 " + prof.activeQuests.size(), "&7완료 " + prof.stat("quests_completed")).build(),
                c -> new QuestMenu(player, this).open());
        set(31, Items.of(Material.GOLD_INGOT).name("&e업적").lore("&7" + prof.achievements.size() + "/" + WB.achievements.defs().size()).build(),
                c -> new AchievementMenu(player, this).open());
        set(32, Items.of(Material.FILLED_MAP).name("&b발견").lore("&7" + prof.discoveries.size() + "개").build(), c -> new JournalMenu(player, this).open());
        set(33, Items.of(Material.BOOK).name("&7통계").lore("&7처치 " + prof.stat("mobs_killed") + ", 채굴 " + prof.stat("blocks_mined"),
                "&7이동 " + prof.stat("distance_traveled") + "블록, 사망 " + prof.stat("deaths")).build(), c -> new StatsMenu(player, this).open());
    }
}
