package local.craftmcp.wildbound.magic;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Combat;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityCategory;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Spell implementations. Each returns false when nothing could happen (no mana or cooldown is spent). */
public final class Spells {
    private static final Set<PotionEffectType> NEGATIVE = Set.of(PotionEffectType.POISON, PotionEffectType.WITHER,
            PotionEffectType.SLOW, PotionEffectType.WEAKNESS, PotionEffectType.BLINDNESS, PotionEffectType.HUNGER,
            PotionEffectType.CONFUSION, PotionEffectType.SLOW_DIGGING, PotionEffectType.DARKNESS);

    private Spells() {}

    public static boolean cast(Player p, PlayerProfile prof, MagicService.SpellDef d, double power) {
        return switch (d.id) {
            case "arcane_bolt" -> arcaneBolt(p, d, power);
            case "blink" -> blink(p, d);
            case "fireburst" -> fireburst(p, d, power);
            case "frost_nova" -> frostNova(p, d, power);
            case "natures_embrace" -> naturesEmbrace(p, d, power);
            case "chain_lightning" -> chainLightning(p, d, power);
            case "stoneskin" -> stoneskin(p, d, power);
            case "radiant_pulse" -> radiantPulse(p, d, power);
            case "shadow_step" -> shadowStep(p, d, power);
            case "meteor_strike" -> meteorStrike(p, d, power);
            default -> {
                Text.send(p, "&c이 주문은 아직 구현되지 않았습니다.");
                yield false;
            }
        };
    }

    // ARCANE: travelling bolt that stops at walls and hits the first valid target.
    private static boolean arcaneBolt(Player p, MagicService.SpellDef d, double power) {
        final double damage = d.p("damage", 6) * power;
        final double range = d.p("range", 30);
        final double speed = d.p("speed", 1.6);
        final Location loc = p.getEyeLocation().subtract(0, 0.2, 0);
        final Vector dir = loc.getDirection().normalize().multiply(speed);
        Fx.soundAt(loc, Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1.6f);
        new BukkitRunnable() {
            double travelled = 0;

            @Override
            public void run() {
                for (int sub = 0; sub < 2; sub++) {
                    loc.add(dir.clone().multiply(0.5));
                    travelled += speed * 0.5;
                    Block b = loc.getBlock();
                    if (!b.isPassable() || travelled > range || !p.isOnline()) {
                        Fx.particle(loc, Particle.CRIT_MAGIC, 15, 0.2, 0.2);
                        Fx.soundAt(loc, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, 1.5f);
                        cancel();
                        return;
                    }
                    Fx.particle(loc, Particle.SPELL_WITCH, 2, 0.05, 0);
                    Fx.dust(loc, Color.fromRGB(180, 90, 255), 1.0f, 1, 0.02);
                    for (Entity e : loc.getWorld().getNearbyEntities(loc, 0.7, 0.7, 0.7)) {
                        if (Combat.canHarm(p, e)) {
                            Combat.damage(p, (LivingEntity) e, damage);
                            e.setVelocity(e.getVelocity().add(dir.clone().normalize().multiply(0.3)).setY(0.15));
                            Fx.particle(loc, Particle.END_ROD, 12, 0.2, 0.08);
                            Fx.soundAt(loc, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 1.8f);
                            cancel();
                            return;
                        }
                    }
                }
            }
        }.runTaskTimer(WB.plugin, 0, 1);
        return true;
    }

    // ARCANE: short-range teleport with collision and hazard checks.
    private static boolean blink(Player p, MagicService.SpellDef d) {
        double range = d.p("range", 10);
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, range, FluidCollisionMode.ALWAYS, true);
        double dist = hit == null ? range : Math.max(0, hit.getHitPosition().distance(eye.toVector()) - 0.8);
        Location dest = null;
        for (double t = dist; t >= 1.5; t -= 0.5) {
            Location cand = eye.clone().add(dir.clone().multiply(t));
            Location safe = findSafe(cand);
            if (safe != null) {
                dest = safe;
                break;
            }
        }
        if (dest == null) {
            WB.skills.feedback(p, "&c안전한 착지 지점이 없습니다.");
            return false;
        }
        Location from = p.getLocation();
        dest.setYaw(from.getYaw());
        dest.setPitch(from.getPitch());
        Fx.particle(from.clone().add(0, 1, 0), Particle.PORTAL, 40, 0.3, 0.5);
        Fx.dustLine(from.clone().add(0, 1, 0), dest.clone().add(0, 1, 0), Color.fromRGB(170, 100, 255), 1f, 0.4);
        if (p.isInsideVehicle()) p.leaveVehicle();
        p.teleport(dest);
        p.setFallDistance(0);
        Fx.particle(dest.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 40, 0.3, 0.1);
        Fx.soundAt(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.3f);
        return true;
    }

    /** A location whose feet and head blocks are passable, not hazardous, with ground within 3 blocks. */
    public static Location findSafe(Location cand) {
        World w = cand.getWorld();
        if (w == null || !w.getWorldBorder().isInside(cand)) return null;
        Block feet = cand.getBlock();
        for (int dy = 0; dy >= -3; dy--) {
            Block f = feet.getRelative(0, dy, 0);
            Block head = f.getRelative(0, 1, 0);
            Block below = f.getRelative(0, -1, 0);
            if (f.getY() <= w.getMinHeight()) return null;
            if (!passableSafe(f) || !passableSafe(head)) continue;
            if (!below.getType().isSolid() || hazardous(below.getType())) continue;
            return f.getLocation().add(0.5, 0, 0.5);
        }
        return null;
    }

    private static boolean passableSafe(Block b) {
        return b.isPassable() && !b.isLiquid() && !hazardous(b.getType());
    }

    private static boolean hazardous(Material m) {
        return m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE || m == Material.MAGMA_BLOCK
                || m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE || m == Material.SWEET_BERRY_BUSH
                || m == Material.POWDER_SNOW || m == Material.CACTUS || m == Material.WITHER_ROSE || m == Material.POINTED_DRIPSTONE;
    }

    // FIRE: fiery orb flies to the aimed point and bursts (no block damage).
    private static boolean fireburst(Player p, MagicService.SpellDef d, double power) {
        double range = d.p("range", 20), radius = d.p("radius", 3), damage = d.p("damage", 7) * power;
        Location target = Combat.lookPoint(p, range);
        Location start = p.getEyeLocation();
        Vector step = target.toVector().subtract(start.toVector());
        double len = step.length();
        int ticks = Math.max(1, (int) (len / 2));
        step.multiply(1.0 / ticks);
        Fx.soundAt(start, Sound.ENTITY_BLAZE_SHOOT, 1f, 1f);
        new BukkitRunnable() {
            int t = 0;
            final Location cur = start.clone();

            @Override
            public void run() {
                if (t++ >= ticks) {
                    explode(cur);
                    cancel();
                    return;
                }
                cur.add(step);
                Fx.particle(cur, Particle.FLAME, 6, 0.1, 0.01);
                Fx.particle(cur, Particle.SMOKE_NORMAL, 2, 0.05, 0.01);
            }

            void explode(Location at) {
                Fx.particle(at, Particle.EXPLOSION_LARGE, 2, 0.3, 0);
                Fx.particle(at, Particle.FLAME, 60, radius / 2, 0.08);
                Fx.particle(at, Particle.LAVA, 8, radius / 3, 0);
                Fx.soundAt(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
                for (LivingEntity le : Combat.around(p, at, radius)) {
                    double falloff = 1 - Math.min(0.5, le.getLocation().distance(at) / (radius * 2));
                    Combat.damage(p, le, damage * falloff);
                    le.setFireTicks(Math.max(le.getFireTicks(), (int) d.p("burn-ticks", 60)));
                }
            }
        }.runTaskTimer(WB.plugin, 0, 1);
        return true;
    }

    // FROST: expanding ring around the caster that damages and slows.
    private static boolean frostNova(Player p, MagicService.SpellDef d, double power) {
        double radius = d.p("radius", 5), damage = d.p("damage", 4) * power;
        int slowTicks = (int) (d.p("slow-seconds", 3) * 20);
        Location c = p.getLocation().add(0, 0.2, 0);
        Fx.soundAt(c, Sound.BLOCK_GLASS_BREAK, 1f, 0.7f);
        Fx.soundAt(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 1f);
        new BukkitRunnable() {
            double r = 0.5;

            @Override
            public void run() {
                if (r > radius) {
                    cancel();
                    return;
                }
                Fx.ring(c, r, Particle.SNOWFLAKE, (int) (r * 10));
                Fx.dustRing(c.clone().add(0, 0.3, 0), r, Color.fromRGB(170, 220, 255), (int) (r * 6));
                r += 1;
            }
        }.runTaskTimer(WB.plugin, 0, 1);
        for (LivingEntity le : Combat.around(p, c, radius)) {
            Combat.damage(p, le, damage);
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, slowTicks, 3, false, true));
            le.setFreezeTicks(Math.min(le.getMaxFreezeTicks(), le.getFreezeTicks() + 80));
            Fx.particle(le.getLocation().add(0, 1, 0), Particle.SNOWFLAKE, 10, 0.3, 0.02);
        }
        return true;
    }

    // NATURE: heal over time for the caster and nearby allies (capped).
    private static boolean naturesEmbrace(Player p, MagicService.SpellDef d, double power) {
        double radius = d.p("radius", 6);
        double total = Math.min(d.p("max-heal", 14), d.p("heal", 8) * power);
        int pulses = 5;
        List<Player> targets = new ArrayList<>();
        targets.add(p);
        for (Entity e : p.getNearbyEntities(radius, radius, radius)) {
            if (e instanceof Player other && targets.size() < 6) targets.add(other);
        }
        Fx.soundAt(p.getLocation(), Sound.BLOCK_AZALEA_LEAVES_PLACE, 1f, 1f);
        Fx.soundAt(p.getLocation(), Sound.ENTITY_ALLAY_AMBIENT_WITH_ITEM, 0.7f, 1.2f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ >= pulses) {
                    cancel();
                    return;
                }
                for (Player tp : targets) {
                    if (!tp.isOnline() || tp.isDead()) continue;
                    AttributeInstance max = tp.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                    double cap = max == null ? 20 : max.getValue();
                    tp.setHealth(Math.min(cap, tp.getHealth() + total / pulses));
                    Fx.particle(tp.getLocation().add(0, 1, 0), Particle.VILLAGER_HAPPY, 6, 0.4, 0);
                    Fx.particle(tp.getLocation().add(0, 2, 0), Particle.HEART, 1, 0.2, 0);
                }
                Fx.dustRing(p.getLocation().add(0, 0.1, 0), radius * (t / (double) pulses), Color.fromRGB(80, 200, 90), 20);
            }
        }.runTaskTimer(WB.plugin, 0, 10);
        if (targets.size() > 1) WB.skills.feedback(p, "&aNature's Embrace: " + targets.size() + "명 치유");
        return true;
    }

    // STORM: chains between nearby targets with decaying damage.
    private static boolean chainLightning(Player p, MagicService.SpellDef d, double power) {
        LivingEntity first = Combat.lookTarget(p, d.p("range", 20));
        if (first == null) {
            WB.skills.feedback(p, "&c대상이 없습니다. (조준 필요)");
            return false;
        }
        int jumps = (int) d.p("jumps", 4);
        double damage = d.p("damage", 7) * power, decay = d.p("decay", 0.75), hop = d.p("hop-range", 6);
        Set<Entity> hit = new HashSet<>();
        Location from = p.getEyeLocation();
        LivingEntity cur = first;
        int n = 0;
        while (cur != null && n <= jumps) {
            Location to = cur.getLocation().add(0, cur.getHeight() / 2, 0);
            zigzag(from, to);
            Combat.damage(p, cur, damage);
            Fx.particle(to, Particle.ELECTRIC_SPARK, 20, 0.3, 0.2);
            hit.add(cur);
            damage *= decay;
            from = to;
            n++;
            LivingEntity next = null;
            double best = hop * hop;
            for (Entity e : cur.getNearbyEntities(hop, hop, hop)) {
                if (hit.contains(e) || !Combat.canHarm(p, e)) continue;
                double ds = e.getLocation().distanceSquared(cur.getLocation());
                if (ds < best) {
                    best = ds;
                    next = (LivingEntity) e;
                }
            }
            cur = next;
        }
        Fx.soundAt(first.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.4f);
        Fx.soundAt(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.5f, 1.6f);
        WB.skills.feedback(p, "&bChain Lightning: " + hit.size() + "개 대상 적중");
        return true;
    }

    private static void zigzag(Location a, Location b) {
        Vector diff = b.toVector().subtract(a.toVector());
        int segments = Math.max(2, (int) (diff.length() / 1.5));
        Location prev = a.clone();
        for (int i = 1; i <= segments; i++) {
            Location next = a.clone().add(diff.clone().multiply(i / (double) segments));
            if (i < segments) next.add((Math.random() - 0.5) * 0.6, (Math.random() - 0.5) * 0.6, (Math.random() - 0.5) * 0.6);
            Fx.dustLine(prev, next, Color.fromRGB(180, 220, 255), 0.8f, 0.25);
            prev = next;
        }
    }

    // EARTH: protective stone skin.
    private static boolean stoneskin(Player p, MagicService.SpellDef d, double power) {
        int ticks = (int) (d.p("seconds", 8) * 20 * Math.min(1.5, power));
        p.addPotionEffect(new PotionEffect(PotionEffectType.DAMAGE_RESISTANCE, ticks, (int) d.p("amplifier", 1), false, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, ticks, 0, false, true));
        p.getWorld().spawnParticle(Particle.BLOCK_CRACK, p.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, Material.STONE.createBlockData());
        Fx.soundAt(p.getLocation(), Sound.BLOCK_STONE_PLACE, 1f, 0.6f);
        Fx.soundAt(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 0.8f);
        return true;
    }

    // RADIANCE: holy pulse - damages undead, heals and purifies allies.
    private static boolean radiantPulse(Player p, MagicService.SpellDef d, double power) {
        double radius = d.p("radius", 7), damage = d.p("undead-damage", 9) * power, heal = Math.min(6, d.p("heal", 3) * power);
        Location c = p.getLocation().add(0, 1, 0);
        Fx.particle(c, Particle.END_ROD, 50, radius / 2, 0.05);
        Fx.dustRing(p.getLocation().add(0, 0.2, 0), radius, Color.fromRGB(255, 240, 150), 50);
        Fx.soundAt(c, Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.6f);
        int undead = 0;
        for (LivingEntity le : Combat.around(p, c, radius)) {
            if (le.getCategory() == EntityCategory.UNDEAD) {
                Combat.damage(p, le, damage);
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, false, false));
                undead++;
            }
        }
        for (Entity e : p.getNearbyEntities(radius, radius, radius)) {
            if (e instanceof Player ally) purify(ally, heal);
        }
        purify(p, heal);
        WB.skills.feedback(p, "&eRadiant Pulse: 언데드 " + undead + "체 정화");
        return true;
    }

    private static void purify(Player t, double heal) {
        for (PotionEffectType type : NEGATIVE) t.removePotionEffect(type);
        AttributeInstance max = t.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        t.setHealth(Math.min(max == null ? 20 : max.getValue(), t.getHealth() + heal));
        Fx.particle(t.getLocation().add(0, 1.5, 0), Particle.WAX_OFF, 8, 0.3, 0.5);
    }

    // SHADOW: step behind a target and vanish briefly.
    private static boolean shadowStep(Player p, MagicService.SpellDef d, double power) {
        LivingEntity target = Combat.lookTarget(p, d.p("range", 15));
        if (target == null) {
            WB.skills.feedback(p, "&c대상이 없습니다. (조준 필요)");
            return false;
        }
        Vector back = target.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 1e-4) back = new Vector(0, 0, 1);
        Location behind = target.getLocation().subtract(back.normalize().multiply(1.5));
        Location safe = findSafe(behind.add(0, 0.5, 0));
        if (safe == null) safe = findSafe(target.getLocation().add(0, 0.5, 0));
        if (safe == null) {
            WB.skills.feedback(p, "&c이동할 공간이 없습니다.");
            return false;
        }
        Location look = safe.clone();
        look.setDirection(target.getLocation().toVector().subtract(safe.toVector()));
        Fx.particle(p.getLocation().add(0, 1, 0), Particle.SQUID_INK, 20, 0.3, 0.05);
        p.teleport(look);
        p.setFallDistance(0);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, (int) (d.p("invis-seconds", 3) * 20), 0, false, false));
        if (!(target instanceof Player)) target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0));
        Combat.damage(p, target, d.p("damage", 4) * power);
        Fx.particle(look.clone().add(0, 1, 0), Particle.SMOKE_LARGE, 20, 0.3, 0.02);
        Fx.soundAt(look, Sound.ENTITY_PHANTOM_BITE, 1f, 0.7f);
        return true;
    }

    // FIRE (advanced): delayed meteor at the aimed location.
    private static boolean meteorStrike(Player p, MagicService.SpellDef d, double power) {
        Location target = Combat.lookPoint(p, d.p("range", 30));
        double radius = d.p("radius", 4), damage = d.p("damage", 16) * power;
        Location sky = target.clone().add(-4, 18, -4);
        Fx.soundAt(target, Sound.ENTITY_GHAST_WARN, 0.8f, 0.6f);
        new BukkitRunnable() {
            int t = 0;
            final int total = 24;

            @Override
            public void run() {
                if (t >= total) {
                    Fx.particle(target, Particle.EXPLOSION_HUGE, 1, 0, 0);
                    Fx.particle(target, Particle.FLAME, 120, radius / 2, 0.15);
                    Fx.particle(target, Particle.LAVA, 20, radius / 2, 0);
                    Fx.soundAt(target, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.7f);
                    for (LivingEntity le : Combat.around(p, target, radius)) {
                        Combat.damage(p, le, damage);
                        le.setFireTicks(100);
                        le.setVelocity(le.getLocation().toVector().subtract(target.toVector()).normalize().multiply(0.8).setY(0.5));
                    }
                    cancel();
                    return;
                }
                Fx.dustRing(target.clone().add(0, 0.1, 0), radius * (1 - t / (double) total) + 0.3, Color.fromRGB(255, 80, 0), 16);
                Location m = sky.clone().add(target.toVector().subtract(sky.toVector()).multiply(t / (double) total));
                Fx.particle(m, Particle.FLAME, 20, 0.4, 0.02);
                Fx.particle(m, Particle.SMOKE_LARGE, 6, 0.3, 0.02);
                t++;
            }
        }.runTaskTimer(WB.plugin, 0, 1);
        return true;
    }
}
