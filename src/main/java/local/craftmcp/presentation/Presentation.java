package local.craftmcp.presentation;

import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * One running presentation: the current slide, who was brought into the hall, and where to send
 * them back. Return locations live in each player's persistent data, so players who were offline
 * when the presentation ended (or across a restart) are sent back the next time they join.
 */
final class Presentation {
    private final PresentationHallPlugin plugin;
    private final SlideDeck deck;
    private final Hall hall;
    private final NamespacedKey returnKey, modeKey, remoteKey;

    private boolean active;
    private int index;
    private int seatCursor;
    private volatile int version;
    private volatile byte[] pixels;

    Presentation(PresentationHallPlugin plugin, SlideDeck deck, Hall hall) {
        this.plugin = plugin;
        this.deck = deck;
        this.hall = hall;
        this.returnKey = new NamespacedKey(plugin, "return-location");
        this.modeKey = new NamespacedKey(plugin, "return-gamemode");
        this.remoteKey = new NamespacedKey(plugin, "remote");
    }

    boolean active() { return active; }
    int index() { return index; }
    int version() { return version; }
    byte[] pixels() { return pixels; }
    byte black() { return deck.black(); }

    void start(CommandSender sender) {
        if (!deck.ready()) {
            sender.sendMessage(Component.text("슬라이드를 준비하는 중입니다. 잠시 후 다시 시도하세요. (" + deck.folder().getPath() + ")", NamedTextColor.RED));
            return;
        }
        World w = hall.ensure(this);
        active = true;
        seatCursor = 0;
        show(0);
        Player presenter = sender instanceof Player p ? p : null;
        List<Location> seats = hall.seats(w);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p == presenter) continue;
            if (plugin.getConfig().getBoolean("gather-all-players", true)) seat(p, seats);
        }
        if (presenter != null) {
            bringIn(presenter, hall.presenterSpot(w));
            giveRemote(presenter);
        }
        Title title = Title.title(Component.text("발표를 시작합니다", NamedTextColor.YELLOW), Component.text("CraftMCP · 정보과학프로젝트", NamedTextColor.GRAY));
        for (Player p : w.getPlayers()) {
            p.showTitle(title);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.2f);
        }
        sender.sendMessage(Component.text("발표를 시작했습니다. 슬라이드 " + deck.size() + "장, 참가자 " + w.getPlayers().size() + "명.", NamedTextColor.GREEN));
    }

    void end(CommandSender sender) {
        if (!active) {
            if (sender != null) sender.sendMessage(Component.text("진행 중인 발표가 없습니다.", NamedTextColor.RED));
            return;
        }
        active = false;
        int returned = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (sendBack(p)) returned++;
        if (sender != null) sender.sendMessage(Component.text("발표를 마쳤습니다. " + returned + "명을 원래 위치로 보냈습니다.", NamedTextColor.GREEN));
    }

    void go(CommandSender sender, int target) {
        if (!active) {
            sender.sendMessage(Component.text("진행 중인 발표가 없습니다. /present start 로 시작하세요.", NamedTextColor.RED));
            return;
        }
        if (target < 0 || target >= deck.size()) {
            sender.sendMessage(Component.text("슬라이드 번호는 1부터 " + deck.size() + "까지입니다.", NamedTextColor.RED));
            return;
        }
        show(target);
    }

    void next(CommandSender sender) { go(sender, Math.min(index + 1, deck.size() - 1)); }
    void prev(CommandSender sender) { go(sender, Math.max(index - 1, 0)); }

    /** Switches the screen once the slide is converted; ignores results for slides no longer wanted. */
    private void show(int target) {
        index = target;
        deck.pixels(target, px -> {
            if (index != target) return;
            pixels = px;
            version++;
            announce();
        });
        deck.preload(target + 1);
        deck.preload(target - 1);
    }

    private void announce() {
        World w = hall.world();
        if (w == null || !plugin.getConfig().getBoolean("show-slide-number", true)) return;
        Component bar = Component.text((index + 1) + " / " + deck.size(), NamedTextColor.YELLOW);
        for (Player p : w.getPlayers()) {
            p.sendActionBar(bar);
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
        }
    }

    /** Called on join: send back players left in the hall, or bring latecomers in. */
    void onJoin(Player p) {
        boolean marked = p.getPersistentDataContainer().has(returnKey, PersistentDataType.STRING);
        if (!active) {
            if (marked || hall.isHall(p.getWorld())) Bukkit.getScheduler().runTask(plugin, () -> sendBack(p));
            return;
        }
        if (!marked && plugin.getConfig().getBoolean("join-during-presentation", true)) {
            World w = hall.world();
            if (w != null) Bukkit.getScheduler().runTask(plugin, () -> seat(p, hall.seats(w)));
        }
    }

    private void seat(Player p, List<Location> seats) {
        bringIn(p, seats.get(seatCursor++ % seats.size()));
    }

    private void bringIn(Player p, Location spot) {
        PersistentDataContainer data = p.getPersistentDataContainer();
        if (!data.has(returnKey, PersistentDataType.STRING) && !hall.isHall(p.getWorld())) {
            data.set(returnKey, PersistentDataType.STRING, encode(p.getLocation()));
            data.set(modeKey, PersistentDataType.STRING, p.getGameMode().name());
        }
        p.teleport(spot);
        if (plugin.getConfig().getBoolean("adventure-mode", true) && p.getGameMode() != GameMode.SPECTATOR) p.setGameMode(GameMode.ADVENTURE);
    }

    /** Restores location and game mode; falls back to the main world spawn if the old world is gone. */
    private boolean sendBack(Player p) {
        PersistentDataContainer data = p.getPersistentDataContainer();
        String loc = data.get(returnKey, PersistentDataType.STRING);
        String mode = data.get(modeKey, PersistentDataType.STRING);
        removeRemote(p);
        if (loc == null && !hall.isHall(p.getWorld())) return false;
        Location back = loc == null ? null : decode(loc);
        if (back == null) back = Bukkit.getWorlds().get(0).getSpawnLocation();
        p.teleport(back);
        if (mode != null) {
            try {
                p.setGameMode(GameMode.valueOf(mode));
            } catch (IllegalArgumentException ignored) {
                // unknown mode name: keep the current one
            }
        }
        data.remove(returnKey);
        data.remove(modeKey);
        return true;
    }

    void giveRemote(Player p) {
        ItemStack remote = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = remote.getItemMeta();
        meta.displayName(Component.text("발표 리모컨", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("우클릭: 다음 슬라이드", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("좌클릭: 이전 슬라이드", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(remoteKey, PersistentDataType.BYTE, (byte) 1);
        remote.setItemMeta(meta);
        if (p.getInventory().containsAtLeast(remote, 1)) return;
        p.getInventory().addItem(remote);
    }

    boolean isRemote(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(remoteKey, PersistentDataType.BYTE);
    }

    private void removeRemote(Player p) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) if (isRemote(contents[i])) p.getInventory().setItem(i, null);
    }

    private static String encode(Location l) {
        return l.getWorld().getName() + ";" + l.getX() + ";" + l.getY() + ";" + l.getZ() + ";" + l.getYaw() + ";" + l.getPitch();
    }

    private static Location decode(String s) {
        String[] f = s.split(";");
        if (f.length != 6) return null;
        World w = Bukkit.getWorld(f[0]);
        if (w == null) return null;
        try {
            return new Location(w, Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
