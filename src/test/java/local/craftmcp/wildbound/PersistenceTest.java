package local.craftmcp.wildbound;

import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.player.ProfileService;
import local.craftmcp.wildbound.storage.Database;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PersistenceTest {
    @TempDir
    File dir;
    Database db;

    @BeforeEach
    void open() throws Exception {
        db = new Database(new File(dir, "test.db"), null);
        db.open();
    }

    @AfterEach
    void close() {
        db.close();
    }

    @Test
    void schemaMigratesToLatest() {
        assertEquals(Database.latestVersion(), db.schemaVersion());
        int tables = db.sync(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN " +
                    "('profiles','transactions','market_listings','auctions','mailbox','guilds','kv_store','event_log','world_discoveries','trade_log','audit_log')");
                 ResultSet rs = ps.executeQuery()) {
                return rs.getInt(1);
            }
        });
        assertEquals(11, tables);
    }

    @Test
    void reopenIsIdempotent() throws Exception {
        db.close();
        db = new Database(new File(dir, "test.db"), null);
        db.open();
        assertEquals(Database.latestVersion(), db.schemaVersion());
    }

    @Test
    void profileRoundTripPreservesEverything() {
        PlayerProfile p = new PlayerProfile(UUID.randomUUID(), "Roundtrip").normalize();
        p.level = 12;
        p.totalXp = 12345.5;
        p.attributes.put("PER", 7);
        p.prof("MINING").level = 9;
        p.professions.add("prospector");
        p.professionXp.put("prospector", 444.0);
        p.traits.add("keen_eye");
        p.activeTraits.add("keen_eye");
        p.skills.put("ore_sense", 2);
        p.spells.add("arcane_bolt");
        p.masteryXp.put("ARCANE", 77.0);
        p.activeQuests.put("daily_miner", new PlayerProfile.QuestProgress("daily_miner", 1, 2));
        p.activeQuests.get("daily_miner").progress.put("0", 5);
        p.achievements.put("first_steps", 99L);
        p.discoveries.put("biome:plains", 98L);
        p.reputation.put("TRUST", 15);
        p.gold = 777;
        p.bank = 333;
        p.guildId = "miners";
        p.settings.put("hud", false);
        p.revision = 1;
        String json = ProfileService.GSON.toJson(p);
        assertEquals(1, (int) db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(p), json)));
        PlayerProfile r = db.sync(c -> ProfileService.read(c, p.uuid));
        assertNotNull(r);
        assertEquals(ProfileService.GSON.toJson(p), ProfileService.GSON.toJson(r), "lossless JSON round trip");
        assertEquals(5, r.activeQuests.get("daily_miner").progress.get("0"));
        assertFalse(r.setting("hud", true));
    }

    @Test
    void revisionGuardRejectsStaleSnapshots() {
        PlayerProfile p = new PlayerProfile(UUID.randomUUID(), "Rev").normalize();
        p.gold = 500;
        p.revision = 5;
        db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(p), ProfileService.GSON.toJson(p)));
        PlayerProfile stale = ProfileService.GSON.fromJson(ProfileService.GSON.toJson(p), PlayerProfile.class);
        stale.gold = 1;
        stale.revision = 4;
        int rows = db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(stale), ProfileService.GSON.toJson(stale)));
        assertEquals(0, rows);
        assertEquals(500, db.sync(c -> ProfileService.read(c, p.uuid)).gold);
        p.gold = 600;
        p.revision = 6;
        assertEquals(1, (int) db.sync(c -> ProfileService.write(c, ProfileService.Summary.of(p), ProfileService.GSON.toJson(p))));
        assertEquals(600, db.sync(c -> ProfileService.read(c, p.uuid)).gold);
    }

    @Test
    void missingFieldsAreNormalised() {
        UUID id = UUID.randomUUID();
        db.sync(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO profiles(uuid,name,data,updated) VALUES (?,?,?,0)")) {
                ps.setString(1, id.toString());
                ps.setString(2, "Old");
                ps.setString(3, "{\"name\":\"Old\",\"level\":3,\"attributes\":null}");
                ps.executeUpdate();
            }
            return null;
        });
        PlayerProfile p = db.sync(c -> ProfileService.read(c, id));
        assertEquals(3, p.level);
        assertNotNull(p.attributes);
        assertNotNull(p.activeQuests);
        assertEquals(id, p.uuid);
    }

    @Test
    void corruptJsonFailsLoudlyInsteadOfResetting() {
        UUID id = UUID.randomUUID();
        db.sync(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO profiles(uuid,name,data,updated) VALUES (?,?,?,0)")) {
                ps.setString(1, id.toString());
                ps.setString(2, "Bad");
                ps.setString(3, "{not json");
                ps.executeUpdate();
            }
            return null;
        });
        assertThrows(IllegalStateException.class, () -> db.sync(c -> ProfileService.loadOrCreate(c, id, "Bad")));
    }

    @Test
    void transactionRollsBack() {
        assertThrows(IllegalStateException.class, () -> db.sync(c -> Database.transaction(c, cc -> {
            Database.kvPut(cc, "t", "k", "v");
            throw new java.sql.SQLException("boom");
        })));
        assertNull(db.sync(c -> Database.kvGet(c, "t", "k")));
        db.sync(c -> {
            Database.kvPut(c, "t", "k", "v1");
            Database.kvPut(c, "t", "k", "v2");
            return null;
        });
        assertEquals("v2", db.sync(c -> Database.kvGet(c, "t", "k")));
    }

    @Test
    void backupCopiesAndRotates() throws Exception {
        db.sync(c -> {
            Database.kvPut(c, "t", "k", "v");
            return null;
        });
        File backups = new File(dir, "backups");
        for (int i = 0; i < 3; i++) {
            assertNotNull(Database.backupFile(new File(dir, "test.db"), backups, 2, null));
            Thread.sleep(1100);
        }
        File[] files = backups.listFiles((d, n) -> n.endsWith(".db"));
        assertNotNull(files);
        assertEquals(2, files.length, "keeps only the newest backups");
    }
}
