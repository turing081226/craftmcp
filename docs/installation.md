# 설치와 설정

CraftMCP를 내려받고, Paper 테스트 서버를 준비하고, MCP 호스트에 연결하는 방법입니다.

## 요구 사항

| 항목 | 버전 | 용도 |
|---|---|---|
| Python | 3.11~3.13 | MCP 서버 |
| [uv](https://docs.astral.sh/uv/) | 최신 | Python 의존성 설치 |
| JDK | 17 (`winget install EclipseAdoptium.Temurin.17.JDK`) | Paper 서버, 플러그인 빌드, 디버거 |
| Paper | 1.20.1 빌드 196 | 테스트 서버 |
| MCP 호스트 | Claude Code 등 | AI가 도구를 호출 |
| Windows 10/11 + Minecraft Java 1.20.1 | — | 화면 캡처·게임 조작을 쓸 때만 |

플러그인은 Paper API `1.20.1-R0.1-SNAPSHOT`, `plugin.yml`의 `api-version: '1.20'`, Gradle로 빌드합니다.

## 내려받기

```powershell
git clone -b release https://github.com/turing081226/craftmcp.git
cd craftmcp
uv sync --locked --python python
```

`uv sync`가 저장소 루트에 `.venv`를 만들고 `pyproject.toml`·`uv.lock`에 고정된 의존성을 설치합니다.

## Paper 테스트 서버 준비

서버 실행 파일과 월드 데이터는 저장소에 커밋하지 않습니다.

1. [PaperMC 다운로드 페이지](https://papermc.io/downloads/all)에서 1.20.1 빌드 196을 받아 `mc_server/paper.jar`로 저장합니다.
2. 서버 설정을 복사합니다.

   ```powershell
   Copy-Item mc_server\server.properties.example mc_server\server.properties
   ```

3. `mc_server/server.properties`에서 RCON 값을 정합니다. 비밀번호는 예시 값을 그대로 쓰지 마세요.

   ```properties
   enable-rcon=true
   rcon.port=25575
   rcon.password=직접_정한_비밀번호
   ```

4. 서버를 한 번 실행합니다. 첫 실행은 EULA 때문에 바로 멈춥니다.

   ```powershell
   mc_server\start.bat          # macOS/Linux: sh mc_server/start.sh
   ```

5. 생성된 `mc_server/eula.txt`의 `eula=false`를 `eula=true`로 바꾸고([Minecraft EULA](https://aka.ms/MinecraftEULA) 동의) 다시 실행합니다.
   `Done (...)! For help, type "help"`가 보이면 준비가 끝난 것입니다.

| 스크립트 | 설명 |
|---|---|
| `start.bat` / `start.sh` | 일반 실행. `start.bat`은 서버가 꺼지면 5초 뒤 다시 켭니다. |
| `start-debug.bat` / `start-debug.sh` | JDWP(`127.0.0.1:5005`)를 켜고 실행합니다. [JVM 디버거](debugger.md)에서 사용합니다. |

`start-debug.bat`은 `--check`(실행 없이 파일·Java 확인), `--no-pause`(종료 시 대기 안 함), `--suspend`(디버거가 붙을 때까지 대기) 옵션을 받습니다.

게임에서 접속하려면 Minecraft Java **1.20.1**의 멀티플레이에서 `localhost`를 입력합니다.
화면 캡처·게임 조작을 쓰려면 게임을 MCP 서버와 같은 PC에서 실행합니다.

## MCP 서버 설정

### `mcp_server/.env`

`mcp_server/.env.example`을 `mcp_server/.env`로 복사하고 값을 채웁니다. 이 파일은 커밋하지 않습니다.

| 변수 | 필수 | 설명 |
|---|---|---|
| `MC_SERVER_DIR` | 예 | Paper 서버 폴더의 절대 경로 (예: `C:\work\craftmcp\mc_server`) |
| `MC_RCON_PASSWORD` | 예 | `server.properties`의 `rcon.password`와 같은 값 |
| `MC_RCON_PORT` | 아니요 | RCON 포트. 기본 `25575` |
| `MC_RCON_TIMEOUT` | 아니요 | RCON 접속·인증·응답 전체 기한(초). 기본 `5`, 최대 `300` |
| `MC_RUNTIME_ID` | 아니요 | RCON을 연결할 runtime ID. 디버거 설정의 ID(기본 `paper-local`)와 같게 둡니다. |
| `CRAFTMCP_GAME_INPUT` | 아니요 | `1`이면 AI의 키보드·마우스 입력을 허용합니다. [화면 캡처·게임 입력](client-capture.md#게임-입력) 참고 |
| `DEBUGGER_CONFIG` | 아니요 | 디버거 설정 파일. 기본 `debugger.example.json` |
| `CRAFTMCP_RUNTIME_CONFIG` | 아니요 | runtime 설정 파일. 아래 [관리 서버](#관리-서버-설정) 참고 |
| `GRADLE_HOME` | 아니요 | Gradle이 PATH에 없을 때 Gradle 설치 경로 |

`MC_RUNTIME_ID`를 디버거 설정에 있는 ID로 지정하면, `MC_SERVER_DIR`은 그 runtime의 `jar`가 있는 폴더와 같아야 합니다.
다르면 MCP 서버가 시작하지 않습니다.

### `.mcp.json`

`.mcp.example.json`을 `.mcp.json`으로 복사하고 `C:/path/to/craftmcp`를 clone한 절대 경로로 바꿉니다.

```json
{
  "mcpServers": {
    "craftmcp": {
      "type": "stdio",
      "command": "C:/work/craftmcp/.venv/Scripts/python.exe",
      "args": ["-m", "mcp_server.server"],
      "env": {}
    }
  }
}
```

### 디버거 설정 (선택)

JVM 디버거를 쓰려면 Java 헬퍼를 빌드하고 설정 파일을 만듭니다.

```powershell
.\debugger_helper\gradlew.bat -p debugger_helper --no-daemon jar
Copy-Item debugger.example.json debugger.local.json
```

`debugger.local.json`의 경로를 실제 환경에 맞게 고치고 `.env`에 `DEBUGGER_CONFIG=debugger.local.json`을 추가합니다.
각 키의 의미는 [JVM 디버거](debugger.md#설정)를 참고하세요.

### 관리 서버 설정

`start_server`·`stop_server`·`deploy_plugin`·`rollback_plugin`은 MCP가 직접 시작한 **관리 서버**에서만 동작합니다.
기본 설정에서는 서버를 직접 실행하고 조회·명령·로그·디버거 도구만 사용합니다.

관리 서버를 쓰려면 `runtime.example.json`을 `runtime.local.json`으로 복사하고 `managed`를 `true`로 바꾼 뒤,
`.env`에 `CRAFTMCP_RUNTIME_CONFIG=runtime.local.json`을 추가합니다.

```json
{
  "runtimes": {
    "paper-local": {
      "managed": true,
      "rcon": {"host": "127.0.0.1", "port": 25575, "password_env": "MC_RCON_PASSWORD"}
    }
  }
}
```

runtime ID는 디버거 설정의 `runtimes`에 있어야 합니다. 관리 서버를 쓸 때는 직접 띄운 서버를 먼저 종료하세요.

## 연결 확인

1. 저장소 폴더에서 Claude Code를 엽니다. 프로젝트 MCP 서버 `craftmcp`를 허용할지 물으면 허용합니다.
2. `/mcp`에서 `craftmcp`가 connected이고 도구가 **29개**인지 확인합니다.
3. 첫 기동은 10~30초 걸릴 수 있습니다. `.claude/settings.json`에서 연결 제한을 90초(`MCP_TIMEOUT`)로 늘려 두었습니다.

연결에 실패하면 [사용법의 문제 해결](usage.md#문제-해결)을 보세요.

## 관련 문서

- [사용법](usage.md)
- [JVM 디버거](debugger.md)
- [개발과 테스트](development.md)
