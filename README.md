# BlazeFireball

블레이즈 막대기를 들고 우클릭하면 바라보는 방향으로 연출이 붙은 큰 파이어볼을 발사하는 Paper 플러그인입니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/BlazeFireball.jar` |
| 권한 | `blazefireball.use` (기본 모두 허용) |

## 주요 기능

| 단계 | 연출 |
|---|---|
| 발사 | 발밑에서 퍼지는 불꽃 고리, 손 앞 섬광·용암 파티클, 블레이즈·가스트 발사음 |
| 비행 | 두 줄 나선 불꽃, 연기, 주황색 더스트 꼬리 (최대 10초) |
| 명중 | 대형 폭발 이펙트, 불꽃·용암·연기, 폭발음과 블레이즈 사망음 |

- 허공·블록 우클릭 모두 발동하며 원래의 블록 상호작용은 취소합니다.
- 플레이어별 쿨다운 0.8초, 속도 1.6블록/틱, 폭발 위력 2.5이며 주변에 불이 붙습니다(블록 파괴 있음).

## 아키텍처

클래스 하나(`local.craftmcp.blazefireball.BlazeFireballPlugin`)로 구성됩니다.

| 이벤트 | 처리 |
|---|---|
| `PlayerInteractEvent` | 주 손의 블레이즈 막대기 우클릭을 감지하고 권한·쿨다운을 확인한 뒤 파이어볼을 발사합니다. |
| `ProjectileHitEvent` | 이 플러그인이 쏜 파이어볼이 명중하면 폭발 연출을 재생합니다. |

비행 연출은 발사체마다 주기 작업으로 파티클을 그리며, 10초가 지나거나 명중하면 끝납니다.

## 설치

1. [개발 및 테스트](#개발-및-테스트)의 명령으로 JAR를 빌드합니다.
2. `build/libs/BlazeFireball.jar`를 서버의 `plugins/` 폴더에 복사하고 서버를 다시 시작합니다.
3. 서버 로그에 `[BlazeFireball] BlazeFireball enabled: right-click with a blaze rod!`가 나오는지 확인합니다.

## 설정

설정 파일은 없습니다. 수치는 [BlazeFireballPlugin.java](src/main/java/local/craftmcp/blazefireball/BlazeFireballPlugin.java) 상단의 `COOLDOWN_MS`, `SPEED`와 `setYield(...)`에서 바꿉니다.

## 사용법

1. `/give @s blaze_rod`로 블레이즈 막대기를 받습니다.
2. 주 손에 들고 우클릭합니다.

[CraftMCP](https://github.com/turing081226/craftmcp)로 확인할 때는 `run_game_chat_command`로 막대기를 받고 `send_game_input`(`{"type": "click", "button": "right"}`)으로 발사한 뒤 `capture_game_view`로 장면을 캡처합니다.
서버가 청크를 불러오는 중이면(`Can't keep up!`) 발사가 늦게 처리될 수 있습니다.

## 개발 및 테스트

```powershell
.\gradlew.bat build        # macOS/Linux: ./gradlew build
```

첫 빌드는 Gradle 배포판과 Paper API를 내려받으므로 시간이 걸립니다. 자동 시험은 없으며, 동작은 실제 서버에서 확인합니다.
GitHub Actions(`.github/workflows/build.yml`)가 push마다 같은 빌드를 실행하고 JAR를 아티팩트로 올립니다.

## 라이선스

[MIT](LICENSE). 이 플러그인은 CraftMCP 저장소의 `plugin/blaze-fireball` 브랜치에서 관리합니다.
