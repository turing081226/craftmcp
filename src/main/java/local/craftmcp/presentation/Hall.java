package local.craftmcp.presentation;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemFrame;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;

/**
 * The auditorium ("시청각실"): a closed room in a void world with a 16 x 9 map-art screen on the
 * north wall, a stage in front of it and raised rows of seats facing the screen.
 *
 * <pre>
 *   z=0   front wall (screen frames hang on it at z=1, x=-8..7, y=68..76)
 *   z=1-5 stage
 *   z=9-24 eight rows of seats, every two rows one block higher
 *   z=25-30 back platform
 * </pre>
 */
final class Hall {
    static final int FLOOR_Y = 64;
    private static final int X0 = -15, X1 = 14, Z0 = 0, Z1 = 31, TOP = FLOOR_Y + 16;
    private static final int SCREEN_X = -8, SCREEN_TOP = FLOOR_Y + 12, SCREEN_Z = 1;
    private static final int ROWS = 8, ROW_Z = 9;

    private final PresentationHallPlugin plugin;
    private final File dataFile;

    Hall(PresentationHallPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "hall.yml");
    }

    String worldName() {
        return plugin.getConfig().getString("world", "presentation_hall");
    }

    World world() {
        return Bukkit.getWorld(worldName());
    }

    boolean isHall(World w) {
        return w != null && w.getName().equals(worldName());
    }

    /** On startup: if the hall was built before, load its world and reattach the screen renderers. */
    void loadIfBuilt(Presentation presentation) {
        List<Integer> ids = savedMapIds();
        if (ids.size() != SlideDeck.TILES_X * SlideDeck.TILES_Y) return;
        World w = openWorld();
        if (w == null || !attach(ids, presentation)) plugin.getLogger().warning("Saved screen maps are missing; the hall will be rebuilt on /present start.");
    }

    /** Makes sure the hall exists and its screen shows {@code presentation}. Builds it if needed. */
    World ensure(Presentation presentation) {
        World w = openWorld();
        List<Integer> ids = savedMapIds();
        if (ids.size() == SlideDeck.TILES_X * SlideDeck.TILES_Y && attach(ids, presentation)) return w;
        build(w, presentation);
        return w;
    }

    /** Clears the room area and builds everything again, including new screen maps. */
    void build(World w, Presentation presentation) {
        for (ItemFrame f : w.getEntitiesByClass(ItemFrame.class)) f.remove();
        buildRoom(w);
        List<Integer> ids = buildScreen(w, presentation);
        YamlConfiguration data = new YamlConfiguration();
        data.set("world", w.getName());
        data.set("maps", ids);
        try {
            data.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Cannot save " + dataFile + ": " + e.getMessage());
        }
        plugin.getLogger().info("Built the auditorium in world '" + w.getName() + "' with " + ids.size() + " screen maps.");
    }

    /** Seats ordered from the best view (front-centre) outwards; each faces the screen centre. */
    List<Location> seats(World w) {
        List<Location> seats = new ArrayList<>();
        for (int i = 0; i < ROWS; i++) {
            int z = ROW_Z + 2 * i + 1, y = FLOOR_Y + 1 + i / 2;
            for (int x = X0 + 2; x <= X1 - 2; x++) {
                if (x == -1 || x == 0) continue; // centre aisle
                seats.add(facingScreen(new Location(w, x + 0.5, y + 0.5, z + 0.5)));
            }
        }
        seats.sort(Comparator.comparingDouble((Location l) -> l.getZ()).thenComparingDouble(l -> Math.abs(l.getX())));
        // Start from the third row: the front rows look up at the screen too steeply.
        List<Location> ordered = new ArrayList<>();
        int perRow = seats.size() / ROWS;
        for (int i = 2 * perRow; i < seats.size(); i++) ordered.add(seats.get(i));
        ordered.addAll(seats.subList(0, 2 * perRow));
        return ordered;
    }

    /** Stage-right spot next to the lectern, turned towards the screen. */
    Location presenterSpot(World w) {
        return facingScreen(new Location(w, 10.5, FLOOR_Y + 2, 5.5));
    }

    private Location facingScreen(Location l) {
        double cx = SCREEN_X + SlideDeck.TILES_X / 2.0, cy = SCREEN_TOP - SlideDeck.TILES_Y / 2.0 + 1, cz = SCREEN_Z;
        double dx = cx - l.getX(), dy = cy - (l.getY() + 1.62), dz = cz - l.getZ();
        l.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        l.setPitch((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        return l;
    }

    /** Loads the hall world (creating an empty one if needed) and applies its fixed settings. */
    World openWorld() {
        World w = world();
        if (w == null) {
            w = new WorldCreator(worldName()).generator(new VoidGenerator()).generateStructures(false).createWorld();
            if (w == null) throw new IllegalStateException("cannot create world " + worldName());
        }
        w.setKeepSpawnInMemory(false); // only the hall's few chunks need to stay loaded while in use
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setTime(6000);
        w.setStorm(false);
        w.setDifficulty(Difficulty.PEACEFUL);
        w.setSpawnLocation(0, FLOOR_Y + 4, 27);
        return w;
    }

    private List<Integer> savedMapIds() {
        if (!dataFile.isFile()) return List.of();
        YamlConfiguration data = YamlConfiguration.loadConfiguration(dataFile);
        if (!worldName().equals(data.getString("world"))) return List.of();
        return data.getIntegerList("maps");
    }

    @SuppressWarnings("deprecation")
    private boolean attach(List<Integer> ids, Presentation presentation) {
        for (int i = 0; i < ids.size(); i++) {
            MapView view = Bukkit.getMap(ids.get(i));
            if (view == null) return false;
            prepare(view, i % SlideDeck.TILES_X, i / SlideDeck.TILES_X, presentation);
        }
        return true;
    }

    private static void prepare(MapView view, int tx, int ty, Presentation presentation) {
        view.getRenderers().forEach(view::removeRenderer);
        view.setTrackingPosition(false);
        view.setUnlimitedTracking(false);
        view.setLocked(true);
        view.addRenderer(new ScreenTile(tx, ty, presentation));
    }

    /** Hangs 16 x 9 glowing, invisible, fixed item frames on the front wall; row 0 is the top row. */
    private List<Integer> buildScreen(World w, Presentation presentation) {
        List<Integer> ids = new ArrayList<>();
        for (int ty = 0; ty < SlideDeck.TILES_Y; ty++) {
            for (int tx = 0; tx < SlideDeck.TILES_X; tx++) {
                MapView view = Bukkit.createMap(w);
                prepare(view, tx, ty, presentation);
                ItemStack map = new ItemStack(Material.FILLED_MAP);
                MapMeta meta = (MapMeta) map.getItemMeta();
                meta.setMapView(view);
                map.setItemMeta(meta);
                Location at = new Location(w, SCREEN_X + tx, SCREEN_TOP - ty, SCREEN_Z);
                w.spawn(at, GlowItemFrame.class, frame -> {
                    frame.setFacingDirection(BlockFace.SOUTH, true);
                    frame.setItem(map, false);
                    frame.setVisible(false);
                    frame.setFixed(true);
                    frame.setInvulnerable(true);
                    frame.setPersistent(true);
                });
                ids.add(view.getId());
            }
        }
        return ids;
    }

    private void buildRoom(World w) {
        BlockData air = Material.AIR.createBlockData();
        for (int x = X0; x <= X1; x++) for (int z = Z0; z <= Z1; z++) for (int y = FLOOR_Y; y <= TOP; y++) {
            boolean shell = x == X0 || x == X1 || z == Z0 || z == Z1 || y == FLOOR_Y || y == TOP;
            set(w, x, y, z, shell ? shellBlock(x, y, z).createBlockData() : air);
        }
        // Screen surround: light quartz border on the black front wall.
        for (int x = SCREEN_X - 1; x <= SCREEN_X + SlideDeck.TILES_X; x++) {
            set(w, x, SCREEN_TOP + 1, Z0, Material.SMOOTH_QUARTZ);
            set(w, x, SCREEN_TOP - SlideDeck.TILES_Y, Z0, Material.SMOOTH_QUARTZ);
        }
        for (int y = SCREEN_TOP - SlideDeck.TILES_Y; y <= SCREEN_TOP + 1; y++) {
            set(w, SCREEN_X - 1, y, Z0, Material.SMOOTH_QUARTZ);
            set(w, SCREEN_X + SlideDeck.TILES_X, y, Z0, Material.SMOOTH_QUARTZ);
        }
        // Stage with steps down to the audience and a lectern at stage right.
        for (int x = X0 + 1; x < X1; x++) {
            for (int z = 1; z <= 5; z++) set(w, x, FLOOR_Y + 1, z, Material.POLISHED_DEEPSLATE);
            set(w, x, FLOOR_Y + 1, 6, Bukkit.createBlockData("minecraft:polished_deepslate_stairs[facing=north]"));
        }
        set(w, 10, FLOOR_Y + 2, 4, Bukkit.createBlockData("minecraft:lectern[facing=south]"));
        // Audience floor and raised rows.
        for (int x = X0 + 1; x < X1; x++) for (int z = 7; z < Z1; z++) set(w, x, FLOOR_Y, z, Material.SPRUCE_PLANKS);
        for (int i = 0; i < ROWS; i++) {
            int h = i / 2;
            for (int x = X0 + 1; x < X1; x++) {
                for (int z = ROW_Z + 2 * i; z <= ROW_Z + 2 * i + 1; z++) for (int y = FLOOR_Y + 1; y <= FLOOR_Y + h; y++) set(w, x, y, z, Material.SPRUCE_PLANKS);
                int seatY = FLOOR_Y + 1 + h, seatZ = ROW_Z + 2 * i + 1;
                if (x != -1 && x != 0 && x >= X0 + 2 && x <= X1 - 2) set(w, x, seatY, seatZ, Bukkit.createBlockData("minecraft:dark_oak_stairs[facing=south]"));
            }
        }
        int backH = (ROWS - 1) / 2;
        for (int x = X0 + 1; x < X1; x++) for (int z = ROW_Z + 2 * ROWS; z < Z1; z++) for (int y = FLOOR_Y + 1; y <= FLOOR_Y + backH; y++) set(w, x, y, z, Material.SPRUCE_PLANKS);
        // Centre aisle carpet.
        for (int i = 0; i < ROWS; i++) for (int x = -1; x <= 0; x++) for (int z = ROW_Z + 2 * i; z <= ROW_Z + 2 * i + 1; z++) set(w, x, FLOOR_Y + 1 + i / 2, z, Material.RED_CARPET);
    }

    private static Material shellBlock(int x, int y, int z) {
        if (y == FLOOR_Y) return Material.POLISHED_DEEPSLATE;
        if (y == TOP) return (Math.floorMod(x, 4) == 1 && Math.floorMod(z, 4) == 2) ? Material.SEA_LANTERN : Material.DARK_OAK_PLANKS;
        if (z == Z0) return Material.BLACK_CONCRETE;
        if ((x == X0 || x == X1) && Math.floorMod(z, 6) == 3) return Material.STRIPPED_DARK_OAK_LOG;
        if ((x == X0 || x == X1) && y == FLOOR_Y + 9 && Math.floorMod(z, 6) == 0) return Material.SEA_LANTERN;
        return Material.DARK_OAK_PLANKS;
    }

    private static void set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
    }

    private static void set(World w, int x, int y, int z, BlockData d) {
        w.getBlockAt(x, y, z).setBlockData(d, false);
    }
}
