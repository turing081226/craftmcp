# 사용법

CraftMCP를 연결한 뒤 AI에게 무엇을 요청할 수 있는지, 어떤 도구가 쓰이는지, 문제가 생기면 무엇을 확인할지 정리했습니다.
설치가 아직이라면 [설치와 설정](installation.md)부터 보세요.

## 도구 목록

AI가 상황에 맞는 도구를 고르므로 이름을 외울 필요는 없습니다.

| 분류 | 도구 | 하는 일 |
|---|---|---|
| 서버 | `list_runtimes`, `get_runtime_status` | 등록된 테스트 서버와 상태 조회 |
| | `start_server`, `stop_server` | 관리 서버 시작·정상 종료 (job으로 진행) |
| | `list_players`, `get_server_log` | 접속자, 서버 로그(`logs/latest.log`) 읽기 |
| 명령 job | `execute_command`, `get_job`, `cancel_job` | 허용된 RCON 명령을 job으로 실행·조회·취소 |
| 플러그인 | `build_plugin` | Java 소스를 Gradle로 빌드하고 `build_id` 반환 |
| | `deploy_plugin`, `rollback_plugin` | 빌드를 서버에 배포(재시작·활성화 확인) / 이전 JAR로 되돌리기 |
| | `get_plugin_status` | 설치된 JAR와 현재 부팅에서의 활성화 여부 조회 |
| 디버거 | `attach_debugger`, `detach_debugger` | JDWP로 서버 JVM에 연결·해제 |
| | `set_breakpoint`, `remove_breakpoint` | 중단점 설정·제거 |
| | `get_debug_state`, `get_stack_trace`, `get_variables`, `resume_execution` | 중단 상태·스택·변수 조회, 재개 |
| 화면 | `list_game_clients` | 실행 중인 Minecraft 창 찾기 (`client_id`) |
| | `capture_game_view` | 게임 창을 앞으로 가져와 촬영하고 이미지를 AI에게 전달 |
| | `get_game_capture`, `record_visual_assertion`, `get_visual_run_evidence` | 이전 캡처 다시 보기, 시각 판정 기록, 실행별 증거 목록 |
| 게임 조작 | `focus_game_window` | 게임 창 불러오기 |
| | `run_game_chat_command` | 플레이어로서 채팅·명령 입력 (예: `/heal 4`) |
| | `send_game_input` | 키(이동·점프 등), 시점 회전, 클릭, 휠, 글자 입력 |

> RCON은 서버 콘솔 권한으로 실행되므로 `/heal`처럼 **플레이어만 쓸 수 있는 명령**은 실행할 수 없습니다.
> 이런 명령은 `run_game_chat_command`로 게임 안에서 입력합니다.

도구별 입력과 결과는 다음 문서에 있습니다.

| 문서 | 다루는 도구 |
|---|---|
| [서버와 명령 job](runtime.md) | 서버, 명령 job |
| [플러그인 빌드·배포](plugin-build-deploy.md) | 플러그인 |
| [JVM 디버거](debugger.md) | 디버거 |
| [화면 캡처·게임 입력](client-capture.md) | 화면, 게임 조작 |

## 요청 예시

평소 말로 요청하면 됩니다.

### 플레이어 명령 확인

> "체력 깎인 상태에서 캡처하고, `/heal 4` 입력한 다음 다시 캡처해서 체력이 4 올랐는지 확인해줘"

`list_game_clients` → `capture_game_view`(전) → `run_game_chat_command("/heal 4")` → `capture_game_view`(후) →
`get_server_log`로 실행 기록 확인 → `record_visual_assertion`으로 판정 기록 순서로 진행됩니다.
정확히 비교하려면 미리 `/gamerule naturalRegeneration false`로 자연 회복을 끕니다.

### 새 플러그인 만들고 바로 시험

> "BlazeFireball 플러그인 빌드해서 서버에 배포하고, 블레이즈 막대 받아서 우클릭으로 쏴본 다음 화면 확인해줘"

`build_plugin` → `deploy_plugin`(→ `get_job`으로 완료 확인) → `get_plugin_status` →
`run_game_chat_command("/give @s blaze_rod")` → `send_game_input`(우클릭) → `capture_game_view` 순서로 진행됩니다.
플러그인 설명은 [BlazeFireball](../plugin_template/blaze_fireball/README.md)을 보세요.

### 움직이며 확인

> "앞으로 2초 걸어가서 오른쪽으로 돌고 앞의 블록을 우클릭해줘"

```json
[
  {"type": "key", "keys": ["w"], "hold_ms": 2000},
  {"type": "look", "dx": 600},
  {"type": "click", "button": "right"}
]
```

동작 형식은 [게임 입력](client-capture.md#게임-입력)에 정리되어 있습니다.

### 서버 로그와 디버깅

> "서버 로그 마지막 50줄 보여줘"
> "플러그인이 켜졌는지 확인해줘"
> "DamageCalculator 7번째 줄에 중단점 걸고 값 확인해줘"

## 게임 화면·조작 주의 사항

- Minecraft는 MCP 서버와 **같은 PC**에서 실행하고 테스트 서버에 접속해 둡니다. 창 모드 또는 테두리 없는 창 모드를 권장합니다.
- 게임이 포커스를 잃으면 Minecraft가 **일시정지 메뉴**를 엽니다. AI가 캡처로 확인하고 `escape`로 닫습니다. 게임에서 **F3+P**를 누르면 메뉴가 열리지 않습니다.
- 게임 조작 중 **다른 창을 클릭하면 즉시 멈추고** 눌린 키를 모두 뗍니다(`focus_lost`).
- 게임 조작은 로그인한 플레이어 권한으로 실행됩니다. 공용·실서버 계정에서는 `CRAFTMCP_GAME_INPUT`을 켜지 마세요.
- 호출 한 번에 동작 50개, 누르기·대기 합계 30초까지입니다. 길게 하려면 여러 번 나눠 요청합니다.
- 입력이 전달되었다는 것은 기능이 성공했다는 증거가 아닙니다. 결과는 캡처와 서버 로그로 확인합니다.

## 문제 해결

| 증상 / 오류 코드 | 원인과 조치 |
|---|---|
| `/mcp`에서 craftmcp가 failed / 연결 타임아웃 | `.mcp.json` 경로 확인, `uv sync` 재실행, 백신 실시간 검사 예외에 `.venv` 추가 후 호스트 재시작 |
| `MC_RCON_PASSWORD 환경변수가 설정되지 않았습니다` | `mcp_server/.env` 작성 후 MCP 서버 재시작 |
| `MC_SERVER_DIR and the selected debugger runtime must identify the same server` | `MC_SERVER_DIR`과 디버거 설정 runtime의 `jar` 폴더를 같게 맞춤 |
| RCON 연결 실패 | 서버 실행 여부, `enable-rcon=true`, 포트·비밀번호가 `.env`와 같은지 확인 |
| `Unknown runtime_id` | `list_runtimes`로 등록된 ID 확인. `MC_RUNTIME_ID`를 그 ID로 설정 |
| `runtime_unmanaged` | 시작·종료·배포는 관리 서버만 가능. [관리 서버 설정](installation.md#관리-서버-설정) 참고 |
| 첫 `build_plugin`이 시간 초과 | 의존성 내려받기 때문. `offline=false`로 캐시를 준비하거나 `timeout_seconds`를 늘림 |
| `list_game_clients` 결과가 비어 있음 | Minecraft Java가 실행 중인지 확인. 런처 창만 있으면 후보가 없음 |
| `client_occluded` | 메시지에 나온 창이 게임을 가림. 그 창을 옮기거나 닫음 |
| `overlay_windows_present` 경고 | Discord 등 투명 오버레이. 촬영은 되며 오버레이가 찍혔는지만 확인 |
| `focus_failed` | Windows가 창 전환을 거부함. 게임 창을 한 번 직접 클릭 후 재시도 |
| `input_disabled` | `.env`에 `CRAFTMCP_GAME_INPUT=1` 추가 후 MCP 서버 재시작 |
| `input_blocked` | 게임이 관리자 권한으로 실행 중. 일반 권한으로 다시 실행 |
| 명령이 채팅에 안 들어감 | 메뉴·인벤토리가 열려 있었음. 캡처로 확인 후 `escape`로 닫고 재시도 |
| `attach_failed` | 게임 포트(25565)가 아니라 JDWP 포트(5005)인지, 서버를 `start-debug`로 실행했는지 확인 |

## 관련 문서

- [설치와 설정](installation.md)
- [개발과 테스트](development.md)
