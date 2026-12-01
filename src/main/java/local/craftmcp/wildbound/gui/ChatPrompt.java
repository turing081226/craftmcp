package local.craftmcp.wildbound.gui;

import io.papermc.paper.event.player.AsyncChatEvent;
import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Text;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Asks a player for a line of chat input (prices, names, amounts). Answers run on the main thread. */
public final class ChatPrompt implements Listener {
    private record Pending(Consumer<String> callback, long expires) {}

    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    public void ask(Player p, String question, Consumer<String> callback) {
        p.closeInventory();
        pending.put(p.getUniqueId(), new Pending(callback, System.currentTimeMillis() + 60_000));
        Text.send(p, question);
        Text.raw(p, "&8(채팅으로 입력하세요. 취소하려면 'cancel' 또는 '취소' 입력, 60초 제한)");
    }

    public static Long parseAmount(String s) {
        try {
            String t = s.trim().replace(",", "").toLowerCase();
            long mult = 1;
            if (t.endsWith("k")) {
                mult = 1000;
                t = t.substring(0, t.length() - 1);
            } else if (t.endsWith("m")) {
                mult = 1_000_000;
                t = t.substring(0, t.length() - 1);
            }
            long v = Long.parseLong(t);
            if (v < 0 || v > Long.MAX_VALUE / mult) return null;
            return v * mult;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Pending pd = pending.remove(e.getPlayer().getUniqueId());
        if (pd == null) return;
        e.setCancelled(true);
        String msg = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(WB.plugin, () -> {
            if (System.currentTimeMillis() > pd.expires()) {
                Text.send(p, "&7입력 시간이 초과되었습니다.");
                return;
            }
            if (msg.equalsIgnoreCase("cancel") || msg.equals("취소")) {
                Text.send(p, "&7취소했습니다.");
                return;
            }
            try {
                pd.callback().accept(msg);
            } catch (RuntimeException ex) {
                Text.send(p, "&c처리 중 오류가 발생했습니다.");
                WB.plugin.getLogger().warning("prompt callback failed: " + ex);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }
}
