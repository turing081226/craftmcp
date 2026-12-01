package local.craftmcp.wildbound.economy;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Auction house with escrowed bids: a bid withdraws gold immediately and the previous high bidder is
 * refunded (directly or by mail). Settlement delivers the item to the winner and the proceeds to the
 * seller exactly once; late bids extend the timer (anti-sniping).
 */
public final class AuctionService {
    public enum Status { ACTIVE, SOLD, UNSOLD, CANCELLED }

    public static final class Auction {
        public long id;
        public UUID seller;
        public String sellerName;
        public ItemStack item;
        public long startBid, buyout, currentBid;
        public UUID bidder;
        public String bidderName;
        public long created, expires;
        public Status status = Status.ACTIVE;

        public long minNextBid(double increment) {
            if (bidder == null) return startBid;
            return currentBid + Math.max(1, Math.round(currentBid * increment));
        }
    }

    public enum Result { OK, INVALID, NO_ITEM, LIMIT, NOT_FOUND, OWN, NO_GOLD, TOO_LOW, NO_BUYOUT, HAS_BIDS, NOT_OWNER }

    private final Map<Long, Auction> active = new LinkedHashMap<>();
    public double minIncrement = 0.05, tax = 0.05;
    public long durationMs = 24 * 3_600_000L, antiSnipeMs = 60_000;
    public int maxAuctions = 5;

    public void load(ConfigurationSection s) {
        if (s == null) return;
        minIncrement = s.getDouble("min-increment", 0.05);
        tax = s.getDouble("tax", 0.05);
        durationMs = (long) (s.getDouble("duration-hours", 24) * 3_600_000L);
        antiSnipeMs = s.getLong("anti-snipe-seconds", 60) * 1000L;
        maxAuctions = s.getInt("max-auctions", 5);
    }

    public void loadFromDb() {
        active.clear();
        List<Auction> rows = WB.db.sync(c -> {
            List<Auction> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id,seller,seller_name,item,start_bid,buyout,current_bid,bidder,bidder_name,created,expires FROM auctions WHERE status='ACTIVE' ORDER BY id")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Auction a = new Auction();
                        a.id = rs.getLong(1);
                        a.seller = UUID.fromString(rs.getString(2));
                        a.sellerName = rs.getString(3);
                        a.item = ItemCodec.decode(rs.getBytes(4));
                        a.startBid = rs.getLong(5);
                        a.buyout = rs.getLong(6);
                        a.currentBid = rs.getLong(7);
                        String b = rs.getString(8);
                        a.bidder = b == null ? null : UUID.fromString(b);
                        a.bidderName = rs.getString(9);
                        a.created = rs.getLong(10);
                        a.expires = rs.getLong(11);
                        if (a.item != null) out.add(a);
                    }
                }
            }
            return out;
        });
        for (Auction a : rows) active.put(a.id, a);
    }

    public List<Auction> list() {
        List<Auction> out = new ArrayList<>(active.values());
        out.sort(Comparator.comparingLong(a -> a.expires));
        return out;
    }

    public Auction get(long id) { return active.get(id); }

    public Result create(Player pl, long startBid, long buyout) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null || startBid < 1 || startBid > 100_000_000 || (buyout != 0 && buyout < startBid)) return Result.INVALID;
        ItemStack hand = pl.getInventory().getItemInMainHand();
        if (hand == null || hand.getType().isAir()) return Result.NO_ITEM;
        long mine = active.values().stream().filter(a -> a.seller.equals(pl.getUniqueId())).count();
        if (mine >= maxAuctions) return Result.LIMIT;
        ItemStack item = hand.clone();
        pl.getInventory().setItemInMainHand(null);
        Auction a = new Auction();
        a.seller = pl.getUniqueId();
        a.sellerName = pl.getName();
        a.item = item;
        a.startBid = startBid;
        a.buyout = buyout;
        a.currentBid = 0;
        a.created = System.currentTimeMillis();
        a.expires = a.created + durationMs;
        final byte[] bytes = ItemCodec.encode(item);
        final String name = Text.strip(Items.describe(item));
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO auctions(seller,seller_name,item,item_name,material,amount,start_bid,buyout,current_bid,created,expires,status) VALUES (?,?,?,?,?,?,?,?,0,?,?,'ACTIVE')",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, a.seller.toString());
                ps.setString(2, a.sellerName);
                ps.setBytes(3, bytes);
                ps.setString(4, name);
                ps.setString(5, item.getType().name());
                ps.setInt(6, item.getAmount());
                ps.setLong(7, startBid);
                ps.setLong(8, buyout);
                ps.setLong(9, a.created);
                ps.setLong(10, a.expires);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    return rs.next() ? rs.getLong(1) : -1L;
                }
            }
        }).whenComplete((id, err) -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            if (err != null || id == null || id < 0) {
                WB.mailbox.send(a.seller, 0, item, "경매 등록 실패 반환");
                return;
            }
            a.id = id;
            active.put(id, a);
            Player now = Bukkit.getPlayer(a.seller);
            if (now != null) Text.send(now, "&a경매 등록: &f" + Items.describe(item) + " &7시작가 &6" + Text.num(startBid) + "G"
                    + (buyout > 0 ? " &7즉시구매 &6" + Text.num(buyout) + "G" : "") + " &8(#" + id + ")");
        }));
        return Result.OK;
    }

    public Result bid(Player pl, long id, long amount) {
        PlayerProfile p = WB.profiles.get(pl);
        Auction a = active.get(id);
        if (p == null || a == null || a.status != Status.ACTIVE || a.expires < System.currentTimeMillis()) return Result.NOT_FOUND;
        if (a.seller.equals(pl.getUniqueId())) return Result.OWN;
        if (amount < a.minNextBid(minIncrement)) return Result.TOO_LOW;
        if (a.buyout > 0 && amount >= a.buyout) return buyout(pl, id);
        boolean self = pl.getUniqueId().equals(a.bidder);
        long need = self ? amount - a.currentBid : amount;
        if (p.gold < need) return Result.NO_GOLD;
        if (!WB.economy.withdraw(p, need, "auction-bid #" + id)) return Result.NO_GOLD;
        if (!self && a.bidder != null) refund(a.bidder, a.currentBid, "경매 #" + id + " 상위 입찰로 환불");
        a.bidder = pl.getUniqueId();
        a.bidderName = pl.getName();
        a.currentBid = amount;
        long now = System.currentTimeMillis();
        if (a.expires - now < antiSnipeMs) a.expires = now + antiSnipeMs;
        persist(a);
        WB.profiles.save(p);
        Fx.success(pl);
        Text.send(pl, "&a입찰 완료: &6" + Text.num(amount) + "G &7(#" + id + ")");
        return Result.OK;
    }

    public Result buyout(Player pl, long id) {
        PlayerProfile p = WB.profiles.get(pl);
        Auction a = active.get(id);
        if (p == null || a == null || a.status != Status.ACTIVE) return Result.NOT_FOUND;
        if (a.buyout <= 0) return Result.NO_BUYOUT;
        if (a.seller.equals(pl.getUniqueId())) return Result.OWN;
        boolean self = pl.getUniqueId().equals(a.bidder);
        long need = self ? a.buyout - a.currentBid : a.buyout;
        if (p.gold < need || !WB.economy.withdraw(p, need, "auction-buyout #" + id)) return Result.NO_GOLD;
        if (!self && a.bidder != null) refund(a.bidder, a.currentBid, "경매 #" + id + " 즉시구매로 환불");
        a.bidder = pl.getUniqueId();
        a.bidderName = pl.getName();
        a.currentBid = a.buyout;
        settle(a);
        WB.profiles.save(p);
        return Result.OK;
    }

    public Result cancel(Player pl, long id, boolean admin) {
        Auction a = active.get(id);
        if (a == null || a.status != Status.ACTIVE) return Result.NOT_FOUND;
        if (!admin && !a.seller.equals(pl.getUniqueId())) return Result.NOT_OWNER;
        if (!admin && a.bidder != null) return Result.HAS_BIDS;
        a.status = Status.CANCELLED;
        active.remove(id);
        if (a.bidder != null) refund(a.bidder, a.currentBid, "경매 #" + id + " 취소 환불");
        WB.mailbox.send(a.seller, 0, a.item, "경매 취소 #" + id);
        persist(a);
        return Result.OK;
    }

    private void refund(UUID who, long amount, String reason) {
        if (amount > 0) WB.mailbox.send(who, amount, null, reason);
    }

    /** Exactly-once settlement guarded by the status transition. */
    private void settle(Auction a) {
        if (a.status != Status.ACTIVE) return;
        active.remove(a.id);
        if (a.bidder == null) {
            a.status = Status.UNSOLD;
            WB.mailbox.send(a.seller, 0, a.item, "경매 유찰 #" + a.id);
        } else {
            a.status = Status.SOLD;
            long fee = Math.round(a.currentBid * tax);
            Player winner = Bukkit.getPlayer(a.bidder);
            if (winner != null && MarketService.hasSpace(winner, a.item)) {
                winner.getInventory().addItem(a.item.clone());
                Fx.success(winner);
                Text.send(winner, "&6경매 낙찰! &f" + Items.describe(a.item) + " &7(" + Text.num(a.currentBid) + "G)");
            } else {
                WB.mailbox.send(a.bidder, 0, a.item, "경매 낙찰 #" + a.id);
            }
            PlayerProfile wp = WB.profiles.get(a.bidder);
            if (wp != null) wp.addStat("auction_wins", 1);
            WB.mailbox.send(a.seller, a.currentBid - fee, null, "경매 판매 대금 #" + a.id);
        }
        persist(a);
    }

    public void expiryTick() {
        long now = System.currentTimeMillis();
        for (Auction a : new ArrayList<>(active.values())) if (a.expires <= now) settle(a);
    }

    private void persist(Auction a) {
        final long id = a.id, bid = a.currentBid, exp = a.expires, closed = a.status == Status.ACTIVE ? 0 : System.currentTimeMillis();
        final String bidder = a.bidder == null ? null : a.bidder.toString(), bidderName = a.bidderName, status = a.status.name();
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE auctions SET current_bid=?, bidder=?, bidder_name=?, expires=?, status=?, closed=? WHERE id=?")) {
                ps.setLong(1, bid);
                if (bidder == null) ps.setNull(2, Types.VARCHAR);
                else ps.setString(2, bidder);
                ps.setString(3, bidderName);
                ps.setLong(4, exp);
                ps.setString(5, status);
                if (closed == 0) ps.setNull(6, Types.INTEGER);
                else ps.setLong(6, closed);
                ps.setLong(7, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public int activeCount() { return active.size(); }
}
