package local.craftmcp.morph;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.entity.EntityType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

/** State of one morphed player, including everything needed to undo the morph. */
final class Disguise {
    final UUID owner;
    final EntityType type;
    final MobProfile profile;

    // Player state captured before morphing.
    boolean wasSilent;
    boolean hadAllowFlight;
    float oldFlySpeed;
    Double oldScale;

    /** Whether the player sees a copy of their mob (third-person view). */
    boolean showSelf;
    /** Client-only entity id/UUID of that copy; 0 when not shown. */
    int selfViewId;
    UUID selfViewUuid;

    /** True while a charged ability (sonic boom, guardian beam, ...) is in progress. */
    boolean busy;
    /** Attack fired by right-click: 0 = primary, 1 = secondary. Cycled with F. */
    int selectedAbility;
    long lastMeleeAt;
    final Map<String, Long> readyAt = new HashMap<>();
    final List<PotionEffect> addedEffects = new ArrayList<>();
    final List<BukkitTask> tasks = new ArrayList<>();

    int ambientCounter = -80;
    double stepDistance;
    org.bukkit.Location lastLocation;

    Disguise(UUID owner, MobProfile profile) {
        this.owner = owner;
        this.type = profile.type;
        this.profile = profile;
    }

    void cancelTasks() {
        for (BukkitTask task : tasks) task.cancel();
        tasks.clear();
        busy = false;
    }
}
