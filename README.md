# Wildbound

바닐라 서바이벌을 그대로 두고, 채굴·전투·탐험·농사·제작·거래·건축 같은 모든 행동을 레벨, 능력치, 숙련도, 직업, 특성, 스킬, 마법, 퀘스트, 업적, 평판, 경제, 길드, 월드 이벤트로 잇는 Paper RPG 플러그인입니다.
직업은 처음에 고르지 않습니다. 행동에서 자질이 드러나면 제안이 오고, 플레이어가 수락하거나 거절합니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1 (빌드 196에서 검증), Java 17. Spigot은 지원하지 않습니다. |
| 의존 플러그인 | 없음 (SQLite JDBC는 Paper 내장) |
| 산출물 | `build/libs/Wildbound.jar` |
| 권한 | `wildbound.use` (기본 모두), `wildbound.admin` (기본 OP) |

## 주요 기능

| 분류 | 내용 |
|---|---|
| 성장 | 능력치 6, 숙련도 10, 레벨·경험치 곡선과 악용 방지 |
| 직업·능력 | 직업 19, 특성 10(+시너지 4), 스킬 16, 주문 10(8계열) |
| 콘텐츠 | 퀘스트 29, 업적 30, NPC 9(+이벤트용 2), 월드 이벤트 10 |
| 경제·사회 | Gold·원장·송금·은행, 시장, 경매, 우편, 플레이어 거래, 길드 6종 |
| UI | GUI 메뉴 24종, 거래창·길드 창고, 액션바 HUD |

규칙과 수치는 [게임 디자인](docs/game-design.md), 기능별 구현 상태는 [테스트 보고서](docs/test-report.md#기능-상태)에 있습니다.

## 아키텍처

플레이어의 모든 행동은 하나의 **활동 파이프라인**을 거쳐 경험치·숙련도·퀘스트·업적·발견·직업 조건으로 퍼집니다.
능력치·직업·특성·스킬이 주는 효과는 **중앙 스탯 계산**에서 합산합니다. 데이터는 전용 스레드의 SQLite에 저장하며, 경제 거래는 원장으로 기록해 복제를 막습니다.

| 패키지 | 역할 |
|---|---|
| `progression` | 활동 규칙, 경험치·레벨, 악용 방지, 보상 |
| `attribute` | 능력치 배분과 중앙 스탯 계산 |
| `profession`, `trait`, `skill`, `magic` | 직업, 특성, 스킬, 주문 |
| `quest`, `achievement`, `discovery`, `reputation` | 퀘스트, 업적, 발견, 평판 |
| `economy`, `guild` | Gold·시장·경매·우편·거래, 길드 |
| `npc`, `worldevent` | NPC, 월드 이벤트 |
| `gui`, `command`, `listener`, `player` | 메뉴, 명령어, 이벤트 리스너, 프로필·HUD |
| `stats` | 랭킹 |
| `storage`, `config` | SQLite 저장과 마이그레이션, YAML 설정 |
| `core`, `common` | 아이템·키·전투·연출 공통 기능, 공용 계산·요구 조건·보상 모델 |

자세한 설계는 [아키텍처](docs/architecture.md)를 보세요.

## 설치

1. [개발 및 테스트](#개발-및-테스트)의 명령으로 JAR를 빌드합니다.
2. 서버를 멈추고 `build/libs/Wildbound.jar`를 서버의 `plugins/` 폴더에 복사합니다.
3. 서버를 시작하고 로그에 다음 줄이 나오는지 확인합니다.

   ```text
   [Wildbound] Wildbound enabled in ~1500 ms - schema v2, professions 19, skills 16, spells 10, quests 29, ...
   ```

4. OP 계정으로 접속해 `/rpg status`로 상태를 확인합니다.

[CraftMCP](https://github.com/turing081226/craftmcp)로 설치하려면 `build_plugin`에 `plugin_name=Wildbound`, `main_class=local.craftmcp.wildbound.WildboundPlugin`과 소스·리소스를 넘긴 뒤 `deploy_plugin`을 호출합니다.

기존 서버에 적용할 때:

- 월드와 플레이어 인벤토리는 바뀌지 않습니다. Wildbound 데이터는 `plugins/Wildbound/wildbound.db`에만 저장됩니다.
- `/menu`, `/market`, `/trade` 등이 다른 플러그인과 겹치면 `/wildbound:menu`처럼 네임스페이스를 붙여 호출합니다.
- 플러그인을 제거하면 Wildbound가 붙인 최대 체력·이동 속도 수정치는 종료 시 제거됩니다.

## 설정

첫 실행 시 `plugins/Wildbound/`에 설정 파일 15개와 `wildbound.db`가 생성됩니다. 수정 후 `/rpg reload`로 반영합니다.

| 할 일 | 방법 |
|---|---|
| NPC 배치 | 스폰 근처에서 `/rpg demo setup` (원형 배치) 또는 `/rpg npc spawn <id>` |
| PvP 규칙 | `config.yml` → `combat.pvp-abilities` (기본 `false`: 스킬·주문이 플레이어를 공격하지 않음) |
| 이벤트 빈도 | `world-events.yml` → `auto.interval-minutes`, `auto.chance` |
| 시작 Gold | `config.yml` → `economy.starting-gold` |
| 밸런스 | `experience.yml`, `attributes.yml`, `professions.yml` 등 |

파일별 키와 콘텐츠 추가 방법은 [설정](docs/configuration.md)을 보세요.

백업과 복구:

| 항목 | 내용 |
|---|---|
| 자동 백업 | 서버 시작 시 `plugins/Wildbound/backups/wildbound-YYYYMMDD-HHMMSS.db` (기본 10개 보관) |
| 온라인 백업 | `/rpg backup` (SQLite `VACUUM INTO` 스냅샷) |
| 복구 | 서버 정지 → `wildbound.db`, `wildbound.db-wal` 삭제 → 백업 파일을 `wildbound.db`로 복사 → 서버 시작 |
| 저장 시점 | 접속 종료, 3분마다(설정 가능), 경제 거래 직후, 서버 종료 |

## 사용법

| 명령어 | 설명 |
|---|---|
| `/menu` | 메인 메뉴 (모든 GUI 진입점) |
| `/profile`, `/stats`, `/skills`, `/spells`, `/profession`, `/quests` | 캐릭터, 능력치, 스킬, 마법, 직업, 퀘스트 |
| `/market`, `/auction`, `/trade <플레이어>`, `/guild` | 시장, 경매, 거래, 길드 |
| `/rpg ...` | 관리자 명령 (설정 다시 읽기, 백업, 자체 시험, NPC·이벤트 관리) |

조작: **Shift+F**는 선택한 능력 시전, **Arcane Focus** 우클릭은 주문 시전, NPC 우클릭은 NPC 메뉴입니다.
시연을 준비하려면 `/rpg demo setup`, `/rpg demo kit <플레이어>`를 실행합니다.

전체 명령어는 [명령어](docs/commands.md), 시연 순서는 [시연 시나리오](docs/demo-scenario.md)를 보세요.

## 개발 및 테스트

```powershell
.\gradlew.bat build        # macOS/Linux: ./gradlew build  (단위 테스트 포함, -x test로 생략)
```

| 단계 | 방법 |
|---|---|
| 단위 테스트 | `gradlew build` (JUnit 5, 32개) |
| 서버 내 통합 테스트 | 게임에서 `/rpg selftest` (44개 항목) |
| 봇 플레이 테스트 | `bot-test/` (Node.js + mineflayer 봇 2명) |

GitHub Actions(`.github/workflows/build.yml`)가 push마다 빌드와 단위 테스트를 실행하고 JAR를 아티팩트로 올립니다.

봇 테스트는 `run/`의 전용 테스트 서버(커밋하지 않음)에서 실행합니다. Paper 1.20.1 `paper.jar`를 이 폴더에 넣고 별도 월드를 사용합니다.

| 항목 | 값 |
|---|---|
| 접속 | `localhost:25566` (offline-mode) |
| RCON | 포트 25576, 비밀번호 `wildbound-test` (로컬 테스트 전용) |
| 배포 | `.\gradlew.bat deployTestServer` (JAR를 `run/plugins`로 복사) |
| 의존성 설치 | `cd bot-test; npm install mineflayer@4 rcon-client@4` |
| 전체 검증 | `powershell -File bot-test/run-all.ps1 -FreshDb` |

전체 검증은 서버 시작 → `/rpg selftest` → 봇 플레이 → 재시작 → 영속성 확인 → 확장 플레이 → 로그 오류 집계 → 종료를 한 번에 수행합니다.
결과와 알려진 문제는 [테스트 보고서](docs/test-report.md)에 있습니다.

| 문서 | 내용 |
|---|---|
| [게임 디자인](docs/game-design.md) | 시스템별 규칙, 성장 곡선, 직업·특성·스킬·마법·퀘스트·경제·길드·이벤트 |
| [아키텍처](docs/architecture.md) | 패키지 구조, 활동 파이프라인, 중앙 스탯 계산, 저장·무결성 설계 |
| [명령어](docs/commands.md) | 플레이어·관리자 명령어와 권한 |
| [설정](docs/configuration.md) | YAML 파일별 키와 콘텐츠 추가 방법 |
| [시연 시나리오](docs/demo-scenario.md) | 15분 시연 순서와 준비 체크리스트 |
| [테스트 보고서](docs/test-report.md) | 테스트 결과, 기능별 상태, 알려진 문제, 확장 방향 |

## 제약 사항

- UI 문구는 한국어 고정입니다.
- 관리자 명령은 접속 중인 플레이어만 대상으로 합니다.
- 사람이 직접 하는 플레이 테스트와 GUI 시각 확인은 아직 하지 않았습니다. 테스트는 모두 봇 클라이언트와 RCON으로 진행했습니다.
- 그 밖의 제약은 [테스트 보고서의 알려진 문제](docs/test-report.md#알려진-문제와-제약)를 보세요.

## 라이선스

[MIT](LICENSE). 이 플러그인은 CraftMCP 저장소의 `plugin/wildbound` 브랜치에서 관리합니다.
