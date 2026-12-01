# 화면 캡처·게임 입력

실행 중인 Minecraft Java 창을 촬영해 AI에게 이미지로 전달하고, AI가 플레이어로서 키보드·마우스를 조작하는 도구입니다.
Windows 10/11 전용이며, 다른 OS에서는 `unsupported_platform` 오류를 반환합니다.

## 준비

1. Minecraft Java 클라이언트와 MCP 서버를 같은 Windows 데스크톱 세션에서 실행합니다.
2. 테스트 서버에 접속하고 확인할 화면을 준비합니다. 창 모드 또는 테두리 없는 창 모드를 권장합니다.
3. 게임 입력까지 쓰려면 `mcp_server/.env`에 `CRAFTMCP_GAME_INPUT=1`을 넣고 MCP 서버를 재시작합니다.

추가 Python 패키지는 필요하지 않습니다. Windows GDI/User32를 `ctypes`로 호출하고 표준 라이브러리로 PNG를 만듭니다.

## 화면 캡처

| 도구 | 입력 | 결과 |
|---|---|---|
| `list_game_clients` | 없음 | `client_id`, 창 제목, PID, 실행 파일, 창 클래스 |
| `capture_game_view` | `client_id`, `run_id`, `label`; 선택 `runtime_id`, `build_id`, `deployment_id`, `delay_seconds`(0~10), `focus_window`(기본 `true`) | PNG 이미지와 메타데이터 |
| `get_game_capture` | `run_id`, `capture_id` | 해시를 다시 확인한 기존 PNG와 메타데이터 |
| `record_visual_assertion` | `run_id`, `capture_id`, `expected`, `observed`, `verdict`(`passed`/`failed`/`unknown`) | 시각 판정 기록 |
| `get_visual_run_evidence` | `run_id`; 선택 `offset`, `limit`(기본 20, 최대 100) | 시간순 촬영·판정 목록과 `next_offset` |

### 사용 흐름

1. `list_game_clients`로 창을 찾습니다. `java.exe`/`javaw.exe`의 GLFW 창이 후보이므로 제목을 확인해 고릅니다.
   게임을 다시 실행하면 `client_id`가 바뀌므로 목록을 다시 조회합니다.
2. 기능 실행 전 화면을 촬영합니다.

   ```json
   {"client_id": "목록에서_받은_ID", "run_id": "shop-test-001", "label": "before-purchase"}
   ```

3. 기능을 실행하고 같은 `run_id`, 다른 `label`(예: `after-purchase`)로 다시 촬영합니다.
4. 이미지를 보고 판정을 기록합니다.

   ```json
   {
     "run_id": "shop-test-001",
     "capture_id": "촬영_결과의_capture_id",
     "expected": "구매 완료 문구와 구매한 아이템이 표시됨",
     "observed": "완료 문구가 보이며 해당 아이템이 인벤토리에 표시됨",
     "verdict": "passed"
   }
   ```

- 촬영 전 게임 창을 자동으로 앞으로 가져옵니다(`focus_window=false`로 끌 수 있음).
- 이미지는 창 테두리를 뺀 클라이언트 영역이며, 비율을 유지해 최대 1920×1080으로 줄입니다.
- `record_visual_assertion`은 호출자(AI·사용자)의 판단을 기록할 뿐, 이미지를 스스로 분석하지 않습니다.
- 모든 응답의 `functional_result`는 `unknown`입니다. 시각 판정이 `passed`여도 게임 로직이 성공했다는 뜻은 아닙니다.
  금액·권한·DB처럼 화면으로 확정할 수 없는 항목은 서버 로그나 상태 조회로 따로 확인합니다.

### 증거 저장

촬영 결과는 `.cache/client-captures/<run_id>/`에 저장되며 커밋하지 않습니다.

| 파일 | 내용 |
|---|---|
| `<capture_id>.png` | 촬영 이미지 |
| `<capture_id>.json` | 이미지 SHA-256, 촬영 시각, 창 정보, 크기·좌표, `label`, 상관 ID |
| 판정 JSON | `capture_id`와 이미지 해시에 연결된 시각 판정 |

- ID는 영문·숫자로 시작하는 1~64자의 영문·숫자·`_`·`-`입니다. 저장 경로는 지정할 수 없습니다.
- `run_id`당 기록 1000개, PNG 8 MiB까지입니다.
- `runtime_id`·`build_id`·`deployment_id`는 호출자가 준 참조를 그대로 저장하며 실제 서버와 일치하는지는 검증하지 않습니다(`correlation_verified=false`).

## 게임 입력

| 도구 | 설명 |
|---|---|
| `focus_game_window` | 최소화를 풀고 게임 창을 앞으로 가져옵니다. 키·클릭은 보내지 않으며 `CRAFTMCP_GAME_INPUT` 없이도 동작합니다. |
| `run_game_chat_command` | T → 텍스트 입력 → Enter. `/heal 4`처럼 RCON으로 실행할 수 없는 플레이어 명령에 사용합니다. |
| `send_game_input` | `actions` 배열을 순서대로 실행합니다. |

`send_game_input`의 동작 형식:

| 동작 | 형식 |
|---|---|
| 키 누르기 | `{"type":"key","keys":["w","ctrl"],"hold_ms":1000}` |
| 클릭 | `{"type":"click","button":"left","hold_ms":50,"count":1}` (`left`, `right`, `middle`) |
| 시점 회전 | `{"type":"look","dx":600,"dy":-100}` (+dx 오른쪽, +dy 아래) |
| 휠 | `{"type":"scroll","amount":-1}` |
| 글자 입력 | `{"type":"type_text","text":"안녕"}` (이미 열린 채팅·표지판 등에) |
| 대기 | `{"type":"wait","ms":500}` |

```json
{"client_id": "목록에서_받은_ID", "actions": [
  {"type": "key", "keys": ["w"], "hold_ms": 1000},
  {"type": "look", "dx": 300},
  {"type": "click", "button": "right"}
]}
```

- 기본 조작: `w`/`a`/`s`/`d` 이동, `space` 점프, `shift` 웅크리기, `ctrl` 달리기, `e` 인벤토리, `q` 버리기, `1`~`9` 핫바.
- 좌클릭은 공격·채굴(블록을 부수려면 `hold_ms` 1000~3000), 우클릭은 사용·설치입니다.
- `look`은 마우스 이동량입니다. 실제 회전 각도는 마우스 감도에 따라 다르므로 캡처로 확인하며 맞춥니다.
- 게임이 포커스를 잃으면 일시정지 메뉴가 열립니다. 캡처로 확인하고 `escape`로 닫습니다. F3+P로 이 동작을 끌 수 있습니다.

### 안전장치

- 목록에서 고른 창(핸들·PID·프로세스 시작 시각이 일치)에만 입력합니다.
- 매 동작 전과 키를 누르는 동안 게임 창이 앞에 있는지 확인합니다. 다른 창으로 바뀌면 `focus_lost`로 즉시 멈추고 눌린 키·버튼을 모두 뗍니다.
- 호출당 동작 50개, 누르기·대기 합계 30초, 텍스트 256자(줄바꿈 불가), 시점 이동 ±3000까지입니다.
- 결과의 `functional_result`는 `unknown`입니다. 입력이 전달되었다고 기능이 성공한 것은 아니므로 캡처와 로그로 확인합니다.

## 오류 코드

| 코드 / 경고 | 뜻과 조치 |
|---|---|
| `unknown_client` / `stale_client` | 게임 창 목록을 다시 조회하고 선택 |
| `client_not_foreground` | Minecraft를 앞으로 가져옴. 필요하면 `delay_seconds` 사용 |
| `client_not_visible` | 최소화·숨김 상태를 해제 |
| `client_occluded` | 게임을 가린 창(메시지에 이름 표시)을 치우고 재시도 |
| `overlay_windows_present` | 투명 오버레이가 겹쳐 있으나 촬영은 진행됨. 오버레이가 찍혔는지 확인 |
| `client_offscreen` | 창 전체가 모니터 안에 오도록 이동 |
| `client_changed` | 촬영 중 창 위치가 바뀌어 저장하지 않음 |
| `capture_busy` / `input_busy` | 진행 중인 촬영·입력이 끝난 뒤 다시 요청 |
| `focus_failed` | Windows가 창 전환을 거부함. 게임 창을 한 번 직접 클릭 |
| `focus_lost` | 입력 중 다른 창으로 전환되어 멈춤 |
| `input_disabled` | `CRAFTMCP_GAME_INPUT=1` 설정 후 MCP 서버 재시작 |
| `input_blocked` | 게임이 관리자 권한으로 실행 중. 일반 권한으로 실행 |
| `possible_blank_frame` | 단색 프레임. 게임 화면이 제대로 찍혔는지 이미지를 확인 |
| `evidence_modified` | 저장된 PNG가 바뀜. 새로 촬영 |

## 한계

- 데스크톱 화면을 복사하는 방식이므로 촬영 순간의 아주 짧은 오버레이까지 막을 수는 없습니다.
- GPU 독점 전체 화면, 원격·잠금 세션에서는 검은 화면이나 촬영 실패가 생길 수 있습니다.
- 단색 경고만으로 모든 렌더링 실패를 알 수는 없으므로 반환된 이미지를 직접 확인해야 합니다.
- OCR, 기준 이미지 자동 비교, 시나리오 자동 실행은 포함하지 않습니다.

## 관련 문서

- [사용법](usage.md)
- [설치와 설정](installation.md)
