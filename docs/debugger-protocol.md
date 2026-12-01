# 헬퍼 통신 계약

MCP 서버(Python)와 Java 디버거 헬퍼(`debugger_helper/`) 사이의 메시지 형식입니다. 버전은 `protocol_version: 1`입니다.
자체 프로토콜이며 DAP·JDWP 메시지 형식이 아닙니다. 헬퍼를 수정하거나 직접 시험할 때 참고합니다.

## 프로세스와 메시지

- Python이 `java --add-modules jdk.jdi -jar <헬퍼 JAR 절대 경로>`를 인자 배열로 실행합니다.
- stdin/stdout은 UTF-8 JSON Lines입니다. 한 줄에 JSON 객체 하나이며, 한 줄은 최대 1 MiB입니다.
- stdout은 메시지 전용, stderr는 로그 전용입니다.
- 한 프로세스는 동시에 JVM 세션 하나만 관리합니다. detach 후 다시 attach하면 새 `session_id`를 발급합니다.
- 모든 메시지는 `protocol_version`과 `type`을 가집니다. 요청·응답은 문자열 `id`, 이벤트는 단조 증가 정수 `seq`를 가집니다.
- 응답과 이벤트는 섞여서 올 수 있습니다. 응답은 `id`로 연결하며 요청 순서대로 온다고 가정하지 않습니다.
- 정의되지 않은 `method`와 `params` 필드는 거절합니다. 버전이 다르면 연결 실패입니다.

헬퍼가 시작하면 먼저 `ready` 이벤트를 보냅니다. Python은 이를 받은 뒤 요청을 보냅니다.

```json
{"protocol_version":1,"type":"event","seq":1,"event":"ready","session_id":null,"observed_at":"2026-10-13T00:00:00Z","data":{"helper_version":"0.1.0"}}
```

요청과 성공 응답:

```json
{"protocol_version":1,"type":"request","id":"req-1","method":"attach_debugger","params":{"host":"127.0.0.1","port":5005,"connect_timeout_ms":5000,"stop_timeout_ms":10000}}
{"protocol_version":1,"type":"response","id":"req-1","ok":true,"result":{"session_id":"session-1","connection_state":"connected","capabilities":{"stack_trace":true,"variables":true,"object_fields":true,"method_return_events":false}}}
```

오류 응답:

```json
{"protocol_version":1,"type":"response","id":"req-2","ok":false,"error":{"code":"stale_reference","message":"Reference belongs to a resumed stop.","details":{"session_id":"session-1","stop_id":"stop-1"}}}
```

성공 응답은 `result`만, 실패 응답은 `error`만 포함합니다.

## 상태 소유권

- Java 헬퍼가 세션, 연결 상태, 활성 중단, 프레임·객체 참조, 이벤트 순번을 관리합니다.
- Python은 runtime·프로젝트 설정, 요청 ID, 증거 파일을 관리합니다. Java가 발급한 ID를 다시 발급하지 않습니다.
- `session_id`와 `stop_id`는 재사용하지 않습니다. `frame_id`·`object_ref`는 해당 세션·중단에서만 유효합니다.
- `get_debug_state`는 항상 Java의 현재 상태를 반환합니다. Python은 이벤트 순서로 상태를 추측하지 않습니다.

## 메서드

선택이라고 표시한 것 외에는 모두 필수입니다. ID는 문자열이며 정수·불리언·문자열을 구분합니다.

| method | params | result |
|---|---|---|
| `attach_debugger` | `host`, `port`(1~65535), `connect_timeout_ms`, `stop_timeout_ms` | `session_id`, `connection_state`, `capabilities` |
| `set_breakpoint` | `session_id`, `class_name`, `line`; 선택 `source_path`, `class_loader_id` | `breakpoint_id`, `status`, `locations`, `reason` |
| `remove_breakpoint` | `session_id`, `breakpoint_id` | `breakpoint_id`, `removed` |
| `get_debug_state` | `session_id` | `connection_state`, `active_stop`, `breakpoints`, `last_event_seq` |
| `get_stack_trace` | `session_id`, `stop_id`, `thread_id`, `offset`, `limit` | `frames`, `next_offset`, `truncated` |
| `get_variables` | `session_id`, `stop_id`, `offset`, `limit`, `frame_id`와 `object_ref` 중 정확히 하나 | `variables`, `next_offset`, `truncated`, `warnings` |
| `resume_execution` | `session_id`, `stop_id` | `resumed_stop_id` |
| `detach_debugger` | `session_id` | `detached`, `released_stop_ids` |
| `shutdown` | `{}` | `shutdown`. 응답 후 프로세스 종료 |

### 중단점

- `status`는 `pending`, `verified`, `rejected`입니다.
- 로딩되지 않은 클래스는 `pending`으로 두고, 로딩되면 실제 위치에 적용한 뒤 `breakpoint_changed` 이벤트를 보냅니다.
- 실행할 수 없는 줄은 `rejected`이며 다른 줄로 옮기지 않습니다.
- 같은 클래스 이름이 여러 로더에 있으면 `ambiguous_class`와 로더 ID 목록을 반환합니다.
- `locations` 항목: `{class_name, method_name, source_name, line, class_loader_id}`.

### 중단과 프레임

`connection_state`는 `connected`, `disconnected`, `terminated`입니다. `active_stop`은 `null` 또는 다음 객체입니다.

```json
{"stop_id":"stop-1","thread_id":"thread-1","reason":"breakpoint","breakpoint_id":"bp-1","suspend_policy":"event_thread","observed_at":"2026-10-13T00:00:01Z","expires_at":"2026-10-13T00:00:11Z"}
```

`frames` 항목은 `{frame_id, index, class_name, method_name, source_name, line}`이며 스택 맨 위가 `index=0`입니다.

### 변수

```json
{"name":"damage","kind":"primitive","type_name":"int","display_value":"10","object_ref":null,"has_children":false,"truncated":false}
```

- `kind`는 `primitive`, `string`, `null`, `object`, `array`입니다. 배열 요소 이름은 `[0]`처럼 표기합니다.
- `display_value`는 표시용 문자열이며 최대 4096자입니다.
- 자식이 있는 값에만 `object_ref`를 발급합니다. 메서드를 호출하지 않고 필드·배열 요소만 읽습니다.
- `limit` 상한은 100이며 초과하면 `invalid_params`입니다. 응답은 UTF-8로 512 KiB 이내로 유지하고, 넘치면 페이지를 일찍 끝냅니다.
- 지역 변수 정보가 없으면 `debug_info_missing`과 함께 `details.argument_values`, `argument_next_offset`, `this_value`를 반환합니다.

## 이벤트

| event | data | 뜻 |
|---|---|---|
| `ready` | `helper_version` | 입력 접수 시작 |
| `breakpoint_changed` | `breakpoint_id`, `status`, `locations`, `reason` | 중단점 적용 상태 변경 |
| `stopped` | `active_stop`의 필드 | 새 중단 |
| `resumed` | `stop_id`, `reason` (`user`, `lease_expired`, `detach`, `shutdown`, `extra_stop_cleanup`) | 재개 |
| `disconnected` | `reason` (`detach`, `vm_terminated`, `connection_lost`, `shutdown`) | 연결 종료 |

- 중단 기한이 지나도 `resumed`를 보냅니다.
- 조사 중인 중단이 있을 때 다른 스레드가 멈추면 별도 `stop_id`로 기록한 뒤 바로 재개합니다(`extra_stop_cleanup`).
- 같은 위치의 중단점 여러 개는 하나의 중단으로 처리하고 한 번만 재개합니다.

## 오류와 종료

오류 코드: `invalid_params`, `unsupported_method`, `already_attached`, `attach_failed`, `session_not_found`, `breakpoint_not_found`, `breakpoint_unresolved`, `ambiguous_class`, `debug_info_missing`, `not_suspended`, `stale_reference`, `object_collected`, `vm_disconnected`, `resume_failed`, `internal_error`.

- 연결이 끊긴 세션은 `session_not_found`보다 `vm_disconnected`를 먼저 반환합니다.
- 잘못된 JSON·UTF-8·envelope는 stderr에 진단을 남기고 종료 코드 2로 연결을 닫습니다. 올바른 envelope의 잘못된 params는 오류 응답 후 계속 받습니다.
- stdin EOF와 `shutdown`은 중단 해제 → JDI detach → 프로세스 종료 순서로 정리합니다.
- Python은 헬퍼가 종료되면 대기 중인 요청을 `backend_unavailable`로 끝냅니다. timeout 뒤 늦게 온 응답은 기록만 하고 성공으로 바꾸지 않습니다.

## 직접 시험하기

터미널 두 개를 저장소 루트에서 엽니다. 먼저 단독 샘플을 빌드합니다.

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper --no-daemon jar compileDebuggee
```

첫 터미널에서 샘플 JVM을 실행합니다. `READY`가 보이면 아직 `run`을 입력하지 않습니다.

```powershell
java '-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005' -cp debugger_helper/build/fixtures/debuggee io.craftmcp.fixture.Debuggee
```

둘째 터미널에서 헬퍼를 실행하고 `ready`를 확인한 뒤 요청을 한 줄씩 입력합니다. `<...>`는 앞 응답에서 받은 값으로 바꿉니다.

```powershell
java --add-modules jdk.jdi -jar debugger_helper/build/libs/craftmcp-debugger-helper.jar
```

```json
{"protocol_version":1,"type":"request","id":"req-1","method":"attach_debugger","params":{"host":"127.0.0.1","port":5005,"connect_timeout_ms":5000,"stop_timeout_ms":30000}}
{"protocol_version":1,"type":"request","id":"req-2","method":"set_breakpoint","params":{"session_id":"<session_id>","class_name":"io.craftmcp.fixture.Calculator","line":16}}
```

첫 터미널에 `run`을 입력하면 `stopped` 이벤트가 옵니다. 30초 안에 조회합니다.

```json
{"protocol_version":1,"type":"request","id":"req-3","method":"get_stack_trace","params":{"session_id":"<session_id>","stop_id":"<stop_id>","thread_id":"<thread_id>","offset":0,"limit":10}}
{"protocol_version":1,"type":"request","id":"req-4","method":"get_variables","params":{"session_id":"<session_id>","stop_id":"<stop_id>","frame_id":"<frame_id>","offset":0,"limit":100}}
{"protocol_version":1,"type":"request","id":"req-5","method":"resume_execution","params":{"session_id":"<session_id>","stop_id":"<stop_id>"}}
{"protocol_version":1,"type":"request","id":"req-6","method":"shutdown","params":{}}
```

기대 값은 `base=4`, `multiplier=3`, `damage=12`이며, 재개 후 첫 터미널에 `RESULT damage=12`가 출력됩니다.
샘플 명령은 `run`(계산 한 번), `parallel`(두 스레드), `duplicate`(다른 클래스 로더로 같은 클래스 로딩), `quit`(종료)입니다.
샘플 소스는 [tests/fixtures/java_debuggee](../tests/fixtures/java_debuggee/README.md)에 있습니다.

## 관련 문서

- [JVM 디버거](debugger.md)
- [개발과 테스트](development.md#디버거-시험)
