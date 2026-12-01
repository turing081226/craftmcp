# 개발과 테스트

CraftMCP 코드를 수정하거나 기여할 때 필요한 저장소 구조, 시험 방법, 커밋 규칙, 문서 작성 규칙입니다.
모든 명령은 저장소 루트의 PowerShell에서 실행합니다.

## 저장소 구조

| 경로 | 내용 |
|---|---|
| `mcp_server/server.py` | 공용 MCP 진입점. 모든 도구를 한 앱에 등록합니다. |
| `mcp_server/tools/` | MCP 도구 등록 (runtime, plugins, debugger, client_capture, game_input) |
| `mcp_server/services/` | 도구 뒤의 서비스 (runtime 수명, job, 빌드·배포, 디버거, 캡처, 로그) |
| `mcp_server/adapters/` | 외부 연결 (RCON, 디버거 헬퍼 프로세스, Windows 창·입력) |
| `mcp_server/models/contracts.py` | 공통 결과 형식과 runtime 모델 |
| `mcp_server/debugger_app.py` | 디버거 전용 진입점 |
| `debugger_helper/` | JDI 기반 Java 디버거 헬퍼 (Gradle) |
| `plugin_template/` | `build_plugin`이 쓰는 Gradle 템플릿(`build.gradle`, `settings.gradle`, Wrapper, `src/main/resources/plugin.yml`) |
| `plugin_template/debugger_sample/` | 디버거·RCON 시험용 샘플 플러그인 (디버거 설정의 `debugger-sample` 프로젝트) |
| `mc_server/` | Paper 서버 실행 스크립트와 `server.properties` 예시 |
| `tests/` | Python 시험과 실제 Paper 검증 드라이버 |
| `tests/fixtures/java_debuggee/` | Minecraft 없이 디버거 헬퍼를 시험하는 Java 샘플 |
| `docs/` | 문서 |
| `.github/workflows/ci.yml` | GitHub Actions 시험 |

## 환경 준비

```powershell
uv sync --locked --python python
java -version    # 17.x
```

의존성은 `pyproject.toml`과 `uv.lock`으로 관리합니다. 첫 Gradle 실행은 네트워크가 필요합니다.

## Python 시험

서버 없이 실행되는 시험입니다. 두 경로를 각각 실행합니다.

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -p "test_*.py" -v
.\.venv\Scripts\python.exe -m unittest discover -s tests/debugger_python -p "test_*.py" -v
```

첫 번째는 job·RCON·로그·빌드·배포·runtime·캡처·통합 계약 시험을, 두 번째는 디버거 시험을 실행합니다.
임시 파일과 루프백 포트만 사용하며 실제 Paper 서버는 필요하지 않습니다.

도구 등록만 빠르게 확인하려면:

```powershell
.\.venv\Scripts\python.exe -c "import asyncio; from mcp_server.server import mcp; print(len(asyncio.run(mcp.get_tools())))"
```

기대 결과는 `29`입니다.

## 디버거 시험

실제 JDI 시험에는 Java 헬퍼와 디버그 정보 유무가 다른 샘플 두 개가 필요합니다. 없으면 7개 시험이 skipped로 표시되므로 skipped 수를 꼭 확인하세요.

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper --no-daemon jar compileDebuggee compileDebuggeeWithoutVars
.\.venv\Scripts\python.exe tests/debugger_python/test_java_helper.py -v
```

Java 헬퍼 자체 시험(실제 JVM 프로세스 사용):

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper --no-daemon test
```

보고서는 `debugger_helper/build/reports/tests/test/index.html`에 생성됩니다.

## 플러그인 빌드 시험

실제 Gradle로 빌드하는 시험은 환경변수로 켭니다.

```powershell
$env:CRAFTMCP_REAL_BUILD = '1'
.\.venv\Scripts\python.exe -m unittest discover -s tests/plugins -p test_plugins.py -k RealBuildTests -v
```

## 실제 Paper 검증

아래 드라이버는 지정한 서버 폴더의 `paper.jar`·EULA·캐시를 `.cache/` 아래 임시 폴더로 복사해 새 월드와 임시 포트로 실행합니다.
원본 서버의 월드·플러그인·설정은 바꾸지 않습니다. 원본 서버에서 EULA에 미리 동의해 두어야 합니다.

| 드라이버 | 검증 내용 |
|---|---|
| `tests/debugger_python/probe_paper.py --server-dir mc_server` | 디버거 샘플: 중단점 → 변수 조회 → 재개 → 정상 완료 |
| `tests/integration/probe_rcon_paper.py --server-dir mc_server --recoveries` | RCON 명령 job과 디버거를 함께: 중단 중 job `running`, 재개 후 `succeeded`, lease 만료·detach 복구 |
| `tests/plugins/probe_paper.py --server-dir mc_server` | 배포 → `onEnable` 실패 → 롤백 → 시작 실패 → 복구 |
| `tests/runtime/probe_paper_lifecycle.py --server-dir mc_server` | 관리 서버 시작·종료 |
| `tests/probe_managed_paper.py --server-dir mc_server` | 공용 MCP의 조회·디버거·배포·재시작 전체 흐름 |

```powershell
.\.venv\Scripts\python.exe tests/integration/probe_rcon_paper.py --server-dir mc_server --recoveries
```

`--java <JDK 17의 java.exe>`로 Java를 지정할 수 있습니다(디버거·RCON·lifecycle 드라이버). 결과는 각 드라이버의 `.cache/<종류>/<run_id>/` 아래 `validation-summary.json` 등에 남습니다.

이미 JDWP로 실행 중인 서버에서 수동으로 확인하려면 `probe_real.py`를 실행하고, 안내가 나오면 서버 콘솔에 `craftdebug calculate probe-001 7 3`을 입력합니다.

```powershell
.\.venv\Scripts\python.exe tests/debugger_python/probe_real.py --config debugger.local.json
```

RCON 연결만 확인하려면(이 스크립트는 `.env`를 읽지 않습니다):

```powershell
$env:MC_RCON_PASSWORD = '<비밀번호>'
.\.venv\Scripts\python.exe -m mcp_server.rcon_test
```

## 커밋 규칙

| 커밋함 | 커밋하지 않음 |
|---|---|
| 소스, 시험, 문서 | `.env`, `.mcp.json`, `debugger.local.json`, `runtime.local.json` |
| `pyproject.toml`, `uv.lock`, Gradle Wrapper | `.venv/`, `build/`, `.gradle/`, `*.egg-info/` |
| `*.example*` 설정 예시 | `.cache/`, `data/` 아래 증거·빌드 작업 공간 |
| `mc_server/` 실행 스크립트와 `server.properties.example` | `mc_server/`의 서버 JAR·월드·로그, 루트의 `cache/`, `libraries/`, `versions/` |

Paper·Minecraft 서버 JAR와 Mojang 에셋은 라이선스상 재배포할 수 없으므로 절대 커밋하지 않습니다.
`git status --short`와 `git check-ignore -v <경로>`로 확인합니다.

## 자동 시험

`.github/workflows/ci.yml`은 push와 pull request마다 Windows에서 다음을 실행합니다. 화면 캡처·게임 입력 시험이 Win32 API를 쓰므로 Windows를 사용합니다.

1. Java 헬퍼 시험과 빌드 (`debugger_helper`)
2. 디버거 샘플 플러그인 빌드
3. Python 시험 두 경로 (실제 JDI 시험 포함)
4. MCP 서버가 도구 29개를 등록하는지 확인

실제 Paper 서버가 필요한 검증 드라이버와 `CRAFTMCP_REAL_BUILD` 시험은 CI에서 실행하지 않습니다.

## 브랜치

| 브랜치 | 용도 |
|---|---|
| `main` | 통합 개발. 기본 브랜치입니다. |
| `release` | 배포용 MCP 서버. 사용자에게 필요한 파일과 문서만 유지합니다. |
| `plugin/<이름>` | 예제·실험 플러그인 하나. 브랜치 루트가 독립된 Gradle 프로젝트입니다. |

- `main`의 변경을 배포할 때는 `release`에서 `git merge main`을 실행합니다.
- 플러그인 브랜치는 MCP 코드와 이력을 공유하지 않으므로 `main`·`release`와 병합하지 않습니다.
- 플러그인 브랜치 이름은 소문자 kebab-case(`plugin/mob-morph`)입니다.

새 플러그인 브랜치는 다음 파일을 갖춥니다: `build.gradle`(또는 `.kts`), `settings.gradle`, Gradle Wrapper(8.14.3), `src/`, `README.md`, `LICENSE`, `.gitignore`, `.gitattributes`, `.github/workflows/build.yml`(`./gradlew build`).
기존 `plugin/*` 브랜치 하나를 참고해 같은 구성으로 만듭니다.

## 문서 작성 규칙

새 문서나 플러그인 README를 쓸 때 다음 형식을 따릅니다.

- 파일 이름은 소문자 kebab-case(`plugin-build-deploy.md`)입니다. 폴더의 대표 문서만 `README.md`입니다.
- 문체는 합니다체입니다.
- 첫 줄은 `# 제목`, 다음 단락은 문서가 다루는 내용을 한두 문장으로 설명합니다. 작성일·담당자 같은 메타데이터는 넣지 않습니다(이력은 Git이 관리합니다).
- 제목에 번호를 붙이지 않습니다. 순서가 있는 절차는 번호 목록으로 씁니다.
- 도구·명령·파일·키 이름은 `코드` 표기, 여러 항목의 비교는 표로 씁니다.
- 코드 블록에는 언어(`powershell`, `json`, `text` 등)를 지정합니다. 명령은 저장소 루트 기준입니다.
- 일회성 검증 기록과 작업 로그는 문서에 남기지 않습니다. 재현 방법만 남깁니다.
- 문서 끝에 `## 관련 문서`로 연결 문서를 둡니다.

README는 다음 순서를 따릅니다. 해당 내용이 없는 절은 "없습니다"라고 짧게 쓰고, 필요한 절(브랜치, 문서 목록 등)은 라이선스 앞에 더 둘 수 있습니다.

| 순서 | 절 | 내용 |
|---|---|---|
| 1 | `# 이름` + 소개 | 무엇을 하는지 한두 문장. 플러그인은 요약 표(서버, 의존 플러그인, 산출물, 권한)를 붙입니다. |
| 2 | `## 주요 기능` | 실제로 구현된 기능만 |
| 3 | `## 아키텍처` | 구성 요소와 흐름 |
| 4 | `## 설치` | 요구 사항과 설치 절차 |
| 5 | `## 설정` | 설정 파일과 키 |
| 6 | `## 사용법` | 명령어·조작·요청 예시 |
| 7 | `## 개발 및 테스트` | 빌드·시험 명령, CI |
| 8 | `## 제약 사항` | 알려진 한계 (선택) |
| 9 | `## 라이선스` | 라이선스와 관리 브랜치 |

## 관련 문서

- [설치와 설정](installation.md)
- [헬퍼 통신 계약](debugger-protocol.md)
