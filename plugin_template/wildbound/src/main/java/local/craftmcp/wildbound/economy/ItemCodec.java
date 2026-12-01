package local.craftmcp.wildbound.economy;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Lossless ItemStack serialisation (Paper NBT bytes) for listings, mail and guild storage. */
public final class ItemCodec {
    private ItemCodec() {}

    public static byte[] encode(ItemStack it) {
        return it.serializeAsBytes();
    }

    public static ItemStack decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        return ItemStack.deserializeBytes(bytes);
    }

    public static String toBase64(ItemStack it) {
        return it == null || it.getType().isAir() ? "" : Base64.getEncoder().encodeToString(encode(it));
    }

    public static ItemStack fromBase64(String s) {
        if (s == null || s.isEmpty()) return null;
        return decode(Base64.getDecoder().decode(s));
    }

    public static List<String> toBase64List(ItemStack[] items) {
        List<String> out = new ArrayList<>();
        for (ItemStack it : items) out.add(it == null ? "" : toBase64(it));
        return out;
    }

    public static ItemStack[] fromBase64List(List<String> list, int size) {
        ItemStack[] out = new ItemStack[size];
        if (list == null) return out;
        for (int i = 0; i < Math.min(size, list.size()); i++) out[i] = fromBase64(list.get(i));
        return out;
    }
}
