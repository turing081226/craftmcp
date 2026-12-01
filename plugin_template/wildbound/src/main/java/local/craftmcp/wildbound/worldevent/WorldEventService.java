package local.craftmcp.wildbound.worldevent;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Keys;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.ActivityType;
import local.craftmcp.wildbound.progression.RewardService;
import local.craftmcp.wildbound.progression.TargetMatcher;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * World events: server-wide (global) and location-based (local) happenings with a boss bar, live
 * progress, participant tracking, rewards, a durable event log and full entity cleanup.
 */
public final class WorldEventService implements ActivityService.Subscriber, Listener {
    public static final class Def {
        public String id, name, scope, icon;
        public boolean enabled = true;
        public double weight = 1;
        public int durationSeconds = 600;
        public int minPlayers = 1;
        public List<String> description = new ArrayList<>();
        public Reward participant = new Reward(), winner = new Reward();
        public final Map<String, Double> params = new LinkedHashMap<>();
        public final List<String> loot = new ArrayList<>();

        double p(String k, double def) { return params.getOrDefault(k, def); }
    }

    /** One running event instance. */
    public abstract class Active {
        public final Def def;
        public final int instance;
        public Location center;
        public final long start;
        public long end;
        public final Set<UUID> participants = new HashSet<>();
        public final Map<UUID, Double> contribution = new HashMap<>();
        public final List<Entity> entities = new ArrayList<>();
        public BossBar bar;
        boolean finished;
        int tickCount;

        Active(Def def) {
            this.def = def;
            this.instance = ++instanceCounter;
            this.start = System.currentTimeMillis();
            this.end = start + def.durationSeconds * 1000L;
        }

        abstract void begin();

        void tick() {}

        void onActivity(Player pl, PlayerProfile p, Activity a) {}

        boolean onInteract(Player pl, Entity e) { return false; }

        void onMobDeath(LivingEntity mob, Player killer) {}

        public String progressText() { return ""; }

        double progress() { return 1 - (System.currentTimeMillis() - start) / (double) (end - start); }

        /** Shows the boss bar unless the player disabled event alerts in /settings. */
        void showBar(Player pl) {
            PlayerProfile p = WB.profiles.get(pl);
            if (bar != null && (p == null || p.setting("event_alerts", true))) bar.addPlayer(pl);
        }

        void join(Player pl, double amount) {
            PlayerProfile p = WB.profiles.get(pl);
            if (p == null) return;
            if (participants.add(pl.getUniqueId())) {
                WB.activity.record(pl, Activity.of(ActivityType.EVENT, def.id));
                WB.discoveries.discover(p, pl, "event:" + def.id, def.name, "EVENT");
                showBar(pl);
            }
            contribution.merge(pl.getUniqueId(), amount, Double::sum);
        }

        <T extends Entity> T track(T e, String tag) {
            e.setPersistent(false);
            e.getPersistentDataContainer().set(Keys.EVENT_ENTITY, PersistentDataType.STRING, tag);
            entities.add(e);
            entityIndex.put(e.getUniqueId(), this);
            return e;
        }

        Interaction clickable(Location l, float w, float h) {
            Interaction in = l.getWorld().spawn(l, Interaction.class);
            in.setInteractionWidth(w);
            in.setInteractionHeight(h);
            in.setResponsive(true);
            return track(in, "static");
        }

        TextDisplay label(Location l, String text) {
            TextDisplay td = l.getWorld().spawn(l, TextDisplay.class);
            td.setText(Text.c(text));
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setBackgroundColor(Color.fromARGB(100, 0, 0, 0));
            return track(td, "static");
        }

        BlockDisplay block(Location l, Material m, float scale) {
            BlockDisplay bd = l.getWorld().spawn(l, BlockDisplay.class);
            bd.setBlock(m.createBlockData());
            float off = -scale / 2f;
            bd.setTransformation(new Transformation(new Vector3f(off, 0, off), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            bd.setBrightness(new Display.Brightness(15, 15));
            return track(bd, "static");
        }

        void announce(String msg) {
            Bukkit.broadcastMessage(Text.c("&8[&6월드 이벤트&8] &r" + msg));
            for (Player pl : Bukkit.getOnlinePlayers()) Fx.sound(pl, Sound.EVENT_RAID_HORN, 0.4f, 1.4f);
        }

        void finish(boolean success, String outcome) {
            if (finished) return;
            finished = true;
            if (bar != null) bar.removeAll();
            for (Entity e : entities) {
                entityIndex.remove(e.getUniqueId());
                if (e.isValid()) e.remove();
            }
            entities.clear();
            if (success) {
                double total = 0;
                for (double v : contribution.values()) total += v;
                for (UUID id : participants) {
                    Player pl = Bukkit.getPlayer(id);
                    PlayerProfile p = WB.profiles.get(id);
                    if (p == null) continue;
                    double share = total <= 0 ? 1 : contribution.getOrDefault(id, 0.0) / total;
                    double scale = Math.max(0.4, Math.min(1.5, share * participants.size()));
                    WB.rewards.grant(p, pl, def.participant.scaled(scale), "event:" + def.id);
                }
            }
            announce((success ? "&a" : "&7") + def.name + " &7종료 - " + outcome);
            active.remove(this);
            log(this, outcome);
        }
    }

    private final Map<String, Def> defs = new LinkedHashMap<>();
    private final List<Active> active = new ArrayList<>();
    private final Map<UUID, Active> entityIndex = new HashMap<>();
    private final Map<ActivityType, Double> multipliers = new EnumMap<>(ActivityType.class);
    private int instanceCounter = 0;
    public boolean autoEnabled = true;
    public int intervalMinutes = 15;
    public double chance = 0.6;
    public int maxConcurrent = 2;
    private long nextRoll = 0;

    public void load(ConfigurationSection root) {
        defs.clear();
        if (root == null) return;
        autoEnabled = root.getBoolean("auto.enabled", true);
        intervalMinutes = root.getInt("auto.interval-minutes", 15);
        chance = root.getDouble("auto.chance", 0.6);
        maxConcurrent = root.getInt("max-concurrent", 2);
        ConfigurationSection es = root.getConfigurationSection("events");
        if (es == null) return;
        for (String id : es.getKeys(false)) {
            ConfigurationSection s = es.getConfigurationSection(id);
            if (s == null) continue;
            Def d = new Def();
            d.id = id.toLowerCase(Locale.ROOT);
            d.name = s.getString("name", Text.pretty(id));
            d.scope = s.getString("scope", "LOCAL").toUpperCase(Locale.ROOT);
            d.icon = s.getString("icon", "BEACON");
            d.enabled = s.getBoolean("enabled", true);
            d.weight = s.getDouble("weight", 1);
            d.durationSeconds = s.getInt("duration-seconds", 600);
            d.minPlayers = s.getInt("min-players", 1);
            d.description = s.getStringList("description");
            d.participant = Reward.parse(s.getConfigurationSection("rewards.participant"));
            d.winner = Reward.parse(s.getConfigurationSection("rewards.winner"));
            d.loot.addAll(s.getStringList("loot"));
            ConfigurationSection ps = s.getConfigurationSection("params");
            if (ps != null) for (String k : ps.getKeys(false)) d.params.put(k, ps.getDouble(k));
            defs.put(d.id, d);
        }
        nextRoll = System.currentTimeMillis() + intervalMinutes * 60_000L;
    }

    public Map<String, Def> defs() { return defs; }

    public List<Active> active() { return active; }

    public boolean isEclipse() {
        for (Active a : active) if (a.def.id.equals("eclipse")) return true;
        return false;
    }

    public double multiplier(ActivityType t) { return multipliers.getOrDefault(t, 1.0); }

    public Location nearestEventLocation(Location from) {
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (Active a : active) {
            if (a.center == null || a.center.getWorld() != from.getWorld()) continue;
            double d = a.center.distanceSquared(from);
            if (d < bd) {
                bd = d;
                best = a.center;
            }
        }
        return best;
    }

    // ---- scheduling ---------------------------------------------------------------------------------------

    /** Every second. */
    public void tick() {
        long now = System.currentTimeMillis();
        for (Active a : new ArrayList<>(active)) {
            try {
                a.tickCount++;
                a.tick();
                if (a.bar != null) {
                    a.bar.setProgress(Math.max(0, Math.min(1, a.progress())));
                    a.bar.setTitle(Text.c("&e" + a.def.name + " &7| " + a.progressText() + " &7| 남은 시간 " + Text.duration((a.end - now) / 1000)));
                }
                if (now >= a.end) a.finish(false, "시간 종료");
            } catch (RuntimeException ex) {
                WB.plugin.getLogger().warning("World event " + a.def.id + " failed: " + ex);
                a.finish(false, "오류로 중단");
            }
        }
        if (autoEnabled && now >= nextRoll) {
            nextRoll = now + intervalMinutes * 60_000L;
            if (ThreadLocalRandom.current().nextDouble() < chance) startRandom();
        }
    }

    public Active startRandom() {
        int online = Bukkit.getOnlinePlayers().size();
        if (online == 0 || active.size() >= maxConcurrent) return null;
        List<Def> pool = new ArrayList<>();
        double total = 0;
        for (Def d : defs.values()) {
            if (!d.enabled || d.minPlayers > online || running(d.id)) continue;
            pool.add(d);
            total += d.weight;
        }
        double r = ThreadLocalRandom.current().nextDouble() * total;
        for (Def d : pool) {
            r -= d.weight;
            if (r <= 0) return start(d.id, null);
        }
        return null;
    }

    public boolean running(String id) {
        for (Active a : active) if (a.def.id.equals(id)) return true;
        return false;
    }

    public Active start(String id, Player near) {
        Def d = defs.get(id == null ? "" : id.toLowerCase(Locale.ROOT));
        if (d == null || running(d.id)) return null;
        List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.removeIf(p -> p.getWorld().getEnvironment() != World.Environment.NORMAL);
        if (near == null && !online.isEmpty()) near = online.get(ThreadLocalRandom.current().nextInt(online.size()));
        if (near == null) return null;
        Active a = create(d, near);
        if (a == null) return null;
        a.bar = Bukkit.createBossBar(Text.c("&e" + d.name), barColor(d.id), BarStyle.SEGMENTED_10);
        if (d.scope.equals("GLOBAL")) for (Player p : Bukkit.getOnlinePlayers()) a.showBar(p);
        active.add(a);
        a.begin();
        return a;
    }

    public boolean stop(String id) {
        for (Active a : new ArrayList<>(active)) {
            if (id == null || a.def.id.equalsIgnoreCase(id)) {
                a.finish(false, "관리자에 의해 중단");
                if (id != null) return true;
            }
        }
        return id == null;
    }

    public void stopAll() {
        for (Active a : new ArrayList<>(active)) a.finish(false, "서버 종료");
    }

    /** Removes event entities left in loaded chunks (e.g. after a crash). */
    public int cleanupStrays() {
        int n = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(Keys.EVENT_ENTITY, PersistentDataType.STRING) && !entityIndex.containsKey(e.getUniqueId())
                        && !(e instanceof Player)) {
                    e.remove();
                    n++;
                }
            }
        }
        return n;
    }

    private static BarColor barColor(String id) {
        return switch (id) {
            case "eclipse" -> BarColor.PURPLE;
            case "monster_hunt", "bounty_target" -> BarColor.RED;
            case "double_harvest" -> BarColor.GREEN;
            case "treasure_hunt", "supply_drop" -> BarColor.YELLOW;
            default -> BarColor.BLUE;
        };
    }

    private Active create(Def d, Player near) {
        return switch (d.id) {
            case "meteor_fall" -> new Meteor(d, near);
            case "treasure_hunt" -> new TreasureHunt(d, near);
            case "caravan" -> new Caravan(d, near);
            case "monster_hunt" -> new MonsterHunt(d);
            case "supply_drop" -> new SupplyDrop(d, near);
            case "double_harvest" -> new DoubleHarvest(d);
            case "ancient_ruins" -> new AncientRuins(d, near);
            case "bounty_target" -> new BountyTarget(d, near);
            case "eclipse" -> new Eclipse(d);
            case "lost_expedition" -> new LostExpedition(d, near);
            default -> null;
        };
    }

    /**
     * Random dry surface location at a distance ring around a player. The first attempts only accept
     * already-loaded chunks so starting an event never forces synchronous chunk generation.
     */
    static Location surfaceNear(Location base, double min, double max) {
        World w = base.getWorld();
        for (int attempt = 0; attempt < 24; attempt++) {
            double ang = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            double dist = min + ThreadLocalRandom.current().nextDouble() * (max - min);
            if (attempt >= 16) dist = Math.min(dist, 64); // shrink toward the player if nothing loaded was found
            int x = (int) (base.getX() + Math.cos(ang) * dist), z = (int) (base.getZ() + Math.sin(ang) * dist);
            if (!w.getWorldBorder().isInside(new Location(w, x, 64, z))) continue;
            if (attempt < 20 && !w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block top = w.getHighestBlockAt(x, z);
            if (top.isLiquid() || top.getType() == Material.ICE && attempt < 8) continue;
            return top.getLocation().add(0.5, 1, 0.5);
        }
        Block top = w.getHighestBlockAt(base.getBlockX() + 10, base.getBlockZ() + 10);
        return top.getLocation().add(0.5, 1, 0.5);
    }

    static String direction(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector());
        double ang = Math.toDegrees(Math.atan2(-v.getX(), v.getZ()));
        ang = (ang + 360) % 360;
        String[] dirs = {"남", "남서", "서", "북서", "북", "북동", "동", "남동"};
        return dirs[(int) Math.round(ang / 45) % 8];
    }

    // ---- listeners ---------------------------------------------------------------------------------------

    @Override
    public void onActivity(Player pl, PlayerProfile p, Activity a) {
        if (pl == null) return;
        for (Active ev : new ArrayList<>(active)) ev.onActivity(pl, p, a);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent e) {
        Active a = entityIndex.get(e.getRightClicked().getUniqueId());
        if (a == null || WB.npcs.npcIdOf(e.getRightClicked()) != null) return; // NPCs are routed by NpcService
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        a.onInteract(e.getPlayer(), e.getRightClicked());
    }

    /** Called by the NPC service for temporary event NPCs; true if the event consumed the click. */
    public boolean onNpcInteract(Player pl, Entity e, String npcId) {
        Active a = entityIndex.get(e.getUniqueId());
        return a != null && a.onInteract(pl, e);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        Active a = entityIndex.get(e.getEntity().getUniqueId());
        if (a == null) return;
        Player p = e.getDamager() instanceof Player pl ? pl
                : e.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player sp ? sp : null;
        if (p != null) a.join(p, e.getFinalDamage());
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Active a = entityIndex.remove(e.getEntity().getUniqueId());
        if (a == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        a.entities.remove(e.getEntity());
        a.onMobDeath(e.getEntity(), e.getEntity().getKiller());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        for (Active a : active) if (a.bar != null && (a.def.scope.equals("GLOBAL") || a.participants.contains(e.getPlayer().getUniqueId())))
            a.showBar(e.getPlayer());
    }

    private void log(Active a, String outcome) {
        final String type = a.def.id, world = a.center == null ? null : a.center.getWorld().getName();
        final int x = a.center == null ? 0 : a.center.getBlockX(), y = a.center == null ? 0 : a.center.getBlockY(), z = a.center == null ? 0 : a.center.getBlockZ();
        final long started = a.start, ended = System.currentTimeMillis();
        List<String> names = new ArrayList<>();
        for (UUID id : a.participants) {
            PlayerProfile p = WB.profiles.get(id);
            names.add(p == null ? id.toString() : p.name);
        }
        final String parts = String.join(",", names);
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO event_log(type,world,x,y,z,started,ended,outcome,participants) VALUES (?,?,?,?,?,?,?,?,?)")) {
                ps.setString(1, type);
                ps.setString(2, world);
                ps.setInt(3, x);
                ps.setInt(4, y);
                ps.setInt(5, z);
                ps.setLong(6, started);
                ps.setLong(7, ended);
                ps.setString(8, outcome);
                ps.setString(9, parts);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private void grantWinner(Active a, Player pl) {
        PlayerProfile p = WB.profiles.get(pl);
        if (p != null) WB.rewards.grant(p, pl, a.def.winner, "event-winner:" + a.def.id);
    }

    private void giveLoot(Active a, Player pl, int rolls) {
        if (a.def.loot.isEmpty()) return;
        PlayerProfile p = WB.profiles.get(pl);
        if (p == null) return;
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            ItemStack it = RewardService.parseItem(a.def.loot.get(ThreadLocalRandom.current().nextInt(a.def.loot.size())));
            if (it != null) items.add(it);
        }
        WB.rewards.giveItems(p, pl, items, "event:" + a.def.id);
    }

    // ===== event implementations ================================================================================

    final class Meteor extends Active {
        final Set<UUID> claimed = new HashSet<>();
        boolean landed;
        Location sky;

        Meteor(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 30), d.p("max-distance", 60));
        }

        @Override
        void begin() {
            sky = center.clone().add(-20, 60, -10);
            announce("&6☄ 운석이 떨어지고 있습니다! &7좌표 &f" + center.getBlockX() + ", " + center.getBlockZ() + " &7부근");
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 400) showBar(p);
        }

        @Override
        void tick() {
            if (!landed) {
                double t = Math.min(1, tickCount / 5.0);
                Location m = sky.clone().add(center.toVector().subtract(sky.toVector()).multiply(t));
                Fx.particle(m, Particle.FLAME, 40, 1.2, 0.05);
                Fx.particle(m, Particle.SMOKE_LARGE, 20, 1, 0.05);
                Fx.soundAt(m, Sound.ENTITY_BLAZE_SHOOT, 2f, 0.5f);
                if (t >= 1) impact();
                return;
            }
            Fx.particle(center.clone().add(0, 1, 0), Particle.LAVA, 3, 0.5, 0);
            Fx.particle(center.clone().add(0, 1.5, 0), Particle.SMOKE_NORMAL, 6, 0.4, 0.02);
        }

        private void impact() {
            landed = true;
            Fx.particle(center, Particle.EXPLOSION_HUGE, 2, 0.5, 0);
            Fx.particle(center, Particle.FLAME, 150, 3, 0.15);
            Fx.soundAt(center, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.5f);
            Fx.soundAt(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 3f, 0.6f);
            block(center.clone(), Material.MAGMA_BLOCK, 1.6f).setGlowing(true);
            block(center.clone().add(0, 0.3, 0), Material.OBSIDIAN, 1.0f);
            label(center.clone().add(0, 2.4, 0), "&6☄ 운석 핵 &7(우클릭하여 채집)");
            clickable(center.clone(), 1.8f, 1.8f);
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (!landed) return true;
            if (!claimed.add(pl.getUniqueId())) {
                Text.send(pl, "&7이미 이 운석에서 파편을 채집했습니다.");
                return true;
            }
            join(pl, 1);
            int n = 2 + ThreadLocalRandom.current().nextInt(3);
            PlayerProfile p = WB.profiles.get(pl);
            if (p != null) WB.rewards.giveItems(p, pl, List.of(WB.items.create("meteorite_fragment", n)), "meteor");
            giveLoot(this, pl, 1);
            WB.activity.record(pl, Activity.of(ActivityType.MINE, "METEORITE", 1, Set.of("#ores")));
            Fx.particle(center.clone().add(0, 1, 0), Particle.FLAME, 30, 0.6, 0.05);
            Fx.sound(pl, Sound.BLOCK_ANCIENT_DEBRIS_BREAK, 1f, 1f);
            Text.send(pl, "&6운석 파편 " + n + "개를 채집했습니다!");
            if (claimed.size() >= def.p("max-claims", 6)) finish(true, "운석이 모두 채집되었습니다");
            return true;
        }

        @Override
        public String progressText() { return landed ? "채집 " + claimed.size() + "/" + (int) def.p("max-claims", 6) : "낙하 중..."; }

        @Override
        void finish(boolean success, String outcome) {
            super.finish(success || !claimed.isEmpty(), outcome);
        }
    }

    final class TreasureHunt extends Active {
        Player winner;

        TreasureHunt(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 60), d.p("max-distance", 120));
        }

        @Override
        void begin() {
            int fuzz = 30;
            int hx = center.getBlockX() + ThreadLocalRandom.current().nextInt(-fuzz, fuzz);
            int hz = center.getBlockZ() + ThreadLocalRandom.current().nextInt(-fuzz, fuzz);
            announce("&e✦ 보물 사냥! &7보물 상자가 &f" + hx + ", " + hz + " &7근처(±" + fuzz + ")에 숨겨져 있습니다. 가장 먼저 찾는 사람이 차지합니다!");
            block(center.clone(), Material.CHEST, 0.9f);
            clickable(center.clone(), 1f, 1f);
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 500) showBar(p);
        }

        @Override
        void tick() {
            if (tickCount % 2 != 0) return;
            for (Player p : center.getWorld().getPlayers()) {
                double d = p.getLocation().distance(center);
                if (d > 300) continue;
                String heat = d < 8 ? "&c&l매우 뜨거움!" : d < 25 ? "&6뜨거움" : d < 60 ? "&e따뜻함" : d < 120 ? "&b서늘함" : "&9차가움";
                WB.hud.flash(p, "&e보물: " + heat + " &7(" + direction(p.getLocation(), center) + ")");
                if (d < 10) Fx.privateParticle(p, center.clone().add(0, 1, 0), Particle.VILLAGER_HAPPY, 8, 0.4);
            }
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (winner != null) return true;
            winner = pl;
            join(pl, 3);
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 30) join(p, 1);
            grantWinner(this, pl);
            giveLoot(this, pl, 3);
            Fx.levelUp(pl);
            announce("&e" + pl.getName() + "&7님이 보물을 발견했습니다!");
            finish(true, pl.getName() + " 님이 보물을 차지");
            return true;
        }

        @Override
        public String progressText() { return "보물을 찾아라 (힌트: 액션바)"; }
    }

    final class Caravan extends Active {
        Entity trader;

        Caravan(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 8), d.p("max-distance", 16));
        }

        @Override
        void begin() {
            trader = WB.npcs.spawnTemporary("caravan", center);
            if (trader == null) {
                finish(false, "상인 정의(npcs.yml: caravan)가 없습니다");
                return;
            }
            entities.add(trader);
            entityIndex.put(trader.getUniqueId(), this);
            Entity llama = center.getWorld().spawnEntity(center.clone().add(2, 0, 1), EntityType.TRADER_LLAMA);
            if (llama instanceof LivingEntity le) {
                le.setAI(false);
                le.setInvulnerable(true);
            }
            track(llama, "static");
            announce("&a🐪 떠돌이 상인 캐러밴이 &f" + center.getBlockX() + ", " + center.getBlockZ() + "&a에 도착했습니다! 희귀한 물건을 할인 판매합니다.");
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 400) showBar(p);
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (e.equals(trader)) {
                join(pl, 1);
                WB.npcs.interact(pl, "caravan");
            }
            return true;
        }

        @Override
        void finish(boolean success, String outcome) {
            super.finish(!participants.isEmpty(), "캐러밴이 떠났습니다");
        }

        @Override
        public String progressText() { return "방문자 " + participants.size() + "명"; }
    }

    final class MonsterHunt extends Active {
        int kills;
        final int goal;

        MonsterHunt(Def d) {
            super(d);
            goal = (int) Math.max(d.p("min-goal", 10), Math.min(d.p("max-goal", 80), d.p("kills-per-player", 15) * Bukkit.getOnlinePlayers().size()));
        }

        @Override
        void begin() {
            announce("&c⚔ 몬스터 사냥! &7서버 전체가 함께 적대 몹 &f" + goal + "&7마리를 처치하세요.");
        }

        @Override
        void onActivity(Player pl, PlayerProfile p, Activity a) {
            if (a.type() != ActivityType.KILL || !TargetMatcher.matches("#hostile", a)) return;
            kills += a.amount();
            join(pl, a.amount());
            if (kills >= goal) finish(true, "목표 달성! (" + kills + "마리)");
        }

        @Override
        double progress() { return kills / (double) goal; }

        @Override
        public String progressText() { return "처치 " + kills + "/" + goal; }
    }

    final class SupplyDrop extends Active {
        BlockDisplay crate;
        Location sky;
        boolean landed;
        final Set<UUID> claimed = new HashSet<>();

        SupplyDrop(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 20), d.p("max-distance", 45));
        }

        @Override
        void begin() {
            sky = center.clone().add(0, 30, 0);
            crate = block(sky, Material.BARREL, 1.0f);
            crate.setGlowing(true);
            crate.setGlowColorOverride(Color.YELLOW);
            announce("&e📦 보급품이 투하됩니다! &7좌표 &f" + center.getBlockX() + ", " + center.getBlockZ());
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 300) showBar(p);
            new org.bukkit.scheduler.BukkitRunnable() {
                int t = 0;

                @Override
                public void run() {
                    if (finished || !crate.isValid()) {
                        cancel();
                        return;
                    }
                    t++;
                    Location l = sky.clone().add(0, -30 * Math.min(1, t / 60.0), 0);
                    crate.teleport(l);
                    Fx.particle(l.clone().add(0, 1.2, 0), Particle.CLOUD, 2, 0.2, 0.01);
                    if (t >= 60) {
                        landed = true;
                        Fx.particle(center, Particle.EXPLOSION_NORMAL, 20, 1, 0.05);
                        Fx.soundAt(center, Sound.BLOCK_WOOD_BREAK, 1.5f, 0.6f);
                        label(center.clone().add(0, 1.8, 0), "&e📦 보급품 &7(우클릭)");
                        clickable(center.clone(), 1.2f, 1.2f);
                        cancel();
                    }
                }
            }.runTaskTimer(WB.plugin, 0, 1);
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (!landed) return true;
            if (!claimed.add(pl.getUniqueId())) {
                Text.send(pl, "&7이미 보급품을 받았습니다.");
                return true;
            }
            join(pl, 1);
            giveLoot(this, pl, (int) def.p("loot-rolls", 3));
            Fx.sound(pl, Sound.BLOCK_BARREL_OPEN, 1f, 1f);
            Text.send(pl, "&e보급품을 획득했습니다!");
            if (claimed.size() >= def.p("max-claims", 5)) finish(true, "보급품이 모두 소진되었습니다");
            return true;
        }

        @Override
        void finish(boolean success, String outcome) {
            super.finish(success || !claimed.isEmpty(), outcome);
        }

        @Override
        public String progressText() { return landed ? "수령 " + claimed.size() + "/" + (int) def.p("max-claims", 5) : "낙하 중..."; }
    }

    final class DoubleHarvest extends Active {
        DoubleHarvest(Def d) { super(d); }

        @Override
        void begin() {
            double m = def.p("multiplier", 2.0);
            multipliers.put(ActivityType.HARVEST, m);
            multipliers.put(ActivityType.WOODCUT, m);
            multipliers.put(ActivityType.FISH, m);
            announce("&a🌾 풍년 축제! &7농사·벌목·낚시 경험치와 작물 수확량이 &fx" + m + "&7 증가합니다.");
        }

        @Override
        void onActivity(Player pl, PlayerProfile p, Activity a) {
            if (a.type() == ActivityType.HARVEST || a.type() == ActivityType.WOODCUT || a.type() == ActivityType.FISH) join(pl, a.amount());
        }

        @Override
        void finish(boolean success, String outcome) {
            multipliers.remove(ActivityType.HARVEST);
            multipliers.remove(ActivityType.WOODCUT);
            multipliers.remove(ActivityType.FISH);
            super.finish(!participants.isEmpty(), "풍년 축제가 끝났습니다");
        }

        @Override
        public String progressText() { return "참여 " + participants.size() + "명"; }
    }

    final class AncientRuins extends Active {
        int guardians;
        boolean relicReady;
        Player winner;

        AncientRuins(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 35), d.p("max-distance", 70));
        }

        @Override
        void begin() {
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 2 * i;
                block(center.clone().add(Math.cos(a) * 3, 0, Math.sin(a) * 3), Material.CHISELED_STONE_BRICKS, 1f);
                block(center.clone().add(Math.cos(a) * 3, 1, Math.sin(a) * 3), Material.MOSSY_STONE_BRICKS, 1f);
            }
            block(center.clone(), Material.LODESTONE, 1f);
            label(center.clone().add(0, 2.2, 0), "&3고대 유적 &7- 수호자를 쓰러뜨려라");
            int n = (int) def.p("guardians", 3);
            EntityType[] kinds = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.HUSK};
            for (int i = 0; i < n; i++) {
                Location l = center.clone().add(ThreadLocalRandom.current().nextInt(-4, 5), 0, ThreadLocalRandom.current().nextInt(-4, 5));
                l = center.getWorld().getHighestBlockAt(l).getLocation().add(0.5, 1, 0.5);
                LivingEntity mob = (LivingEntity) center.getWorld().spawnEntity(l, kinds[i % kinds.length]);
                mob.setCustomName(Text.c("&3유적 수호자"));
                mob.setCustomNameVisible(true);
                AttributeInstance hp = mob.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                if (hp != null) {
                    hp.setBaseValue(hp.getBaseValue() * def.p("health-multiplier", 2.5));
                    mob.setHealth(hp.getBaseValue());
                }
                if (mob.getEquipment() != null) mob.getEquipment().setHelmet(new ItemStack(Material.CHAINMAIL_HELMET));
                if (mob instanceof Mob m) m.setRemoveWhenFarAway(false);
                track(mob, "mob");
                guardians++;
            }
            announce("&3🏛 고대 유적이 모습을 드러냈습니다! &7좌표 &f" + center.getBlockX() + ", " + center.getBlockZ() + " &7- 수호자 " + guardians + "체");
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 300) showBar(p);
        }

        @Override
        void tick() {
            Fx.particle(center.clone().add(0, 1.5, 0), Particle.ENCHANTMENT_TABLE, 10, 1.5, 0.2);
        }

        @Override
        void onMobDeath(LivingEntity mob, Player killer) {
            guardians--;
            if (killer != null) join(killer, 5);
            if (guardians <= 0 && !relicReady) {
                relicReady = true;
                block(center.clone().add(0, 1, 0), Material.SEA_LANTERN, 0.5f).setGlowing(true);
                label(center.clone().add(0, 2.8, 0), "&b고대 유물 &7(우클릭)");
                clickable(center.clone().add(0, 0.5, 0), 1f, 1.5f);
                announce("&3수호자가 모두 쓰러졌습니다! 유물을 회수하세요.");
            }
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (!relicReady || winner != null) {
                if (!relicReady) Text.send(pl, "&7수호자가 아직 남아 있습니다.");
                return true;
            }
            winner = pl;
            join(pl, 5);
            PlayerProfile p = WB.profiles.get(pl);
            if (p != null) WB.rewards.giveItems(p, pl, List.of(WB.items.create("ancient_relic", 1)), "ruins");
            grantWinner(this, pl);
            finish(true, pl.getName() + " 님이 고대 유물을 회수");
            return true;
        }

        @Override
        double progress() { return relicReady ? 1 : 1 - guardians / Math.max(1.0, def.p("guardians", 3)); }

        @Override
        public String progressText() { return relicReady ? "유물 회수 대기" : "수호자 " + guardians + "체 남음"; }
    }

    final class BountyTarget extends Active {
        LivingEntity target;

        BountyTarget(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 25), d.p("max-distance", 50));
        }

        @Override
        void begin() {
            target = (LivingEntity) center.getWorld().spawnEntity(center, EntityType.VINDICATOR);
            target.setCustomName(Text.c("&c&l현상수배범 &4'붉은 손' 그림"));
            target.setCustomNameVisible(true);
            AttributeInstance hp = target.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (hp != null) {
                hp.setBaseValue(def.p("health", 80));
                target.setHealth(hp.getBaseValue());
            }
            target.setGlowing(true);
            if (target instanceof Mob m) m.setRemoveWhenFarAway(false);
            track(target, "mob");
            announce("&c☠ 현상수배범 출현! &7'붉은 손' 그림이 &f" + center.getBlockX() + ", " + center.getBlockZ() + " &7부근에 나타났습니다. 처치하면 현상금!");
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 400) showBar(p);
        }

        @Override
        void tick() {
            if (target != null && target.isValid()) center = target.getLocation();
        }

        @Override
        double progress() {
            if (target == null || !target.isValid()) return 0;
            AttributeInstance hp = target.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            return target.getHealth() / (hp == null ? 80 : hp.getValue());
        }

        @Override
        void onMobDeath(LivingEntity mob, Player killer) {
            if (killer != null) {
                join(killer, 20);
                grantWinner(this, killer);
                PlayerProfile p = WB.profiles.get(killer);
                if (p != null) {
                    WB.rewards.giveItems(p, killer, List.of(WB.items.create("bounty_token", 1)), "bounty");
                    p.addStat("bounties_claimed", 1);
                }
                finish(true, killer.getName() + " 님이 현상수배범을 처치");
            } else finish(false, "현상수배범이 사라졌습니다");
        }

        @Override
        public String progressText() { return "현상금 " + Text.num(def.winner.gold) + "G"; }
    }

    final class Eclipse extends Active {
        Eclipse(Def d) { super(d); }

        @Override
        void begin() {
            announce("&5🌑 일식이 시작되었습니다! &7주문 위력 +25% (그림자 +50%), 마나 재생 2배, 적대 몹 처치 경험치 증가.");
            multipliers.put(ActivityType.KILL, def.p("kill-multiplier", 1.5));
            for (Player p : Bukkit.getOnlinePlayers()) Fx.sound(p, Sound.AMBIENT_CAVE, 1f, 0.5f);
        }

        @Override
        void tick() {
            if (tickCount % 3 != 0) return;
            for (Player p : Bukkit.getOnlinePlayers()) {
                Fx.privateParticle(p, p.getLocation().add(0, 4, 0), Particle.SQUID_INK, 4, 3);
            }
        }

        @Override
        void onActivity(Player pl, PlayerProfile p, Activity a) {
            if (a.type() == ActivityType.CAST || a.type() == ActivityType.KILL) join(pl, a.amount());
        }

        @Override
        void finish(boolean success, String outcome) {
            multipliers.remove(ActivityType.KILL);
            super.finish(!participants.isEmpty(), "일식이 끝났습니다");
        }

        @Override
        public String progressText() { return "일식 진행 중"; }
    }

    final class LostExpedition extends Active {
        Entity explorer;
        Player rescuer;

        LostExpedition(Def d, Player near) {
            super(d);
            center = surfaceNear(near.getLocation(), d.p("min-distance", 60), d.p("max-distance", 120));
        }

        @Override
        void begin() {
            explorer = WB.npcs.spawnTemporary("lost_explorer", center);
            if (explorer == null) {
                finish(false, "NPC 정의(npcs.yml: lost_explorer)가 없습니다");
                return;
            }
            explorer.setGlowing(true);
            entities.add(explorer);
            entityIndex.put(explorer.getUniqueId(), this);
            announce("&b🧭 탐사대원이 실종되었습니다! &7마지막 신호: &f" + (center.getBlockX() / 50 * 50) + ", " + (center.getBlockZ() / 50 * 50) + " &7부근. 구조하면 명성이 오릅니다.");
            for (Player p : center.getWorld().getPlayers()) if (p.getLocation().distance(center) < 500) showBar(p);
        }

        @Override
        void tick() {
            if (tickCount % 3 != 0) return;
            for (Player p : center.getWorld().getPlayers()) {
                double d = p.getLocation().distance(center);
                if (d < 250) WB.hud.flash(p, "&b신호: " + direction(p.getLocation(), center) + "쪽 약 " + (int) (d / 10 * 10) + "m");
            }
            Fx.particle(center.clone().add(0, 3, 0), Particle.FIREWORKS_SPARK, 6, 0.3, 0.05);
        }

        @Override
        boolean onInteract(Player pl, Entity e) {
            if (rescuer != null) return true;
            rescuer = pl;
            join(pl, 5);
            grantWinner(this, pl);
            Text.raw(pl, "&b탐사대원 &7» &f살았다! 지도에 없는 길로 들어섰다가 길을 잃었소. 이건 보답이오.");
            Fx.particle(explorer.getLocation().add(0, 1, 0), Particle.CLOUD, 40, 0.5, 0.05);
            finish(true, pl.getName() + " 님이 탐사대원을 구조");
            return true;
        }

        @Override
        public String progressText() { return "실종자 수색 중"; }
    }
}
