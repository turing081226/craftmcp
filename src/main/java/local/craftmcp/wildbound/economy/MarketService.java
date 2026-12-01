package local.craftmcp.wildbound.economy;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Fixed-price player market. Listing state lives in memory on the main thread (one authority, so a
 * listing can only be bought once) and every transition is persisted on the DB thread in order.
 */
public final class MarketService {
    public enum Status { ACTIVE, SOLD, CANCELLED, EXPIRED }

    public static final class Listing {
        public long id;
        public UUID seller;
        public String sellerName;
        public ItemStack item;
        public long price;
        public long created, expires;
        public Status status = Status.ACTIVE;
    }

    public enum Result { OK, INVALID_PRICE, NO_ITEM, LIMIT, NO_FEE, NOT_FOUND, OWN, NO_GOLD, NO_SPACE, NOT_OWNER, BLOCKED }

    private final Map<Long, Listing> active = new LinkedHashMap<>();
    private final Map<String, Deque<Long>> priceHistory = new HashMap<>();
    public long minPrice = 1, maxPrice = 10_000_000;
    public double listingFee = 0.02, salesTax = 0.05;
    public int maxListings = 10;
    public long durationMs = 48 * 3_600_000L;

    public void load(ConfigurationSection s) {
        if (s == null) return;
        minPrice = s.getLong("min-price", 1);
        maxPrice = s.getLong("max-price", 10_000_000);
        listingFee = s.getDouble("listing-fee", 0.02);
        salesTax = s.getDouble("sales-tax", 0.05);
        maxListings = s.getInt("max-listings", 10);
        durationMs = (long) (s.getDouble("duration-hours", 48) * 3_600_000L);
    }

    /** Loads active listings at startup (blocking; runs before players can join). */
    public void loadFromDb() {
        active.clear();
        List<Listing> rows = WB.db.sync(c -> {
            List<Listing> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id,seller,seller_name,item,price,created,expires FROM market_listings WHERE status='ACTIVE' ORDER BY id")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Listing l = new Listing();
                        l.id = rs.getLong(1);
                        l.seller = UUID.fromString(rs.getString(2));
                        l.sellerName = rs.getString(3);
                        l.item = ItemCodec.decode(rs.getBytes(4));
                        l.price = rs.getLong(5);
                        l.created = rs.getLong(6);
                        l.expires = rs.getLong(7);
                        if (l.item != null) out.add(l);
                    }
                }
            }
            return out;
        });
        for (Listing l : rows) active.put(l.id, l);
    }

    public List<Listing> browse(String query, Comparator<Listing> order) {
        List<Listing> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        String q = query == null ? null : query.toLowerCase(Locale.ROOT);
        for (Listing l : active.values()) {
            if (l.status != Status.ACTIVE || l.expires < now) continue;
            if (q != null && !q.isEmpty()) {
                String hay = (l.item.getType().name() + " " + Text.strip(Items.describe(l.item)) + " " + l.sellerName).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            out.add(l);
        }
        out.sort(order == null ? Comparator.comparingLong((Listing l) -> l.id).reversed() : order);
        return out;
    }

    public List<Listing> mine(UUID seller) {
        List<Listing> out = new ArrayList<>();
        for (Listing l : active.values()) if (l.seller.equals(seller) && l.status == Status.ACTIVE) out.add(l);
        return out;
    }

    public Listing get(long id) { return active.get(id); }

    public long fee(long price) { return Math.max(1, Math.round(price * listingFee)); }

    /** Lists the item in the seller's main hand. */
    public Result create(Player pl, long price) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null) return Result.NOT_FOUND;
        if (price < minPrice || price > maxPrice) return Result.INVALID_PRICE;
        ItemStack hand = pl.getInventory().getItemInMainHand();
        if (hand == null || hand.getType().isAir()) return Result.NO_ITEM;
        if (mine(pl.getUniqueId()).size() >= maxListings) return Result.LIMIT;
        long fee = Math.round(fee(price) * (1 - Math.min(1, WB.stats.get(pl, "market_fee_reduction"))));
        if (fee > 0 && !WB.economy.withdraw(p, fee, "market-listing-fee")) return Result.NO_FEE;
        ItemStack item = hand.clone();
        pl.getInventory().setItemInMainHand(null);
        Listing l = new Listing();
        l.seller = pl.getUniqueId();
        l.sellerName = pl.getName();
        l.item = item;
        l.price = price;
        l.created = System.currentTimeMillis();
        l.expires = l.created + durationMs;
        final byte[] bytes = ItemCodec.encode(item);
        final String name = Text.strip(Items.describe(item));
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO market_listings(seller,seller_name,item,item_name,material,amount,price,created,expires,status) VALUES (?,?,?,?,?,?,?,?,?,'ACTIVE')",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, l.seller.toString());
                ps.setString(2, l.sellerName);
                ps.setBytes(3, bytes);
                ps.setString(4, name);
                ps.setString(5, item.getType().name());
                ps.setInt(6, item.getAmount());
                ps.setLong(7, price);
                ps.setLong(8, l.created);
                ps.setLong(9, l.expires);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    return rs.next() ? rs.getLong(1) : -1L;
                }
            }
        }).whenComplete((id, err) -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            if (err != null || id == null || id < 0) {
                WB.mailbox.send(l.seller, fee, item, "시장 등록 실패 반환");
                return;
            }
            l.id = id;
            active.put(id, l);
            Player now = Bukkit.getPlayer(l.seller);
            if (now != null) {
                Fx.success(now);
                Text.send(now, "&a시장에 등록했습니다: &f" + Items.describe(item) + " &6" + Text.num(price) + "G &7(수수료 " + fee + "G, #" + id + ")");
            }
        }));
        WB.profiles.save(p);
        return Result.OK;
    }

    public Result buy(Player pl, long id) {
        PlayerProfile buyer = WB.profiles.get(pl);
        Listing l = active.get(id);
        if (buyer == null || l == null || l.status != Status.ACTIVE) return Result.NOT_FOUND;
        if (l.expires < System.currentTimeMillis()) {
            expire(l);
            return Result.NOT_FOUND;
        }
        if (l.seller.equals(pl.getUniqueId())) return Result.OWN;
        if (buyer.gold < l.price) return Result.NO_GOLD;
        if (!hasSpace(pl, l.item)) return Result.NO_SPACE;
        // state transition first: nothing else can touch this listing afterwards
        l.status = Status.SOLD;
        active.remove(id);
        if (!WB.economy.withdraw(buyer, l.price, "market-buy #" + id)) {
            l.status = Status.ACTIVE;
            active.put(id, l);
            return Result.NO_GOLD;
        }
        pl.getInventory().addItem(l.item.clone()).values().forEach(left -> WB.mailbox.send(pl.getUniqueId(), 0, left, "시장 구매 (가방 가득참)"));
        long tax = Math.round(l.price * salesTax);
        long proceeds = l.price - tax;
        WB.mailbox.send(l.seller, proceeds, null, "시장 판매 #" + id + " " + Text.strip(Items.describe(l.item)));
        persistStatus("market_listings", id, Status.SOLD.name(), pl.getUniqueId());
        recordPrice(l);
        buyer.addStat("market_purchases", 1);
        PlayerProfile seller = WB.profiles.get(l.seller);
        if (seller != null) {
            Player sp = Bukkit.getPlayer(l.seller);
            WB.activity.record(seller, sp, Activity.of(ActivityType.MARKET_SALE, l.item.getType().name(), 1), 1.0);
            WB.reputation.change(seller, sp, "TRUST", 1, "market-sale", false);
            WB.profiles.save(seller);
        }
        WB.profiles.save(buyer);
        Fx.success(pl);
        Text.send(pl, "&a구매 완료: &f" + Items.describe(l.item) + " &7(-" + Text.num(l.price) + "G)");
        return Result.OK;
    }

    public Result cancel(Player pl, long id, boolean admin) {
        Listing l = active.get(id);
        if (l == null || l.status != Status.ACTIVE) return Result.NOT_FOUND;
        if (!admin && !l.seller.equals(pl.getUniqueId())) return Result.NOT_OWNER;
        l.status = Status.CANCELLED;
        active.remove(id);
        persistStatus("market_listings", id, Status.CANCELLED.name(), null);
        Player owner = Bukkit.getPlayer(l.seller);
        if (owner != null && hasSpace(owner, l.item)) owner.getInventory().addItem(l.item.clone());
        else WB.mailbox.send(l.seller, 0, l.item, "시장 등록 취소 #" + id);
        return Result.OK;
    }

    private void expire(Listing l) {
        if (l.status != Status.ACTIVE) return;
        l.status = Status.EXPIRED;
        active.remove(l.id);
        persistStatus("market_listings", l.id, Status.EXPIRED.name(), null);
        WB.mailbox.send(l.seller, 0, l.item, "시장 등록 만료 #" + l.id);
    }

    /** Every minute. */
    public void expiryTick() {
        long now = System.currentTimeMillis();
        for (Listing l : new ArrayList<>(active.values())) if (l.expires < now) expire(l);
    }

    static void persistStatus(String table, long id, String status, UUID buyer) {
        long now = System.currentTimeMillis();
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE " + table + " SET status=?, closed=?" +
                    (table.equals("market_listings") ? ", buyer=?" : "") + " WHERE id=?")) {
                ps.setString(1, status);
                ps.setLong(2, now);
                if (table.equals("market_listings")) {
                    ps.setString(3, buyer == null ? null : buyer.toString());
                    ps.setLong(4, id);
                } else ps.setLong(3, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public static boolean hasSpace(Player pl, ItemStack item) {
        int left = item.getAmount();
        for (ItemStack s : pl.getInventory().getStorageContents()) {
            if (s == null || s.getType().isAir()) left -= item.getMaxStackSize();
            else if (s.isSimilar(item)) left -= item.getMaxStackSize() - s.getAmount();
            if (left <= 0) return true;
        }
        return left <= 0;
    }

    private void recordPrice(Listing l) {
        Deque<Long> q = priceHistory.computeIfAbsent(l.item.getType().name(), k -> new ArrayDeque<>());
        q.addLast(Math.max(1, l.price / Math.max(1, l.item.getAmount())));
        while (q.size() > 20) q.pollFirst();
    }

    /** Average recent per-unit sale price, or -1 if never sold. */
    public long averageUnitPrice(String material) {
        Deque<Long> q = priceHistory.get(material);
        if (q == null || q.isEmpty()) return -1;
        long sum = 0;
        for (long v : q) sum += v;
        return sum / q.size();
    }

    public int activeCount() { return active.size(); }
}
