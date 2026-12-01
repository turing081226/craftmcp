package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Attribute allocation. Left +1, Shift-left +5. Uses AttributeService (same as /stats add). */
public final class AttributeMenu extends Menu {
    private static final int[] SLOTS = {19, 21, 23, 25, 30, 32};

    public AttributeMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8능력치 투자"; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        set(4, Items.of(Material.NETHER_STAR).amount(Math.max(1, Math.min(64, prof.attributePoints)))
                .name("&e사용 가능한 포인트: &a" + prof.attributePoints)
                .lore("&7레벨업마다 " + WB.leveling.attributePointsPerLevel + " 포인트를 얻습니다.", "&7좌클릭 +1 / Shift+좌클릭 +5").glow(prof.attributePoints > 0).build(), null);
        int i = 0;
        for (StatCalculator.AttributeDef d : WB.stats.calculator().attributes().values()) {
            if (i >= SLOTS.length) break;
            int v = prof.attr(d.id);
            List<String> lore = new ArrayList<>();
            lore.add("&7현재: &f" + v + " &8/ " + WB.stats.calculator().maxPerAttribute());
            for (String l : d.description) lore.add("&7" + l);
            lore.add("");
            lore.add("&6포인트당 효과:");
            for (Map.Entry<String, Double> e : d.perPoint.entrySet()) lore.add("&7 • " + statLabel(e.getKey()) + " &a+" + fmt(e.getKey(), e.getValue()));
            lore.add("&6현재 합계:");
            for (Map.Entry<String, Double> e : d.perPoint.entrySet()) lore.add("&7 • " + statLabel(e.getKey()) + " &a+" + fmt(e.getKey(), e.getValue() * v));
            lore.add("");
            lore.add(prof.attributePoints > 0 ? "&e좌클릭 +1, Shift+좌클릭 +5" : "&c포인트가 없습니다");
            final String id = d.id;
            set(SLOTS[i], Items.of(Items.material(d.icon, Material.BOOK), Math.max(1, Math.min(64, v))).name("&6" + d.id + " &7- " + d.koreanName + " (" + d.name + ")")
                    .lore(lore).hideAll().build(), c -> {
                WB.attributes.allocate(player, prof, id, c.shift() ? Math.min(5, Math.max(1, prof.attributePoints)) : 1);
                refresh();
            });
            i++;
        }
        set(49, Items.of(Material.TNT).name("&c능력치 초기화").lore("&7모든 포인트를 돌려받습니다.", "&7비용: &6" + Text.num(WB.stats.calculator().resetCost()) + " Gold",
                "&cShift+우클릭으로 실행").build(), c -> {
            if (c.shift() && c.right()) {
                WB.attributes.reset(player, prof, false);
                refresh();
            } else message("&7초기화하려면 Shift+우클릭하세요.");
        });
    }

    static String statLabel(String key) {
        return switch (key) {
            case "melee_damage" -> "근접 피해";
            case "bow_damage" -> "원거리 피해";
            case "crit_chance" -> "치명타 확률";
            case "crit_damage" -> "치명타 피해";
            case "dodge_chance" -> "회피";
            case "move_speed" -> "이동 속도";
            case "max_health" -> "최대 체력";
            case "regen_bonus" -> "자연 회복";
            case "damage_reduction" -> "피해 감소";
            case "knockback_resist" -> "넉백 저항";
            case "mana_max" -> "최대 마나";
            case "mana_regen" -> "마나 재생/초";
            case "spell_power" -> "주문 위력";
            case "xp_bonus" -> "경험치";
            case "ore_double_chance" -> "광석 추가 획득";
            case "loot_bonus_chance" -> "보물 행운";
            case "fish_treasure_chance" -> "낚시 보물";
            case "discovery_bonus" -> "발견 보상";
            case "cooldown_reduction" -> "재사용 대기 감소";
            case "debuff_resist" -> "해로운 효과 저항";
            case "hunger_reduction" -> "허기 감소";
            case "max_air" -> "최대 호흡";
            default -> Text.pretty(key);
        };
    }

    static String fmt(String key, double v) {
        return switch (key) {
            case "max_health", "mana_max", "mana_regen" -> Text.num(v);
            default -> Text.pct(v);
        };
    }
}
