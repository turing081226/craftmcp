# CraftMCP

AI(Claude Code 등 MCP 호스트)가 **Minecraft Paper 플러그인 개발**을 처음부터 끝까지 돕도록 만든 MCP 서버입니다.

AI가 직접 다음을 할 수 있습니다.

- Paper 테스트 서버 시작·종료, 접속자·서버 로그 확인
- Java 소스로 플러그인 **빌드 → 서버 배포 → 활성화 확인 → 롤백**
- JDWP로 서버 JVM에 붙어 **중단점·스택·변수 확인**
- Minecraft 게임 화면 **캡처**, 채팅 명령 입력·이동·클릭 등 **게임 조작**으로 기능을 눈으로 검증

> 처음이라면 **[CraftMCP 사용법](docs/usage.md)** 부터 보세요. 설치·연결, 도구 목록, 요청 예시, 문제 해결이 한 문서에 있습니다.

## 요구 사항

| 프로그램 | 용도 |
|---|---|
| Python 3.11~3.13, [uv](https://docs.astral.sh/uv/) | MCP 서버 실행 |
| JDK 17 | Paper 서버, 플러그인 빌드, 디버거 |
| Paper 1.20.1 | 테스트 서버 ([준비 방법](docs/paper-server-setup.md)) |
| Claude Code 등 MCP 호스트 | AI가 도구를 호출 |
| Windows 10/11 + Minecraft Java 1.20.1 | 화면 캡처·게임 조작을 쓸 때만 |

## 빠른 시작

```powershell
git clone -b release https://github.com/turing081226/craftmcp.git
cd craftmcp
uv sync --locked --python python
```

1. [Paper 서버 준비](docs/paper-server-setup.md)를 따라 `mc_server/`에 `paper.jar`, `server.properties`, EULA를 준비합니다.
   Paper·Minecraft 서버 jar는 라이선스상 이 저장소에 포함하지 않습니다.
2. `mcp_server/.env.example`을 `mcp_server/.env`로 복사하고 `MC_SERVER_DIR`(절대 경로)과 `MC_RCON_PASSWORD`를 채웁니다.
   게임 조작까지 허용하려면 `CRAFTMCP_GAME_INPUT=1`을 추가합니다.
3. `.mcp.example.json`을 `.mcp.json`으로 복사하고 `C:/path/to/craftmcp`를 clone한 절대 경로로 바꿉니다.
4. 저장소 폴더에서 Claude Code를 열고 `/mcp`에서 `craftmcp`가 connected이며 도구가 **29개**인지 확인합니다.
   첫 기동은 10~30초 걸릴 수 있어 `.claude/settings.json`에서 연결 제한을 90초로 늘려 두었습니다.

`.env`와 `.mcp.json`은 PC마다 다르므로 커밋하지 않습니다(`.gitignore` 처리됨).

직접 실행하려면:

```powershell
.\.venv\Scripts\python.exe -m mcp_server.server
```

### JVM 디버거 (선택)

디버거 도구를 쓰려면 Java 헬퍼를 한 번 빌드하고, `debugger.example.json`을 `debugger.local.json`으로 복사한 뒤
MCP 서버 프로세스에 `DEBUGGER_CONFIG=debugger.local.json`을 지정합니다.

```powershell
.\debugger_helper\gradlew.bat -p .\debugger_helper --no-daemon jar
```

자세한 내용은 [JVM 디버거 안내](docs/debugger-python.md)를 참고하세요.

## 제공 도구 (29개)

| 분류 | 도구 |
|---|---|
| 서버 | `list_runtimes`, `get_runtime_status`, `start_server`, `stop_server`, `list_players`, `get_server_log` |
| 명령 job | `execute_command`, `get_job`, `cancel_job` |
| 플러그인 | `build_plugin`, `deploy_plugin`, `rollback_plugin`, `get_plugin_status` |
| 디버거 | `attach_debugger`, `set_breakpoint`, `get_stack_trace`, `get_variables`, `resume_execution` 등 8개 |
| 화면 | `list_game_clients`, `capture_game_view`, `get_game_capture`, `record_visual_assertion`, `get_visual_run_evidence` |
| 게임 조작 | `focus_game_window`, `run_game_chat_command`, `send_game_input` |

요청 예시와 각 도구의 동작은 [사용법](docs/usage.md#2-도구-한눈에-보기)에 있습니다.

## 저장소 구성

| 경로 | 내용 |
|---|---|
| `mcp_server/` | Python MCP 서버 (도구·서비스·어댑터) |
| `debugger_helper/` | JDI 기반 Java 디버거 헬퍼 |
| `plugin_template/` | `build_plugin`이 사용하는 Gradle 템플릿 |
| `plugin_template/blaze_fireball/`, `morph/`, `weight/` | 예제 플러그인 |
| `plugin_template/debugger_sample/` | 디버거·RCON 검증용 샘플 플러그인 |
| `mc_server/` | Paper 서버 실행 스크립트와 `server.properties` 예시 |
| `docs/` | 사용법·설정·도구 계약 문서 |
| `tests/` | 단위·통합 시험 ([테스트 방법](docs/testing.md)) |

## 문서

- [사용법](docs/usage.md) · [Paper 서버 준비](docs/paper-server-setup.md)
- [화면 캡처·게임 입력](docs/client-capture.md)
- [플러그인 빌드·배포](docs/plugin-build-deploy.md) · [도구 입력·결과 계약](docs/tool-contracts.md)
- [JVM 디버거](docs/debugger-python.md) · [Java 헬퍼](docs/debugger-java.md) · [헬퍼 통신 계약](docs/debugger-protocol.md)
- [테스트 방법](docs/testing.md) · [기술 결정](docs/decisions.md)
- [변경 기록](CHANGELOG.md)

## 주의

- 게임 조작은 로그인한 플레이어 권한으로 실행됩니다. 공용·실서버 계정에서는 `CRAFTMCP_GAME_INPUT`을 켜지 마세요.
- 테스트용 로컬 Paper 서버에서만 사용하세요. RCON 비밀번호는 `.env`에만 두고 커밋하지 않습니다.

## 라이선스

[MIT](LICENSE)
