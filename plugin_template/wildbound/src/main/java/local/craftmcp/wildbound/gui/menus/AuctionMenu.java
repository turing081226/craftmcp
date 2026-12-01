package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.AuctionService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Auction house: browse, open a lot to bid (+min / custom) or buy out, and create auctions. */
public final class AuctionMenu extends Menu {
    private Long selected;

    public AuctionMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return selected == null ? "&8경매장" : "&8경매 #" + selected; }

    @Override
    protected void build() {
        border();
        AuctionService.Auction sel = selected == null ? null : WB.auction.get(selected);
        if (selected != null && sel == null) selected = null;
        if (sel != null) {
            detail(sel);
            return;
        }
        set(7, Items.of(Material.BELL).name("&a손에 든 아이템 경매 등록").lore("&7시작가와 즉시구매가(선택)를 입력합니다.", "&7낙찰 수수료 " + Text.pct(WB.auction.tax),
                "&e클릭: 등록").build(), c -> {
            if (player.getInventory().getItemInMainHand().getType().isAir()) {
                message("&c경매할 아이템을 손에 드세요.");
                return;
            }
            WB.prompts.ask(player, "&e'시작가 [즉시구매가]'를 입력하세요 (예: 100 500, 즉시구매 없으면 100):", s -> {
                String[] parts = s.trim().split("\\s+");
                Long start = ChatPrompt.parseAmount(parts[0]);
                Long buy = parts.length > 1 ? ChatPrompt.parseAmount(parts[1]) : Long.valueOf(0);
                if (start == null || buy == null) {
                    Text.send(player, "&c숫자를 입력하세요.");
                    return;
                }
                report(WB.auction.create(player, start, buy));
            });
        });
        List<AuctionService.Auction> list = WB.auction.list();
        if (list.isEmpty()) set(22, Items.of(Material.BARRIER).name("&7진행 중인 경매가 없습니다.").build(), null);
        paginate(list, CONTENT, a -> icon(a, "&e클릭: 상세 / 입찰"), (a, c) -> {
            selected = a.id;
            refresh();
        });
    }

    private void detail(AuctionService.Auction a) {
        set(13, icon(a, null), null);
        long min = a.minNextBid(WB.auction.minIncrement);
        boolean own = a.seller.equals(player.getUniqueId());
        if (!own) {
            set(29, Items.of(Material.GOLD_NUGGET).name("&e최소 입찰: &6" + Text.num(min) + "G").lore("&7클릭: 즉시 입찰").build(), c -> {
                report(WB.auction.bid(player, a.id, min));
                refresh();
            });
            set(31, Items.of(Material.GOLD_INGOT).name("&e금액 지정 입찰").lore("&7클릭: 금액 입력").build(), c ->
                    WB.prompts.ask(player, "&e입찰 금액을 입력하세요 (최소 " + Text.num(min) + "G):", s -> {
                        Long v = ChatPrompt.parseAmount(s);
                        if (v == null) Text.send(player, "&c숫자를 입력하세요.");
                        else report(WB.auction.bid(player, a.id, v));
                        AuctionMenu m = new AuctionMenu(player, parent);
                        m.selected = a.id;
                        m.open();
                    }));
            if (a.buyout > 0) set(33, Items.of(Material.GOLD_BLOCK).name("&6즉시 구매: " + Text.num(a.buyout) + "G").lore("&7클릭: 구매 확인").build(), c ->
                    new ConfirmMenu(player, this, Text.num(a.buyout) + "G 즉시구매", icon(a, null), () -> report(WB.auction.buyout(player, a.id))).open());
        } else {
            set(31, Items.of(Material.BARRIER).name("&c경매 취소").lore(a.bidder == null ? "&7입찰자가 없을 때만 취소 가능" : "&c이미 입찰자가 있습니다").build(), c -> {
                report(WB.auction.cancel(player, a.id, false));
                selected = null;
                refresh();
            });
        }
        set(49, Items.of(Material.ARROW).name("&e목록으로").build(), c -> {
            selected = null;
            refresh();
        });
    }

    private ItemStack icon(AuctionService.Auction a, String action) {
        ItemStack it = a.item.clone();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(Text.c("&8-----------"));
            lore.add(Text.c("&7판매자: &f" + a.sellerName));
            lore.add(Text.c(a.bidder == null ? "&7시작가: &6" + Text.num(a.startBid) + "G" : "&7현재 입찰: &6" + Text.num(a.currentBid) + "G &7(" + a.bidderName + ")"));
            if (a.buyout > 0) lore.add(Text.c("&7즉시구매: &6" + Text.num(a.buyout) + "G"));
            lore.add(Text.c("&7남은 시간: &f" + Text.duration((a.expires - System.currentTimeMillis()) / 1000)));
            lore.add(Text.c("&8#" + a.id));
            if (action != null) lore.add(Text.c(action));
            meta.setLore(lore);
            it.setItemMeta(meta);
        }
        return it;
    }

    private void report(AuctionService.Result r) {
        switch (r) {
            case OK -> { }
            case INVALID -> Text.send(player, "&c가격이 올바르지 않습니다. (즉시구매가는 시작가 이상)");
            case NO_ITEM -> Text.send(player, "&c손에 아이템이 없습니다.");
            case LIMIT -> Text.send(player, "&c경매 등록 한도에 도달했습니다.");
            case NOT_FOUND -> Text.send(player, "&c종료되었거나 존재하지 않는 경매입니다.");
            case OWN -> Text.send(player, "&c자신의 경매에는 입찰할 수 없습니다.");
            case NO_GOLD -> Text.send(player, "&cGold가 부족합니다.");
            case TOO_LOW -> Text.send(player, "&c입찰가가 너무 낮습니다.");
            case NO_BUYOUT -> Text.send(player, "&c즉시구매가 없는 경매입니다.");
            case HAS_BIDS -> Text.send(player, "&c입찰자가 있어 취소할 수 없습니다.");
            case NOT_OWNER -> Text.send(player, "&c본인의 경매가 아닙니다.");
        }
    }
}
