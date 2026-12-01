package local.craftmcp.presentation;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

import org.bukkit.Bukkit;
import org.bukkit.map.MapPalette;
import org.bukkit.plugin.Plugin;

/**
 * Slide images converted to map-palette pixels for the {@value #WIDTH} x {@value #HEIGHT} screen.
 *
 * <p>Colour matching goes through a 6-bit-per-channel lookup table built once, so converting a
 * whole slide is a single pass over its pixels. Converted slides are kept in a small LRU cache.
 */
final class SlideDeck {
    static final int TILES_X = 16, TILES_Y = 9, TILE = 128;
    static final int WIDTH = TILES_X * TILE, HEIGHT = TILES_Y * TILE;

    private final Plugin plugin;
    private final File folder;
    private volatile List<File> files = List.of();
    private volatile byte[] lut;
    private final Map<Integer, byte[]> cache = Collections.synchronizedMap(new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, byte[]> eldest) {
            return size() > 4;
        }
    });

    SlideDeck(Plugin plugin, File folder) {
        this.plugin = plugin;
        this.folder = folder;
    }

    File folder() {
        return folder;
    }

    int size() {
        return files.size();
    }

    boolean ready() {
        return lut != null && !files.isEmpty();
    }

    /** Re-reads the slide folder (and builds the colour table once) off the main thread. */
    void reload(Runnable done) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (lut == null) lut = buildLookup();
            File[] found = folder.listFiles((dir, name) -> {
                String n = name.toLowerCase();
                return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg");
            });
            List<File> sorted = found == null ? List.of() : Arrays.stream(found).sorted().toList();
            cache.clear();
            files = sorted;
            Bukkit.getScheduler().runTask(plugin, done);
        });
    }

    /** Converts slide {@code index} (0-based) off the main thread and hands the pixels back on it. */
    void pixels(int index, Consumer<byte[]> callback) {
        byte[] cached = cache.get(index);
        if (cached != null) {
            callback.accept(cached);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            byte[] px = convert(index);
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(px));
        });
    }

    /** Warms the cache for a slide that will probably be shown next. */
    void preload(int index) {
        if (index < 0 || index >= size() || cache.containsKey(index)) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> convert(index));
    }

    byte black() {
        byte[] table = lut;
        return table == null ? 0 : table[0];
    }

    /** Writes how the slide looks after palette conversion (for checking colours and legibility). */
    @SuppressWarnings("deprecation")
    File writePreview(int index) throws IOException {
        byte[] px = convert(index);
        if (px == null) throw new IOException("slide " + (index + 1) + " is not available");
        BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < px.length; i++) out.setRGB(i % WIDTH, i / WIDTH, MapPalette.getColor(px[i]).getRGB() & 0xFFFFFF);
        File dir = new File(plugin.getDataFolder(), "preview");
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("cannot create " + dir);
        File file = new File(dir, String.format("slide-%02d.png", index + 1));
        ImageIO.write(out, "png", file);
        return file;
    }

    private byte[] convert(int index) {
        List<File> list = files;
        byte[] table = lut;
        if (table == null || index < 0 || index >= list.size()) return null;
        byte[] cached = cache.get(index);
        if (cached != null) return cached;
        try {
            BufferedImage src = ImageIO.read(list.get(index));
            if (src == null) throw new IOException("unsupported image");
            int[] rgb = fit(src).getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
            byte[] px = new byte[rgb.length];
            for (int i = 0; i < rgb.length; i++) {
                int c = rgb[i];
                px[i] = table[((c >> 18) & 0x3F) << 12 | ((c >> 10) & 0x3F) << 6 | ((c >> 2) & 0x3F)];
            }
            cache.put(index, px);
            return px;
        } catch (IOException e) {
            plugin.getLogger().warning("Cannot read slide " + list.get(index).getName() + ": " + e.getMessage());
            return null;
        }
    }

    /** Scales to the screen keeping the aspect ratio; unused space stays black. */
    private static BufferedImage fit(BufferedImage src) {
        if (src.getWidth() == WIDTH && src.getHeight() == HEIGHT) return src;
        BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        double k = Math.min((double) WIDTH / src.getWidth(), (double) HEIGHT / src.getHeight());
        int w = (int) Math.round(src.getWidth() * k), h = (int) Math.round(src.getHeight() * k);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, (WIDTH - w) / 2, (HEIGHT - h) / 2, w, h, null);
        g.dispose();
        return out;
    }

    @SuppressWarnings("deprecation")
    private static byte[] buildLookup() {
        byte[] table = new byte[1 << 18];
        for (int r = 0; r < 64; r++) for (int g = 0; g < 64; g++) for (int b = 0; b < 64; b++) {
            Color c = new Color(r << 2 | r >> 4, g << 2 | g >> 4, b << 2 | b >> 4);
            table[r << 12 | g << 6 | b] = MapPalette.matchColor(c);
        }
        return table;
    }
}
