package local.craftmcp.wildbound.core;

import local.craftmcp.wildbound.WB;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashSet;
import java.util.Set;

/** Tracks short-lived visual entities so they are always removed (also on plugin disable). */
public final class TempEntities {
    private static final Set<Entity> tracked = new HashSet<>();

    private TempEntities() {}

    public static <T extends Entity> T track(T e, long lifeTicks) {
        e.setPersistent(false);
        e.getPersistentDataContainer().set(Keys.EVENT_ENTITY, PersistentDataType.STRING, "static");
        tracked.add(e);
        if (lifeTicks > 0) {
            Bukkit.getScheduler().runTaskLater(WB.plugin, () -> remove(e), lifeTicks);
        }
        return e;
    }

    public static void remove(Entity e) {
        tracked.remove(e);
        if (e.isValid()) e.remove();
    }

    public static void removeAll() {
        for (Entity e : tracked) if (e.isValid()) e.remove();
        tracked.clear();
    }

    public static int count() { return tracked.size(); }
}
