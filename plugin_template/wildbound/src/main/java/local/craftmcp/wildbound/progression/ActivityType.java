package local.craftmcp.wildbound.progression;

/** Activity categories. Quest objective types use the same names (plus COLLECT/DELIVER aliases). */
public enum ActivityType {
    MINE, WOODCUT, HARVEST, PLANT, FISH, KILL, CRAFT, SMELT, ENCHANT, BREW, REPAIR, BUILD,
    EXPLORE, DISCOVER, BIOME, DEPTH, TRAVEL, LOOT,
    VILLAGER_TRADE, NPC_SALE, NPC_PURCHASE, MARKET_SALE,
    BREED, TAME, EAT, SURVIVE_NIGHT, LOW_HP_SURVIVE,
    CAST, SKILL, QUEST, INTERACT, DELIVER, PICKUP, EVENT;

    public static ActivityType parse(String s) {
        if (s == null) return null;
        String u = s.trim().toUpperCase(java.util.Locale.ROOT);
        if (u.equals("COLLECT")) return PICKUP;
        if (u.equals("SURVIVE")) return SURVIVE_NIGHT;
        try {
            return valueOf(u);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
