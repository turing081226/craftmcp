package local.craftmcp.wildbound.player;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.storage.Database;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Owns the in-memory profiles of online players. Profiles are loaded on the async pre-login thread
 * (through the DB thread, so a pending save from a previous session is always applied first),
 * snapshotted to JSON on the main thread, and written asynchronously with a revision guard.
 */
public final class ProfileService implements Listener {
    public interface ProfileHook {
        default void onLoad(Player player, PlayerProfile profile) {}

        default void onUnload(Player player, PlayerProfile profile) {}
    }

    public static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private final Map<UUID, PlayerProfile> online = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerProfile> pending = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sessionStart = new ConcurrentHashMap<>();
    private final List<ProfileHook> hooks = new ArrayList<>();
    private final Database db;

    public ProfileService(Database db) {
        this.db = db;
    }

    public void addHook(ProfileHook h) { hooks.add(h); }

    public PlayerProfile get(Player p) { return online.get(p.getUniqueId()); }

    public PlayerProfile get(UUID id) { return online.get(id); }

    public boolean isOnline(UUID id) { return online.containsKey(id); }

    public Collection<PlayerProfile> all() { return online.values(); }

    // ---- lifecycle -----------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        UUID id = e.getUniqueId();
        try {
            PlayerProfile prof = db.async(c -> loadOrCreate(c, id, e.getName())).get(15, TimeUnit.SECONDS);
            pending.put(id, prof);
        } catch (Exception ex) {
            WB.plugin.getLogger().log(Level.SEVERE, "Profile load failed for " + e.getName(), ex);
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    "Wildbound: 플레이어 데이터를 불러오지 못했습니다. 잠시 후 다시 접속해 주세요.");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        attach(e.getPlayer());
    }

    /** Attaches a profile to an online player (also used after /reload for players already online). */
    public PlayerProfile attach(Player player) {
        UUID id = player.getUniqueId();
        PlayerProfile prof = pending.remove(id);
        if (prof == null) prof = db.sync(c -> loadOrCreate(c, id, player.getName()));
        prof.name = player.getName();
        prof.lastSeen = System.currentTimeMillis();
        online.put(id, prof);
        sessionStart.put(id, System.currentTimeMillis());
        for (ProfileHook h : hooks) {
            try {
                h.onLoad(player, prof);
            } catch (RuntimeException ex) {
                WB.plugin.getLogger().log(Level.WARNING, "profile hook failed", ex);
            }
        }
        return prof;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        detach(e.getPlayer());
    }

    public void detach(Player player) {
        PlayerProfile prof = online.get(player.getUniqueId());
        if (prof == null) return;
        for (ProfileHook h : hooks) {
            try {
                h.onUnload(player, prof);
            } catch (RuntimeException ex) {
                WB.plugin.getLogger().log(Level.WARNING, "profile unload hook failed", ex);
            }
        }
        save(prof);
        online.remove(player.getUniqueId());
        sessionStart.remove(player.getUniqueId());
    }

    private void accumulatePlaytime(PlayerProfile prof) {
        Long start = sessionStart.get(prof.uuid);
        long now = System.currentTimeMillis();
        if (start != null) {
            prof.playtimeSeconds += Math.max(0, (now - start) / 1000);
            sessionStart.put(prof.uuid, now);
        }
        prof.lastSeen = now;
    }

    // ---- persistence ---------------------------------------------------------------------------

    /** Snapshot on the calling (main) thread, write asynchronously. */
    public CompletableFuture<Void> save(PlayerProfile prof) {
        accumulatePlaytime(prof);
        prof.revision++;
        final String json = GSON.toJson(prof);
        final Summary sum = Summary.of(prof);
        return db.async(c -> {
            write(c, sum, json);
            return null;
        });
    }

    /** Denormalised columns used by leaderboards. */
    public record Summary(UUID id, String name, int level, double totalXp, long gold, long revision,
                          long quests, int achievements, int discoveries, long playtime) {
        public static Summary of(PlayerProfile p) {
            return new Summary(p.uuid, p.name, p.level, p.totalXp, p.gold + p.bank, p.revision,
                    p.stat("quests_completed"), p.achievements.size(), p.discoveries.size(), p.playtimeSeconds);
        }
    }

    public void saveAll() {
        for (PlayerProfile p : online.values()) save(p);
    }

    /** Called from onDisable: snapshot every profile and block until written. */
    public void saveAllBlocking() {
        List<CompletableFuture<Void>> fs = new ArrayList<>();
        for (PlayerProfile p : online.values()) fs.add(save(p));
        try {
            CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            WB.plugin.getLogger().log(Level.SEVERE, "Failed to save all profiles on shutdown", e);
        }
    }

    public void saveAsync(UUID id) {
        PlayerProfile p = online.get(id);
        if (p != null) save(p);
    }

    /** Upsert guarded by revision: an older snapshot can never overwrite a newer one. Returns rows written. */
    public static int write(Connection c, Summary s, String json) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO profiles(uuid,name,data,level,total_xp,gold,revision,updated,quests,achievements,discoveries,playtime) " +
                        "VALUES (?,?,?,?,?,?,?,?,?,?,?,?) " +
                        "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, data=excluded.data, level=excluded.level, " +
                        "total_xp=excluded.total_xp, gold=excluded.gold, revision=excluded.revision, updated=excluded.updated, " +
                        "quests=excluded.quests, achievements=excluded.achievements, discoveries=excluded.discoveries, " +
                        "playtime=excluded.playtime WHERE excluded.revision > profiles.revision")) {
            ps.setString(1, s.id().toString());
            ps.setString(2, s.name());
            ps.setString(3, json);
            ps.setInt(4, s.level());
            ps.setDouble(5, s.totalXp());
            ps.setLong(6, s.gold());
            ps.setLong(7, s.revision());
            ps.setLong(8, System.currentTimeMillis());
            ps.setLong(9, s.quests());
            ps.setInt(10, s.achievements());
            ps.setInt(11, s.discoveries());
            ps.setLong(12, s.playtime());
            return ps.executeUpdate();
        }
    }

    public static PlayerProfile read(Connection c, UUID id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT data FROM profiles WHERE uuid=?")) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                try {
                    PlayerProfile p = GSON.fromJson(rs.getString(1), PlayerProfile.class);
                    if (p == null) throw new SQLException("empty profile json");
                    p.uuid = id;
                    return migrate(p.normalize());
                } catch (JsonSyntaxException ex) {
                    throw new SQLException("corrupt profile json for " + id, ex);
                }
            }
        }
    }

    public static PlayerProfile loadOrCreate(Connection c, UUID id, String name) throws SQLException {
        PlayerProfile p = read(c, id);
        return p != null ? p : new PlayerProfile(id, name).normalize();
    }

    /** Upgrades older profile JSON to the current data version. */
    static PlayerProfile migrate(PlayerProfile p) {
        if (p.dataVersion < 1) p.dataVersion = 1;
        // future: if (p.dataVersion < 2) { ...; p.dataVersion = 2; }
        return p;
    }

    public CompletableFuture<PlayerProfile> loadOffline(UUID id) {
        PlayerProfile on = online.get(id);
        if (on != null) return CompletableFuture.completedFuture(on);
        return db.async(c -> read(c, id));
    }

    public CompletableFuture<UUID> findByName(String name) {
        Player p = Bukkit.getPlayerExact(name);
        if (p != null) return CompletableFuture.completedFuture(p.getUniqueId());
        return db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT uuid FROM profiles WHERE lower(name)=lower(?) LIMIT 1")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? UUID.fromString(rs.getString(1)) : null;
                }
            }
        });
    }
}
