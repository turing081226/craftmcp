package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.economy.MailboxService;
import local.craftmcp.wildbound.gui.Menu;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Mailbox: loaded asynchronously, each entry claimed individually (delete-then-apply). */
public final class MailboxMenu extends Menu {
    private List<MailboxService.Mail> mail;
    private boolean busy;

    public MailboxMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8우편함"; }

    @Override
    public void openNow() {
        super.openNow();
        load();
    }

    private void load() {
        WB.mailbox.list(player.getUniqueId()).thenAccept(list -> Bukkit.getScheduler().runTask(WB.plugin, () -> {
            mail = list;
            busy = false;
            refresh();
        }));
    }

    @Override
    protected void build() {
        border();
        if (mail == null) {
            set(22, Items.of(Material.CLOCK).name("&7불러오는 중...").build(), null);
            return;
        }
        set(4, Items.of(Material.CHEST).name("&e우편 " + mail.size() + "건").lore("&7클릭하여 하나씩 수령합니다.").build(), null);
        if (mail.isEmpty()) {
            set(22, Items.of(Material.BARRIER).name("&7받은 우편이 없습니다.").build(), null);
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");
        paginate(mail, CONTENT, m -> {
            ItemStack icon = m.item() != null ? m.item().clone() : Items.of(Material.GOLD_NUGGET).build();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(Text.c("&8-----------"));
                lore.add(Text.c("&7" + m.reason()));
                if (m.gold() > 0) lore.add(Text.c("&6+" + Text.num(m.gold()) + " Gold"));
                lore.add(Text.c("&8" + fmt.format(new Date(m.created()))));
                lore.add(Text.c("&e클릭: 수령"));
                meta.setLore(lore);
                if (m.item() == null) meta.setDisplayName(Text.c("&6" + Text.num(m.gold()) + " Gold"));
                icon.setItemMeta(meta);
            }
            return icon;
        }, (m, c) -> {
            if (busy) return;
            busy = true;
            WB.mailbox.claim(player, m.id(), this::load);
        });
    }
}
