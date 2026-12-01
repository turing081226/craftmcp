# WeightMovement

입고 있거나 손에 든 장비의 무게에 따라 걷기 속도를 바꾸는 플러그인입니다. 가벼울수록 빠르고, 무거울수록 느립니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/WeightMovement.jar` |

## 기능

- 맨손에 갑옷이 없으면 기본 속도 배율(기본 바닐라의 1.25배)로 걷습니다.
- 무게가 늘수록 속도가 비례해 줄어들며, 최소 배율(기본 0.35배) 아래로는 내려가지 않습니다.
- 갑옷 칸과 손에 든 아이템만 계산합니다. 인벤토리 안의 아이템은 무게에 들어가지 않습니다.

속도 배율은 다음과 같이 계산합니다.

```text
max(min-speed-multiplier, base-speed-multiplier - total-weight * speed-loss-per-weight)
```

## 설정

`config.yml`에서 모든 값을 바꿀 수 있습니다.

| 키 | 설명 |
|---|---|
| `base-speed-multiplier` | 장비가 없을 때의 속도 배율 (기본 1.25) |
| `min-speed-multiplier` | 최소 속도 배율 (기본 0.35) |
| `speed-loss-per-weight` | 무게 1당 줄어드는 배율 (기본 0.025) |
| `count-offhand` | 보조 손 아이템도 계산할지 여부 (기본 `false`, 주 손만) |
| `update-period-ticks` | 속도를 다시 계산하는 주기 (기본 5틱) |
| `weights` | Bukkit Material 이름별 무게. 갑옷 칸·손의 아이템마다 무게 × 개수를 더합니다. 예: `ELYTRA: 2.0` |

## 빌드와 설치

저장소 루트에서 빌드합니다.

```powershell
.\plugin_template\gradlew.bat -p plugin_template/weight build
```

`plugin_template/weight/build/libs/WeightMovement.jar`를 `mc_server/plugins/`에 복사하고 서버를 다시 시작합니다.

CraftMCP로 설치하려면 `build_plugin`에 `plugin_name=WeightMovement`, `main_class=local.craftmcp.weight.WeightMovementPlugin`,
`src/main/java/local/craftmcp/weight/WeightMovementPlugin.java` 소스를 넘기고, `config.yml` 내용을 `resource_files`로,
`plugin.yml`에 맞는 메타데이터를 `plugin_manifest`로 넘깁니다. 받은 `build_id`로 `deploy_plugin`을 호출합니다.
