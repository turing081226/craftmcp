package local.craftmcp.wildbound.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Routes inventory events to {@link Menu}s. Every click is cancelled by default (no item can be taken
 * from a menu) and clicks are rate-limited to stop macro spam from triggering actions twice.
 */
public final class MenuListener implements Listener {
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private static final long MIN_INTERVAL_MS = 120;

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        if (!menu.allowItemMovement()) e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < MIN_INTERVAL_MS) {
            e.setCancelled(true);
            return;
        }
        lastClick.put(p.getUniqueId(), now);
        if (e.getRawSlot() >= 0 && e.getRawSlot() < top.getSize()) menu.handleClick(e);
        else if (e.getRawSlot() >= top.getSize()) menu.handleBottomClick(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        if (!menu.allowItemMovement()) {
            e.setCancelled(true);
            return;
        }
        for (int slot : e.getRawSlots()) {
            if (slot < top.getSize()) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Menu menu) menu.onClose();
    }

    public void forget(UUID id) { lastClick.remove(id); }
}
