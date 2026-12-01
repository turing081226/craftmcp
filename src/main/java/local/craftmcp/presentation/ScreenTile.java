package local.craftmcp.presentation;

import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/** Draws one 128 x 128 tile of the current slide; redraws only when the slide changes. */
final class ScreenTile extends MapRenderer {
    private final int tileX, tileY;
    private final Presentation presentation;
    private int drawn = -1;

    ScreenTile(int tileX, int tileY, Presentation presentation) {
        super(false); // same image for every player
        this.tileX = tileX;
        this.tileY = tileY;
        this.presentation = presentation;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void render(MapView map, MapCanvas canvas, Player player) {
        int version = presentation.version();
        if (version == drawn) return;
        byte[] px = presentation.pixels();
        byte black = presentation.black();
        int base = tileY * SlideDeck.TILE * SlideDeck.WIDTH + tileX * SlideDeck.TILE;
        for (int y = 0; y < SlideDeck.TILE; y++) {
            int row = base + y * SlideDeck.WIDTH;
            for (int x = 0; x < SlideDeck.TILE; x++) canvas.setPixel(x, y, px == null ? black : px[row + x]);
        }
        drawn = version;
    }
}
