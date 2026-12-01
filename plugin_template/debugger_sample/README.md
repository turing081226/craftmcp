# 디버거 샘플

CraftMCP의 [JVM 디버거](../../docs/debugger.md)를 시험하기 위한 Paper 플러그인입니다. 고정된 덧셈을 계산하며 게임 상태를 바꾸지 않습니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/craftmcp-debugger-sample.jar` (source·lines·vars 디버그 정보 포함) |

## 명령어

| 명령어 | 허용 sender | 출력 |
|---|---|---|
| `craftdebug calculate <run_id> <base> <bonus>` | 로컬 서버 콘솔만 | `CRAFTDEBUG status=ok run_id=... damage=...` |
| `craftdebugrcon calculate <run_id> <base> <bonus>` | RCON만 | `CRAFTDEBUG_RCON v=1 ... end=1` (두 줄) |

허용되지 않은 sender는 `LOCAL_CONSOLE_REQUIRED` 또는 `REMOTE_CONSOLE_REQUIRED`로 거절합니다.
RCON 명령은 CraftMCP의 `execute_command`(`command_id=debugger.calculate.v1`)로 실행합니다.

## 중단점

| 항목 | 값 |
|---|---|
| 클래스 | `io.github.craftmcp.debuggersample.DamageCalculator` |
| 줄 | 7 (`return result;`) |
| 지역 변수 | `runId`, `base`, `bonus`, `damage`, `result` |
| `result` 필드 | `damage`, `base`, `bonus`, `runId`, `inputs` (배열) |

`7 3`을 넣으면 `base=7`, `bonus=3`, `damage=10`, `inputs=[7, 3]`입니다.
중단점 줄을 바꾸면 `mcp_server/services/debugger_fixture.py`의 `BREAKPOINT_LINE`과 시험도 함께 고칩니다.

## 빌드와 설치

저장소 루트에서 빌드합니다. JUnit 시험(합성 sender)이 함께 실행됩니다.

```powershell
.\plugin_template\debugger_sample\gradlew.bat -p plugin_template/debugger_sample build
```

JAR를 `mc_server/plugins/`에 복사하고 서버를 `start-debug`로 다시 시작합니다. 디버거 설정의 프로젝트 ID는 `debugger-sample`입니다.
실제 서버에서의 전체 검증은 [개발과 테스트](../../docs/development.md#실제-paper-검증)를 보세요.
