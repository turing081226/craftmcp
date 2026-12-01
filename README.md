# BlazeFireball

블레이즈 막대기를 들고 우클릭하면 바라보는 방향으로 연출이 붙은 큰 파이어볼을 발사하는 플러그인입니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/BlazeFireball.jar` |
| 권한 | `blazefireball.use` (기본 모두 허용) |

## 기능

| 단계 | 연출 |
|---|---|
| 발사 | 발밑에서 퍼지는 불꽃 고리, 손 앞 섬광·용암 파티클, 블레이즈·가스트 발사음 |
| 비행 | 두 줄 나선 불꽃, 연기, 주황색 더스트 꼬리 (최대 10초) |
| 명중 | 대형 폭발 이펙트, 불꽃·용암·연기, 폭발음과 블레이즈 사망음 |

- 허공·블록 우클릭 모두 발동하며 원래의 블록 상호작용은 취소합니다.
- 플레이어별 쿨다운 0.8초, 속도 1.6블록/틱, 폭발 위력 2.5이며 주변에 불이 붙습니다(블록 파괴 있음).

## 사용법

1. `/give @s blaze_rod`로 블레이즈 막대기를 받습니다.
2. 주 손에 들고 우클릭합니다.

CraftMCP로 확인할 때는 `run_game_chat_command`로 막대기를 받고, `send_game_input`(`{"type": "click", "button": "right"}`)으로 발사한 뒤
`capture_game_view`로 비행·폭발 장면을 캡처합니다. 서버가 청크를 불러오는 중이면(`Can't keep up!`) 발사가 늦게 처리될 수 있습니다.

## 설정

설정 파일은 없습니다. 수치는 [BlazeFireballPlugin.java](src/main/java/local/craftmcp/blazefireball/BlazeFireballPlugin.java) 상단의 `COOLDOWN_MS`, `SPEED`와 `setYield(...)`에서 바꿉니다.

## 빌드와 설치

저장소 루트에서 빌드합니다.

```powershell
.\plugin_template\blaze_fireball\gradlew.bat -p plugin_template/blaze_fireball build
```

1. `plugin_template/blaze_fireball/build/libs/BlazeFireball.jar`를 `mc_server/plugins/`에 복사하고 서버를 다시 시작합니다.
2. 서버 로그에 `[BlazeFireball] BlazeFireball enabled: right-click with a blaze rod!`가 나오는지 확인합니다.

CraftMCP로 설치하려면 `build_plugin`에 `plugin_name=BlazeFireball`, `main_class=local.craftmcp.blazefireball.BlazeFireballPlugin`과 소스를 넘기고,
manifest의 permissions를 `plugin.yml`과 같게 둡니다. 의존성 캐시가 없는 첫 빌드는 180초를 넘길 수 있으므로 `offline=false`로 캐시를 먼저 준비하거나 `timeout_seconds`를 늘립니다.
