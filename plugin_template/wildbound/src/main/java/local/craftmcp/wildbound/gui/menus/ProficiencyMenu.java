package local.craftmcp.wildbound.gui.menus;

import local.craftmcp.wildbound.WB;
import local.craftmcp.wildbound.common.ProficiencyKeys;
import local.craftmcp.wildbound.core.Items;
import local.craftmcp.wildbound.core.Text;
import local.craftmcp.wildbound.gui.Menu;
import local.craftmcp.wildbound.player.PlayerProfile;
import local.craftmcp.wildbound.profession.ProfessionService;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Proficiency overview with progress bars and the professions each one leads to. */
public final class ProficiencyMenu extends Menu {
    private static final int[] SLOTS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};
    private static final Map<String, Material> ICONS = Map.of("MINING", Material.IRON_PICKAXE, "COMBAT", Material.IRON_SWORD,
            "FARMING", Material.WHEAT, "FISHING", Material.FISHING_ROD, "EXPLORATION", Material.COMPASS, "CRAFTING", Material.CRAFTING_TABLE,
            "WOODCUTTING", Material.IRON_AXE, "BUILDING", Material.BRICKS, "TRADING", Material.EMERALD, "SURVIVAL", Material.COOKED_BEEF);
    private static final Map<String, String> KOREAN = Map.of("MINING", "채광", "COMBAT", "전투", "FARMING", "농사", "FISHING", "낚시",
            "EXPLORATION", "탐험", "CRAFTING", "제작", "WOODCUTTING", "벌목", "BUILDING", "건축", "TRADING", "교역", "SURVIVAL", "생존");

    public ProficiencyMenu(Player player, Menu parent) {
        super(player, parent);
    }

    @Override
    protected String title() { return "&8숙련도"; }

    @Override
    protected int rows() { return 4; }

    @Override
    protected void build() {
        fill(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < ProficiencyKeys.ALL.size(); i++) {
            String k = ProficiencyKeys.ALL.get(i);
            PlayerProfile.ProfProgress pp = prof.proficiencies.getOrDefault(k, new PlayerProfile.ProfProgress());
            double prog = WB.leveling.profProgress(pp);
            List<String> lore = new ArrayList<>();
            lore.add("&7레벨 &aLv." + pp.level + " &8/ " + WB.leveling.profMaxLevel);
            lore.add("&7" + Text.bar(prog, 20, "&a", "&8") + " &f" + Text.pct(prog));
            lore.add("&7다음 레벨까지 &f" + Text.num(Math.max(0, WB.leveling.profXpToNext(pp.level) - pp.xp)) + " XP");
            lore.add("");
            List<String> related = new ArrayList<>();
            for (ProfessionService.Def d : WB.professions.defs().values()) if (d.requires.proficiency.containsKey(k)) related.add(d.name);
            if (!related.isEmpty()) {
                lore.add("&6관련 직업:");
                for (String r : related) lore.add("&7 • " + r);
            }
            set(SLOTS[i], Items.of(ICONS.getOrDefault(k, Material.BOOK), Math.max(1, Math.min(64, pp.level))).name("&a" + Text.pretty(k) + " &7(" + KOREAN.get(k) + ")")
                    .lore(lore).hideAll().build(), null);
        }
    }
}
