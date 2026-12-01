package local.craftmcp.wildbound.economy;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Durable delivery of gold and items to players who are offline or whose inventory is full (market
 * proceeds, auction settlements, refunds, overflow rewards). Claiming deletes the row first and only
 * applies what was actually deleted, so a mail entry can never be claimed twice.
 */
public final class MailboxService {
    public record Mail(long id, long gold, ItemStack item, String reason, long created) {}

    private final Set<UUID> claiming = new HashSet<>();

    /** Gold to an online player is credited directly; everything else is stored. */
    public void send(UUID owner, long gold, ItemStack item, String reason) {
        if (gold <= 0 && (item == null || item.getType().isAir())) return;
        PlayerProfile online = WB.profiles.get(owner);
        if (online != null && item == null) {
            WB.economy.deposit(online, gold, reason);
            Player pl = Bukkit.getPlayer(owner);
            if (pl != null) Text.send(pl, "&6+" + Text.num(gold) + " Gold &7(" + reason + ")");
            return;
        }
        store(owner, gold, item, reason);
        Player pl = Bukkit.getPlayer(owner);
        if (pl != null) Text.send(pl, "&e우편함에 새 우편이 도착했습니다: &f" + reason + " &7(/mail)");
    }

    public CompletableFuture<Long> store(UUID owner, long gold, ItemStack item, String reason) {
        final byte[] bytes = item == null ? null : ItemCodec.encode(item);
        final long now = System.currentTimeMillis();
        return WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO mailbox(owner,gold,item,reason,created) VALUES (?,?,?,?,?)",
                    java.sql.Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, owner.toString());
                ps.setLong(2, Math.max(0, gold));
                if (bytes == null) ps.setNull(3, Types.BLOB);
                else ps.setBytes(3, bytes);
                ps.setString(4, reason);
                ps.setLong(5, now);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    return rs.next() ? rs.getLong(1) : -1L;
                }
            }
        });
    }

    public CompletableFuture<List<Mail>> list(UUID owner) {
        return WB.db.async(c -> {
            List<Mail> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id,gold,item,reason,created FROM mailbox WHERE owner=? ORDER BY id LIMIT 200")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        byte[] b = rs.getBytes(3);
                        out.add(new Mail(rs.getLong(1), rs.getLong(2), b == null ? null : ItemCodec.decode(b), rs.getString(4), rs.getLong(5)));
                    }
                }
            }
            return out;
        });
    }

    public CompletableFuture<Integer> count(UUID owner) {
        return WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM mailbox WHERE owner=?")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    /** Claims one mail entry (delete-then-apply). */
    public void claim(Player pl, long mailId, Runnable after) {
        UUID id = pl.getUniqueId();
        if (!claiming.add(id)) return;
        WB.db.async(c -> {
            Mail m = null;
            try (PreparedStatement ps = c.prepareStatement("SELECT id,gold,item,reason,created FROM mailbox WHERE id=? AND owner=?")) {
                ps.setLong(1, mailId);
                ps.setString(2, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        byte[] b = rs.getBytes(3);
                        m = new Mail(rs.getLong(1), rs.getLong(2), b == null ? null : ItemCodec.decode(b), rs.getString(4), rs.getLong(5));
                    }
                }
            }
            if (m == null) return null;
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM mailbox WHERE id=? AND owner=?")) {
                ps.setLong(1, mailId);
                ps.setString(2, id.toString());
                if (ps.executeUpdate() != 1) return null;
            }
            return m;
        }).whenComplete((m, err) -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            claiming.remove(id);
            if (m != null) apply(pl, m);
            if (after != null) after.run();
        }));
    }

    /** Claims every gold-only entry automatically (on join), leaving items for the GUI. */
    public void claimGold(Player pl) {
        UUID id = pl.getUniqueId();
        if (!claiming.add(id)) return;
        WB.db.async(c -> {
            List<Mail> out = new ArrayList<>();
            List<Long> ids = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id,gold,reason,created FROM mailbox WHERE owner=? AND item IS NULL")) {
                ps.setString(1, id.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getLong(1));
                        out.add(new Mail(rs.getLong(1), rs.getLong(2), null, rs.getString(3), rs.getLong(4)));
                    }
                }
            }
            List<Mail> claimed = new ArrayList<>();
            try (PreparedStatement del = c.prepareStatement("DELETE FROM mailbox WHERE id=? AND owner=?")) {
                for (Mail m : out) {
                    del.setLong(1, m.id());
                    del.setString(2, id.toString());
                    if (del.executeUpdate() == 1) claimed.add(m);
                }
            }
            return claimed;
        }).whenComplete((list, err) -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            claiming.remove(id);
            if (list == null) return;
            long total = 0;
            for (Mail m : list) {
                apply(pl, m);
                total += m.gold();
            }
            if (total > 0 && pl.isOnline()) Text.send(pl, "&6우편함에서 " + Text.num(total) + " Gold를 수령했습니다.");
            count(id).thenAccept(n -> {
                if (n != null && n > 0) Bukkit.getScheduler().runTask(WB.plugin, () -> {
                    if (pl.isOnline()) Text.send(pl, "&e우편함에 아이템 " + n + "건이 있습니다. &7(/mail)");
                });
            });
        }));
    }

    /** Applies a deleted mail entry; if the player can no longer receive it, it is stored again. */
    private void apply(Player pl, Mail m) {
        PlayerProfile p = WB.profiles.get(pl.getUniqueId());
        if (p == null || !pl.isOnline()) {
            store(pl.getUniqueId(), m.gold(), m.item(), m.reason());
            return;
        }
        if (m.gold() > 0) WB.economy.deposit(p, m.gold(), "mail: " + m.reason());
        if (m.item() != null) {
            Map<Integer, ItemStack> left = pl.getInventory().addItem(m.item());
            if (!left.isEmpty()) {
                for (ItemStack l : left.values()) store(pl.getUniqueId(), 0, l, m.reason());
                Text.send(pl, "&c가방이 가득 차서 일부 아이템이 우편함에 남았습니다.");
            } else {
                Fx.success(pl);
            }
        }
        WB.profiles.save(p);
    }
}
