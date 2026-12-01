package local.craftmcp.wildbound.guild;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatCalculator;
import local.craftmcp.wildbound.attribute.StatSheet;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.ItemCodec;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.player.ProfileService;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.TargetMatcher;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Guilds: creation, invitations, ranks and permissions, a shared bank and storage, levels with perks,
 * a rolling list of shared projects fed by member activity, contribution tracking and rankings.
 * Guild membership never restricts a player's professions.
 */
public final class GuildService implements ActivityService.Subscriber, StatCalculator.Source {
    public static final class TypeDef {
        public String id, name, icon;
        public List<String> description = new ArrayList<>();
        public final Map<ActivityType, Double> focus = new EnumMap<>(ActivityType.class);
        public final List<Project> projects = new ArrayList<>();
    }

    public record Project(String name, ActivityType type, String target, int amount, Reward reward, long bankGold) {}

    public enum Result { OK, NAME_TAKEN, INVALID_NAME, ALREADY_IN_GUILD, NO_GOLD, REQUIREMENTS, NOT_IN_GUILD, NO_PERMISSION, NOT_FOUND, FULL, NO_INVITE, LEADER_MUST_TRANSFER, INVALID_TYPE }

    public final class Storage implements InventoryHolder {
        final Guild guild;
        final Inventory inv;

        Storage(Guild g) {
            this.guild = g;
            this.inv = Bukkit.createInventory(this, 27, Text.c("&8길드 창고: " + g.name));
            inv.setContents(ItemCodec.fromBase64List(g.storage, 27));
        }

        @Override
        public Inventory getInventory() { return inv; }

        public Guild guild() { return guild; }
    }

    private final Map<String, Guild> guilds = new LinkedHashMap<>();
    private final Map<String, TypeDef> types = new LinkedHashMap<>();
    private final Map<UUID, String> invites = new HashMap<>();
    private final Map<UUID, Long> inviteExpiry = new HashMap<>();
    private final Map<String, Storage> openStorages = new HashMap<>();
    private final Set<String> dirty = new HashSet<>();
    public long createCost = 1000;
    public int createMinLevel = 5;
    public int createMinFame = 0;
    public int baseMembers = 10, membersPerLevel = 2, maxLevel = 10;
    public double levelBase = 500, levelExponent = 1.5, xpBonusPerLevel = 0.01, contributionToGuildXp = 0.5;

    public void load(ConfigurationSection root) {
        types.clear();
        if (root == null) return;
        createCost = root.getLong("create.cost", 1000);
        createMinLevel = root.getInt("create.min-level", 5);
        createMinFame = root.getInt("create.min-fame", 0);
        baseMembers = root.getInt("members.base", 10);
        membersPerLevel = root.getInt("members.per-level", 2);
        maxLevel = root.getInt("level.max", 10);
        levelBase = root.getDouble("level.base", 500);
        levelExponent = root.getDouble("level.exponent", 1.5);
        xpBonusPerLevel = root.getDouble("perks.xp-bonus-per-level", 0.01);
        contributionToGuildXp = root.getDouble("contribution-to-guild-xp", 0.5);
        ConfigurationSection ts = root.getConfigurationSection("types");
        if (ts == null) return;
        for (String id : ts.getKeys(false)) {
            ConfigurationSection s = ts.getConfigurationSection(id);
            if (s == null) continue;
            TypeDef t = new TypeDef();
            t.id = id.toLowerCase(Locale.ROOT);
            t.name = s.getString("name", Text.pretty(id));
            t.icon = s.getString("icon", "WHITE_BANNER");
            t.description = s.getStringList("description");
            ConfigurationSection f = s.getConfigurationSection("focus");
            if (f != null) for (String k : f.getKeys(false)) {
                ActivityType at = ActivityType.parse(k);
                if (at != null) t.focus.put(at, f.getDouble(k));
            }
            for (Map<?, ?> m : s.getMapList("projects")) {
                ActivityType at = ActivityType.parse(String.valueOf(m.get("type")));
                if (at == null) continue;
                Object amt = m.get("amount"), gx = m.get("guild-xp"), gold = m.get("bank-gold"), xp = m.get("member-xp");
                Reward r = new Reward();
                r.xp = xp instanceof Number n ? n.doubleValue() : 0;
                r.guildXp = gx instanceof Number n ? n.doubleValue() : 0;
                t.projects.add(new Project(String.valueOf(m.get("name")), at, m.get("target") == null ? "*" : String.valueOf(m.get("target")),
                        amt instanceof Number n ? n.intValue() : 100, r, gold instanceof Number n ? n.longValue() : 0));
            }
            types.put(t.id, t);
        }
    }

    public Map<String, TypeDef> types() { return types; }

    public void loadFromDb() {
        guilds.clear();
        List<Guild> rows = WB.db.sync(c -> {
            List<Guild> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT data FROM guilds")) {
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Guild g = ProfileService.GSON.fromJson(rs.getString(1), Guild.class);
                        if (g != null) {
                            g.normalize();
                            out.add(g);
                        }
                    }
                }
            }
            return out;
        });
        for (Guild g : rows) guilds.put(g.id, g);
    }

    public void saveDirty() {
        for (String id : new ArrayList<>(dirty)) save(guilds.get(id), id);
        dirty.clear();
    }

    public void saveAllBlocking() {
        for (Storage s : openStorages.values()) s.guild.storage = ItemCodec.toBase64List(s.inv.getContents());
        for (Guild g : guilds.values()) dirty.add(g.id);
        List<String> ids = new ArrayList<>(dirty);
        dirty.clear();
        for (String id : ids) save(guilds.get(id), id);
        WB.db.sync(c -> null); // wait for queue
    }

    private void save(Guild g, String id) {
        if (g == null) {
            WB.db.async(c -> {
                try (PreparedStatement ps = c.prepareStatement("DELETE FROM guilds WHERE id=?")) {
                    ps.setString(1, id);
                    ps.executeUpdate();
                }
                return null;
            });
            return;
        }
        Storage open = openStorages.get(g.id);
        if (open != null) g.storage = ItemCodec.toBase64List(open.inv.getContents());
        final String json = ProfileService.GSON.toJson(g);
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO guilds(id,data,updated) VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET data=excluded.data, updated=excluded.updated")) {
                ps.setString(1, id);
                ps.setString(2, json);
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void markDirty(Guild g) { dirty.add(g.id); }

    public Guild get(String id) { return id == null ? null : guilds.get(id); }

    public Guild of(PlayerProfile p) { return get(p.guildId); }

    public List<Guild> all() { return new ArrayList<>(guilds.values()); }

    public List<Guild> ranking() {
        List<Guild> l = all();
        l.sort(Comparator.comparingInt((Guild g) -> g.level).thenComparingDouble(g -> g.xp).reversed());
        return l;
    }

    public boolean sameGuild(UUID a, UUID b) {
        PlayerProfile pa = WB.profiles.get(a), pb = WB.profiles.get(b);
        return pa != null && pb != null && pa.guildId != null && pa.guildId.equals(pb.guildId);
    }

    public int maxMembers(Guild g) { return baseMembers + (g.level - 1) * membersPerLevel; }

    public double xpForNext(int level) { return levelBase * Math.pow(level, levelExponent); }

    // ---- membership ----------------------------------------------------------------------------------

    public Result create(Player pl, String name, String typeId) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null) return Result.NOT_FOUND;
        if (p.guildId != null) return Result.ALREADY_IN_GUILD;
        if (name == null || !name.matches("[A-Za-z0-9가-힣_ ]{3,16}")) return Result.INVALID_NAME;
        TypeDef t = types.get(typeId == null ? "" : typeId.toLowerCase(Locale.ROOT));
        if (t == null) return Result.INVALID_TYPE;
        String id = name.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (guilds.containsKey(id)) return Result.NAME_TAKEN;
        for (Guild g : guilds.values()) if (g.name.equalsIgnoreCase(name.trim())) return Result.NAME_TAKEN;
        if (p.level < createMinLevel || p.rep("FAME") < createMinFame) return Result.REQUIREMENTS;
        if (!WB.economy.withdraw(p, createCost, "guild-create")) return Result.NO_GOLD;
        Guild g = new Guild();
        g.id = id;
        g.name = name.trim();
        g.tag = name.trim().substring(0, Math.min(4, name.trim().length())).toUpperCase(Locale.ROOT);
        g.type = t.id;
        g.leader = pl.getUniqueId();
        g.created = System.currentTimeMillis();
        g.members.put(pl.getUniqueId().toString(), new Guild.Member(pl.getName(), Guild.Rank.LEADER));
        guilds.put(id, g);
        p.guildId = id;
        markDirty(g);
        WB.stats.invalidate(p);
        WB.activity.markDirty(p.uuid);
        Bukkit.broadcastMessage(Text.c(Text.PREFIX + "&e" + pl.getName() + "&7님이 길드 &6" + g.name + " &7(" + t.name + ")을(를) 창설했습니다!"));
        Fx.levelUp(pl);
        WB.profiles.save(p);
        return Result.OK;
    }

    public Result invite(Player inviter, Player target) {
        PlayerProfile pi = WB.profiles.get(inviter), pt = WB.profiles.get(target);
        Guild g = pi == null ? null : of(pi);
        if (g == null) return Result.NOT_IN_GUILD;
        if (!g.can(inviter.getUniqueId(), Guild.Rank.OFFICER)) return Result.NO_PERMISSION;
        if (pt == null) return Result.NOT_FOUND;
        if (pt.guildId != null) return Result.ALREADY_IN_GUILD;
        if (g.members.size() >= maxMembers(g)) return Result.FULL;
        invites.put(target.getUniqueId(), g.id);
        inviteExpiry.put(target.getUniqueId(), System.currentTimeMillis() + 300_000);
        Text.send(target, "&e" + inviter.getName() + "님이 길드 &6" + g.name + "&e에 초대했습니다.");
        target.sendMessage(Text.comp("  ").append(Text.comp("&a&l[가입]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/guild accept")))
                .append(Text.comp(" ")).append(Text.comp("&c&l[거절]").clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/guild deny"))));
        Fx.sound(target, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.2f);
        return Result.OK;
    }

    public Result acceptInvite(Player pl) {
        PlayerProfile p = WB.profiles.get(pl);
        String gid = invites.remove(pl.getUniqueId());
        Long exp = inviteExpiry.remove(pl.getUniqueId());
        if (p == null || gid == null || exp == null || exp < System.currentTimeMillis()) return Result.NO_INVITE;
        if (p.guildId != null) return Result.ALREADY_IN_GUILD;
        Guild g = guilds.get(gid);
        if (g == null) return Result.NOT_FOUND;
        if (g.members.size() >= maxMembers(g)) return Result.FULL;
        g.members.put(pl.getUniqueId().toString(), new Guild.Member(pl.getName(), Guild.Rank.RECRUIT));
        p.guildId = g.id;
        markDirty(g);
        WB.stats.invalidate(p);
        WB.activity.markDirty(p.uuid);
        broadcast(g, "&a" + pl.getName() + "님이 길드에 가입했습니다!");
        WB.profiles.save(p);
        return Result.OK;
    }

    public void denyInvite(Player pl) {
        invites.remove(pl.getUniqueId());
        inviteExpiry.remove(pl.getUniqueId());
    }

    public Result leave(Player pl) {
        PlayerProfile p = WB.profiles.get(pl);
        Guild g = p == null ? null : of(p);
        if (g == null) return Result.NOT_IN_GUILD;
        if (pl.getUniqueId().equals(g.leader) && g.members.size() > 1) return Result.LEADER_MUST_TRANSFER;
        g.members.remove(pl.getUniqueId().toString());
        p.guildId = null;
        WB.stats.invalidate(p);
        if (g.members.isEmpty()) disband(g, pl);
        else {
            markDirty(g);
            broadcast(g, "&7" + pl.getName() + "님이 길드를 떠났습니다.");
        }
        WB.profiles.save(p);
        return Result.OK;
    }

    public Result kick(Player by, String targetName) {
        PlayerProfile p = WB.profiles.get(by);
        Guild g = p == null ? null : of(p);
        if (g == null) return Result.NOT_IN_GUILD;
        if (!g.can(by.getUniqueId(), Guild.Rank.OFFICER)) return Result.NO_PERMISSION;
        for (Map.Entry<String, Guild.Member> e : g.members.entrySet()) {
            if (!e.getValue().name.equalsIgnoreCase(targetName)) continue;
            Guild.Member me = g.member(by.getUniqueId());
            if (e.getValue().rank.ordinal() <= me.rank.ordinal()) return Result.NO_PERMISSION;
            UUID tid = UUID.fromString(e.getKey());
            g.members.remove(e.getKey());
            markDirty(g);
            PlayerProfile tp = WB.profiles.get(tid);
            if (tp != null) {
                tp.guildId = null;
                WB.stats.invalidate(tp);
            } else {
                // offline: clear on their next login
                pendingKicks.add(tid);
            }
            Player tpl = Bukkit.getPlayer(tid);
            if (tpl != null) Text.send(tpl, "&c길드 " + g.name + "에서 추방되었습니다.");
            broadcast(g, "&7" + targetName + "님이 추방되었습니다.");
            return Result.OK;
        }
        return Result.NOT_FOUND;
    }

    private final Set<UUID> pendingKicks = new HashSet<>();

    /** Validates guild membership on login (handles kicks and disbands while offline). */
    public void validate(PlayerProfile p) {
        if (p.guildId == null) return;
        Guild g = guilds.get(p.guildId);
        if (g == null || g.member(p.uuid) == null || pendingKicks.remove(p.uuid)) {
            p.guildId = null;
            return;
        }
        Guild.Member m = g.member(p.uuid);
        if (!m.name.equals(p.name)) {
            m.name = p.name;
            markDirty(g);
        }
    }

    public Result setRank(Player by, String targetName, Guild.Rank rank) {
        PlayerProfile p = WB.profiles.get(by);
        Guild g = p == null ? null : of(p);
        if (g == null) return Result.NOT_IN_GUILD;
        if (!by.getUniqueId().equals(g.leader)) return Result.NO_PERMISSION;
        for (Map.Entry<String, Guild.Member> e : g.members.entrySet()) {
            if (!e.getValue().name.equalsIgnoreCase(targetName)) continue;
            if (e.getKey().equals(by.getUniqueId().toString())) return Result.NO_PERMISSION;
            if (rank == Guild.Rank.LEADER) {
                g.member(by.getUniqueId()).rank = Guild.Rank.OFFICER;
                g.leader = UUID.fromString(e.getKey());
            }
            e.getValue().rank = rank;
            markDirty(g);
            broadcast(g, "&e" + e.getValue().name + "님의 등급이 " + rankName(rank) + "&e(으)로 변경되었습니다.");
            return Result.OK;
        }
        return Result.NOT_FOUND;
    }

    public Result disband(Guild g, Player by) {
        if (by != null && !by.getUniqueId().equals(g.leader)) return Result.NO_PERMISSION;
        Storage s = openStorages.remove(g.id);
        if (s != null) {
            for (org.bukkit.entity.HumanEntity v : new ArrayList<>(s.inv.getViewers())) v.closeInventory();
            g.storage = ItemCodec.toBase64List(s.inv.getContents());
        }
        UUID leader = g.leader;
        if (g.bank > 0) WB.mailbox.send(leader, g.bank, null, "길드 해산 - 금고 반환");
        for (ItemStack it : ItemCodec.fromBase64List(g.storage, 27)) if (it != null) WB.mailbox.send(leader, 0, it, "길드 해산 - 창고 반환");
        for (String mid : g.members.keySet()) {
            PlayerProfile mp = WB.profiles.get(UUID.fromString(mid));
            if (mp != null) {
                mp.guildId = null;
                WB.stats.invalidate(mp);
            }
        }
        broadcast(g, "&c길드가 해산되었습니다.");
        guilds.remove(g.id);
        save(null, g.id);
        return Result.OK;
    }

    // ---- bank & storage ------------------------------------------------------------------------------

    public Result deposit(Player pl, long amount) {
        PlayerProfile p = WB.profiles.get(pl);
        Guild g = p == null ? null : of(p);
        if (g == null) return Result.NOT_IN_GUILD;
        if (!WB.economy.withdraw(p, amount, "guild-deposit:" + g.id)) return Result.NO_GOLD;
        g.bank += amount;
        addContribution(g, p, amount / 10.0);
        markDirty(g);
        broadcast(g, "&6" + pl.getName() + "님이 길드 금고에 " + Text.num(amount) + "G를 입금했습니다.");
        WB.profiles.save(p);
        return Result.OK;
    }

    public Result withdraw(Player pl, long amount) {
        PlayerProfile p = WB.profiles.get(pl);
        Guild g = p == null ? null : of(p);
        if (g == null) return Result.NOT_IN_GUILD;
        if (!g.can(pl.getUniqueId(), Guild.Rank.OFFICER)) return Result.NO_PERMISSION;
        if (amount <= 0 || g.bank < amount) return Result.NO_GOLD;
        g.bank -= amount;
        WB.economy.deposit(p, amount, "guild-withdraw:" + g.id);
        markDirty(g);
        broadcast(g, "&6" + pl.getName() + "님이 길드 금고에서 " + Text.num(amount) + "G를 출금했습니다.");
        WB.profiles.save(p);
        return Result.OK;
    }

    /** One shared Inventory instance per guild, so concurrent viewers cannot duplicate items. */
    public Inventory storage(Guild g) {
        return openStorages.computeIfAbsent(g.id, k -> new Storage(g)).inv;
    }

    public boolean canTakeFromStorage(Player pl, Guild g) {
        return g.can(pl.getUniqueId(), Guild.Rank.MEMBER);
    }

    public void storageClosed(Storage s) {
        s.guild.storage = ItemCodec.toBase64List(s.inv.getContents());
        markDirty(s.guild);
        if (s.inv.getViewers().size() <= 1) openStorages.remove(s.guild.id);
    }

    // ---- progression ------------------------------------------------------------------------------------

    public Project currentProject(Guild g) {
        TypeDef t = types.get(g.type);
        if (t == null || t.projects.isEmpty()) return null;
        return t.projects.get(g.projectIndex % t.projects.size());
    }

    @Override
    public void onActivity(Player pl, PlayerProfile p, Activity a) {
        Guild g = of(p);
        if (g == null) return;
        TypeDef t = types.get(g.type);
        double focus = t == null ? 0 : t.focus.getOrDefault(a.type(), 0.0);
        if (focus > 0) addContribution(g, p, focus * a.amount());
        Project pr = currentProject(g);
        if (pr != null && pr.type() == a.type() && TargetMatcher.matches(pr.target(), a)) {
            g.projectProgress += a.amount();
            addContribution(g, p, a.amount());
            markDirty(g);
            if (g.projectProgress >= pr.amount()) completeProject(g, pr);
        }
    }

    private void completeProject(Guild g, Project pr) {
        g.projectProgress = 0;
        g.projectIndex++;
        g.projectsCompleted++;
        g.bank += pr.bankGold();
        g.stats.merge("projects", 1L, Long::sum);
        addGuildXp(g.id, pr.reward().guildXp, null);
        broadcast(g, "&6&l길드 프로젝트 완료! &e" + pr.name() + " &7(금고 +" + Text.num(pr.bankGold()) + "G)");
        for (String mid : g.members.keySet()) {
            Player m = Bukkit.getPlayer(UUID.fromString(mid));
            PlayerProfile mp = m == null ? null : WB.profiles.get(m);
            if (mp == null) continue;
            Fx.levelUp(m);
            if (pr.reward().xp > 0) WB.progression.grantXp(mp, m, pr.reward().xp, "길드 프로젝트");
            WB.reputation.change(mp, m, "GUILD", 10, "guild-project", true);
        }
        markDirty(g);
    }

    public void addContribution(Guild g, PlayerProfile p, double amount) {
        Guild.Member m = g.member(p.uuid);
        if (m == null || amount <= 0) return;
        m.contribution += amount;
        p.addStat("guild_contribution", Math.max(1, Math.round(amount)));
        int guildRep = (int) Math.floor(m.contribution / 50.0);
        if (guildRep > p.rep("GUILD")) p.reputation.put("GUILD", Math.min(1000, guildRep));
        addGuildXp(g.id, amount * contributionToGuildXp, null);
        // recruits are promoted to members after contributing
        if (m.rank == Guild.Rank.RECRUIT && m.contribution >= 100) {
            m.rank = Guild.Rank.MEMBER;
            broadcast(g, "&a" + m.name + "님이 기여도를 인정받아 정식 길드원이 되었습니다!");
        }
        markDirty(g);
    }

    public void addGuildXp(String guildId, double xp, PlayerProfile from) {
        Guild g = guilds.get(guildId);
        if (g == null || xp <= 0) return;
        if (from != null) {
            Guild.Member m = g.member(from.uuid);
            if (m != null) m.contribution += xp;
        }
        if (g.level >= maxLevel) return;
        g.xp += xp;
        while (g.level < maxLevel && g.xp >= xpForNext(g.level)) {
            g.xp -= xpForNext(g.level);
            g.level++;
            broadcast(g, "&6&l길드 레벨 업! &eLv." + g.level + " &7(경험치 보너스 +" + Text.pct(g.level * xpBonusPerLevel) + ", 최대 인원 " + maxMembers(g) + ")");
            for (String mid : g.members.keySet()) {
                PlayerProfile mp = WB.profiles.get(UUID.fromString(mid));
                if (mp != null) WB.stats.invalidate(mp);
            }
        }
        markDirty(g);
    }

    public void recordGuildQuest(String guildId, PlayerProfile p) {
        Guild g = guilds.get(guildId);
        if (g == null) return;
        g.stats.merge("quests", 1L, Long::sum);
        addContribution(g, p, 25);
    }

    public void broadcast(Guild g, String msg) {
        for (String mid : g.members.keySet()) {
            Player m = Bukkit.getPlayer(UUID.fromString(mid));
            if (m != null) Text.raw(m, "&8[&3" + g.tag + "&8] &r" + msg);
        }
    }

    public void chat(Player pl, String msg) {
        PlayerProfile p = WB.profiles.get(pl);
        Guild g = p == null ? null : of(p);
        if (g == null) {
            Text.send(pl, "&c길드에 소속되어 있지 않습니다.");
            return;
        }
        broadcast(g, "&b" + pl.getName() + "&7: &f" + msg);
    }

    public static String rankName(Guild.Rank r) {
        return switch (r) {
            case LEADER -> "&6길드장";
            case OFFICER -> "&e간부";
            case MEMBER -> "&a길드원";
            case RECRUIT -> "&7수습";
        };
    }

    @Override
    public void contribute(PlayerProfile p, StatSheet.Builder b) {
        Guild g = of(p);
        if (g == null) return;
        b.add("xp_bonus", g.level * xpBonusPerLevel, "길드 " + g.name);
    }
}
