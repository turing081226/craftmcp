# 설정

모든 파일은 `plugins/Wildbound/`에 있고 `/rpg reload`로 다시 읽습니다(서버 재시작 불필요).

- 파일이 없으면 JAR 내장본을 복사합니다.
- 누락된 키는 내장본 값을 기본값으로 씁니다.
- YAML 문법 오류가 있는 파일은 내장본으로 대체하고 경고합니다(플러그인은 계속 동작).
- 리로드 시 교차 참조를 검증합니다: 직업이 해금하는 스킬·주문, 퀘스트의 의뢰인·보고 NPC와 보상 스킬·주문, NPC가 가르치는 스킬·주문.
  잘못되면 `/rpg reload` 결과와 서버 로그에 `[Config]` 경고가 나옵니다. 목표가 없는 퀘스트, 조건이 없는 업적은 건너뜁니다.

## 공통 문법

**요구조건** (`requires`, `criteria`) — 모든 시스템이 같은 형식을 씁니다.

```yaml
requires:
  level: 5
  attributes: {PER: 3}
  proficiency: {MINING: 5}
  all-proficiencies: 10        # 모든 숙련도가 10 이상
  stats: {ores_mined: 40}      # 통계 키는 아래 표 참고
  profession: [prospector]     # 이 중 하나 보유
  traits: [keen_eye]
  skills: [ore_sense]
  spells: [arcane_bolt]
  reputation: {HONOR: 20}      # 최소값
  reputation-max: {NOTORIETY: 10}
  discoveries: 10              # 발견 수
  discovery-ids: ["hidden:lightning_survivor"]
  achievements: 5
  quests-completed: 3
  professions: 1               # 보유 직업 수
  traits-count: 3
  spells-count: 8
  mastery-any: 10              # 어느 계열이든 숙달 레벨
  guild: true
  gold: 10000
```

**보상** (`rewards`)

```yaml
rewards:
  xp: 200
  gold: 100
  proficiency: {EXPLORATION: 50}
  items: ["DIAMOND:2", "wildbound:mana_tonic:1"]
  reputation: {FAME: 5}
  npc-relation: {explorer: 10}
  skills: [dash]
  spells: [radiant_pulse]
  skill-points: 1
  attribute-points: 1
  guild-xp: 300
  mastery-xp: 60
  message: "&e추가 안내 메시지"
```

**대상 패턴** (`match`, `target`, `trigger`): `*` 전체 · `DIAMOND_ORE` 정확히 · `#ores` 태그 · `DEEPSLATE*` 접두사 ·
`*_ORE` 접미사 · `A|B|C` 여러 개. 태그는 `experience.yml`의 `tags`에서 정의하고, 리스너가 붙이는 태그(`#hostile`, `#animal`,
`#named`, `#treasure`, `#fish`)도 있습니다.

**통계 키**: blocks_mined, ores_mined, logs_chopped, crops_harvested, fish_caught, mobs_killed, hostiles_killed, animals_killed,
players_killed, deaths, items_crafted, items_smelted, blocks_placed, cells_explored, distance_traveled, villager_trades,
gold_earned, gold_spent, quests_completed, spells_cast, skills_used, loot_chests, animals_bred, animals_tamed, nights_survived,
time_underwater, time_deep, time_night, low_health_survivals, depth_record, height_record, market_sales, market_purchases,
auction_wins, trades_completed, events_joined, damage_dealt, damage_taken, best_no_damage_streak, items_picked, npc_sales,
npc_purchases, enchants, guild_contribution, biomes_found, structures_found, rare_items_found, first_discoveries,
bounties_claimed, research_done, playtime.

**스탯 키** (능력치 효과, 직업·특성·패시브 `stat-bonus`): melee_damage, bow_damage, animal_damage, execute_damage, crit_chance,
crit_damage, dodge_chance, damage_reduction, fall_damage_reduction, max_health, regen_bonus, move_speed, knockback_resist,
max_air, hunger_reduction, mana_max, mana_regen, spell_power, mana_cost_reduction, cooldown_reduction, debuff_resist,
potion_duration, ore_double_chance, log_bonus_chance, crop_bonus_chance, fish_treasure_chance, loot_bonus_chance,
discovery_bonus, xp_bonus, xp_<숙련도 소문자>(예: xp_mining), npc_sell_bonus, npc_buy_discount, market_fee_reduction,
rep_gain, anvil_discount.

**플래그** (`flags`, 고유 행동): deep_miner, cave_dweller, featherfall, scout_sense, cartographer, auto_smelt, light_footed,
trader_hero, negotiator, blacksmith, engineer, artisan, beast_friend, iron_will.

**조건부 보너스** (특성 `conditional`): NIGHT, UNDERGROUND, DEEP, UNDERWATER, IN_COMBAT, OUT_OF_COMBAT, LOW_HEALTH, ECLIPSE.

## 파일별 내용

| 파일 | 주요 키 |
|---|---|
| `config.yml` | `storage.*`(DB 파일, 자동 저장 주기, 시작 시 백업, 보관 개수), `messages.prefix`, `messages.broadcast-level-every`, `effects.particle-multiplier`, `combat.pvp-abilities`, `combat.protect-villagers-from-abilities`, `economy.starting-gold`, `reputation.*`(범위, 일일 상한, 가격 변동폭, 악명 감소) |
| `attributes.yml` | 능력치별 이름·아이콘·설명·포인트당 `effects`, `base`, `caps`, `max-per-attribute`, `reset-cost-gold` |
| `experience.yml` | `level`(곡선, 포인트), `anti-abuse`(창, 기본·유형별 소프트캡·감쇠·최저, AFK, 스포너 배율), `tags`, `activities`(유형별 숙련도와 규칙 목록 `{match, xp, prof, gold}`) |
| `proficiencies.yml` | `curve`(base, exponent, max-level), 설명 |
| `professions.yml` | `max-professions`, `decline-cooldown-minutes`, `ranks`, 직업별 `requires`, `stat-bonus`, `flags`, `unlock-skills`, `unlock-spells`, `xp-from`, `perks`(설명) |
| `traits.yml` | `slots`, 특성별 `requires`, `stat-bonus`, `conditional`, `flags`, `exclusive-group`, `related-professions`, `synergies` |
| `skills.yml` | `pvp`, 스킬별 `type`, `acquire`, `requires`, 랭크별 `cooldown`·`mana`·`params`·`passive-stats`, `max-rank`, `point-cost`, `source`(설명) |
| `magic.yml` | `mastery.*`, `catalysts`, 주문별 `school`, `tier`, `mana`, `cooldown`, `stability`, `learn`, `requires`, `mastery-required`, `research`(gold, items), `params` |
| `quests.yml` | `max-active`, `daily-board-size`, `weekly-board-size`, 퀘스트별 `type`, `giver`, `turn-in`, `requires`, `repeatable`, `cooldown-hours`, `time-limit-minutes`, `objectives`, `rewards`, `fail-penalty`, `trigger` |
| `achievements.yml` | 업적별 `category`, `hidden`, `hint`, `criteria`, `rewards` |
| `discoveries.yml` | `category-rewards`, `structures`(전리품 테이블 → 이름), `rare-items`, `regions`, `hidden` |
| `economy.yml` | `market.*`, `auction.*`, `trade.max-distance` |
| `npcs.yml` | NPC별 `name`, `title`, `role`, 외형, `dialogue`(태도별), `profession-lines`, `rumors`, `shop.sells/buys/treasury`, `services`, `service-prices`, `teaches` |
| `guilds.yml` | `create`, `members`, `level`, `perks`, `contribution-to-guild-xp`, 종류별 `focus`, `projects` |
| `world-events.yml` | `auto`, `max-concurrent`, 이벤트별 `scope`, `weight`, `duration-seconds`, `params`, `loot`, `rewards.participant/winner` |

## 콘텐츠 추가 예시

새 퀘스트 (코드 수정 없음):

```yaml
# quests.yml
  ender_hunt:
    name: "엔더의 그림자"
    type: CONTRACT
    giver: bounty_hunter
    turn-in: bounty_hunter
    time-limit-minutes: 30
    requires: {level: 10}
    objectives:
      - {type: KILL, target: "ENDERMAN", amount: 10, description: "엔더맨 10마리 처치"}
      - {type: DELIVER, target: "ENDER_PEARL", amount: 5, description: "엔더 진주 5개 전달"}
    rewards: {xp: 800, gold: 500, reputation: {HONOR: 10}}
    fail-penalty: {reputation: {HONOR: -5}}
```

새 직업, 특성, 업적, NPC 상품, 길드 프로젝트, 이벤트 보상도 같은 방식으로 YAML만 고쳐 추가합니다. 새 **스킬·주문의 효과 동작**과
새 **이벤트 종류**는 코드(`SkillEffects`, `Spells`, `WorldEventService`)에 구현이 필요하고, 수치는 YAML에서 조정합니다.

## 관련 문서

- [게임 디자인](game-design.md)
- [명령어](commands.md)
