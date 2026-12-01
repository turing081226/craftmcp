# WeightMovement

입고 있거나 손에 든 장비의 무게에 따라 걷기 속도를 바꾸는 Paper 플러그인입니다. 가벼울수록 빠르고, 무거울수록 느립니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/WeightMovement.jar` |
| 권한 | 없음 (모든 플레이어에게 적용) |

## 주요 기능

- 맨손에 갑옷이 없으면 기본 속도 배율(기본 바닐라의 1.25배)로 걷습니다.
- 무게가 늘수록 속도가 비례해 줄어들며, 최소 배율(기본 0.35배) 아래로는 내려가지 않습니다.
- 갑옷 칸과 손에 든 아이템만 계산합니다. 인벤토리 안의 아이템은 무게에 들어가지 않습니다.

## 아키텍처

클래스 하나(`local.craftmcp.weight.WeightMovementPlugin`)로 구성됩니다.

1. `update-period-ticks`마다 접속한 모든 플레이어의 장비 무게를 합산합니다.
2. 속도 배율을 계산합니다.

   ```text
   max(min-speed-multiplier, base-speed-multiplier - total-weight * speed-loss-per-weight)
   ```

3. `GENERIC_MOVEMENT_SPEED` 속성에 이 플러그인 전용 `AttributeModifier`(`MULTIPLY_SCALAR_1`)를 넣거나 바꿉니다.

플레이어가 나가거나 플러그인이 꺼지면 수정치를 제거하므로 바닐라 속도로 돌아갑니다.

## 설치

1. [개발 및 테스트](#개발-및-테스트)의 명령으로 JAR를 빌드합니다.
2. `build/libs/WeightMovement.jar`를 서버의 `plugins/` 폴더에 복사하고 서버를 다시 시작합니다.

## 설정

`plugins/WeightMovement/config.yml`에서 모든 값을 바꿀 수 있습니다.

| 키 | 기본값 | 설명 |
|---|---|---|
| `base-speed-multiplier` | `1.25` | 장비가 없을 때의 속도 배율 |
| `min-speed-multiplier` | `0.35` | 최소 속도 배율 |
| `speed-loss-per-weight` | `0.025` | 무게 1당 줄어드는 배율 |
| `count-offhand` | `false` | 보조 손 아이템도 계산할지 여부 (기본은 주 손만) |
| `update-period-ticks` | `5` | 속도를 다시 계산하는 주기 |
| `weights` | 갑옷·무기별 값 | Bukkit Material 이름별 무게. 아이템마다 무게 × 개수를 더합니다. 예: `ELYTRA: 2.0` |

## 사용법

설치하면 바로 적용됩니다. 명령어는 없습니다. 갑옷을 입거나 무기를 들고 걸어 속도 변화를 확인합니다.

[CraftMCP](https://github.com/turing081226/craftmcp)로 설치하려면 `build_plugin`에 `plugin_name=WeightMovement`, `main_class=local.craftmcp.weight.WeightMovementPlugin`,
`src/main/java/local/craftmcp/weight/WeightMovementPlugin.java` 소스를 넘기고, `config.yml` 내용을 `resource_files`로, `plugin.yml`에 맞는 메타데이터를 `plugin_manifest`로 넘깁니다.
받은 `build_id`로 `deploy_plugin`을 호출합니다.

## 개발 및 테스트

```powershell
.\gradlew.bat build        # macOS/Linux: ./gradlew build
```

자동 시험은 없으며, 동작은 실제 서버에서 확인합니다.
GitHub Actions(`.github/workflows/build.yml`)가 push마다 같은 빌드를 실행하고 JAR를 아티팩트로 올립니다.

## 라이선스

[MIT](LICENSE). 이 플러그인은 CraftMCP 저장소의 `plugin/weight-movement` 브랜치에서 관리합니다.
