package local.craftmcp.wildbound.gui;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Base class for every Wildbound chest GUI. Subclasses implement {@link #build()} with
 * {@link #set(int, ItemStack, Consumer)}; the framework handles cancellation, back navigation,
 * pagination, refresh and error isolation. All data changes are delegated to services.
 */
public abstract class Menu implements InventoryHolder {
    public record Click(ClickType type, boolean shift, boolean right, boolean left) {}

    protected final Player player;
    protected final Menu parent;
    protected PlayerProfile prof;
    protected Inventory inv;
    protected int page = 0;
    private final Map<Integer, Consumer<Click>> handlers = new HashMap<>();

    protected Menu(Player player, Menu parent) {
        this.player = player;
        this.parent = parent;
    }

    protected abstract String title();

    protected int rows() { return 6; }

    protected abstract void build();

    @Override
    public Inventory getInventory() { return inv; }

    public Player player() { return player; }

    /** Opens on the next tick (safe to call from inside click handlers). */
    public void open() {
        Bukkit.getScheduler().runTask(WB.plugin, this::openNow);
    }

    public void openNow() {
        prof = WB.profiles.get(player);
        if (prof == null || !player.isOnline()) return;
        inv = Bukkit.createInventory(this, rows() * 9, Text.c(title()));
        render();
        player.openInventory(inv);
    }

    public void refresh() {
        if (inv == null) return;
        prof = WB.profiles.get(player);
        if (prof == null) return;
        render();
    }

    private void render() {
        handlers.clear();
        inv.clear();
        try {
            build();
        } catch (RuntimeException ex) {
            WB.plugin.getLogger().warning("Menu " + getClass().getSimpleName() + " failed to build: " + ex);
            ex.printStackTrace();
            set(rows() * 9 / 2, Items.of(Material.BARRIER).name("&c메뉴를 표시하는 중 오류가 발생했습니다").build(), null);
        }
        if (parent != null) back(rows() * 9 - 9);
        set(rows() * 9 - 1, Items.of(Material.OAK_DOOR).name("&c닫기").build(), c -> player.closeInventory());
    }

    protected void set(int slot, ItemStack item, Consumer<Click> handler) {
        if (slot < 0 || slot >= inv.getSize()) return;
        inv.setItem(slot, item);
        if (handler != null) handlers.put(slot, handler);
        else handlers.remove(slot);
    }

    protected void back(int slot) {
        set(slot, Items.of(Material.ARROW).name("&e← 뒤로").build(), c -> parent.open());
    }

    protected void fill(Material m) {
        ItemStack pane = Items.of(m).name(" ").build();
        for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null) inv.setItem(i, pane);
    }

    protected void border() {
        ItemStack pane = Items.of(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            int r = i / 9, c = i % 9;
            if (r == 0 || r == size / 9 - 1 || c == 0 || c == 8) inv.setItem(i, pane);
        }
    }

    /** Standard 28-slot content area inside a border (rows 1-4, columns 1-7). */
    protected static final int[] CONTENT = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43};

    protected <T> void paginate(List<T> items, int[] slots, Function<T, ItemStack> icon, BiConsumer<T, Click> onClick) {
        int per = slots.length;
        int pages = Math.max(1, (items.size() + per - 1) / per);
        if (page >= pages) page = pages - 1;
        if (page < 0) page = 0;
        for (int i = 0; i < per; i++) {
            int idx = page * per + i;
            if (idx >= items.size()) break;
            T t = items.get(idx);
            set(slots[i], icon.apply(t), onClick == null ? null : c -> onClick.accept(t, c));
        }
        int last = inv.getSize() - 9;
        if (page > 0) set(last + 3, Items.of(Material.SPECTRAL_ARROW).name("&e◀ 이전 페이지").lore("&7" + page + "/" + pages).build(), c -> {
            page--;
            refresh();
        });
        if (page < pages - 1) set(last + 5, Items.of(Material.SPECTRAL_ARROW).name("&e다음 페이지 ▶").lore("&7" + (page + 2) + "/" + pages).build(), c -> {
            page++;
            refresh();
        });
        if (pages > 1) set(last + 4, Items.of(Material.PAPER).name("&7페이지 " + (page + 1) + "/" + pages).build(), null);
    }

    /** Called by {@link MenuListener} for clicks in the top inventory. */
    public void handleClick(InventoryClickEvent e) {
        Consumer<Click> h = handlers.get(e.getRawSlot());
        if (h == null) return;
        Fx.click(player);
        try {
            h.accept(new Click(e.getClick(), e.isShiftClick(), e.isRightClick(), e.isLeftClick()));
        } catch (RuntimeException ex) {
            WB.plugin.getLogger().warning("Menu click failed in " + getClass().getSimpleName() + ": " + ex);
            ex.printStackTrace();
            Text.send(player, "&c처리 중 오류가 발생했습니다.");
        }
    }

    /** Bottom-inventory clicks; menus that accept items (trade, guild storage) override this. */
    public void handleBottomClick(InventoryClickEvent e) {}

    /** Whether the framework should leave the event uncancelled (only for item-holding menus). */
    public boolean allowItemMovement() { return false; }

    public void onClose() {}

    protected void message(String msg) { Text.send(player, msg); }
}
