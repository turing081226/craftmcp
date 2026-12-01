# 플러그인 빌드·배포

Java 소스로 Paper 플러그인을 빌드하고, 테스트 서버에 배포하고, 문제가 있으면 이전 JAR로 되돌리는 도구입니다.

## 도구

| 도구 | 입력 | 결과 |
|---|---|---|
| `build_plugin` | `plugin_name`, `main_class`, `source_files`, 선택 `plugin_manifest`, `resource_files`, `project_id`, `offline`(기본 `true`), `request_id`, `run_id`, `timeout_seconds`(기본 180) | 빌드 job (`build_id` 포함) |
| `deploy_plugin` | `runtime_id`, `build_id`, `request_id`, 선택 `run_id`, `timeout_seconds`(기본 120) | 배포 job (`deployment_id` 포함) |
| `rollback_plugin` | `runtime_id`, `deployment_id`, `request_id`, 선택 `run_id`, `timeout_seconds`(기본 120) | 롤백 job |
| `get_plugin_status` | `runtime_id`, `plugin_name` | 설치된 JAR 정보와 현재 부팅의 활성화 관찰 |

배포와 롤백은 [관리 서버](installation.md#관리-서버-설정)에서만 동작합니다.

## 빌드

```json
{
  "plugin_name": "MyPlugin",
  "main_class": "local.MyPlugin",
  "source_files": {"local/MyPlugin.java": "package local; ..."},
  "plugin_manifest": {
    "version": "1.0.0",
    "commands": {"myplugin": {"description": "Run the fixture"}},
    "permissions": {"myplugin.use": {"default": "op"}}
  },
  "resource_files": {"config.yml": "message: 안녕하세요\n"},
  "offline": false
}
```

- 빌드는 `plugin_template/`의 Gradle Wrapper(8.14.3)와 빌드 스크립트로 수행합니다. Java 17, 줄·지역 변수 디버그 정보를 포함합니다.
- `plugin.yml`은 `plugin_manifest`에서 생성하며 `resource_files`로 덮어쓸 수 없습니다. manifest의 `name`·`main`은 도구 입력과 일치해야 합니다.
- 소스·리소스 경로에 절대 경로, 드라이브 경로, 상위 폴더 이동, Windows 예약 이름, 대소문자만 다른 중복 경로를 쓸 수 없습니다.
- 첫 빌드는 Paper API를 내려받아야 하므로 `offline=false`로 실행합니다. 캐시가 준비되면 `offline=true`(기본값)로 빠르게 빌드합니다.
- 의존성은 Paper API `1.20.1-R0.1-SNAPSHOT`입니다. SNAPSHOT이므로 같은 소스라도 JAR가 바이트 단위로 같다는 보장은 없습니다.

산출물은 `.cache/plugins/builds/<build_id>/`에 보존됩니다.

| 필드 | 뜻 |
|---|---|
| `build_id`, `project_id` | 빌드 식별자와 프로젝트 참조 |
| `jar_path`, `artifact_sha256` | 보존된 JAR 경로와 SHA-256 |
| `source_sha256` | 소스·리소스·manifest 전체의 해시 |
| `source_revision` | 작업 사본의 Git HEAD와 변경 여부 |
| `template_sha256` | 사용한 Wrapper·빌드 스크립트의 해시 |
| `debug_info` | class 파일의 Java 17 여부와 줄·지역 변수 테이블 존재 여부 |
| `output_path` | `build.log` 경로 |
| `ok`, `stage`, `errors`, `warnings` | 결과와 한계 |

빌드가 실패하면 이전 JAR를 대신 반환하지 않습니다.

## 배포

`deploy_plugin`은 정확한 `build_id` 하나를 다음 순서로 설치합니다.

1. 빌드 JAR의 해시를 다시 확인합니다.
2. 해당 runtime의 디버거 세션을 해제하고 서버를 정상 종료합니다.
3. 이전 JAR를 백업하고 새 JAR를 원자적으로 교체합니다.
4. 서버를 시작하고, **새 부팅에서** 정확한 플러그인 이름·버전이 활성화되었는지 확인합니다.

- 전체 기한은 기본 120초입니다.
- `plugins/` 폴더의 다른 JAR가 같은 플러그인 이름을 선언하면 종료 전에 거절합니다.
- 기록은 `.cache/plugins/deployments/<deployment_id>/record.json`, 이전 JAR는 같은 폴더의 `previous.jar`에 남습니다.
- 새 부팅의 `enabled=true`, 정확한 버전, 디스크 JAR 해시가 모두 확인되어야 성공입니다.

## 롤백

`rollback_plugin`은 해당 배포가 보존한 `previous.jar`를 같은 종료·교체·시작 절차로 되돌립니다.

- 현재 설치된 JAR가 그 배포의 JAR와 다르면 거절합니다.
- 시작 실패로 서버가 이미 꺼져 있어도 롤백할 수 있습니다.
- 이전 JAR가 없는 최초 설치는 롤백할 수 없습니다.
- 월드·DB 복원이나 자동 롤백은 하지 않습니다.

실패하면 `phase`, `files_modified`, `execution_unknown`, `recovery_required`를 함께 확인합니다.

## 상태 조회

`get_plugin_status`는 디스크에 설치된 JAR(이름·버전·해시)와 현재 부팅에서 관찰한 활성화 상태를 따로 반환합니다.
다른 부팅이나 다른 이름의 관찰은 버리고 `enabled`·`version`을 `null`로 반환합니다.
디스크 JAR가 같다고 실행 중인 bytecode가 같다고 주장하지 않습니다(`runtime_bytecode_sha256`은 `null`).

## 관련 문서

- [서버와 명령 job](runtime.md)
- [예제 플러그인](../README.md#예제-플러그인)
