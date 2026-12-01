package local.craftmcp.wildbound.listener;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.CustomItems;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Ability input: Sneak + F (swap hands) casts the selected ability; with an Arcane Focus in hand,
 * right-click casts and Sneak + right-click cycles the ability hotbar.
 */
public final class CastingListener implements Listener {

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!p.isSneaking()) return;
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null || prof.hotbar.isEmpty() || !prof.setting("sneak_cast", true)) return;
        e.setCancelled(true);
        WB.skills.castSelected(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onWand(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!CustomItems.is(e.getItem(), "arcane_focus")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        PlayerProfile prof = WB.profiles.get(p);
        if (prof == null) return;
        if (p.isSneaking()) WB.skills.cycle(p, prof);
        else WB.skills.castSelected(p);
    }
}
