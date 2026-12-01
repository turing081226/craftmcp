# 서버와 명령 job

테스트 서버를 조회·시작·종료하고, RCON 명령을 job으로 실행하고, 서버 로그를 읽는 도구입니다.

## 개념

| 용어 | 뜻 |
|---|---|
| runtime | 하나의 Paper 서버. 디버거 설정의 `runtimes`에 등록한 ID(기본 `paper-local`)로 가리킵니다. |
| 관리 서버 | MCP가 직접 시작한 서버. `start_server`·`stop_server`·배포·롤백은 관리 서버에서만 동작합니다. ([설정](installation.md#관리-서버-설정)) |
| job | 시간이 걸리는 작업(명령, 시작·종료, 배포)의 실행 단위. 도구는 즉시 job을 반환하고, 결과는 `get_job`으로 조회합니다. |
| `request_id` | 변경 요청의 중복 방지 ID. 같은 ID와 같은 입력은 같은 job으로 연결되고, 다른 입력은 거절됩니다. |
| `run_id` | 여러 도구 호출을 하나의 시험으로 묶는 ID. 증거 기록에 보존됩니다. |

## 도구

| 도구 | 입력 | 결과 |
|---|---|---|
| `list_runtimes` | 없음 | 등록된 runtime과 관찰 가능한 채널 |
| `get_runtime_status` | `runtime_id` | 프로세스·RCON·JDWP·중단·게임 준비 상태 |
| `start_server` | `runtime_id`, `request_id`, 선택 `run_id`, `timeout_seconds`(기본 120) | 시작 job |
| `stop_server` | `runtime_id`, `request_id`, 선택 `run_id`, `timeout_seconds`(기본 30) | 종료 job |
| `list_players` | 선택 `runtime_id` | 접속자 목록 (RCON `list`) |
| `get_server_log` | 선택 `start_offset`, `max_lines`(1~1000, 기본 100), `cursor`, `runtime_id` | 완성된 로그 줄과 다음 `cursor` |
| `execute_command` | `command_id`, `arguments`, `runtime_id`, 선택 `request_id`, `run_id`, `timeout_seconds`(기본 5) | 명령 job |
| `get_job` | `job_id`, 선택 `page`, `page_size`(기본 4000) | job 상태와 출력 |
| `cancel_job` | `job_id` | 전송 전이면 취소, 실행 중이면 `unknown`으로 표시 |

`start_server`·`stop_server`의 `timeout_seconds`는 최대 300초입니다.

## 결과 형식

`list_runtimes`, `get_runtime_status`, `start_server`, `stop_server`는 공통 결과 형식을 사용합니다.
`ok=true`는 조회를 처리했다는 뜻이며 서버나 게임이 정상이라는 보증은 아닙니다.

```json
{
  "schema_version": 1,
  "ok": false,
  "result": null,
  "error": {"code": "runtime_not_found", "message": "The runtime is not registered."},
  "observed_at": "2026-11-10T00:00:00Z",
  "warnings": [],
  "evidence_ids": []
}
```

명령 job 도구(`execute_command`, `get_job`, `cancel_job`)와 `get_server_log`는 `ok`, `stage`, `errors`, `raw_output`을 담은 JSON 문자열을 반환합니다.

## 상태 관찰

`get_runtime_status`는 `process`, `rcon`, `jdwp`, `suspension`, `game_ready` 다섯 항목을 각각 독립적으로 관찰합니다.

```json
{"status": "unknown", "value": null, "source": "runner_unavailable", "observed_at": "2026-11-10T00:00:00Z", "details": {}}
```

| `status` | 뜻 |
|---|---|
| `observed` | 해당 출처가 실제로 보고한 값 |
| `unknown` | 관찰 실패·기한 초과 등으로 알 수 없음. 서버가 꺼졌다는 뜻은 아닙니다. |
| `unsupported` | 이 채널의 관찰 기능이 연결되지 않음 |

- 채널은 동시에 조회하며 각 채널의 기한은 기본 1초입니다.
- `game_ready=true`는 현재 부팅 로그에서 준비 완료 표식을 봤을 때만 반환합니다.
- 포트 열림, RCON 인증 성공, 플러그인 활성화, 게임 준비 완료는 서로 추론하지 않습니다.
- JDWP 상태는 기존 디버거 세션에서만 읽습니다. 상태 조회 때문에 JDWP에 새로 접속하지 않습니다.

## 서버 시작과 종료

- 관리 서버는 등록된 JAR와 JDWP 주소로만 시작합니다. Windows에서는 콘솔 창을 숨깁니다.
- 정상 종료는 서버 콘솔에 `stop`을 한 번 보내고 프로세스 종료를 확인합니다. 강제 종료하거나 `stop`을 다시 보내지 않습니다.
- 종료하기 전에 해당 runtime에 붙은 디버거 세션을 먼저 해제합니다.
- 자동 재시작은 하지 않습니다. 다시 켜려면 `start_server`를 호출합니다.
- `start_timeout`·`stop_timeout`은 결과를 알 수 없다는 뜻입니다. 자동으로 다시 시도하지 않습니다.
- 완료된 job의 `raw_output`에는 `runtime_id`, `phase`, `boot_id`, `pid`, `game_ready`(종료 시 `exit_confirmed`)가 JSON으로 들어 있습니다.

주요 오류 코드: `runtime_unmanaged`, `runtime_not_owned`, `ownership_unknown`, `operation_busy`, `start_failed`, `start_timeout`, `stop_timeout`, `debugger_release_failed`.

## 명령 job

`execute_command`는 허용 목록의 명령만 실행합니다. 임의의 콘솔 명령은 받지 않습니다.

| `command_id` | `arguments` | 실행되는 명령 |
|---|---|---|
| `list_players` | 없음 | `list` |
| `say` | `{"message": "..."}` | `say <message>` |
| `debugger.calculate.v1` | `{"base": 정수, "bonus": 정수}` (`run_id` 필수) | `craftdebugrcon calculate <run_id> <base> <bonus>` ([디버거 샘플](debugger.md#샘플-플러그인)) |

`runtime_id`는 RCON이 연결된 runtime이어야 합니다. `.env`의 `MC_RUNTIME_ID`나 runtime 설정의 `rcon`으로 연결합니다.

`get_job`의 주요 필드:

| 필드 | 값 |
|---|---|
| `status` | `queued`, `running`, `succeeded`, `failed`, `unknown`, `cancelled` |
| `sent` / `execution_status` | `not_sent`, `unknown`, `confirmed` |
| `raw_output`, `parsed_output` | RCON 응답 원문과 해석 결과 |
| `output_has_more` | `true`면 다음 `page`를 조회 |

- `timeout_seconds`는 대기열 대기, 접속, 인증, 응답을 모두 포함한 총 기한입니다.
- 대기열에서 기한이 끝나면 `failed`/`not_sent`, 실행 중 기한 초과나 연결 끊김은 `unknown`입니다.
- `unknown`은 명령이 실행됐는지 알 수 없다는 뜻입니다. 같은 변경 명령을 자동으로 다시 보내지 않습니다.
- 중복 방지는 MCP 서버 프로세스가 살아 있는 동안만 유지됩니다.

## 서버 로그 읽기

1. 처음에는 `get_server_log(max_lines=100)`을 호출합니다.
2. 이어서 읽을 때는 응답의 `next_cursor`를 그대로 `cursor`에 넘깁니다.

- 로그 파일 교체, 잘림, 이미 읽은 내용의 변경을 감지하면 `reset=true`와 `reset_reason`을 반환하고 새 로그의 처음부터 읽습니다.
- 개행이 없는 마지막 줄은 다음 호출에서 반환하므로 나뉘어 기록된 UTF-8 문자가 깨지지 않습니다.
- `cursor` 없이 양수 `start_offset`만 넘기면 `reset_required=true`로 거절합니다.

## 관련 문서

- [설치와 설정](installation.md)
- [플러그인 빌드·배포](plugin-build-deploy.md)
- [JVM 디버거](debugger.md)
