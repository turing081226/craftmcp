package local.craftmcp.wildbound.core;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Fluent item builder for GUI icons and custom items. */
public final class Items {
    private final ItemStack item;
    private final ItemMeta meta;
    private final List<String> lore = new ArrayList<>();

    private Items(Material m, int amount) {
        this.item = new ItemStack(m == null || m.isAir() ? Material.BARRIER : m, Math.max(1, Math.min(64, amount)));
        this.meta = item.getItemMeta();
    }

    public static Items of(Material m) { return new Items(m, 1); }

    public static Items of(Material m, int amount) { return new Items(m, amount); }

    public static Material material(String name, Material def) {
        if (name == null) return def;
        Material m = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
        return m == null ? def : m;
    }

    public Items name(String name) {
        if (meta != null) meta.setDisplayName(Text.c("&r" + name));
        return this;
    }

    public Items lore(String... lines) {
        for (String l : lines) lore.add(Text.c(l));
        return this;
    }

    public Items lore(List<String> lines) {
        for (String l : lines) lore.add(Text.c(l));
        return this;
    }

    public Items amount(int a) {
        item.setAmount(Math.max(1, Math.min(64, a)));
        return this;
    }

    public Items glow(boolean on) {
        if (on && meta != null) {
            meta.addEnchant(Enchantment.LUCK, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        return this;
    }

    public Items hideAll() {
        if (meta != null) meta.addItemFlags(ItemFlag.values());
        return this;
    }

    public Items tag(NamespacedKey key, String value) {
        if (meta != null) meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
        return this;
    }

    public Items model(int data) {
        if (meta != null) meta.setCustomModelData(data);
        return this;
    }

    public ItemStack build() {
        if (meta != null) {
            if (!lore.isEmpty()) meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static String describe(ItemStack stack) {
        if (stack == null) return "없음";
        ItemMeta m = stack.getItemMeta();
        String n = m != null && m.hasDisplayName() ? m.getDisplayName() : Text.pretty(stack.getType().name());
        return n + Text.c("&7 x" + stack.getAmount());
    }

    public static List<String> lines(String... s) { return new ArrayList<>(Arrays.asList(s)); }
}
