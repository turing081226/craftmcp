package local.craftmcp.presentation;

import org.bukkit.GameMode;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Keeps the auditorium intact, handles the remote control and players joining mid-presentation. */
final class HallListener implements Listener {
    private final Presentation presentation;
    private final Hall hall;

    HallListener(Presentation presentation, Hall hall) {
        this.presentation = presentation;
        this.hall = hall;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        presentation.onJoin(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !presentation.isRemote(e.getItem())) return;
        e.setCancelled(true);
        Action a = e.getAction();
        if (a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK) presentation.next(e.getPlayer());
        else if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) presentation.prev(e.getPlayer());
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (presentation.isRemote(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        if (hall.isHall(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) {
        if (hall.isHall(e.getBlock().getWorld()) && !canBuild(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onHangingBreak(HangingBreakEvent e) {
        if (hall.isHall(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFrameUse(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof ItemFrame && hall.isHall(e.getRightClicked().getWorld())) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND && presentation.isRemote(e.getPlayer().getInventory().getItemInMainHand())) presentation.next(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFrameHit(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof ItemFrame && hall.isHall(e.getEntity().getWorld())) {
            e.setCancelled(true);
            if (e.getDamager() instanceof Player p && presentation.isRemote(p.getInventory().getItemInMainHand())) presentation.prev(p);
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player && hall.isHall(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent e) {
        if (hall.isHall(e.getEntity().getWorld())) e.setCancelled(true);
    }

    private static boolean canBuild(Player p) {
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("presentationhall.build");
    }
}
