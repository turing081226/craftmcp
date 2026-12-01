package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.Reward;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.player.PlayerProfile;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Grants {@link Reward} bundles. Items that do not fit (or offline players) go to the mailbox. */
public final class RewardService {

    public void grant(PlayerProfile prof, Player player, Reward r, String source) {
        if (r == null || r.isEmpty()) return;
        if (r.xp > 0) WB.progression.grantXp(prof, player, r.xp, source);
        if (r.gold > 0) WB.economy.deposit(prof, r.gold, "reward:" + source);
        for (Map.Entry<String, Double> e : r.proficiency.entrySet())
            WB.progression.grantProficiency(prof, player, e.getKey(), e.getValue());
        for (Map.Entry<String, Integer> e : r.reputation.entrySet())
            WB.reputation.change(prof, player, e.getKey(), e.getValue(), source, false);
        for (Map.Entry<String, Integer> e : r.npcRelation.entrySet())
            WB.reputation.changeNpc(prof, e.getKey(), e.getValue());
        for (String s : r.skills) WB.skills.learn(prof, player, s, source, true);
        for (String s : r.spells) WB.magic.learn(prof, player, s, source);
        if (r.skillPoints > 0) prof.skillPoints += r.skillPoints;
        if (r.attributePoints > 0) prof.attributePoints += r.attributePoints;
        if (r.guildXp > 0 && prof.guildId != null) WB.guilds.addGuildXp(prof.guildId, r.guildXp, prof);
        if (r.masteryXp > 0) WB.magic.addMasteryToAll(prof, r.masteryXp);
        if (!r.items.isEmpty()) giveItems(prof, player, parseItems(r.items), source);
        if (player != null && r.message != null) Text.send(player, r.message);
        WB.activity.markDirty(prof.uuid);
    }

    public static List<ItemStack> parseItems(List<String> specs) {
        List<ItemStack> out = new ArrayList<>();
        for (String spec : specs) {
            ItemStack it = parseItem(spec);
            if (it != null) out.add(it);
        }
        return out;
    }

    /** "DIAMOND:3" or "wildbound:mana_tonic:2". */
    public static ItemStack parseItem(String spec) {
        if (spec == null || spec.isBlank()) return null;
        String[] parts = spec.trim().split(":");
        if (parts[0].equalsIgnoreCase("wildbound") && parts.length >= 2) {
            int amt = parts.length >= 3 ? parseInt(parts[2], 1) : 1;
            return WB.items == null ? null : WB.items.create(parts[1], amt);
        }
        Material m = Items.material(parts[0], null);
        if (m == null || m.isAir() || !m.isItem()) return null;
        int amt = parts.length >= 2 ? parseInt(parts[1], 1) : 1;
        return new ItemStack(m, Math.max(1, Math.min(m.getMaxStackSize() * 9, amt)));
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public void giveItems(PlayerProfile prof, Player player, List<ItemStack> items, String source) {
        for (ItemStack it : items) {
            List<ItemStack> stacks = split(it);
            for (ItemStack s : stacks) {
                if (player != null && player.isOnline()) {
                    Map<Integer, ItemStack> left = player.getInventory().addItem(s);
                    for (ItemStack l : left.values()) WB.mailbox.send(prof.uuid, 0, l, "보상 (가방 가득참): " + source);
                    if (!left.isEmpty()) Text.send(player, "&e가방이 가득 차서 일부 보상이 우편함으로 보내졌습니다. &7(/mail)");
                } else {
                    WB.mailbox.send(prof.uuid, 0, s, "보상: " + source);
                }
            }
        }
    }

    private static List<ItemStack> split(ItemStack it) {
        List<ItemStack> out = new ArrayList<>();
        int max = it.getMaxStackSize();
        int left = it.getAmount();
        while (left > 0) {
            ItemStack c = it.clone();
            c.setAmount(Math.min(max, left));
            left -= c.getAmount();
            out.add(c);
        }
        return out;
    }
}
