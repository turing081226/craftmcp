# 명령어

Wildbound의 플레이어 명령어와 관리자 명령어(`/rpg`) 목록입니다.

권한: `wildbound.use`(기본 모두), `wildbound.admin`(기본 OP). 모든 명령어는 탭 자동완성을 지원하고,
잘못된 입력에는 사용법 또는 이유를 표시합니다. 다른 플러그인과 이름이 겹치면 `/wildbound:<명령어>`로 호출합니다.

## 플레이어

| 명령어 | 별칭 | 설명 |
|---|---|---|
| `/menu` | wb, wildbound | 메인 메뉴 (모든 GUI 진입점) |
| `/profile [플레이어]` | character | 내 캐릭터 GUI / 다른 플레이어 요약 |
| `/stats` | attributes, attr | 능력치 투자 GUI |
| `/stats add <STR\|DEX\|VIT\|INT\|PER\|WIL> [n]` | | 능력치 투자 |
| `/stats reset` · `/stats list` | | 능력치 초기화(500G) · 통계 목록 |
| `/skills` | skill | 스킬 트리 GUI |
| `/skills learn\|use\|bind\|unbind\|info <스킬>` | | 습득·강화 / 사용 / 단축 슬롯 등록·해제 / 정보 |
| `/skills slot <1-5>` | | 선택 능력 지정 (Shift+F·지팡이로 시전할 능력) |
| `/cast [주문\|스킬]` | | 시전 (인자 없으면 선택한 능력) |
| `/spells` | magic, spellbook | 마법서 GUI |
| `/spells research <주문>` · `bind <주문>` · `list` | | 연구 / 단축 등록 / 목록 |
| `/profession` | job | 직업 GUI |
| `/profession accept\|decline\|leave\|primary <직업>` · `list` | | 수락 / 거절 / 내려놓기 / 주 직업 / 목록 |
| `/traits` · `/traits toggle <특성>` | trait | 특성 GUI / 활성 전환 |
| `/quests` | | 퀘스트 GUI (진행·수락 가능·잠김·완료) |
| `/quest list\|accept\|abandon\|info <id>` | | 퀘스트 명령 |
| `/journal` | discoveries | 탐험 일지 GUI |
| `/achievements` | ach | 업적 GUI |
| `/reputation` | rep | 평판 GUI |
| `/balance` · `menu` · `history` · `pay <플레이어> <금액>` | bal, gold, money | 잔액 / 경제 GUI / 거래 내역 / 송금 |
| `/pay <플레이어> <금액>` | | 송금 |
| `/mail` | mailbox | 우편함 GUI |
| `/market` | shop | 시장 GUI |
| `/market sell <가격>` · `buy <id>` · `cancel <id>` · `search <검색어>` · `list` | | 손에 든 아이템 등록 / 구매 / 취소 / 검색 / 목록 |
| `/auction` | ah | 경매장 GUI |
| `/auction sell <시작가> [즉구가]` · `bid <id> <금액>` · `buyout <id>` · `cancel <id>` · `list` | | 경매 |
| `/trade <플레이어>` · `accept [플레이어]` · `deny` | | 거래 요청 / 수락 / 거절 |
| `/guild` | g | 길드 GUI |
| `/guild create <종류> <이름>` | | 창설 (adventurer, mining, builders, hunters, merchants, research) |
| `/guild invite\|kick\|promote\|member\|demote\|transfer <플레이어>` | | 구성원 관리 (간부/길드장) |
| `/guild accept\|deny\|leave\|disband` | | 초대 수락·거절, 탈퇴, 해산 |
| `/guild deposit\|withdraw <금액>` · `storage` · `c <메시지>` · `info` · `list` | | 금고, 창고, 길드 채팅, 정보, 목록 |
| `/leaderboard [level\|gold\|quests\|achievements\|discoveries\|playtime]` | top, lb | 랭킹 GUI / 텍스트 |
| `/settings` | | 개인 설정 (HUD, Shift+F 시전, 이벤트 알림, 퀘스트 알림) |

입력 조작: **Shift+F** 선택 능력 시전 · **Arcane Focus** 우클릭 시전 / 웅크리고 우클릭 슬롯 변경 · NPC 우클릭 → NPC 메뉴.
GUI 가격·이름 입력은 채팅으로 받으며 `취소`/`cancel`로 중단합니다.

## 관리자 `/rpg` (별칭 wbadmin)

| 명령어 | 설명 |
|---|---|
| `/rpg reload` | 설정 15개 다시 읽기 + 교차 참조 검증 경고 출력 |
| `/rpg save` · `/rpg backup` · `/rpg status` | 즉시 저장 / 온라인 백업 / 상태 |
| `/rpg selftest` | 서버 내 통합 테스트(가상 프로필 2개, 실행 후 데이터 삭제) |
| `/rpg info <플레이어>` | 데이터 조회 |
| `/rpg setlevel\|givexp <플레이어> <값>` | 레벨 설정 / 경험치 지급 |
| `/rpg setattr <플레이어> <능력치> <값>` · `points <플레이어> attr\|skill <n>` | 능력치 / 포인트 |
| `/rpg setprof <플레이어> <숙련도> <레벨>` | 숙련도 |
| `/rpg profession\|skill\|spell\|trait <플레이어> grant\|remove <id>` | 직업·스킬·주문·특성 관리 |
| `/rpg quest <플레이어> start\|complete\|reset <id>` | 퀘스트 관리 |
| `/rpg gold <플레이어> give\|take\|set <금액>` · `rep <플레이어> <TYPE> <변화량>` | Gold / 평판 (원장 기록) |
| `/rpg item <플레이어> <custom_id> [수량]` | 커스텀 아이템 (arcane_focus, mana_tonic, meteorite_fragment, ancient_relic, bounty_token, explorer_ration) |
| `/rpg mana\|cooldowns <플레이어>` | 마나 회복 / 재사용 대기 초기화 |
| `/rpg npc spawn\|remove\|list\|tp <id>` | NPC 배치·제거·목록·이동 |
| `/rpg event start <id> [플레이어]` · `stop [id]` · `list` | 월드 이벤트 |
| `/rpg demo setup` · `/rpg demo kit <플레이어>` | 시연 NPC 원형 배치 / 시연 키트 |

관리자 명령어로 데이터를 바꾸면 `audit_log` 테이블에 실행자와 내용이 남습니다. 플레이어 대상 명령은 접속 중인 플레이어에게만 적용됩니다.

## 관련 문서

- [Wildbound](../README.md)
- [시연 시나리오](demo-scenario.md)
