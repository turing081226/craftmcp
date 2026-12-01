package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.MarketService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Player market: browse, search, sort, buy (with confirmation), list the held item, manage own listings. */
public final class MarketMenu extends Menu {
    private String query;
    private int sort = 0; // 0 newest, 1 price asc, 2 price desc
    private boolean mine;

    public MarketMenu(Player player, Menu parent) {
        super(player, parent);
    }

    public MarketMenu search(String q) {
        this.query = q;
        return this;
    }

    @Override
    protected String title() { return "&8시장" + (mine ? " - 내 등록" : query != null ? " - '" + query + "'" : ""); }

    @Override
    protected void build() {
        border();
        set(1, Items.of(Material.OAK_SIGN).name("&e검색").lore(query == null ? "&7전체 보기 중" : "&7검색어: &f" + query, "&e좌클릭: 검색어 입력", "&e우클릭: 검색 초기화").build(), c -> {
            if (c.right()) {
                query = null;
                page = 0;
                refresh();
                return;
            }
            WB.prompts.ask(player, "&e검색할 아이템 이름을 입력하세요 (예: diamond):", s -> new MarketMenu(player, parent).search(s).open());
        });
        String[] sorts = {"최신순", "가격 낮은순", "가격 높은순"};
        set(3, Items.of(Material.HOPPER).name("&e정렬: &f" + sorts[sort]).lore("&7클릭: 변경").build(), c -> {
            sort = (sort + 1) % 3;
            refresh();
        });
        set(5, Items.of(mine ? Material.ENDER_CHEST : Material.CHEST).name(mine ? "&a▶ 내 등록 목록" : "&7내 등록 목록")
                .lore("&7등록 수: " + WB.market.mine(player.getUniqueId()).size() + "/" + WB.market.maxListings).build(), c -> {
            mine = !mine;
            page = 0;
            refresh();
        });
        ItemStack hand = player.getInventory().getItemInMainHand();
        set(7, Items.of(Material.EMERALD).name("&a손에 든 아이템 판매 등록")
                .lore(hand.getType().isAir() ? "&c손에 아이템을 들고 있어야 합니다" : "&7" + Text.strip(Items.describe(hand)),
                        "&7등록 수수료 " + Text.pct(WB.market.listingFee) + ", 판매세 " + Text.pct(WB.market.salesTax),
                        avg(hand), "&e클릭: 가격 입력").build(), c -> {
            if (player.getInventory().getItemInMainHand().getType().isAir()) {
                message("&c판매할 아이템을 손에 드세요.");
                return;
            }
            WB.prompts.ask(player, "&e판매 가격(Gold)을 입력하세요:", s -> {
                Long price = ChatPrompt.parseAmount(s);
                if (price == null) {
                    Text.send(player, "&c올바른 숫자를 입력하세요.");
                    return;
                }
                report(WB.market.create(player, price));
            });
        });
        Comparator<MarketService.Listing> order = switch (sort) {
            case 1 -> Comparator.comparingLong(l -> l.price);
            case 2 -> Comparator.comparingLong((MarketService.Listing l) -> l.price).reversed();
            default -> null;
        };
        List<MarketService.Listing> list = mine ? WB.market.mine(player.getUniqueId()) : WB.market.browse(query, order);
        if (list.isEmpty()) set(22, Items.of(Material.BARRIER).name("&7등록된 상품이 없습니다.").build(), null);
        paginate(list, CONTENT, this::icon, (l, c) -> {
            if (l.seller.equals(player.getUniqueId())) {
                if (c.shift() && c.right()) {
                    report(WB.market.cancel(player, l.id, false));
                    refresh();
                } else message("&7내 상품입니다. Shift+우클릭으로 등록 취소");
                return;
            }
            new ConfirmMenu(player, this, Text.num(l.price) + "G에 구매", icon(l), () -> report(WB.market.buy(player, l.id))).open();
        });
    }

    private String avg(ItemStack hand) {
        if (hand.getType().isAir()) return "";
        long a = WB.market.averageUnitPrice(hand.getType().name());
        return a < 0 ? "&8최근 시세 정보 없음" : "&7최근 시세: 개당 &6" + Text.num(a) + "G";
    }

    private ItemStack icon(MarketService.Listing l) {
        ItemStack it = l.item.clone();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.add(Text.c("&8-----------"));
            lore.add(Text.c("&7가격: &6" + Text.num(l.price) + " Gold"));
            lore.add(Text.c("&7판매자: &f" + l.sellerName));
            lore.add(Text.c("&7남은 시간: &f" + Text.duration((l.expires - System.currentTimeMillis()) / 1000)));
            lore.add(Text.c("&8#" + l.id));
            lore.add(Text.c(l.seller.equals(player.getUniqueId()) ? "&cShift+우클릭: 등록 취소" : "&e클릭: 구매"));
            meta.setLore(lore);
            it.setItemMeta(meta);
        }
        return it;
    }

    private void report(MarketService.Result r) {
        switch (r) {
            case OK -> { }
            case INVALID_PRICE -> Text.send(player, "&c가격은 " + WB.market.minPrice + " ~ " + Text.num(WB.market.maxPrice) + " 사이여야 합니다.");
            case NO_ITEM -> Text.send(player, "&c손에 아이템이 없습니다.");
            case LIMIT -> Text.send(player, "&c등록 한도(" + WB.market.maxListings + ")에 도달했습니다.");
            case NO_FEE -> Text.send(player, "&c등록 수수료가 부족합니다.");
            case NOT_FOUND -> Text.send(player, "&c이미 판매되었거나 존재하지 않는 상품입니다.");
            case OWN -> Text.send(player, "&c자신의 상품은 구매할 수 없습니다.");
            case NO_GOLD -> Text.send(player, "&cGold가 부족합니다.");
            case NO_SPACE -> Text.send(player, "&c가방 공간이 부족합니다.");
            case NOT_OWNER -> Text.send(player, "&c본인의 상품이 아닙니다.");
            case BLOCKED -> Text.send(player, "&c지금은 거래할 수 없습니다.");
        }
    }
}
