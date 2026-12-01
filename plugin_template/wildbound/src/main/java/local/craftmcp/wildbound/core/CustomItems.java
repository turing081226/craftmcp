package local.craftmcp.wildbound.core;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.LinkedHashMap;
import java.util.Map;

/** Wildbound custom items, identified by a PDC tag so renamed vanilla items cannot impersonate them. */
public final class CustomItems {
    public record Def(String id, Material material, String name, String[] lore, boolean glow) {}

    private final Map<String, Def> defs = new LinkedHashMap<>();

    public CustomItems() {
        reg(new Def("arcane_focus", Material.BLAZE_ROD, "&dArcane Focus &7(마법 지팡이)", new String[]{
                "&7우클릭: 선택한 능력 시전", "&7웅크리고 우클릭: 능력 슬롯 변경", "&8Wildbound 마법 도구"}, true));
        reg(new Def("mana_tonic", Material.HONEY_BOTTLE, "&bMana Tonic &7(마나 강장제)", new String[]{
                "&7마시면 마나 &b60&7 회복", "&8Wildbound 소모품"}, false));
        reg(new Def("meteorite_fragment", Material.MAGMA_CREAM, "&6Meteorite Fragment &7(운석 파편)", new String[]{
                "&7하늘에서 떨어진 뜨거운 돌조각.", "&7수집가가 비싸게 사들인다.", "&8희귀 재료"}, true));
        reg(new Def("ancient_relic", Material.HEART_OF_THE_SEA, "&3Ancient Relic &7(고대 유물)", new String[]{
                "&7고대 유적에서 발견된 유물.", "&7수집가와 연구에 쓰인다.", "&8전설 재료"}, true));
        reg(new Def("bounty_token", Material.NAME_TAG, "&cBounty Token &7(현상금 증표)", new String[]{
                "&7현상금 사냥꾼에게 가져가면 보상을 받는다.", "&8증표"}, false));
        reg(new Def("explorer_ration", Material.COOKED_BEEF, "&aExplorer's Ration &7(탐험 식량)", new String[]{
                "&7먹으면 5분간 이동 속도 증가", "&8Wildbound 소모품"}, false));
    }

    private void reg(Def d) { defs.put(d.id(), d); }

    public Map<String, Def> all() { return defs; }

    public ItemStack create(String id, int amount) {
        Def d = defs.get(id);
        if (d == null) return null;
        ItemStack it = Items.of(d.material(), Math.max(1, Math.min(64, amount))).name(d.name()).lore(d.lore())
                .glow(d.glow()).tag(Keys.CUSTOM_ITEM, d.id()).build();
        it.setAmount(Math.max(1, Math.min(64, amount)));
        return it;
    }

    public static String idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        ItemMeta m = it.getItemMeta();
        return m.getPersistentDataContainer().get(Keys.CUSTOM_ITEM, PersistentDataType.STRING);
    }

    public static boolean is(ItemStack it, String id) {
        return id.equals(idOf(it));
    }
}
