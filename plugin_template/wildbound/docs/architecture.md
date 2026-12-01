# 아키텍처

Wildbound의 패키지 구조, 활동 처리 흐름, 스탯 계산, 저장·무결성·성능 설계입니다.

## 패키지 구조

```
local.craftmcp.wildbound
├── WildboundPlugin, WB         진입점과 서비스 로케이터(조립 루트)
├── core/        Text, Items, Fx(파티클·사운드 예산), Combat(대상·PvP 규칙), Keys, CustomItems, TempEntities
├── config/      ConfigManager — YAML 로드, 누락 키 기본값, 파싱 실패 시 내장본으로 대체, 경고 수집
├── storage/     Database — SQLite, 단일 DB 스레드, 마이그레이션, 트랜잭션, 백업, kv_store
├── player/      PlayerProfile(순수 데이터), ProfileService(로드·저장·리비전), HudService(액션바)
├── common/      Requirements, Reward, ProficiencyKeys, MasteryMath, StatNames — 모든 시스템이 공유하는 조건·보상 모델
├── progression/ Activity, ActivityType, ActivityService(통합 파이프라인), ActivityRules, AbuseGuard,
│                Leveling, ProgressionService, RewardService, StatTracker, TargetMatcher, PlacedBlockTracker
├── attribute/   StatCalculator(중앙 계산), StatSheet, StatService(캐시·조건·바닐라 속성 적용), AttributeService, AttributeAllocator
├── profession/  ProfessionService       trait/  TraitService
├── skill/       SkillService, SkillEffects   magic/ MagicService, Spells
├── quest/       QuestDef, QuestLogic(순수), QuestService
├── achievement/ AchievementService     discovery/ DiscoveryService     reputation/ ReputationService
├── economy/     EconomyService(+원장), MailboxService, MarketService, AuctionService, TradeService, ItemCodec
├── npc/         NpcDef, NpcService      guild/ Guild, GuildService, GuildStorageListener
├── worldevent/  WorldEventService (이벤트 10종 내부 클래스)
├── stats/       LeaderboardService
├── listener/    ActivityListener, CombatListener, PerkListener, CastingListener, HiddenDiscoveryListener, WorldTask
├── gui/         Menu(기반), MenuListener, ChatPrompt, menus/ (24종)
└── command/     Commands(플레이어), AdminCommand(/rpg), SelfTest
```

규칙: **데이터 변경은 서비스 계층에서만** 합니다. GUI와 명령어는 같은 메서드를 호출합니다.

| 동작 | 서비스 메서드 | GUI | 명령어 |
|---|---|---|---|
| 능력치 투자 | `AttributeService.allocate` | AttributeMenu | `/stats add` |
| 스킬 습득·강화·사용 | `SkillService.spendPoint / use` | SkillMenu | `/skills learn|use` |
| 주문 시전·연구 | `MagicService.cast / research` | MagicMenu | `/cast`, `/spells research` |
| 직업 수락·거절 | `ProfessionService.accept / decline` | ProfessionMenu, 채팅 버튼 | `/profession accept` |
| 퀘스트 수락·포기·보고 | `QuestService.accept / abandon / turnIn` | QuestMenu, NpcMenu | `/quest accept` |
| 시장·경매 | `MarketService`, `AuctionService` | MarketMenu, AuctionMenu | `/market`, `/auction` |
| 송금 | `EconomyService.transfer` | EconomyMenu | `/pay` |
| 길드 | `GuildService` | GuildMenu | `/guild` |

## 활동 파이프라인 (통합의 중심)

```
Bukkit 이벤트 (BlockBreak, EntityDeath, Fish, Craft, Loot, Pickup, 이동 2초 주기 ...)
        │  ActivityListener / WorldTask / 스킬·주문·NPC·퀘스트가 Activity(type, target, amount, tags) 생성
        ▼
ActivityService.record()
  1. AbuseGuard: (플레이어, 유형, 대상) 60초 창에서 반복 시 보상 배율 감소 · AFK면 전투·낚시 보상 0 · 스포너 몹 20%
  2. StatTracker: 통계 카운터 증가
  3. ActivityRules(experience.yml): 캐릭터 XP / 숙련도 XP / Gold 계산
     × 스탯 보너스(xp_bonus, xp_<숙련도>) × 월드 이벤트 배율 × 휴식 버프
  4. 구독자 통지: QuestService(목표 진행·숨겨진 퀘스트 발동), GuildService(기여도·공동 프로젝트),
     WorldEventService(몬스터 사냥 등), ProfessionService(직업 랭크 XP), HiddenDiscoveryListener
  5. dirty 표시 → 1초마다 조건 평가: 자동 스킬·주문 해금, 특성 획득, 직업 제안, 업적 달성
```

조건 기반 시스템을 매 이벤트마다 평가하지 않고 1초 주기로 바뀐 플레이어만 평가하므로 이벤트당 비용이 작습니다.

## 중앙 스탯 계산

`StatCalculator.compute(profile)`이 유일한 계산 지점입니다.

```
기본값(attributes.yml base) + 능력치×포인트당 효과 + 소스(직업×랭크배율, 활성 특성, 시너지, 패시브 스킬 랭크, 길드 레벨)
→ StatSheet (값 + 조건부 보너스[NIGHT, UNDERGROUND, ...] + 플래그 + 출처 내역) → 상한(caps) 적용
```

- 결과는 플레이어별로 캐시되고, 능력치·직업·특성·스킬·길드가 바뀔 때 `StatService.invalidate`로 다시 계산합니다.
- 조건부 보너스는 읽을 때 현재 상황(밤, 지하, 수중, 전투 중, 빈사, 일식)을 넣어 계산합니다.
- 최대 체력, 이동 속도, 넉백 저항은 고정 UUID 바닐라 AttributeModifier로 적용하고 종료·퇴장 시 제거합니다.
- 전투·채굴·낚시·상점·물약 등 모든 기능은 `WB.stats.get(player, "stat")`만 읽고 직접 계산하지 않습니다.

## 저장과 무결성

| 대상 | 저장 위치 | 방식 |
|---|---|---|
| 플레이어 전체 상태 | `profiles` (JSON + 리더보드용 요약 열) | 메인 스레드에서 스냅샷 → DB 스레드에서 UPSERT |
| Gold 변동 | `transactions` 원장 | 모든 입출금을 비동기 기록 |
| 시장·경매 | `market_listings`, `auctions` | 메모리 상태가 권한, 전이는 순서대로 DB 반영 |
| 우편함 | `mailbox` | 오프라인 수령·가방 초과 아이템·환불 |
| 길드 | `guilds` (JSON, 창고 포함) | 변경 시 dirty → 30초마다 저장 |
| NPC 배치·NPC 자금 | `kv_store` | 즉시 저장 |
| 이벤트 기록, 서버 최초 발견, 거래 기록, 관리자 감사 | `event_log`, `world_discoveries`, `trade_log`, `audit_log` | 추가 전용 |

- **DB 스레드 하나**: 모든 SQL이 한 스레드에서 순서대로 실행됩니다. 이전 세션의 저장이 끝나기 전에 같은 플레이어의 로드가 실행되지 않습니다.
- **로드 시점**: `AsyncPlayerPreLoginEvent`(비동기)에서 DB 스레드를 통해 로드합니다. 실패하면 빈 프로필로 덮어쓰지 않고 접속을 거부합니다.
- **리비전 가드**: 저장마다 revision을 올리고 `WHERE excluded.revision > profiles.revision`으로 오래된 스냅샷이 새 데이터를 덮어쓰지 못하게 합니다.
- **손상 데이터**: JSON 파싱 실패는 예외로 처리해 데이터를 초기화하지 않습니다. 누락 필드는 `normalize()`로 복구합니다.
- **스키마 버전**: `schema_version` 테이블과 순서가 정해진 마이그레이션 목록(v1 초기 스키마, v2 요약 열·거래·감사 로그). 프로필 JSON에도 `dataVersion`이 있습니다.
- **메인 스레드에서 무거운 DB 작업 없음**: 시작 시 시장·경매·길드·NPC 상태 로드(플레이어 접속 전)와 종료 시 대기만 동기입니다.

## 경제·거래 복제 방지

| 위험 | 대책 |
|---|---|
| 같은 매물 이중 구매 | 메인 스레드에서 상태를 SOLD로 바꾸고 활성 목록에서 제거한 뒤 결제 (봇 테스트로 이중 구매 시도 확인) |
| 등록 아이템 복제 | 등록 시 손에서 제거 후 메모리·DB에 보관, DB 삽입 실패 시 우편으로 반환 |
| 경매 입찰금 | 입찰 시 즉시 출금(에스크로), 상위 입찰 시 이전 입찰자 환불, 정산은 상태 전이로 1회만 |
| 우편 이중 수령 | DB에서 먼저 삭제하고 실제 삭제된 행만 지급, 수령 중 플레이어별 잠금 |
| 플레이어 거래 | 올린 아이템은 소유자 인벤토리에서 거래창으로 이동, 변경 시 양쪽 확인 초기화, 3초 카운트다운 후 Gold·공간 재검증, 상태를 DONE으로 먼저 바꾼 뒤 교환, 닫기·퇴장·사망 시 원주인에게 반환, 드래그·단축키 이동 전부 취소 |
| GUI 아이템 탈취 | 모든 메뉴 클릭·드래그 기본 취소, 클릭 120ms 속도 제한 |
| NPC 무한 Gold | 플레이어별 일일 판매 한도 + NPC별 일일 매입 자금(treasury) |
| 음수·오버플로 | 0 이하 금액 거부, 잔액 상한 1조, 출금은 잔액 확인 후 |
| 퀘스트 보상 중복 | 활성 목록에서 먼저 제거한 뒤 보상 지급 |

## 성능

- 위치 기반 처리(탐험 구역, 생물군계, 지역, 깊이, 이동 거리, 환경 타이머, 패시브 효과)는 `PlayerMoveEvent`가 아니라 2초 주기 작업에서 합니다.
- 파티클은 `effects.particle-multiplier`로 일괄 조절합니다. 탐지 효과(Ore Sense, Trail Sense)는 해당 플레이어에게만 보입니다.
- Ore Sense는 반경 최대 12(25³ 블록)를 쿨타임 25초 이상으로 제한하고 최대 60개만 표시합니다.
- 월드 이벤트 위치는 이미 로드된 청크를 우선 선택해 동기 청크 생성을 피합니다.
- NPC와 이벤트 엔티티는 비영속(`setPersistent(false)`) 엔티티로 만들어 월드에 저장되지 않으며, 시작 시 남은 것을 정리합니다.
- 측정: 봇 2명, 전체 테스트 진행 중 TPS 20.0, 평균 틱 2.8~6.6ms.

## 관련 문서

- [게임 디자인](game-design.md)
- [설정](configuration.md)
