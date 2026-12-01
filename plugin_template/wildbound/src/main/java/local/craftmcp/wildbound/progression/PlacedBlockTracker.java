package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.core.Keys;
import org.bukkit.Chunk;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

/**
 * Remembers player-placed blocks in the chunk's persistent data (survives restarts) so that breaking
 * them again gives no mining / woodcutting XP - the classic place-and-break exploit.
 */
public final class PlacedBlockTracker {
    private static final int MAX_PER_CHUNK = 8192;

    private PlacedBlockTracker() {}

    static long pack(Block b) {
        return ((long) (b.getY() + 4096) << 8) | ((long) (b.getX() & 15) << 4) | (b.getZ() & 15);
    }

    public static void mark(Block b) {
        Chunk c = b.getChunk();
        PersistentDataContainer pdc = c.getPersistentDataContainer();
        long[] arr = pdc.get(Keys.PLACED, PersistentDataType.LONG_ARRAY);
        long key = pack(b);
        if (arr == null) arr = new long[0];
        for (long v : arr) if (v == key) return;
        if (arr.length >= MAX_PER_CHUNK) arr = Arrays.copyOfRange(arr, arr.length / 4, arr.length);
        long[] next = Arrays.copyOf(arr, arr.length + 1);
        next[arr.length] = key;
        pdc.set(Keys.PLACED, PersistentDataType.LONG_ARRAY, next);
    }

    public static boolean isPlaced(Block b) {
        long[] arr = b.getChunk().getPersistentDataContainer().get(Keys.PLACED, PersistentDataType.LONG_ARRAY);
        if (arr == null) return false;
        long key = pack(b);
        for (long v : arr) if (v == key) return true;
        return false;
    }

    /** Returns true if the block was player placed, and forgets it. */
    public static boolean consume(Block b) {
        PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
        long[] arr = pdc.get(Keys.PLACED, PersistentDataType.LONG_ARRAY);
        if (arr == null || arr.length == 0) return false;
        long key = pack(b);
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] != key) continue;
            long[] next = new long[arr.length - 1];
            System.arraycopy(arr, 0, next, 0, i);
            System.arraycopy(arr, i + 1, next, i, arr.length - i - 1);
            if (next.length == 0) pdc.remove(Keys.PLACED);
            else pdc.set(Keys.PLACED, PersistentDataType.LONG_ARRAY, next);
            return true;
        }
        return false;
    }
}
