package local.craftmcp.wildbound.progression;

import local.craftmcp.wildbound.player.PlayerProfile;

/** Pure mapping from activities to statistic counters. */
public final class StatTracker {
    private StatTracker() {}

    public static void apply(PlayerProfile p, Activity a) {
        int n = a.amount();
        switch (a.type()) {
            case MINE -> {
                p.addStat("blocks_mined", n);
                if (TargetMatcher.matches("#ores", a)) p.addStat("ores_mined", n);
            }
            case WOODCUT -> p.addStat("logs_chopped", n);
            case HARVEST -> p.addStat("crops_harvested", n);
            case FISH -> p.addStat("fish_caught", n);
            case KILL -> {
                p.addStat("mobs_killed", n);
                if (TargetMatcher.matches("#hostile", a)) p.addStat("hostiles_killed", n);
                if (TargetMatcher.matches("#animal", a)) p.addStat("animals_killed", n);
                if ("PLAYER".equalsIgnoreCase(a.target())) p.addStat("players_killed", n);
            }
            case CRAFT -> p.addStat("items_crafted", n);
            case SMELT -> p.addStat("items_smelted", n);
            case ENCHANT -> p.addStat("enchants", n);
            case BUILD -> p.addStat("blocks_placed", n);
            case EXPLORE -> p.addStat("cells_explored", n);
            case TRAVEL -> p.addStat("distance_traveled", n);
            case VILLAGER_TRADE -> p.addStat("villager_trades", n);
            case NPC_SALE -> p.addStat("npc_sales", n);
            case NPC_PURCHASE -> p.addStat("npc_purchases", n);
            case MARKET_SALE -> p.addStat("market_sales", n);
            case LOOT -> p.addStat("loot_chests", n);
            case BREED -> p.addStat("animals_bred", n);
            case TAME -> p.addStat("animals_tamed", n);
            case SURVIVE_NIGHT -> p.addStat("nights_survived", n);
            case LOW_HP_SURVIVE -> p.addStat("low_health_survivals", n);
            case CAST -> p.addStat("spells_cast", n);
            case SKILL -> p.addStat("skills_used", n);
            case PICKUP -> p.addStat("items_picked", n);
            case EVENT -> p.addStat("events_joined", n);
            case QUEST -> p.addStat("quests_completed", n);
            default -> { }
        }
    }
}
