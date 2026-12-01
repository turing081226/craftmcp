package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.guild.GuildService;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/** Online players: inspect profile, request trade, invite to guild. */
public final class SocialMenu extends Menu {
    public SocialMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8소셜 - 접속 중인 플레이어"; }

    @Override
    protected void build() {
        border();
        List<Player> others = new ArrayList<>(Bukkit.getOnlinePlayers());
        others.remove(player);
        if (others.isEmpty()) set(22, Items.of(Material.BARRIER).name("&7다른 플레이어가 없습니다.").build(), null);
        paginate(others, CONTENT, o -> {
            PlayerProfile op = WB.profiles.get(o);
            List<String> lore = new ArrayList<>();
            if (op != null) {
                lore.add("&7Lv." + op.level + " &8|&7 직업: &f" + (op.professions.isEmpty() ? "없음" : String.join(", ", op.professions)));
                var g = WB.guilds.of(op);
                lore.add("&7길드: &f" + (g == null ? "없음" : g.name));
                lore.add("&7업적 " + op.achievements.size() + " · 발견 " + op.discoveries.size());
            }
            lore.add("");
            lore.add("&e좌클릭: 프로필 보기");
            lore.add("&e우클릭: 거래 요청");
            lore.add("&eShift+좌클릭: 길드 초대");
            ItemStack it = Items.of(Material.PLAYER_HEAD).name("&a" + o.getName()).lore(lore).build();
            if (it.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(o);
                it.setItemMeta(sm);
            }
            return it;
        }, (o, c) -> {
            if (!o.isOnline()) {
                message("&c오프라인입니다.");
                return;
            }
            if (c.shift() && c.left()) {
                GuildService.Result r = WB.guilds.invite(player, o);
                message(r == GuildService.Result.OK ? "&a" + o.getName() + "님을 길드에 초대했습니다." : "&c초대할 수 없습니다: " + r);
            } else if (c.right()) {
                player.closeInventory();
                WB.trade.request(player, o);
            } else {
                player.closeInventory();
                player.performCommand("profile " + o.getName());
            }
        });
    }
}
