package local.craftmcp.wildbound.economy;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Gold. Balances live in the profile (main-thread authority) and every change is appended to a
 * transaction ledger asynchronously. All amounts are validated: no negatives, no overflow, no overdraft.
 */
public final class EconomyService {
    /** Ledger sink; swapped for an in-memory list in unit tests. */
    public interface Ledger {
        void record(UUID id, long amount, long balanceAfter, String reason);
    }

    public record Tx(long amount, long balanceAfter, String reason, long ts) {}

    public static final long MAX_BALANCE = 1_000_000_000_000L;

    private Ledger ledger;
    public long startingGold = 100;
    public String currency = "Gold";

    public EconomyService(Ledger ledger) {
        this.ledger = ledger;
    }

    public static Ledger dbLedger() {
        return (id, amount, after, reason) -> {
            long ts = System.currentTimeMillis();
            WB.db.async(c -> {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO transactions(uuid,amount,balance_after,reason,ts) VALUES (?,?,?,?,?)")) {
                    ps.setString(1, id.toString());
                    ps.setLong(2, amount);
                    ps.setLong(3, after);
                    ps.setString(4, reason);
                    ps.setLong(5, ts);
                    ps.executeUpdate();
                }
                return null;
            });
        };
    }

    public void setLedger(Ledger l) { this.ledger = l; }

    public long balance(PlayerProfile p) { return p.gold; }

    public boolean deposit(PlayerProfile p, long amount, String reason) {
        if (amount <= 0) return false;
        if (p.gold > MAX_BALANCE - amount) return false;
        p.gold += amount;
        p.addStat("gold_earned", amount);
        ledger.record(p.uuid, amount, p.gold, reason);
        Player pl = WB.plugin == null ? null : Bukkit.getPlayer(p.uuid);
        if (pl != null && WB.hud != null) WB.hud.flash(pl, "&6+" + Text.num(amount) + "G");
        return true;
    }

    public boolean withdraw(PlayerProfile p, long amount, String reason) {
        if (amount <= 0 || p.gold < amount) return false;
        p.gold -= amount;
        p.addStat("gold_spent", amount);
        ledger.record(p.uuid, -amount, p.gold, reason);
        return true;
    }

    public boolean has(PlayerProfile p, long amount) { return amount >= 0 && p.gold >= amount; }

    /** Atomic transfer between two loaded profiles. */
    public boolean transfer(PlayerProfile from, PlayerProfile to, long amount, String reason) {
        if (from == to || amount <= 0 || from.gold < amount || to.gold > MAX_BALANCE - amount) return false;
        from.gold -= amount;
        to.gold += amount;
        from.addStat("gold_spent", amount);
        to.addStat("gold_earned", amount);
        ledger.record(from.uuid, -amount, from.gold, reason + " -> " + to.name);
        ledger.record(to.uuid, amount, to.gold, reason + " <- " + from.name);
        return true;
    }

    public boolean bankDeposit(PlayerProfile p, long amount) {
        if (amount <= 0 || p.gold < amount || p.bank > MAX_BALANCE - amount) return false;
        p.gold -= amount;
        p.bank += amount;
        ledger.record(p.uuid, -amount, p.gold, "bank-deposit");
        return true;
    }

    public boolean bankWithdraw(PlayerProfile p, long amount) {
        if (amount <= 0 || p.bank < amount || p.gold > MAX_BALANCE - amount) return false;
        p.bank -= amount;
        p.gold += amount;
        ledger.record(p.uuid, amount, p.gold, "bank-withdraw");
        return true;
    }

    public CompletableFuture<List<Tx>> history(UUID id, int limit) {
        return WB.db.async(c -> {
            List<Tx> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT amount,balance_after,reason,ts FROM transactions WHERE uuid=? ORDER BY id DESC LIMIT ?")) {
                ps.setString(1, id.toString());
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Tx(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getLong(4)));
                }
            }
            return out;
        });
    }

    public String fmt(long amount) { return Text.num(amount) + " " + currency; }
}
