package local.craftmcp.wildbound.common;

import java.util.List;

/** The ten proficiency identifiers (kept as strings for data-driven configs). */
public final class ProficiencyKeys {
    public static final String MINING = "MINING", COMBAT = "COMBAT", FARMING = "FARMING", FISHING = "FISHING",
            EXPLORATION = "EXPLORATION", CRAFTING = "CRAFTING", WOODCUTTING = "WOODCUTTING", BUILDING = "BUILDING",
            TRADING = "TRADING", SURVIVAL = "SURVIVAL";
    public static final List<String> ALL = List.of(MINING, COMBAT, FARMING, FISHING, EXPLORATION, CRAFTING,
            WOODCUTTING, BUILDING, TRADING, SURVIVAL);

    public static final List<String> ATTRIBUTES = List.of("STR", "DEX", "VIT", "INT", "PER", "WIL");

    public static final List<String> REPUTATION = List.of("TRUST", "HONOR", "FAME", "NOTORIETY");

    private ProficiencyKeys() {}
}
