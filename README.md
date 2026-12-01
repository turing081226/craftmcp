# CraftMCP

AI(Claude Code 등 MCP 호스트)가 **Minecraft Paper 플러그인 개발**을 처음부터 끝까지 돕도록 만든 MCP 서버입니다.
AI가 테스트 서버를 다루고, 플러그인을 빌드·배포하고, JVM을 디버깅하고, 게임 화면을 보며 기능을 확인할 수 있습니다.

## 주요 기능

| 분류 | 도구 | 하는 일 |
|---|---|---|
| 서버 | `list_runtimes`, `get_runtime_status`, `start_server`, `stop_server`, `list_players`, `get_server_log` | Paper 서버 상태 관찰, 시작·종료, 접속자·로그 조회 |
| 명령 job | `execute_command`, `get_job`, `cancel_job` | 허용된 RCON 명령을 job으로 실행·조회·취소 |
| 플러그인 | `build_plugin`, `deploy_plugin`, `rollback_plugin`, `get_plugin_status` | Java 소스 빌드 → 배포 → 새 부팅에서 활성화 확인 → 롤백 |
| 디버거 | `attach_debugger`, `detach_debugger`, `set_breakpoint`, `remove_breakpoint`, `get_debug_state`, `get_stack_trace`, `get_variables`, `resume_execution` | JDWP로 서버 JVM에 붙어 중단점·스택·변수 확인 |
| 화면 | `list_game_clients`, `capture_game_view`, `get_game_capture`, `record_visual_assertion`, `get_visual_run_evidence` | 게임 창 캡처와 시각 판정 기록 (Windows) |
| 게임 조작 | `focus_game_window`, `run_game_chat_command`, `send_game_input` | 플레이어로서 명령 입력, 이동, 클릭 (Windows) |

모두 29개 도구입니다.

## 아키텍처

```text
MCP 호스트 (Claude Code 등)
   │  stdio
   ▼
mcp_server/server.py ── tools/ → services/ → adapters/
   ├─ RCON ─────────────────→ Paper 서버 (mc_server/)
   ├─ 프로세스 관리 ────────→ Paper 서버 (관리 서버 시작·종료)
   ├─ Gradle Wrapper ───────→ plugin_template/ → 플러그인 JAR → 배포
   ├─ Java 헬퍼 (JDI) ──────→ JDWP → Paper JVM
   └─ Win32 (GDI·입력) ─────→ Minecraft 클라이언트 창
```

| 경로 | 역할 |
|---|---|
| `mcp_server/` | Python MCP 서버. `tools/`(도구 등록) → `services/`(작업·검증) → `adapters/`(외부 연결) |
| `debugger_helper/` | JDI로 JVM에 붙는 Java 디버거 헬퍼 |
| `plugin_template/` | `build_plugin`이 쓰는 Gradle 템플릿과 디버거 시험용 샘플 플러그인 |
| `mc_server/` | Paper 테스트 서버 실행 스크립트와 설정 예시 |
| `tests/` | Python 시험과 실제 Paper 검증 드라이버 |

시간이 걸리는 작업(명령, 서버 시작·종료, 빌드, 배포)은 job으로 실행하고, 결과는 `get_job`으로 조회합니다.
실행 여부를 알 수 없는 변경 작업은 자동으로 다시 보내지 않습니다.

## 설치

| 항목 | 버전 |
|---|---|
| Python | 3.11~3.13, [uv](https://docs.astral.sh/uv/) |
| JDK | 17 |
| Paper | 1.20.1 |
| MCP 호스트 | Claude Code 등 |
| 화면 캡처·게임 조작 | Windows 10/11, Minecraft Java 1.20.1 |

```powershell
git clone -b release https://github.com/turing081226/craftmcp.git
cd craftmcp
uv sync --locked --python python
```

Paper 1.20.1을 `mc_server/paper.jar`로 받고 `server.properties`와 EULA를 준비합니다. Paper·Minecraft 서버 JAR는 라이선스상 저장소에 포함하지 않습니다.
단계별 설명은 [설치와 설정](docs/installation.md)에 있습니다.

## 설정

| 파일 | 만드는 방법 | 내용 |
|---|---|---|
| `mcp_server/.env` | `mcp_server/.env.example` 복사 | `MC_SERVER_DIR`, `MC_RCON_PASSWORD` 등 환경변수 |
| `.mcp.json` | `.mcp.example.json` 복사 | MCP 호스트가 실행할 Python 경로 |
| `debugger.local.json` | `debugger.example.json` 복사 (선택) | 디버거 헬퍼, 프로젝트, JDWP 주소 |
| `runtime.local.json` | `runtime.example.json` 복사 (선택) | MCP가 직접 시작·종료·배포할 관리 서버 |

모두 PC마다 다르므로 커밋하지 않습니다. 각 키는 [설치와 설정](docs/installation.md#mcp-서버-설정)을 보세요.

## 사용법

Claude Code에서 `/mcp`를 열어 `craftmcp`가 connected이고 도구가 29개인지 확인한 뒤, 평소 말로 요청합니다.

> "플러그인 빌드해서 서버에 배포하고, 켜졌는지 확인해줘"
> "DamageCalculator 7번째 줄에 중단점 걸고 값 확인해줘"
> "`/heal 4` 입력하기 전과 후를 캡처해서 체력이 올랐는지 봐줘"

요청 예시와 문제 해결은 [사용법](docs/usage.md)에 있습니다.

## 개발 및 테스트

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper --no-daemon test jar compileDebuggee compileDebuggeeWithoutVars
.\.venv\Scripts\python.exe -m unittest discover -s tests -p "test_*.py" -v
.\.venv\Scripts\python.exe -m unittest discover -s tests/debugger_python -p "test_*.py" -v
```

GitHub Actions(`.github/workflows/ci.yml`)가 push마다 Windows에서 같은 시험을 실행합니다.
실제 Paper 서버 검증, 커밋 규칙, 문서 작성 규칙은 [개발과 테스트](docs/development.md)를 보세요.

## 브랜치

| 브랜치 | 내용 |
|---|---|
| `release` | 배포용 MCP 서버. 이 브랜치만으로 설치·실행·시험할 수 있습니다. |
| `main` | 통합 개발 |
| `plugin/wildbound` | 행동이 레벨·직업·스킬·마법·퀘스트·경제·길드로 이어지는 서바이벌 RPG |
| `plugin/mob-morph` | 몹으로 변신해 몹의 공격과 특성 사용 (ProtocolLib 필요) |
| `plugin/marvel-heroes` | 아이언맨·스파이더맨·토르 슈트 |
| `plugin/blaze-fireball` | 블레이즈 막대기 우클릭으로 파이어볼 발사 |
| `plugin/weight-movement` | 장비 무게에 따라 이동 속도 변화 |
| `plugin/presentation-hall` | 게임 안 시청각실 스크린에 발표 슬라이드 표시 (`/present start`) |

`plugin/*` 브랜치는 CraftMCP로 만들고 시험한 Paper 1.20.1 플러그인이며, 각각 브랜치 루트에서 독립적으로 빌드합니다.

## 문서

| 문서 | 내용 |
|---|---|
| [설치와 설정](docs/installation.md) | 요구 사항, Paper 서버 준비, `.env`·`.mcp.json`, 관리 서버 |
| [사용법](docs/usage.md) | 도구 목록, 요청 예시, 문제 해결 |
| [서버와 명령 job](docs/runtime.md) | 서버 시작·종료, 상태 관찰, RCON 명령 job, 로그 읽기 |
| [플러그인 빌드·배포](docs/plugin-build-deploy.md) | 빌드, 배포, 롤백, 상태 조회 |
| [JVM 디버거](docs/debugger.md) | 디버거 준비·설정·도구, 샘플 플러그인 |
| [화면 캡처·게임 입력](docs/client-capture.md) | 캡처, 시각 판정, 키보드·마우스 입력 |
| [헬퍼 통신 계약](docs/debugger-protocol.md) | Python ↔ Java 디버거 헬퍼 메시지 형식 |
| [개발과 테스트](docs/development.md) | 저장소 구조, 시험, 브랜치, 커밋·문서 규칙 |
| [변경 기록](CHANGELOG.md) | 버전별 변경 사항 |

## 주의

- 테스트용 로컬 서버에서만 사용하세요. RCON 비밀번호는 `.env`에만 두고 커밋하지 않습니다.
- 게임 조작은 로그인한 플레이어 권한으로 실행됩니다. 공용·실서버 계정에서는 `CRAFTMCP_GAME_INPUT`을 켜지 마세요.

## 라이선스

[MIT](LICENSE)
