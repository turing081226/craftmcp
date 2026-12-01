# CraftMCP

AI(Claude Code 등 MCP 호스트)가 **Minecraft Paper 플러그인 개발**을 처음부터 끝까지 돕도록 만든 MCP 서버입니다.

- Paper 테스트 서버 시작·종료, 접속자·서버 로그 확인
- Java 소스로 플러그인 **빌드 → 배포 → 활성화 확인 → 롤백**
- JDWP로 서버 JVM에 붙어 **중단점·스택·변수 확인**
- 게임 화면 **캡처**, 채팅 명령·이동·클릭 등 **게임 조작**으로 기능을 눈으로 검증

## 빠른 시작

```powershell
git clone -b release https://github.com/turing081226/craftmcp.git
cd craftmcp
uv sync --locked --python python
```

1. Paper 1.20.1을 `mc_server/paper.jar`로 받고 `server.properties`·EULA를 준비합니다.
2. `mcp_server/.env.example`을 `mcp_server/.env`로 복사하고 `MC_SERVER_DIR`, `MC_RCON_PASSWORD`를 채웁니다.
3. `.mcp.example.json`을 `.mcp.json`으로 복사하고 저장소 경로를 바꿉니다.
4. Claude Code에서 `/mcp`를 열어 `craftmcp`가 connected이고 도구가 29개인지 확인합니다.

단계별 설명은 [설치와 설정](docs/installation.md)에 있습니다. Paper·Minecraft 서버 JAR는 라이선스상 저장소에 포함하지 않습니다.

## 요구 사항

| 항목 | 버전 |
|---|---|
| Python | 3.11~3.13, [uv](https://docs.astral.sh/uv/) |
| JDK | 17 |
| Paper | 1.20.1 |
| MCP 호스트 | Claude Code 등 |
| 화면 캡처·게임 조작 | Windows 10/11, Minecraft Java 1.20.1 |

## 도구

| 분류 | 도구 |
|---|---|
| 서버 | `list_runtimes`, `get_runtime_status`, `start_server`, `stop_server`, `list_players`, `get_server_log` |
| 명령 job | `execute_command`, `get_job`, `cancel_job` |
| 플러그인 | `build_plugin`, `deploy_plugin`, `rollback_plugin`, `get_plugin_status` |
| 디버거 | `attach_debugger`, `detach_debugger`, `set_breakpoint`, `remove_breakpoint`, `get_debug_state`, `get_stack_trace`, `get_variables`, `resume_execution` |
| 화면 | `list_game_clients`, `capture_game_view`, `get_game_capture`, `record_visual_assertion`, `get_visual_run_evidence` |
| 게임 조작 | `focus_game_window`, `run_game_chat_command`, `send_game_input` |

요청 예시는 [사용법](docs/usage.md)을 보세요.

## 예제 플러그인

`plugin_template/` 아래의 예제는 CraftMCP로 만들고 시험한 플러그인입니다. 모두 Paper 1.20.1, Java 17용입니다.

| 플러그인 | 내용 |
|---|---|
| [Wildbound](plugin_template/wildbound/README.md) | 행동이 레벨·직업·스킬·마법·퀘스트·경제·길드로 이어지는 서바이벌 RPG |
| [MobMorph](plugin_template/morph/README.md) | 몹으로 변신해 몹의 공격과 특성 사용 (ProtocolLib 필요) |
| [BlazeFireball](plugin_template/blaze_fireball/README.md) | 블레이즈 막대기 우클릭으로 파이어볼 발사 |
| [WeightMovement](plugin_template/weight/README.md) | 장비 무게에 따라 이동 속도 변화 |
| [디버거 샘플](plugin_template/debugger_sample/README.md) | JVM 디버거·RCON 시험용 |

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
| [개발과 테스트](docs/development.md) | 저장소 구조, 시험, 커밋·문서 규칙 |
| [변경 기록](CHANGELOG.md) | 버전별 변경 사항 |

## 주의

- 테스트용 로컬 서버에서만 사용하세요. RCON 비밀번호는 `.env`에만 두고 커밋하지 않습니다.
- 게임 조작은 로그인한 플레이어 권한으로 실행됩니다. 공용·실서버 계정에서는 `CRAFTMCP_GAME_INPUT`을 켜지 마세요.

## 라이선스

[MIT](LICENSE)
