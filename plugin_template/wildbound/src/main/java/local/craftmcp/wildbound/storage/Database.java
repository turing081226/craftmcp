package local.craftmcp.wildbound.storage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite storage. Every statement runs on one dedicated thread, which serialises all access (SQLite
 * allows one writer) and guarantees that a save queued before a load is applied first.
 */
public final class Database {
    @FunctionalInterface
    public interface SqlWork<T> {
        T apply(Connection c) throws SQLException;
    }

    /** Ordered schema migrations; index + 1 == schema version. Never edit an applied entry, append. */
    private static final String[][] MIGRATIONS = {
            { // v1: initial schema
                    "CREATE TABLE IF NOT EXISTS profiles (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, data TEXT NOT NULL," +
                            " level INTEGER NOT NULL DEFAULT 1, total_xp REAL NOT NULL DEFAULT 0, gold INTEGER NOT NULL DEFAULT 0," +
                            " revision INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL)",
                    "CREATE TABLE IF NOT EXISTS transactions (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL," +
                            " amount INTEGER NOT NULL, balance_after INTEGER NOT NULL, reason TEXT NOT NULL, ts INTEGER NOT NULL)",
                    "CREATE INDEX IF NOT EXISTS idx_tx_uuid ON transactions(uuid, ts)",
                    "CREATE TABLE IF NOT EXISTS market_listings (id INTEGER PRIMARY KEY AUTOINCREMENT, seller TEXT NOT NULL," +
                            " seller_name TEXT NOT NULL, item BLOB NOT NULL, item_name TEXT NOT NULL, material TEXT NOT NULL," +
                            " amount INTEGER NOT NULL, price INTEGER NOT NULL, created INTEGER NOT NULL, expires INTEGER NOT NULL," +
                            " status TEXT NOT NULL, buyer TEXT, closed INTEGER)",
                    "CREATE TABLE IF NOT EXISTS auctions (id INTEGER PRIMARY KEY AUTOINCREMENT, seller TEXT NOT NULL," +
                            " seller_name TEXT NOT NULL, item BLOB NOT NULL, item_name TEXT NOT NULL, material TEXT NOT NULL," +
                            " amount INTEGER NOT NULL, start_bid INTEGER NOT NULL, buyout INTEGER NOT NULL, current_bid INTEGER NOT NULL," +
                            " bidder TEXT, bidder_name TEXT, created INTEGER NOT NULL, expires INTEGER NOT NULL, status TEXT NOT NULL," +
                            " closed INTEGER)",
                    "CREATE TABLE IF NOT EXISTS mailbox (id INTEGER PRIMARY KEY AUTOINCREMENT, owner TEXT NOT NULL," +
                            " gold INTEGER NOT NULL DEFAULT 0, item BLOB, reason TEXT NOT NULL, created INTEGER NOT NULL)",
                    "CREATE INDEX IF NOT EXISTS idx_mail_owner ON mailbox(owner)",
                    "CREATE TABLE IF NOT EXISTS guilds (id TEXT PRIMARY KEY, data TEXT NOT NULL, updated INTEGER NOT NULL)",
                    "CREATE TABLE IF NOT EXISTS kv_store (ns TEXT NOT NULL, k TEXT NOT NULL, v TEXT NOT NULL, PRIMARY KEY(ns, k))",
                    "CREATE TABLE IF NOT EXISTS event_log (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, world TEXT," +
                            " x INTEGER, y INTEGER, z INTEGER, started INTEGER NOT NULL, ended INTEGER, outcome TEXT, participants TEXT)",
                    "CREATE TABLE IF NOT EXISTS world_discoveries (dkey TEXT PRIMARY KEY, uuid TEXT NOT NULL, name TEXT NOT NULL, ts INTEGER NOT NULL)"
            },
            { // v2: leaderboard summary columns, trade and admin audit trail
                    "ALTER TABLE profiles ADD COLUMN quests INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE profiles ADD COLUMN achievements INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE profiles ADD COLUMN discoveries INTEGER NOT NULL DEFAULT 0",
                    "ALTER TABLE profiles ADD COLUMN playtime INTEGER NOT NULL DEFAULT 0",
                    "CREATE TABLE IF NOT EXISTS trade_log (id INTEGER PRIMARY KEY AUTOINCREMENT, a TEXT NOT NULL, b TEXT NOT NULL," +
                            " a_items TEXT, b_items TEXT, a_gold INTEGER NOT NULL, b_gold INTEGER NOT NULL, ts INTEGER NOT NULL)",
                    "CREATE TABLE IF NOT EXISTS audit_log (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, actor TEXT NOT NULL," +
                            " action TEXT NOT NULL, detail TEXT)"
            }
    };

    public static int latestVersion() { return MIGRATIONS.length; }

    private final File file;
    private final Logger log;
    private final ExecutorService exec;
    private Connection conn;

    public Database(File file, Logger log) {
        this.file = file;
        this.log = log;
        this.exec = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Wildbound-DB");
            t.setDaemon(true);
            return t;
        });
    }

    public void open() throws Exception {
        sync(c -> null); // warm thread
        exec.submit(() -> {
            Class.forName("org.sqlite.JDBC");
            File parent = file.getAbsoluteFile().getParentFile();
            if (parent != null) parent.mkdirs();
            conn = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("PRAGMA busy_timeout=5000");
            }
            migrate(conn);
            return null;
        }).get(30, TimeUnit.SECONDS);
    }

    private void migrate(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS schema_version (version INTEGER NOT NULL)");
        }
        int current = 0;
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
            if (rs.next()) current = rs.getInt(1);
        }
        for (int v = current + 1; v <= MIGRATIONS.length; v++) {
            final int version = v;
            transaction(c, conn2 -> {
                try (Statement st = conn2.createStatement()) {
                    for (String sql : MIGRATIONS[version - 1]) st.execute(sql);
                }
                try (PreparedStatement ps = conn2.prepareStatement("INSERT INTO schema_version(version) VALUES (?)")) {
                    ps.setInt(1, version);
                    ps.executeUpdate();
                }
                return null;
            });
            if (log != null) log.info("[DB] schema migrated to v" + version);
        }
    }

    public int schemaVersion() {
        return sync(c -> {
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT MAX(version) FROM schema_version")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    /** Runs work on the DB thread; failures are logged and complete the future exceptionally. */
    public <T> CompletableFuture<T> async(SqlWork<T> work) {
        CompletableFuture<T> f = new CompletableFuture<>();
        exec.execute(() -> {
            try {
                f.complete(work.apply(conn));
            } catch (Throwable t) {
                if (log != null) log.log(Level.SEVERE, "[DB] async operation failed", t);
                f.completeExceptionally(t);
            }
        });
        return f;
    }

    /** Runs work on the DB thread and waits; used during startup, shutdown and pre-login. */
    public <T> T sync(SqlWork<T> work) {
        try {
            return exec.submit(() -> work.apply(conn)).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("DB operation failed: " + e.getMessage(), e);
        }
    }

    public static <T> T transaction(Connection c, SqlWork<T> work) throws SQLException {
        boolean auto = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            T r = work.apply(c);
            c.commit();
            return r;
        } catch (SQLException | RuntimeException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(auto);
        }
    }

    public void close() {
        try {
            exec.submit(() -> {
                if (conn != null) conn.close();
                return null;
            }).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            if (log != null) log.log(Level.WARNING, "[DB] close failed", e);
        }
        exec.shutdown();
        try {
            exec.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /** Copies the DB file before it is opened; keeps the newest {@code keep} backups. */
    public static File backupFile(File db, File dir, int keep, Logger log) {
        if (!db.exists()) return null;
        dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
        File out = new File(dir, "wildbound-" + stamp + ".db");
        try {
            Files.copy(db.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING);
            File wal = new File(db.getPath() + "-wal");
            if (wal.exists()) Files.copy(wal.toPath(), new File(out.getPath() + "-wal").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            if (log != null) log.warning("[DB] backup failed: " + e.getMessage());
            return null;
        }
        File[] all = dir.listFiles((d, n) -> n.startsWith("wildbound-") && n.endsWith(".db"));
        if (all != null && all.length > keep) {
            Arrays.sort(all, Comparator.comparing(File::getName));
            for (int i = 0; i < all.length - keep; i++) {
                all[i].delete();
                new File(all[i].getPath() + "-wal").delete();
            }
        }
        return out;
    }

    /** Online consistent backup using SQLite's VACUUM INTO. */
    public CompletableFuture<File> onlineBackup(File dir) {
        dir.mkdirs();
        File out = new File(dir, "wildbound-live-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".db");
        return async(c -> {
            try (Statement st = c.createStatement()) {
                st.execute("VACUUM INTO '" + out.getAbsolutePath().replace("'", "''") + "'");
            }
            return out;
        });
    }

    // ---- small kv helpers ------------------------------------------------------------------

    public static void kvPut(Connection c, String ns, String k, String v) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO kv_store(ns,k,v) VALUES (?,?,?) ON CONFLICT(ns,k) DO UPDATE SET v=excluded.v")) {
            ps.setString(1, ns);
            ps.setString(2, k);
            ps.setString(3, v);
            ps.executeUpdate();
        }
    }

    public static String kvGet(Connection c, String ns, String k) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT v FROM kv_store WHERE ns=? AND k=?")) {
            ps.setString(1, ns);
            ps.setString(2, k);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public void audit(String actor, String action, String detail) {
        long now = System.currentTimeMillis();
        async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO audit_log(ts,actor,action,detail) VALUES (?,?,?,?)")) {
                ps.setLong(1, now);
                ps.setString(2, actor);
                ps.setString(3, action);
                ps.setString(4, detail);
                ps.executeUpdate();
            }
            return null;
        });
    }
}
