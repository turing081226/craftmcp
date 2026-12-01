package local.craftmcp.wildbound.common;

import local.craftmcp.wildbound.core.Text;

import java.util.LinkedHashMap;
import java.util.Map;

/** Display names for statistic keys. */
public final class StatNames {
    public static final Map<String, String> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("blocks_mined", "채굴한 블록");
        NAMES.put("ores_mined", "채굴한 광석");
        NAMES.put("logs_chopped", "벌목한 원목");
        NAMES.put("crops_harvested", "수확한 작물");
        NAMES.put("fish_caught", "낚은 물고기");
        NAMES.put("mobs_killed", "처치한 몹");
        NAMES.put("hostiles_killed", "처치한 적대 몹");
        NAMES.put("animals_killed", "사냥한 동물");
        NAMES.put("players_killed", "처치한 플레이어");
        NAMES.put("deaths", "사망");
        NAMES.put("items_crafted", "제작한 아이템");
        NAMES.put("items_smelted", "제련한 아이템");
        NAMES.put("blocks_placed", "설치한 블록");
        NAMES.put("cells_explored", "탐험한 지역");
        NAMES.put("distance_traveled", "이동 거리(블록)");
        NAMES.put("villager_trades", "주민 거래");
        NAMES.put("gold_earned", "획득한 Gold");
        NAMES.put("gold_spent", "사용한 Gold");
        NAMES.put("quests_completed", "완료한 퀘스트");
        NAMES.put("spells_cast", "시전한 주문");
        NAMES.put("skills_used", "사용한 스킬");
        NAMES.put("loot_chests", "연 보물 상자");
        NAMES.put("animals_bred", "번식시킨 동물");
        NAMES.put("animals_tamed", "길들인 동물");
        NAMES.put("nights_survived", "생존한 밤");
        NAMES.put("time_underwater", "수중 시간(초)");
        NAMES.put("time_deep", "지하 체류(초)");
        NAMES.put("time_night", "밤 활동(초)");
        NAMES.put("low_health_survivals", "위기 생존");
        NAMES.put("depth_record", "최저 깊이 기록");
        NAMES.put("height_record", "최고 높이 기록");
        NAMES.put("market_sales", "시장 판매");
        NAMES.put("market_purchases", "시장 구매");
        NAMES.put("auction_wins", "경매 낙찰");
        NAMES.put("trades_completed", "플레이어 거래");
        NAMES.put("events_joined", "참여한 이벤트");
        NAMES.put("damage_dealt", "가한 피해");
        NAMES.put("damage_taken", "받은 피해");
        NAMES.put("best_no_damage_streak", "무피격 연속 처치");
        NAMES.put("items_picked", "주운 아이템");
        NAMES.put("npc_sales", "NPC 판매");
        NAMES.put("npc_purchases", "NPC 구매");
        NAMES.put("enchants", "마법 부여");
        NAMES.put("guild_contribution", "길드 기여");
        NAMES.put("biomes_found", "발견한 생물군계");
        NAMES.put("structures_found", "발견한 구조물");
        NAMES.put("rare_items_found", "발견한 희귀 아이템");
        NAMES.put("first_discoveries", "서버 최초 발견");
        NAMES.put("bounties_claimed", "현상금 수령");
        NAMES.put("research_done", "완료한 연구");
        NAMES.put("playtime", "플레이 시간(초)");
    }

    private StatNames() {}

    public static String name(String key) {
        return NAMES.getOrDefault(key, Text.pretty(key));
    }
}
