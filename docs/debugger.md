# JVM 디버거

AI가 JDWP로 Paper 서버 JVM에 연결해 중단점을 걸고 스택·변수를 읽는 도구입니다.
Java 헬퍼(`debugger_helper/`)가 JDI로 JVM에 붙고, MCP 서버가 [통신 계약](debugger-protocol.md)으로 헬퍼를 제어합니다.

## 준비

1. Java 헬퍼를 빌드합니다.

   ```powershell
   .\debugger_helper\gradlew.bat -p debugger_helper --no-daemon jar
   ```

   결과: `debugger_helper/build/libs/craftmcp-debugger-helper.jar`. 첫 빌드는 Gradle과 의존성을 내려받습니다.

2. 서버를 JDWP와 함께 실행합니다. `mc_server\start-debug.bat`은 `127.0.0.1:5005`에서 JDWP를 열고 RCON 설정은 그대로 둡니다.
   다른 방법으로 실행한다면 `-jar` 앞에 다음 옵션을 넣습니다.

   ```text
   -agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005
   ```

3. 디버거 설정을 만들고 `.env`에 `DEBUGGER_CONFIG=debugger.local.json`을 추가합니다.

   ```powershell
   Copy-Item debugger.example.json debugger.local.json
   ```

게임 포트(25565)와 JDWP 포트(5005)는 다릅니다. VS Code에서 직접 붙으려면 `.vscode/launch.json`의 "Attach to Paper JVM"을 사용합니다.

## 설정

| 키 | 설명 |
|---|---|
| `helper_jar` | 빌드한 헬퍼 JAR 경로 |
| `java_executable` | JDI가 포함된 JDK 17의 `java` |
| `evidence_dir` | 증거 기록 폴더. 기본 `data/debugger` |
| `ready_timeout`, `request_timeout`, `shutdown_timeout` | 헬퍼 준비·요청·종료 기한(초) |
| `connect_timeout_ms`, `stop_timeout_ms` | JVM 연결 기한, 중단 유지 기한(밀리초) |
| `projects.<id>.root` | 소스 루트. 도구의 `source_path`는 이 안으로 제한됩니다. |
| `projects.<id>.artifact_jar` | 빌드 또는 배포한 JAR |
| `runtimes.<id>.project_id` | 이 서버에서 디버깅할 프로젝트 |
| `runtimes.<id>.host`, `port` | JDWP 주소 |
| `runtimes.<id>.jar` | 서버 JAR. 이 JAR가 있는 폴더가 `MC_SERVER_DIR`과 같아야 합니다. |
| `runtimes.<id>.boot_id`, `server_version` | 선택 기록값. 모르면 `null` |

상대 경로는 저장소 루트 기준입니다. `debugger.local.json`과 수집한 증거는 커밋하지 않습니다.

## 도구

| 도구 | 입력 |
|---|---|
| `attach_debugger` | `runtime_id`, `project_id` |
| `set_breakpoint` | `session_id`, `class_name`, `line`, 선택 `source_path`, `class_loader_id` |
| `remove_breakpoint` | `session_id`, `breakpoint_id` |
| `get_debug_state` | `session_id` |
| `get_stack_trace` | `session_id`, `stop_id`, `thread_id`, `offset`(기본 0), `limit`(기본 20) |
| `get_variables` | `session_id`, `stop_id`, `frame_id` 또는 `object_ref` 중 하나, `offset`, `limit` |
| `resume_execution` | `session_id`, `stop_id` |
| `detach_debugger` | `session_id` |

일반적인 흐름: `attach_debugger` → `set_breakpoint` → 기능 실행 → `get_debug_state`로 `stop_id`·`thread_id` 확인 →
`get_stack_trace` → `get_variables` → `resume_execution` → `remove_breakpoint` → `detach_debugger`.

## 결과와 오류

성공은 `{ok: true, result, evidence}`, 실패는 `{ok: false, error: {code, message, details}, evidence}`입니다.

- 중단점 상태는 `pending`(클래스 미로딩), `verified`, `rejected`(실행할 수 없는 줄)입니다. 다른 줄로 옮기지 않습니다.
- `limit`의 상한은 100, 값 표시는 최대 4096자입니다. 남은 항목은 `next_offset`으로 이어 읽습니다.
- 객체·배열은 `object_ref`로 한 단계씩 펼칩니다. 자동으로 재귀 확장하지 않으며 getter나 `toString`을 실행하지 않습니다.

| 오류 코드 | 뜻과 조치 |
|---|---|
| `attach_failed` | JDWP 주소에 연결할 수 없음. 서버를 JDWP와 함께 실행했는지 확인 |
| `stale_reference` | 이미 재개되었거나 중단 기한이 지난 참조. 새 중단에서 다시 조회 |
| `debug_info_missing` | 지역 변수 정보 없음. `details.argument_values`와 `this_value`로 대신 조회 |
| `ambiguous_class` | 같은 클래스가 여러 로더에 있음. `class_loader_id`를 지정 |
| `not_suspended` | 중단 상태가 아님 |
| `vm_disconnected` | JVM 연결이 끊김. 서버 재시작 후 다시 `attach_debugger` |
| `session_not_found` | 없는 세션 |
| `backend_unavailable` | 헬퍼 프로세스가 종료됨. 헬퍼 JAR와 JDK 17 확인 |

## 참조 수명

- 세션·중단·프레임·객체 ID는 Java 헬퍼가 발급하며, 그 중단(`stop_id`) 안에서만 유효합니다.
- 중단은 `stop_timeout_ms`가 지나면 자동으로 재개됩니다. 조회는 기한을 연장하지 않습니다.
- 재개, detach, JVM 연결 끊김 이후의 이전 참조는 거절됩니다.
- 요청 timeout은 실행 여부를 알 수 없다는 뜻입니다. `attach`·`resume`을 자동으로 다시 보내지 않습니다.
- 서버 종료·배포 전에는 해당 runtime의 세션이 먼저 해제됩니다.

## 증거

`data/debugger/<run_id>/evidence.jsonl`에 요청·응답·이벤트, 세션의 프로젝트·runtime, Git HEAD, JAR SHA-256, 조회한 값과 `source_path`의 해시를 UTC 시각과 함께 기록합니다.
`source_match`의 기본값은 `unverified`입니다. 로컬 해시가 같아도 실행 중인 소스와 같다고 단정하지 않습니다.

## 샘플 플러그인

`plugin_template/debugger_sample/`은 디버거를 시험하기 위한 Paper 플러그인입니다. 자세한 내용은 [디버거 샘플](../plugin_template/debugger_sample/README.md)을 보세요.

| 항목 | 값 |
|---|---|
| 프로젝트 ID | `debugger-sample` |
| 클래스 | `io.github.craftmcp.debuggersample.DamageCalculator` |
| 중단점 | 7번 줄 `return result;` (메서드 `calculate`) |
| 콘솔 명령 | `craftdebug calculate <run_id> 7 3` (로컬 콘솔 전용) |
| RCON 명령 | `craftdebugrcon calculate <run_id> 7 3` (RCON 전용, `execute_command`의 `debugger.calculate.v1`) |
| 기대 값 | `base=7`, `bonus=3`, `damage=10`, `result` 객체, `inputs=[7, 3]` |

RCON 명령의 출력은 두 줄이며, 마지막 줄의 `end=1`이 완료 표식입니다.

```text
CRAFTDEBUG_RCON v=1 status=started run_id=rcon-demo-001 base=7 bonus=3
CRAFTDEBUG_RCON v=1 status=ok run_id=rcon-demo-001 base=7 bonus=3 damage=10 end=1
```

오류는 `status=error ... code=<코드> end=1`이며 코드는 `REMOTE_CONSOLE_REQUIRED`, `INVALID_ARGS`, `INVALID_INTEGER`, `INTEGER_OVERFLOW`입니다.
명령이 중단점에 멈춰 있는 동안 job은 `running`이고, `resume_execution` 후 `succeeded`가 됩니다.

## 디버거 전용 실행

디버거 도구만 필요하면 별도 진입점을 사용할 수 있습니다.

```powershell
.\.venv\Scripts\python.exe -m mcp_server.debugger_app --config debugger.local.json
```

`--mock-helper`를 붙이면 실제 JVM 없이 모의 헬퍼로 동작하며, 모든 결과에 `simulated=true`가 기록됩니다.

## 한계

- 메서드 호출, 표현식 평가, 변수 변경, step, hot swap은 지원하지 않습니다.
- static 필드는 조회하지 않습니다.
- 다른 스레드가 객체를 바꾸는 중이면 JVM 전체의 같은 시점 스냅샷으로 해석할 수 없습니다.
- Windows·JDK 17에서 검증했습니다. 다른 OS와 원격 JVM은 검증하지 않았습니다.

## 관련 문서

- [헬퍼 통신 계약](debugger-protocol.md)
- [개발과 테스트](development.md#디버거-시험)
