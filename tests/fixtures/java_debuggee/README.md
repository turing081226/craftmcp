# 단독 Java 디버깅 샘플

Minecraft·RCON 없이 Java 디버거 헬퍼를 실제 JVM에 연결해 시험하기 위한 Java 17 프로그램입니다.

| 파일 | 내용 |
|---|---|
| `Debuggee.java` | stdin 명령을 기다립니다. 첫 `run` 전까지 `Calculator` 클래스를 로딩하지 않습니다. |
| `Calculator.java` | `4 * 3 = 12`를 계산하고 객체·배열·순환 참조·긴 한글 문자열을 제공합니다. 16번 줄(`BREAKPOINT_AFTER_CALC`)이 중단점입니다. |

| 명령 | 동작 |
|---|---|
| `run` | 계산 한 번 |
| `parallel` | 두 스레드에서 계산 |
| `duplicate` | 별도 클래스 로더로 같은 이름의 클래스 로딩 |
| `quit` | 정상 종료 |

## 빌드

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper compileDebuggee compileDebuggeeWithoutVars
```

| 산출물 | 내용 |
|---|---|
| `debugger_helper/build/fixtures/debuggee/` | 줄·지역 변수 디버그 정보 포함 |
| `debugger_helper/build/fixtures/no-vars/` | 지역 변수 정보 없음 (`debug_info_missing` 시험용) |

수동 실행 방법은 [헬퍼 통신 계약](../../../docs/debugger-protocol.md#직접-시험하기)을 보세요.
소스를 바꾸면 중단점 줄 번호와 문서를 함께 고칩니다.
