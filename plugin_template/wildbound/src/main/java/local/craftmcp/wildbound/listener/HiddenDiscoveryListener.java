package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.discovery.DiscoveryService;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.progression.Activity;
import local.craftmcp.wildbound.progression.ActivityService;
import local.craftmcp.wildbound.progression.ActivityType;
import org.bukkit.Bukkit;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityResurrectEvent;

/** Hidden discoveries triggered by special actions (see discoveries.yml "hidden"). */
public final class HiddenDiscoveryListener implements Listener, ActivityService.Subscriber {

    private static void hidden(Player p, String id) {
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        DiscoveryService.Hidden h = WB.discoveries.hidden().get(id);
        WB.discoveries.discover(prof, p, "hidden:" + id, h == null ? id : h.name(), "HIDDEN");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLightning(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getCause() != EntityDamageEvent.DamageCause.LIGHTNING) return;
        Bukkit.getScheduler().runTaskLater(WB.plugin, () -> {
            if (p.isOnline() && !p.isDead()) hidden(p, "lightning_survivor");
        }, 20);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        if (e.getEntity() instanceof Player p) hidden(p, "totem_saved");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        hidden(e.getEnchanter(), "first_enchant");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBossKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k == null) return;
        if (e.getEntityType() == EntityType.ENDER_DRAGON) hidden(k, "dragon_slayer");
        else if (e.getEntityType() == EntityType.WITHER) hidden(k, "wither_slayer");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWarden(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Player p && e.getDamager().getType() == EntityType.WARDEN) hidden(p, "warden_witness");
        else if (e.getDamager() instanceof Player p && e.getEntity().getType() == EntityType.WARDEN) hidden(p, "warden_witness");
    }

    @Override
    public void onActivity(Player p, PlayerProfile prof, Activity a) {
        if (p == null) return;
        if (a.type() == ActivityType.FISH && WB.stats.conditions(p).contains("NIGHT")) hidden(p, "night_fisher");
        else if (a.type() == ActivityType.VILLAGER_TRADE) hidden(p, "villager_friend");
        else if (a.type() == ActivityType.CAST && WB.events.isEclipse()) hidden(p, "eclipse_witness");
        else if (a.type() == ActivityType.EXPLORE && p.getLocation().getY() > p.getWorld().getMaxHeight() - 30) hidden(p, "high_altitude");
    }
}
