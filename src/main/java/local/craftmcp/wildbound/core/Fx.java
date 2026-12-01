package local.craftmcp.wildbound.core;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Particle and sound helpers with a global budget multiplier to protect server performance. */
public final class Fx {
    public static double particleMultiplier = 1.0;

    private Fx() {}

    private static int n(int count) {
        return Math.max(1, (int) Math.round(count * particleMultiplier));
    }

    public static void sound(Player p, Sound s, float vol, float pitch) {
        p.playSound(p.getLocation(), s, vol, pitch);
    }

    public static void soundAt(Location l, Sound s, float vol, float pitch) {
        if (l.getWorld() != null) l.getWorld().playSound(l, s, vol, pitch);
    }

    public static void particle(Location l, Particle p, int count, double spread, double speed) {
        World w = l.getWorld();
        if (w != null) w.spawnParticle(p, l, n(count), spread, spread, spread, speed);
    }

    public static void particle(Location l, Particle p, int count, double dx, double dy, double dz, double speed) {
        World w = l.getWorld();
        if (w != null) w.spawnParticle(p, l, n(count), dx, dy, dz, speed);
    }

    public static void dust(Location l, Color c, float size, int count, double spread) {
        World w = l.getWorld();
        if (w != null) w.spawnParticle(Particle.REDSTONE, l, n(count), spread, spread, spread, 0, new Particle.DustOptions(c, size));
    }

    /** Particle visible only to one player (used for detection effects). */
    public static void privateParticle(Player p, Location l, Particle particle, int count, double spread) {
        p.spawnParticle(particle, l, n(count), spread, spread, spread, 0);
    }

    public static void privateDust(Player p, Location l, Color c, float size, int count) {
        p.spawnParticle(Particle.REDSTONE, l, n(count), 0.05, 0.05, 0.05, 0, new Particle.DustOptions(c, size));
    }

    public static void line(Location a, Location b, Particle p, double step) {
        if (a.getWorld() == null || !a.getWorld().equals(b.getWorld())) return;
        Vector dir = b.toVector().subtract(a.toVector());
        double len = dir.length();
        if (len < 0.01) return;
        dir.normalize().multiply(step);
        Location cur = a.clone();
        int steps = (int) Math.min(200, len / step);
        for (int i = 0; i < steps; i++) {
            a.getWorld().spawnParticle(p, cur, 1, 0, 0, 0, 0);
            cur.add(dir);
        }
    }

    public static void dustLine(Location a, Location b, Color c, float size, double step) {
        if (a.getWorld() == null || !a.getWorld().equals(b.getWorld())) return;
        Vector dir = b.toVector().subtract(a.toVector());
        double len = dir.length();
        if (len < 0.01) return;
        dir.normalize().multiply(step);
        Location cur = a.clone();
        Particle.DustOptions opt = new Particle.DustOptions(c, size);
        int steps = (int) Math.min(200, len / step);
        for (int i = 0; i < steps; i++) {
            a.getWorld().spawnParticle(Particle.REDSTONE, cur, 1, 0, 0, 0, 0, opt);
            cur.add(dir);
        }
    }

    public static void ring(Location center, double radius, Particle p, int points) {
        World w = center.getWorld();
        if (w == null) return;
        int pts = n(points);
        for (int i = 0; i < pts; i++) {
            double a = 2 * Math.PI * i / pts;
            w.spawnParticle(p, center.clone().add(Math.cos(a) * radius, 0, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }
    }

    public static void dustRing(Location center, double radius, Color c, int points) {
        World w = center.getWorld();
        if (w == null) return;
        int pts = n(points);
        Particle.DustOptions opt = new Particle.DustOptions(c, 1.2f);
        for (int i = 0; i < pts; i++) {
            double a = 2 * Math.PI * i / pts;
            w.spawnParticle(Particle.REDSTONE, center.clone().add(Math.cos(a) * radius, 0, Math.sin(a) * radius), 1, 0, 0, 0, 0, opt);
        }
    }

    public static void levelUp(Player p) {
        Location l = p.getLocation().add(0, 1, 0);
        particle(l, Particle.TOTEM, 40, 0.6, 0.3);
        dustRing(p.getLocation().add(0, 0.2, 0), 1.2, Color.fromRGB(255, 200, 40), 30);
        sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        sound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f);
    }

    public static void discovery(Player p) {
        Location l = p.getLocation().add(0, 2.2, 0);
        particle(l, Particle.END_ROD, 20, 0.5, 0.05);
        sound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        sound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.6f);
    }

    public static void success(Player p) { sound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f); }

    public static void error(Player p) { sound(p, Sound.ENTITY_VILLAGER_NO, 0.7f, 1f); }

    public static void click(Player p) { sound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.2f); }
}
