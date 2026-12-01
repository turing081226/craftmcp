package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.attribute.StatService;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Runs every 2 seconds for each online player: exploration cells, biome / region discovery, depth and
 * height records, distance travelled, environment timers, night survival and passive potion perks.
 * Location work is done here instead of in PlayerMoveEvent to keep per-move cost at zero.
 */
public final class WorldTask implements Runnable {
    private static final int[] DEPTHS = {1, 32, 54};
    private static final int MAX_CELLS = 20000;

    private final CombatListener combat;
    private final Map<UUID, Location> last = new HashMap<>();
    private final Map<UUID, Double> travelAcc = new HashMap<>();
    private final Map<UUID, Long> nightStart = new HashMap<>();
    private int counter = 0;

    public WorldTask(CombatListener combat) {
        this.combat = combat;
    }

    @Override
    public void run() {
        counter++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerProfile prof = WB.profiles.get(p);
            if (prof == null || p.isDead()) continue;
            try {
                tick(p, prof);
            } catch (RuntimeException ex) {
                WB.plugin.getLogger().warning("world task failed for " + p.getName() + ": " + ex);
            }
        }
    }

    private void tick(Player p, PlayerProfile prof) {
        Location loc = p.getLocation();
        World w = loc.getWorld();
        boolean playing = p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE;
        combat.checkLowHealth(p);
        if (!playing) {
            last.put(p.getUniqueId(), loc);
            return;
        }

        // exploration cells (64x64 blocks)
        String cell = w.getName() + ":" + (loc.getBlockX() >> 6) + ":" + (loc.getBlockZ() >> 6);
        if (!prof.exploredCells.contains(cell)) {
            if (prof.exploredCells.size() < MAX_CELLS) prof.exploredCells.add(cell);
            WB.activity.record(p, Activity.of(ActivityType.EXPLORE, w.getEnvironment().name()));
            if (WB.stats.flag(p, "cartographer")) {
                WB.economy.deposit(prof, 3, "cartographer-survey");
                WB.hud.flash(p, "&a측량 완료 &7(" + loc.getBlockX() + ", " + loc.getBlockZ() + ")");
            }
        }

        // biome
        String biome = loc.getBlock().getBiome().name().toLowerCase(Locale.ROOT);
        if (WB.discoveries.discover(prof, p, "biome:" + biome, Text.pretty(biome), "BIOME")) {
            WB.activity.record(p, Activity.of(ActivityType.BIOME, biome.toUpperCase(Locale.ROOT)));
        }

        // regions
        for (DiscoveryService.Region r : WB.discoveries.regions()) {
            if (prof.discoveries.containsKey("region:" + r.id())) continue;
            if (!r.environment().equals(w.getEnvironment().name())) continue;
            if (r.maxY() != null && loc.getY() > r.maxY()) continue;
            if (r.minY() != null && loc.getY() < r.minY()) continue;
            if (r.minDistance() != null && loc.distance(w.getSpawnLocation()) < r.minDistance()) continue;
            WB.discoveries.discover(prof, p, "region:" + r.id(), r.name(), "REGION");
        }

        // depth / height
        int depth = Math.max(0, -loc.getBlockY());
        long oldDepth = prof.stat("depth_record");
        if (w.getEnvironment() == World.Environment.NORMAL && loc.getBlockY() < 0 && depth > oldDepth) {
            prof.stats.put("depth_record", (long) depth);
            for (int d : DEPTHS) if (oldDepth < d && depth >= d)
                WB.activity.record(p, Activity.of(ActivityType.DEPTH, "DEPTH_" + d));
        }
        prof.maxStat("height_record", loc.getBlockY());

        // travel
        Location prev = last.put(p.getUniqueId(), loc);
        if (prev != null && prev.getWorld() == w && !p.isInsideVehicle() && !p.isFlying() && !p.isGliding()) {
            double d = Math.sqrt(Math.pow(loc.getX() - prev.getX(), 2) + Math.pow(loc.getZ() - prev.getZ(), 2));
            if (d < 40) {
                double acc = travelAcc.getOrDefault(p.getUniqueId(), 0.0) + d;
                if (acc >= 100) {
                    int hundreds = (int) (acc / 100);
                    WB.activity.record(p, Activity.of(ActivityType.TRAVEL, "WALK", hundreds * 100));
                    acc -= hundreds * 100;
                }
                travelAcc.put(p.getUniqueId(), acc);
            }
        }

        // timers
        Set<String> cond = WB.stats.conditions(p);
        if (cond.contains(StatService.COND_UNDERWATER)) prof.addStat("time_underwater", 2);
        if (loc.getY() < 40 && cond.contains(StatService.COND_UNDERGROUND)) prof.addStat("time_deep", 2);
        boolean night = cond.contains(StatService.COND_NIGHT);
        if (night && !p.isSleeping()) prof.addStat("time_night", 2);
        prof.addStat("playtime", 2);
        if (counter % 15 == 0) WB.activity.markDirty(prof.uuid); // periodic re-check of time based traits/achievements

        // night survival
        if (w.getEnvironment() == World.Environment.NORMAL) {
            if (night) nightStart.putIfAbsent(p.getUniqueId(), System.currentTimeMillis());
            else {
                Long ns = nightStart.remove(p.getUniqueId());
                long alive = prof.stat("alive_since");
                if (ns != null && System.currentTimeMillis() - ns > 120_000 && alive <= ns) {
                    WB.activity.record(p, Activity.of(ActivityType.SURVIVE_NIGHT, "NIGHT"));
                    Text.send(p, "&e밤을 무사히 넘겼습니다. &7(생존 숙련도 상승)");
                }
            }
        }

        // passive effects
        boolean holdingPick = p.getInventory().getItemInMainHand().getType().name().endsWith("_PICKAXE");
        int haste = -1;
        if (WB.stats.flag(p, "deep_miner") && loc.getY() < 0) {
            haste = 0;
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 260, 0, true, false, false));
        }
        if (WB.stats.flag(p, "cave_dweller") && cond.contains(StatService.COND_UNDERGROUND)) haste = Math.max(haste, 0);
        int em = prof.skillRank("efficient_mining");
        if (em > 0 && holdingPick) haste = Math.max(haste, em >= 3 ? 1 : 0);
        if (haste >= 0) p.addPotionEffect(new PotionEffect(PotionEffectType.FAST_DIGGING, 60, haste, true, false, false));
        if (WB.stats.flag(p, "scout_sense") && counter % 2 == 0) {
            for (Entity e : p.getNearbyEntities(20, 10, 20)) {
                if (e instanceof Monster) Fx.privateDust(p, e.getLocation().add(0, e.getHeight() + 0.5, 0), Color.RED, 1.5f, 3);
            }
        }
    }

    public void forget(UUID id) {
        last.remove(id);
        travelAcc.remove(id);
        nightStart.remove(id);
    }
}
