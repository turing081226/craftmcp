package local.craftmcp.wildbound.economy;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitTask;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Secure two-player trade window. Offered items are moved out of the owner's inventory into the
 * session (so they cannot be used twice), every change resets both confirmations, completion runs a
 * 3 second countdown and re-validates gold and inventory space before the atomic swap, and any close,
 * quit or death returns everything to its owner.
 */
public final class TradeService implements Listener {
    public enum State { OPEN, COUNTDOWN, DONE, CANCELLED }

    private record Request(UUID from, long expires) {}

    static final int[] SLOTS_A = {0, 1, 2, 3, 9, 10, 11, 12, 18, 19, 20, 21, 27, 28, 29, 30};
    static final int[] SLOTS_B = {5, 6, 7, 8, 14, 15, 16, 17, 23, 24, 25, 26, 32, 33, 34, 35};
    static final int HEAD_A = 36, GOLD_A = 37, GOLD_A_BIG = 38, STATUS = 40, GOLD_B_BIG = 42, GOLD_B = 43, HEAD_B = 44;
    static final int CONFIRM_A = 45, CANCEL = 49, CONFIRM_B = 53;

    public final class Session implements InventoryHolder {
        final Player a, b;
        final ItemStack[] offerA = new ItemStack[16], offerB = new ItemStack[16];
        long goldA, goldB;
        boolean confirmA, confirmB;
        State state = State.OPEN;
        BukkitTask countdown;
        int countdownLeft;
        final Inventory inv;

        Session(Player a, Player b) {
            this.a = a;
            this.b = b;
            this.inv = Bukkit.createInventory(this, 54, Text.c("&8거래: " + a.getName() + " ⇄ " + b.getName()));
        }

        @Override
        public Inventory getInventory() { return inv; }

        boolean isA(Player p) { return p.getUniqueId().equals(a.getUniqueId()); }

        Player other(Player p) { return isA(p) ? b : a; }

        void render() {
            ItemStack glass = Items.of(Material.BLACK_STAINED_GLASS_PANE).name(" ").build();
            for (int i = 0; i < 54; i++) inv.setItem(i, glass);
            for (int i = 0; i < 16; i++) {
                inv.setItem(SLOTS_A[i], offerA[i]);
                inv.setItem(SLOTS_B[i], offerB[i]);
            }
            inv.setItem(HEAD_A, head(a, confirmA));
            inv.setItem(HEAD_B, head(b, confirmB));
            inv.setItem(GOLD_A, goldIcon(a, goldA, "&7좌클릭 +10 / 우클릭 -10", "&7Shift 좌클릭 +100 / Shift 우클릭 -100"));
            inv.setItem(GOLD_B, goldIcon(b, goldB, "&7좌클릭 +10 / 우클릭 -10", "&7Shift 좌클릭 +100 / Shift 우클릭 -100"));
            inv.setItem(GOLD_A_BIG, Items.of(Material.GOLD_BLOCK).name("&6Gold ±1,000").lore("&7" + a.getName() + " 전용", "&7좌클릭 +1,000 / 우클릭 -1,000").build());
            inv.setItem(GOLD_B_BIG, Items.of(Material.GOLD_BLOCK).name("&6Gold ±1,000").lore("&7" + b.getName() + " 전용", "&7좌클릭 +1,000 / 우클릭 -1,000").build());
            inv.setItem(CONFIRM_A, confirmIcon(a, confirmA));
            inv.setItem(CONFIRM_B, confirmIcon(b, confirmB));
            inv.setItem(CANCEL, Items.of(Material.BARRIER).name("&c거래 취소").lore("&7양쪽 모두 아이템이 반환됩니다").build());
            String st = state == State.COUNTDOWN ? "&e거래 확정까지 " + countdownLeft + "초..." : "&7양쪽이 모두 확인하면 거래됩니다";
            inv.setItem(STATUS, Items.of(state == State.COUNTDOWN ? Material.CLOCK : Material.BOOK).name(st)
                    .lore("&7내 가방의 아이템을 클릭 → 거래창에 올리기", "&7거래창의 내 아이템 클릭 → 되돌리기", "&7변경이 생기면 확인이 초기화됩니다").build());
        }

        private ItemStack head(Player p, boolean ok) {
            ItemStack it = Items.of(Material.PLAYER_HEAD).name((ok ? "&a✔ " : "&7") + p.getName()).build();
            if (it.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(p);
                it.setItemMeta(sm);
            }
            return it;
        }

        private ItemStack goldIcon(Player p, long gold, String l1, String l2) {
            PlayerProfile pr = WB.profiles.get(p);
            return Items.of(Material.GOLD_INGOT).name("&6" + p.getName() + "의 Gold: " + Text.num(gold))
                    .lore("&7보유: " + (pr == null ? 0 : Text.num(pr.gold)), l1, l2).build();
        }

        private ItemStack confirmIcon(Player p, boolean ok) {
            return Items.of(ok ? Material.LIME_CONCRETE : Material.RED_CONCRETE)
                    .name(ok ? "&a" + p.getName() + " 확인 완료" : "&c" + p.getName() + " 확인 대기").lore("&7" + p.getName() + "만 누를 수 있습니다").build();
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();
    private final Map<UUID, Request> requests = new HashMap<>();
    public double maxDistance = 20;

    public void load(ConfigurationSection s) {
        if (s != null) maxDistance = s.getDouble("max-distance", 20);
    }

    public boolean inTrade(Player p) { return sessions.containsKey(p.getUniqueId()); }

    public int activeSessions() { return sessions.size() / 2; }

    // ---- requests -----------------------------------------------------------------------------

    public void request(Player from, Player to) {
        if (from.equals(to)) {
            Text.send(from, "&c자기 자신과는 거래할 수 없습니다.");
            return;
        }
        if (inTrade(from) || inTrade(to)) {
            Text.send(from, "&c이미 거래 중인 플레이어가 있습니다.");
            return;
        }
        if (!from.getWorld().equals(to.getWorld()) || from.getLocation().distance(to.getLocation()) > maxDistance) {
            Text.send(from, "&c거래하려면 " + (int) maxDistance + "블록 이내에 있어야 합니다.");
            return;
        }
        Request existing = requests.get(from.getUniqueId());
        if (existing != null && existing.from().equals(to.getUniqueId()) && existing.expires() > System.currentTimeMillis()) {
            accept(from, to.getName());
            return;
        }
        requests.put(to.getUniqueId(), new Request(from.getUniqueId(), System.currentTimeMillis() + 60_000));
        Text.send(from, "&a" + to.getName() + "님에게 거래를 요청했습니다.");
        Text.send(to, "&e" + from.getName() + "님이 거래를 요청했습니다.");
        to.sendMessage(Text.comp("  ").append(Text.comp("&a&l[수락]").clickEvent(ClickEvent.runCommand("/trade accept " + from.getName())))
                .append(Text.comp(" ")).append(Text.comp("&c&l[거절]").clickEvent(ClickEvent.runCommand("/trade deny"))));
        Fx.sound(to, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.5f);
    }

    public void accept(Player to, String fromName) {
        Request r = requests.remove(to.getUniqueId());
        if (r == null || r.expires() < System.currentTimeMillis()) {
            Text.send(to, "&c받은 거래 요청이 없거나 만료되었습니다.");
            return;
        }
        Player from = Bukkit.getPlayer(r.from());
        if (from == null || (fromName != null && !from.getName().equalsIgnoreCase(fromName))) {
            Text.send(to, "&c요청한 플레이어가 접속 중이 아닙니다.");
            return;
        }
        if (inTrade(from) || inTrade(to)) {
            Text.send(to, "&c이미 거래 중입니다.");
            return;
        }
        if (!from.getWorld().equals(to.getWorld()) || from.getLocation().distance(to.getLocation()) > maxDistance) {
            Text.send(to, "&c거리가 너무 멉니다.");
            return;
        }
        open(from, to);
    }

    public void deny(Player to) {
        Request r = requests.remove(to.getUniqueId());
        if (r == null) return;
        Player from = Bukkit.getPlayer(r.from());
        Text.send(to, "&7거래 요청을 거절했습니다.");
        if (from != null) Text.send(from, "&c" + to.getName() + "님이 거래를 거절했습니다.");
    }

    public Session open(Player a, Player b) {
        Session s = new Session(a, b);
        sessions.put(a.getUniqueId(), s);
        sessions.put(b.getUniqueId(), s);
        s.render();
        a.closeInventory();
        b.closeInventory();
        a.openInventory(s.inv);
        b.openInventory(s.inv);
        return s;
    }

    // ---- interaction ------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Session s)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || s.state == State.DONE || s.state == State.CANCELLED) return;
        if (sessions.get(p.getUniqueId()) != s) return;
        boolean isA = s.isA(p);
        int raw = e.getRawSlot();
        if (raw >= 54) { // own inventory -> offer
            if (e.getClickedInventory() == null || e.getClickedInventory() != p.getInventory()) return;
            ItemStack it = e.getCurrentItem();
            if (it == null || it.getType().isAir()) return;
            ItemStack[] offer = isA ? s.offerA : s.offerB;
            int free = -1;
            for (int i = 0; i < offer.length; i++) if (offer[i] == null) { free = i; break; }
            if (free < 0) {
                Text.send(p, "&c거래창이 가득 찼습니다.");
                return;
            }
            offer[free] = it.clone();
            p.getInventory().setItem(e.getSlot(), null);
            changed(s);
            return;
        }
        int[] mine = isA ? SLOTS_A : SLOTS_B;
        for (int i = 0; i < 16; i++) {
            if (mine[i] != raw) continue;
            ItemStack[] offer = isA ? s.offerA : s.offerB;
            if (offer[i] == null) return;
            if (!MarketService.hasSpace(p, offer[i])) {
                Text.send(p, "&c가방에 공간이 없습니다.");
                return;
            }
            p.getInventory().addItem(offer[i]);
            offer[i] = null;
            changed(s);
            return;
        }
        if (raw == CANCEL) {
            cancel(s, p.getName() + "님이 거래를 취소했습니다.");
            return;
        }
        if ((raw == GOLD_A || raw == GOLD_A_BIG) && isA || (raw == GOLD_B || raw == GOLD_B_BIG) && !isA) {
            long step = (raw == GOLD_A_BIG || raw == GOLD_B_BIG) ? 1000 : (e.isShiftClick() ? 100 : 10);
            long delta = e.isRightClick() ? -step : step;
            PlayerProfile pr = WB.profiles.get(p);
            long cur = isA ? s.goldA : s.goldB;
            long next = Math.max(0, Math.min(pr == null ? 0 : pr.gold, cur + delta));
            if (isA) s.goldA = next;
            else s.goldB = next;
            changed(s);
            return;
        }
        if (raw == CONFIRM_A && isA || raw == CONFIRM_B && !isA) {
            if (isA) s.confirmA = !s.confirmA;
            else s.confirmB = !s.confirmB;
            Fx.click(p);
            if (s.confirmA && s.confirmB) startCountdown(s);
            else stopCountdown(s);
            s.render();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Session) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Session s)) return;
        if (s.state == State.OPEN || s.state == State.COUNTDOWN) {
            Bukkit.getScheduler().runTask(WB.plugin, () -> cancel(s, e.getPlayer().getName() + "님이 거래창을 닫았습니다."));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Session s = sessions.get(e.getPlayer().getUniqueId());
        if (s != null) cancel(s, e.getPlayer().getName() + "님이 접속을 종료했습니다.");
        requests.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Session s = sessions.get(e.getEntity().getUniqueId());
        if (s != null) cancel(s, e.getEntity().getName() + "님이 사망했습니다.");
    }

    private void changed(Session s) {
        s.confirmA = false;
        s.confirmB = false;
        stopCountdown(s);
        s.render();
    }

    private void startCountdown(Session s) {
        stopCountdown(s);
        s.state = State.COUNTDOWN;
        s.countdownLeft = 3;
        s.countdown = Bukkit.getScheduler().runTaskTimer(WB.plugin, () -> {
            if (s.state != State.COUNTDOWN) return;
            if (s.countdownLeft <= 0) {
                stopCountdown(s);
                complete(s);
                return;
            }
            Fx.sound(s.a, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
            Fx.sound(s.b, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
            s.render();
            s.countdownLeft--;
        }, 0, 20);
    }

    private void stopCountdown(Session s) {
        if (s.countdown != null) s.countdown.cancel();
        s.countdown = null;
        if (s.state == State.COUNTDOWN) s.state = State.OPEN;
    }

    private void complete(Session s) {
        if (s.state != State.OPEN) return;
        PlayerProfile pa = WB.profiles.get(s.a), pb = WB.profiles.get(s.b);
        if (pa == null || pb == null || !s.a.isOnline() || !s.b.isOnline()) {
            cancel(s, "상대가 오프라인입니다.");
            return;
        }
        if (pa.gold < s.goldA || pb.gold < s.goldB) {
            changed(s);
            Text.send(s.a, "&cGold가 부족해 확인이 초기화되었습니다.");
            Text.send(s.b, "&cGold가 부족해 확인이 초기화되었습니다.");
            return;
        }
        if (!fits(s.b, s.offerA) || !fits(s.a, s.offerB)) {
            changed(s);
            Text.send(s.a, "&c받는 쪽 가방 공간이 부족해 확인이 초기화되었습니다.");
            Text.send(s.b, "&c받는 쪽 가방 공간이 부족해 확인이 초기화되었습니다.");
            return;
        }
        s.state = State.DONE; // from here on, close events do nothing
        sessions.remove(s.a.getUniqueId());
        sessions.remove(s.b.getUniqueId());
        if (s.goldA > 0) WB.economy.transfer(pa, pb, s.goldA, "trade");
        if (s.goldB > 0) WB.economy.transfer(pb, pa, s.goldB, "trade");
        List<String> logA = new ArrayList<>(), logB = new ArrayList<>();
        for (ItemStack it : s.offerA) if (it != null) {
            s.b.getInventory().addItem(it);
            logA.add(Text.strip(Items.describe(it)));
        }
        for (ItemStack it : s.offerB) if (it != null) {
            s.a.getInventory().addItem(it);
            logB.add(Text.strip(Items.describe(it)));
        }
        java.util.Arrays.fill(s.offerA, null);
        java.util.Arrays.fill(s.offerB, null);
        s.inv.clear();
        s.a.closeInventory();
        s.b.closeInventory();
        pa.addStat("trades_completed", 1);
        pb.addStat("trades_completed", 1);
        WB.reputation.change(pa, s.a, "TRUST", 1, "trade", false);
        WB.reputation.change(pb, s.b, "TRUST", 1, "trade", false);
        WB.profiles.save(pa);
        WB.profiles.save(pb);
        for (Player p : List.of(s.a, s.b)) {
            Fx.sound(p, Sound.ENTITY_VILLAGER_YES, 1f, 1f);
            Text.send(p, "&a거래가 완료되었습니다!");
        }
        log(s, logA, logB);
    }

    private static boolean fits(Player receiver, ItemStack[] items) {
        Inventory sim = Bukkit.createInventory(null, 36);
        ItemStack[] contents = receiver.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && i < 36; i++) sim.setItem(i, contents[i] == null ? null : contents[i].clone());
        for (ItemStack it : items) if (it != null && !sim.addItem(it.clone()).isEmpty()) return false;
        return true;
    }

    public void cancel(Session s, String reason) {
        if (s.state == State.DONE || s.state == State.CANCELLED) return;
        stopCountdown(s);
        s.state = State.CANCELLED;
        sessions.remove(s.a.getUniqueId());
        sessions.remove(s.b.getUniqueId());
        giveBack(s.a, s.offerA);
        giveBack(s.b, s.offerB);
        s.inv.clear();
        for (Player p : List.of(s.a, s.b)) {
            if (p.getOpenInventory().getTopInventory().getHolder() == s) p.closeInventory();
            if (p.isOnline()) Text.send(p, "&c거래 취소: &7" + reason);
        }
    }

    private void giveBack(Player owner, ItemStack[] offer) {
        for (int i = 0; i < offer.length; i++) {
            ItemStack it = offer[i];
            if (it == null) continue;
            offer[i] = null;
            if (owner.isOnline()) {
                for (ItemStack left : owner.getInventory().addItem(it).values())
                    WB.mailbox.send(owner.getUniqueId(), 0, left, "거래 취소 반환");
            } else {
                WB.mailbox.send(owner.getUniqueId(), 0, it, "거래 취소 반환");
            }
        }
    }

    public void cancelAll() {
        for (Session s : new ArrayList<>(sessions.values())) cancel(s, "서버 종료");
    }

    private void log(Session s, List<String> itemsA, List<String> itemsB) {
        final String a = s.a.getUniqueId().toString(), b = s.b.getUniqueId().toString();
        final String ia = String.join(", ", itemsA), ib = String.join(", ", itemsB);
        final long ga = s.goldA, gb = s.goldB, ts = System.currentTimeMillis();
        WB.db.async(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO trade_log(a,b,a_items,b_items,a_gold,b_gold,ts) VALUES (?,?,?,?,?,?,?)")) {
                ps.setString(1, a);
                ps.setString(2, b);
                ps.setString(3, ia);
                ps.setString(4, ib);
                ps.setLong(5, ga);
                ps.setLong(6, gb);
                ps.setLong(7, ts);
                ps.executeUpdate();
            }
            return null;
        });
    }
}
