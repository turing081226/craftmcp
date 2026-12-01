package local.craftmcp.morph;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * The hotbar item given while morphed. Right-clicking with it fires the selected attack; it also makes
 * right-clicking in the air work, which the client never reports with an empty hand.
 * It cannot be dropped or moved into other containers and is removed when the morph ends.
 */
final class AbilityItems implements Listener {
    private final NamespacedKey key;

    AbilityItems(MobMorphPlugin plugin) {
        this.key = new NamespacedKey(plugin, "ability_item");
    }

    /** Puts the item in the first free hotbar slot (or slot 9, moving its item to the inventory). */
    boolean give(Player player, Disguise disguise) {
        PlayerInventory inventory = player.getInventory();
        int slot = -1;
        for (int i = 0; i < 9; i++) {
            if (isEmpty(inventory.getItem(i))) {
                slot = i;
                break;
            }
        }
        if (slot == -1) {
            int free = inventory.firstEmpty();
            if (free == -1) return false;
            inventory.setItem(free, inventory.getItem(8));
            slot = 8;
        }
        inventory.setItem(slot, create(disguise));
        inventory.setHeldItemSlot(slot);
        return true;
    }

    /** Re-labels the item after the selected attack changed. */
    void refresh(Player player, Disguise disguise) {
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            if (isAbilityItem(inventory.getItem(i))) inventory.setItem(i, create(disguise));
        }
    }

    void removeAll(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            if (isAbilityItem(inventory.getItem(i))) inventory.setItem(i, null);
        }
        if (isAbilityItem(player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    private ItemStack create(Disguise disguise) {
        ItemStack item = new ItemStack(iconFor(disguise.type));
        ItemMeta meta = item.getItemMeta();
        String mob = disguise.type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String selected = MobAbilities.selectedHelp(disguise);
        boolean twoAttacks = MobTraits.secondaryHelp(disguise.type) != null;
        String label = twoAttacks ? "Attack " + (disguise.selectedAbility + 1) + "/2: " : "Attack: ";
        meta.displayName(plain(mob + " - " + label + selected, NamedTextColor.GOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.keybind("key.use").color(NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false)
                .append(plain(": use this attack", NamedTextColor.GRAY)));
        if (twoAttacks) {
            lore.add(Component.keybind("key.swapOffhand").color(NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false)
                    .append(plain(" (swap-hands key): switch attack", NamedTextColor.GRAY)));
        }
        lore.add(Component.keybind("key.attack").color(NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false)
                .append(plain(": melee attack", NamedTextColor.GRAY)));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private static Component plain(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    /** The mob's spawn egg as an icon, or a nether star if it has none. */
    private static Material iconFor(EntityType type) {
        String name = switch (type) {
            case SNOWMAN -> "SNOW_GOLEM";
            case MUSHROOM_COW -> "MOOSHROOM";
            default -> type.name();
        };
        Material egg = Material.matchMaterial(name + "_SPAWN_EGG");
        return egg != null ? egg : Material.NETHER_STAR;
    }

    boolean isAbilityItem(ItemStack item) {
        if (isEmpty(item) || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private static boolean isEmpty(ItemStack item) {
        return item == null || item.getType() == Material.AIR;
    }

    // ------------------------------------------------------------- guards

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (isAbilityItem(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) {
            // Own inventory: moving it around is fine, throwing it out is not.
            if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
                if (isAbilityItem(event.getCurrentItem())) event.setCancelled(true);
            }
            return;
        }
        HumanEntity who = event.getWhoClicked();
        boolean involved = isAbilityItem(event.getCurrentItem()) || isAbilityItem(event.getCursor());
        if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            involved |= isAbilityItem(who.getInventory().getItem(event.getHotbarButton()));
        }
        if (involved) event.setCancelled(true); // never into chests, furnaces, ...
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING && isAbilityItem(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isAbilityItem);
    }

    /** Cleans up items left over if the server stopped while someone was morphed. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        removeAll(event.getPlayer());
    }
}
