package local.craftmcp.wildbound.guild;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Text;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** Permission checks for the shared guild storage: recruits may deposit but not withdraw. */
public final class GuildStorageListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof GuildService.Storage s)) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Guild g = WB.guilds.get(s.guild().id);
        if (g == null || g.member(p.getUniqueId()) == null) {
            e.setCancelled(true);
            p.closeInventory();
            return;
        }
        if (WB.guilds.canTakeFromStorage(p, g)) return;
        boolean top = e.getRawSlot() < e.getView().getTopInventory().getSize();
        InventoryAction a = e.getAction();
        boolean taking = (top && (a.name().startsWith("PICKUP") || a == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || a == InventoryAction.HOTBAR_SWAP || a == InventoryAction.HOTBAR_MOVE_AND_READD || a == InventoryAction.SWAP_WITH_CURSOR))
                || a == InventoryAction.COLLECT_TO_CURSOR;
        if (taking) {
            e.setCancelled(true);
            Text.send(p, "&c수습 길드원은 창고에서 아이템을 꺼낼 수 없습니다. (기여도 100 이상 시 승급)");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        // dragging only places items, which every member may do
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof GuildService.Storage s) WB.guilds.storageClosed(s);
    }
}
