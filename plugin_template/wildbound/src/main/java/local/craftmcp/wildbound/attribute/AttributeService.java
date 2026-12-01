package local.craftmcp.wildbound.attribute;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.core.Fx;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** The single entry point for attribute changes (GUI and commands both call this). */
public final class AttributeService {
    private final StatService stats;

    public AttributeService(StatService stats) {
        this.stats = stats;
    }

    public AttributeAllocator.Result allocate(Player player, PlayerProfile prof, String attr, int amount) {
        AttributeAllocator.Result r = AttributeAllocator.allocate(prof, stats.calculator(), attr, amount);
        if (r == AttributeAllocator.Result.OK) {
            stats.invalidate(prof);
            if (player != null) {
                Fx.sound(player, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.6f, 1.4f);
                Fx.particle(player.getLocation().add(0, 1, 0), Particle.ENCHANTMENT_TABLE, 25, 0.5, 0.5);
            }
            WB.activity.markDirty(prof.uuid);
        } else if (player != null) {
            Fx.error(player);
            switch (r) {
                case NO_POINTS -> Text.send(player, "&c능력치 포인트가 부족합니다.");
                case MAXED -> Text.send(player, "&c이 능력치는 최대치(" + stats.calculator().maxPerAttribute() + ")입니다.");
                default -> Text.send(player, "&c알 수 없는 능력치입니다.");
            }
        }
        return r;
    }

    /** Respec for gold. Returns false if the player cannot pay. */
    public boolean reset(Player player, PlayerProfile prof, boolean free) {
        long cost = free ? 0 : stats.calculator().resetCost();
        if (cost > 0 && !WB.economy.withdraw(prof, cost, "attribute-reset")) {
            if (player != null) Text.send(player, "&c초기화 비용 " + Text.num(cost) + " Gold가 부족합니다.");
            return false;
        }
        int refunded = AttributeAllocator.reset(prof);
        stats.invalidate(prof);
        if (player != null) Text.send(player, "&a능력치를 초기화했습니다. &e" + refunded + "&a 포인트 반환.");
        return true;
    }
}
