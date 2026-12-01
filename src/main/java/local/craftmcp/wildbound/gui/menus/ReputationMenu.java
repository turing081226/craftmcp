package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.npc.NpcDef;
import local.craftmcp.wildbound.reputation.ReputationService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/** Reputation overview and per-NPC standing. */
public final class ReputationMenu extends Menu {
    public ReputationMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8평판"; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        rep(10, "TRUST", Material.EMERALD, "&a신뢰 (Trust)", "&7거래·시장 판매·퀘스트로 상승", "&7NPC 가격에 영향 (높을수록 저렴)");
        rep(12, "HONOR", Material.SHIELD, "&b명예 (Honor)", "&7계약 이행·현상수배범 처치로 상승", "&7계약 파기 시 하락, 고급 계약 해금");
        rep(14, "FAME", Material.GOLDEN_HELMET, "&6명성 (Fame)", "&7업적·이벤트·구조 활동으로 상승", "&7특별한 서비스와 퀘스트 해금");
        rep(16, "NOTORIETY", Material.WITHER_SKELETON_SKULL, "&c악명 (Notoriety)", "&7주민 살해·PvP로 상승, 시간이 지나면 감소",
                "&7높으면 NPC가 경계하거나 거래 거부");
        rep(22, "GUILD", Material.WHITE_BANNER, "&3길드 평판", "&7길드 기여도에 비례", "&7길드 내 신뢰도");
        List<NpcDef> npcs = new ArrayList<>();
        for (NpcDef d : WB.npcs.defs().values()) if (d.role != NpcDef.Role.CARAVAN && d.role != NpcDef.Role.LOST_EXPLORER) npcs.add(d);
        int[] slots = {37, 38, 39, 40, 41, 42, 43, 46, 47};
        for (int i = 0; i < npcs.size() && i < slots.length; i++) {
            NpcDef d = npcs.get(i);
            ReputationService.Tier t = WB.reputation.tier(prof, d.id);
            set(slots[i], Items.of(Material.VILLAGER_SPAWN_EGG).name(Text.c(d.name)).lore("&7" + d.title, "&7관계: " + ReputationService.tierName(t)
                            + " &8(" + WB.reputation.standing(prof, d.id) + ")", "&7구매가 x" + Text.num(WB.reputation.buyMultiplier(prof, d.id))
                            + " / 판매가 x" + Text.num(WB.reputation.sellMultiplier(prof, d.id))).build(), null);
        }
    }

    private void rep(int slot, String key, Material m, String name, String l1, String l2) {
        int v = prof.rep(key);
        set(slot, Items.of(m).name(name + " &f" + v).lore(l1, l2, "&8범위 -1000 ~ 1000").hideAll().build(), null);
    }
}
