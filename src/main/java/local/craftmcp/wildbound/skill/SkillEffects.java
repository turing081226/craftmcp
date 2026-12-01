package local.craftmcp.wildbound.skill;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.TempEntities;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Implementations of active and utility skills. Each returns false (no cooldown / cost) on no-op. */
public final class SkillEffects {
    /** Heavy Strike charge: player -> [expiresAt, rank]. */
    public static final Map<UUID, long[]> heavyStrike = new HashMap<>();
    /** Timber charge: player -> [expiresAt, rank]. */
    public static final Map<UUID, long[]> timber = new HashMap<>();
    /** Fall-damage immunity after Dash. */
    public static final Map<UUID, Long> noFallUntil = new HashMap<>();

    private static final Map<Material, Material> COOK = new EnumMap<>(Material.class);
    private static final Map<Material, Color> ORE_COLORS = new EnumMap<>(Material.class);

    static {
        COOK.put(Material.BEEF, Material.COOKED_BEEF);
        COOK.put(Material.PORKCHOP, Material.COOKED_PORKCHOP);
        COOK.put(Material.CHICKEN, Material.COOKED_CHICKEN);
        COOK.put(Material.MUTTON, Material.COOKED_MUTTON);
        COOK.put(Material.RABBIT, Material.COOKED_RABBIT);
        COOK.put(Material.COD, Material.COOKED_COD);
        COOK.put(Material.SALMON, Material.COOKED_SALMON);
        COOK.put(Material.POTATO, Material.BAKED_POTATO);
        COOK.put(Material.KELP, Material.DRIED_KELP);
        for (Material m : Material.values()) {
            String n = m.name();
            if (!m.isBlock()) continue;
            if (n.endsWith("DIAMOND_ORE")) ORE_COLORS.put(m, Color.AQUA);
            else if (n.endsWith("EMERALD_ORE")) ORE_COLORS.put(m, Color.LIME);
            else if (n.endsWith("GOLD_ORE")) ORE_COLORS.put(m, Color.YELLOW);
            else if (n.endsWith("IRON_ORE")) ORE_COLORS.put(m, Color.fromRGB(230, 200, 180));
            else if (n.endsWith("REDSTONE_ORE")) ORE_COLORS.put(m, Color.RED);
            else if (n.endsWith("LAPIS_ORE")) ORE_COLORS.put(m, Color.BLUE);
            else if (n.endsWith("COPPER_ORE")) ORE_COLORS.put(m, Color.ORANGE);
            else if (n.endsWith("COAL_ORE")) ORE_COLORS.put(m, Color.fromRGB(60, 60, 60));
            else if (n.equals("ANCIENT_DEBRIS")) ORE_COLORS.put(m, Color.fromRGB(120, 70, 40));
            else if (n.endsWith("QUARTZ_ORE")) ORE_COLORS.put(m, Color.WHITE);
        }
    }

    private SkillEffects() {}

    public static boolean isOre(Material m) { return ORE_COLORS.containsKey(m); }

    public static boolean activate(Player p, PlayerProfile prof, SkillService.Def d, int rank) {
        SkillService s = WB.skills;
        return switch (d.id) {
            case "dash" -> dash(p, s.param(d, "power", rank, 1.2));
            case "heavy_strike" -> charge(p, heavyStrike, rank, "&6Heavy Strike 준비! &7다음 근접 공격이 강화됩니다.", Sound.ITEM_ARMOR_EQUIP_NETHERITE);
            case "timber" -> charge(p, timber, rank, "&6Timber 준비! &7다음으로 베는 나무가 통째로 쓰러집니다.", Sound.ITEM_AXE_STRIP);
            case "quick_harvest" -> quickHarvest(p, (int) s.param(d, "radius", rank, 2));
            case "ore_sense" -> oreSense(p, (int) s.param(d, "radius", rank, 8), (int) s.param(d, "duration", rank, 8));
            case "trail_sense" -> trailSense(p);
            case "field_cooking" -> fieldCooking(p, (int) s.param(d, "amount", rank, 8));
            case "tracking" -> tracking(p, s.param(d, "radius", rank, 24), (int) s.param(d, "duration", rank, 8));
            default -> {
                Text.send(p, "&7이 스킬은 직접 사용할 수 없습니다.");
                yield false;
            }
        };
    }

    private static boolean dash(Player p, double power) {
        if (p.isInsideVehicle() || p.isGliding()) return false;
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        dir.normalize().multiply(power).setY(0.28);
        p.setVelocity(dir);
        noFallUntil.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
        Fx.soundAt(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1f, 1.6f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t++ > 6) {
                    cancel();
                    return;
                }
                Location l = p.getLocation().add(0, 0.8, 0);
                Fx.particle(l, Particle.CLOUD, 4, 0.2, 0.01);
                Fx.dust(l, Color.fromRGB(200, 240, 255), 1.3f, 4, 0.3);
            }
        }.runTaskTimer(WB.plugin, 0, 1);
        return true;
    }

    private static boolean charge(Player p, Map<UUID, long[]> map, int rank, String msg, Sound sound) {
        map.put(p.getUniqueId(), new long[]{System.currentTimeMillis() + 6000, rank});
        Fx.sound(p, sound, 1f, 0.8f);
        Fx.particle(p.getLocation().add(0, 1, 0), Particle.CRIT, 20, 0.4, 0.1);
        WB.skills.feedback(p, msg);
        return true;
    }

    public static int consumeCharge(Map<UUID, long[]> map, UUID id) {
        long[] c = map.remove(id);
        if (c == null || c[0] < System.currentTimeMillis()) return 0;
        return (int) c[1];
    }

    private static boolean quickHarvest(Player p, int radius) {
        Block base = p.getLocation().getBlock();
        int harvested = 0;
        ItemStack tool = p.getInventory().getItemInMainHand();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Block b = base.getRelative(dx, dy, dz);
                    if (!(b.getBlockData() instanceof Ageable age) || age.getAge() < age.getMaximumAge()) continue;
                    Material type = b.getType();
                    if (!isCrop(type)) continue;
                    BlockBreakEvent ev = new BlockBreakEvent(b, p);
                    Bukkit.getPluginManager().callEvent(ev);
                    if (ev.isCancelled()) continue;
                    b.breakNaturally(tool);
                    if (consumeSeed(p.getInventory(), type)) {
                        b.setType(type);
                        Ageable fresh = (Ageable) b.getBlockData();
                        fresh.setAge(0);
                        b.setBlockData(fresh);
                    }
                    Fx.particle(b.getLocation().add(0.5, 0.5, 0.5), Particle.VILLAGER_HAPPY, 4, 0.3, 0);
                    harvested++;
                }
            }
        }
        if (harvested == 0) {
            WB.skills.feedback(p, "&7주변에 다 자란 작물이 없습니다.");
            return false;
        }
        Fx.soundAt(p.getLocation(), Sound.ITEM_CROP_PLANT, 1f, 1f);
        Fx.dustRing(p.getLocation().add(0, 0.2, 0), radius + 0.5, Color.fromRGB(120, 220, 80), 30);
        WB.skills.feedback(p, "&aQuick Harvest: 작물 " + harvested + "개 수확 및 재파종");
        return true;
    }

    public static boolean isCrop(Material m) {
        return m == Material.WHEAT || m == Material.CARROTS || m == Material.POTATOES || m == Material.BEETROOTS
                || m == Material.NETHER_WART;
    }

    private static boolean consumeSeed(PlayerInventory inv, Material crop) {
        Material seed = switch (crop) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case NETHER_WART -> Material.NETHER_WART;
            default -> null;
        };
        if (seed == null || !inv.contains(seed)) return false;
        inv.removeItem(new ItemStack(seed, 1));
        return true;
    }

    private static boolean oreSense(Player p, int radius, int seconds) {
        Block c = p.getLocation().getBlock();
        World w = p.getWorld();
        List<Block> found = new ArrayList<>();
        int minY = Math.max(w.getMinHeight(), c.getY() - radius), maxY = Math.min(w.getMaxHeight() - 1, c.getY() + radius);
        outer:
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = minY; y <= maxY; y++) {
                    Block b = w.getBlockAt(c.getX() + x, y, c.getZ() + z);
                    if (isOre(b.getType())) {
                        found.add(b);
                        if (found.size() >= 60) break outer;
                    }
                }
            }
        }
        // sonar pulse
        new BukkitRunnable() {
            double r = 0.5;

            @Override
            public void run() {
                if (!p.isOnline() || r > radius) {
                    cancel();
                    return;
                }
                Fx.dustRing(p.getLocation().add(0, 0.3, 0), r, Color.fromRGB(255, 200, 80), (int) (r * 8));
                r += 1.5;
            }
        }.runTaskTimer(WB.plugin, 0, 2);
        Fx.sound(p, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.8f);
        for (Block b : found) {
            BlockDisplay bd = w.spawn(b.getLocation(), BlockDisplay.class);
            bd.setVisibleByDefault(false);
            bd.setBlock(b.getBlockData());
            bd.setGlowing(true);
            bd.setGlowColorOverride(ORE_COLORS.getOrDefault(b.getType(), Color.WHITE));
            bd.setTransformation(new Transformation(new Vector3f(0.1f, 0.1f, 0.1f), new AxisAngle4f(),
                    new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
            TempEntities.track(bd, seconds * 20L);
            p.showEntity(WB.plugin, bd);
        }
        WB.skills.feedback(p, found.isEmpty() ? "&7반경 " + radius + "블록 내에 광석이 없습니다." : "&6Ore Sense: &e" + found.size() + "개의 광맥 감지");
        return true;
    }

    private static boolean trailSense(Player p) {
        Location target = null;
        String what = null;
        if (WB.events != null) {
            Location ev = WB.events.nearestEventLocation(p.getLocation());
            if (ev != null) {
                target = ev;
                what = "진행 중인 월드 이벤트";
            }
        }
        if (target == null && p.getLastDeathLocation() != null && p.getLastDeathLocation().getWorld() == p.getWorld()) {
            target = p.getLastDeathLocation();
            what = "마지막 사망 지점";
        }
        if (target == null && p.getBedSpawnLocation() != null && p.getBedSpawnLocation().getWorld() == p.getWorld()) {
            target = p.getBedSpawnLocation();
            what = "침대";
        }
        if (target == null) {
            target = p.getWorld().getSpawnLocation();
            what = "월드 스폰";
        }
        final Location dest = target;
        final String label = what;
        double dist = p.getLocation().distance(dest);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t++ > 12 || p.getWorld() != dest.getWorld()) {
                    cancel();
                    return;
                }
                Location from = p.getLocation().add(0, 0.3, 0);
                Vector dir = dest.toVector().subtract(from.toVector()).setY(0);
                if (dir.lengthSquared() < 1) return;
                dir.normalize();
                for (int i = 1; i <= 12; i++) {
                    Fx.privateDust(p, from.clone().add(dir.clone().multiply(i)), Color.fromRGB(120, 255, 160), 1.1f, 1);
                }
            }
        }.runTaskTimer(WB.plugin, 0, 5);
        Fx.sound(p, Sound.ITEM_LODESTONE_COMPASS_LOCK, 1f, 1.2f);
        Text.send(p, "&aTrail Sense: &f" + label + " &7까지 " + (int) dist + "블록 &8(" + dest.getBlockX() + ", " + dest.getBlockY() + ", " + dest.getBlockZ() + ")");
        Text.send(p, "&7현재 생물군계: &f" + Text.pretty(p.getLocation().getBlock().getBiome().name()));
        return true;
    }

    private static boolean fieldCooking(Player p, int max) {
        PlayerInventory inv = p.getInventory();
        int cooked = 0;
        for (int i = 0; i < inv.getStorageContents().length && cooked < max; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || !COOK.containsKey(it.getType()) || it.hasItemMeta() && it.getItemMeta().hasDisplayName()) continue;
            int n = Math.min(it.getAmount(), max - cooked);
            Material out = COOK.get(it.getType());
            it.setAmount(it.getAmount() - n);
            inv.setItem(i, it.getAmount() <= 0 ? null : it);
            for (ItemStack left : inv.addItem(new ItemStack(out, n)).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
            cooked += n;
        }
        if (cooked == 0) {
            WB.skills.feedback(p, "&7조리할 날음식이 없습니다.");
            return false;
        }
        Fx.particle(p.getLocation().add(0, 1, 0), Particle.CAMPFIRE_COSY_SMOKE, 8, 0.3, 0.02);
        Fx.particle(p.getLocation().add(0, 0.5, 0), Particle.FLAME, 12, 0.3, 0.02);
        Fx.soundAt(p.getLocation(), Sound.BLOCK_CAMPFIRE_CRACKLE, 1f, 1f);
        Fx.soundAt(p.getLocation(), Sound.BLOCK_FURNACE_FIRE_CRACKLE, 1f, 1.2f);
        WB.skills.feedback(p, "&6Field Cooking: &e" + cooked + "개 조리 완료");
        WB.activity.record(p, local.craftmcp.wildbound.progression.Activity.of(
                local.craftmcp.wildbound.progression.ActivityType.SMELT, "FIELD_COOKING", cooked));
        return true;
    }

    private static boolean tracking(Player p, double radius, int seconds) {
        List<String> parts = new ArrayList<>();
        int monsters = 0, others = 0;
        for (Entity e : p.getNearbyEntities(radius, radius / 2, radius)) {
            if (!(e instanceof LivingEntity le) || e instanceof Player || local.craftmcp.wildbound.core.Combat.isProtected(e)) continue;
            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, seconds * 20, 0, false, false));
            if (e instanceof Monster) monsters++;
            else others++;
            if (parts.size() < 4) parts.add(Text.pretty(e.getType().name()) + " " + (int) e.getLocation().distance(p.getLocation()) + "m");
        }
        Fx.sound(p, Sound.ENTITY_FOX_SNIFF, 1f, 0.8f);
        Fx.dustRing(p.getLocation().add(0, 0.2, 0), 2, Color.fromRGB(200, 120, 60), 24);
        WB.skills.feedback(p, "&6Tracking: &c적대 " + monsters + " &a기타 " + others + (parts.isEmpty() ? "" : " &7(" + String.join(", ", parts) + ")"));
        return true;
    }

    public static void cleanup(UUID id) {
        heavyStrike.remove(id);
        timber.remove(id);
        noFallUntil.remove(id);
    }
}
