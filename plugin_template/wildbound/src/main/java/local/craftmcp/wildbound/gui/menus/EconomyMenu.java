package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.EconomyService;
import local.craftmcp.wildbound.gui.ChatPrompt;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Wallet, bank, transaction history and links to market / auction / mailbox. */
public final class EconomyMenu extends Menu {
    private List<EconomyService.Tx> history;
    private boolean loading;

    public EconomyMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8경제"; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        set(4, Items.of(Material.GOLD_INGOT).name("&6소지금: " + Text.num(prof.gold) + " Gold").lore("&7은행: &6" + Text.num(prof.bank) + " Gold",
                "&7누적 획득: &f" + Text.num(prof.stat("gold_earned")), "&7누적 사용: &f" + Text.num(prof.stat("gold_spent"))).build(), null);
        set(19, Items.of(Material.HOPPER).name("&a은행 입금").lore("&7소지금을 은행에 맡깁니다.", "&7(사망 시에도 안전)").build(), c ->
                WB.prompts.ask(player, "&e입금할 금액을 입력하세요 (보유 " + Text.num(prof.gold) + "G):", s -> {
                    Long v = ChatPrompt.parseAmount(s);
                    if (v == null || v <= 0 || !WB.economy.bankDeposit(WB.profiles.get(player), v)) Text.send(player, "&c입금할 수 없습니다.");
                    else Text.send(player, "&a" + Text.num(v) + "G를 입금했습니다.");
                    new EconomyMenu(player, parent).open();
                }));
        set(20, Items.of(Material.DROPPER).name("&e은행 출금").lore("&7은행 잔고: &6" + Text.num(prof.bank)).build(), c ->
                WB.prompts.ask(player, "&e출금할 금액을 입력하세요 (은행 " + Text.num(prof.bank) + "G):", s -> {
                    Long v = ChatPrompt.parseAmount(s);
                    if (v == null || v <= 0 || !WB.economy.bankWithdraw(WB.profiles.get(player), v)) Text.send(player, "&c출금할 수 없습니다.");
                    else Text.send(player, "&a" + Text.num(v) + "G를 출금했습니다.");
                    new EconomyMenu(player, parent).open();
                }));
        set(21, Items.of(Material.PAPER).name("&b송금").lore("&7접속 중인 플레이어에게 Gold를 보냅니다.", "&8/pay <플레이어> <금액>").build(), c ->
                WB.prompts.ask(player, "&e'플레이어 금액' 형식으로 입력하세요 (예: Steve 100):", s -> {
                    String[] parts = s.trim().split("\\s+");
                    if (parts.length != 2) {
                        Text.send(player, "&c형식: 플레이어 금액");
                        return;
                    }
                    player.performCommand("pay " + parts[0] + " " + parts[1]);
                }));
        List<String> lore = new ArrayList<>();
        if (history == null) {
            lore.add(loading ? "&7불러오는 중..." : "&e클릭: 최근 거래 내역 불러오기");
        } else if (history.isEmpty()) lore.add("&7거래 내역이 없습니다.");
        else {
            SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");
            for (EconomyService.Tx t : history) lore.add("&8" + fmt.format(new Date(t.ts())) + " " + (t.amount() >= 0 ? "&a+" : "&c") + Text.num(t.amount())
                    + " &7" + (t.reason().length() > 28 ? t.reason().substring(0, 28) : t.reason()) + " &8→ " + Text.num(t.balanceAfter()));
        }
        set(23, Items.of(Material.KNOWLEDGE_BOOK).name("&f거래 내역").lore(lore).build(), c -> {
            if (loading) return;
            loading = true;
            WB.economy.history(player.getUniqueId(), 12).thenAccept(h -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
                history = h;
                loading = false;
                refresh();
            }));
            refresh();
        });
        set(24, Items.of(Material.CHEST).name("&e우편함").build(), c -> new MailboxMenu(player, this).open());
        set(25, Items.of(Material.EMERALD).name("&a시장").build(), c -> new MarketMenu(player, this).open());
        set(31, Items.of(Material.BELL).name("&6경매장").build(), c -> new AuctionMenu(player, this).open());
    }
}
