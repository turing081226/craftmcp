package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Generic yes/no confirmation for purchases and destructive actions. */
public final class ConfirmMenu extends Menu {
    private final String question;
    private final ItemStack subject;
    private final Runnable onYes;
    private boolean used;

    public ConfirmMenu(Player player, Menu parent, String question, ItemStack subject, Runnable onYes) {
        super(player, parent);
        this.question = question;
        this.subject = subject;
        this.onYes = onYes;
    }

    @Override
    protected String title() { return "&8확인: " + question; }

    @Override
    protected int rows() { return 3; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        if (subject != null) set(13, subject, null);
        set(11, Items.of(Material.LIME_CONCRETE).name("&a확인").lore("&7" + question).build(), c -> {
            if (used) return;
            used = true;
            onYes.run();
            if (parent != null) parent.open();
            else player.closeInventory();
        });
        set(15, Items.of(Material.RED_CONCRETE).name("&c취소").build(), c -> {
            if (parent != null) parent.open();
            else player.closeInventory();
        });
    }
}
