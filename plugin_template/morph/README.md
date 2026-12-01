# MobMorph

`/morph <몹>`으로 몹으로 변신해 그 몹의 공격·특수 능력·특성을 쓰는 플러그인입니다. `/morph off`로 원래 모습으로 돌아옵니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | [ProtocolLib](https://github.com/dmulloy2/ProtocolLib/releases) 5.1.0 이상 (필수) |
| 산출물 | `build/libs/MobMorph.jar` |
| 권한 | `mobmorph.use` (기본 모두 허용) |

## 기능

- 이 Paper 버전에서 소환할 수 있는 모든 생명체로 변신합니다. 탭 자동완성으로 목록을 볼 수 있습니다.
- 다른 플레이어에게는 플레이어 대신 몹이 보입니다. 이동·회전·피격·사망 애니메이션이 그대로 몹 모델에 적용되고, 공격 판정도 몹의 히트박스를 씁니다.
- 플레이어 소리 대신 몹의 소리가 납니다.
- 변신 중에는 플레이어 스킨이 몹 스킨으로 바뀌어 1인칭 팔, 인벤토리 미리보기, 탭 목록 머리에도 몹이 보입니다.

### 특수 공격

| 몹 | 공격 1 | 공격 2 |
|---|---|---|
| skeleton / stray / illusioner | 화살 (stray: 구속 화살) | illusioner: 대상 실명 |
| pillager / piglin | 쇠뇌 | |
| drowned | 삼지창 던지기 | |
| blaze | 화염구 3연발 | |
| ghast | 충전 후 폭발 화염구 | |
| wither | 위더 해골 | 파란 해골 |
| ender dragon | 드래곤 화염구 | 날개 넉백 |
| snow golem | 눈덩이 | |
| llama / trader llama | 침 뱉기 | |
| witch | 실제 마녀처럼 고른 투척 포션 (구속·독·나약함·고통) | 치유 포션 마시기 |
| shulker | 조준한 대상에게 유도탄 | |
| evoker | 일렬 송곳니 | 원형 송곳니 |
| enderman | 바라보는 블록으로 순간이동 | |
| warden | 음파 공격 (1.7초 충전, 벽 관통) | |
| guardian / elder guardian | 대상에게 고정되는 레이저 | elder: 채굴 피로 저주 |
| creeper | 점화 (부풀어 폭발, 본인은 생존) | |
| goat | 들이받기 | |
| camel | 돌진 | |
| ravager | 포효 | |
| pufferfish | 부풀어 독 | |

### 몹 특성

- 비행 몹(allay, bat, bee, blaze, ender dragon, ghast, parrot, phantom, vex, wither)은 몹별 속도로 날 수 있고 낙하 피해를 받지 않습니다.
- 네더 몹은 불에 면역, 수중·언데드 몹은 익사하지 않습니다. 닭은 천천히 떨어지고, 거미는 바라보는 벽을 오릅니다(웅크리면 멈춤).
- slime, magma cube, rabbit, goat, frog는 더 높이 뜁니다.
- 적대 몹으로 변신하면 다른 적대 몹이 먼저 공격하지 않습니다(직접 공격하기 전까지).
- 폭발과 불은 `mobGriefing` 게임 규칙을 따릅니다. 피해는 플레이어가 준 것으로 처리되므로 PvP 설정 등 서버 규칙이 그대로 적용됩니다.

## 명령어와 조작

| 명령어 | 효과 |
|---|---|
| `/morph <몹>` | 해당 몹으로 변신 |
| `/morph off` | 원래 모습으로 돌아옴 |
| `/morph self` | 3인칭(F5)에서 자신을 몹으로 보기 (전환) |

| 입력 | 동작 |
|---|---|
| 좌클릭 | 몹의 근접 공격. 몹의 공격력, 1초 쿨다운, 적중 효과(동굴 거미·벌 독, 위더 스켈레톤 위더, 허스크 허기, 철 골렘 띄우기 등) 적용 |
| 우클릭 (사용 키) | 선택한 특수 공격 발사 |
| 손 바꾸기 키 (기본 F) | 특수 공격 1·2 전환 (공격이 두 개인 몹) |
| 점프 두 번 | 비행 (비행 몹만) |

특수 공격이 있는 몹은 빈 핫바 칸에 **공격 아이템**(그 몹의 스폰 알)을 받습니다. 맨손으로 허공을 우클릭하면 서버에 전달되지 않으므로 이 아이템을 들고 우클릭합니다.
아이템 이름에 선택한 공격이 표시되며, 버리거나 상자에 넣을 수 없고 변신이 끝나면 사라집니다.

## 설정

몹 스킨은 `src/main/resources/skins.yml`에 서명된 형태로 들어갑니다. 바닐라 클라이언트는 Mojang이 서명한 스킨만 표시하므로, 스킨은 미리 한 번 만들어 서명합니다.

1. 1.20.1 클라이언트 JAR에서 몹마다 64×64 플레이어 스킨을 그립니다(오프라인). 결과는 `plugin_template/morph/skins/<mob>.png`와 미리보기 `_preview.png`이며 손으로 고쳐도 됩니다.

   ```powershell
   java plugin_template/morph/tools/MobSkinTool.java render
   ```

2. [MineSkin](https://account.mineskin.org/keys) 무료 API 키로 서명합니다. `skins.yml`을 쓰며 서명은 만료되지 않습니다. 이미 서명한 몹은 건너뜁니다(`--force`로 다시 서명).

   ```powershell
   java plugin_template/morph/tools/MobSkinTool.java sign --key <MineSkin 키>
   ```

3. 플러그인을 다시 빌드하거나 `skins.yml`을 `mc_server/plugins/MobMorph/skins.yml`에 복사합니다.

`--only zombie,creeper`로 일부 몹만 처리할 수 있습니다. `skins/` 폴더는 Mojang 에셋에서 만든 것이므로 커밋하지 않습니다.
`skins.yml`에 없는 몹은 원래 플레이어 스킨을 유지합니다.

## 빌드와 설치

저장소 루트에서 빌드합니다.

```powershell
.\plugin_template\gradlew.bat -p plugin_template/morph build
```

`plugin_template/morph/build/libs/MobMorph.jar`와 `ProtocolLib.jar`를 `mc_server/plugins/`에 복사하고 서버를 다시 시작합니다.

## 제약 사항

- Paper 1.20.1에서는 변신한 플레이어 본인의 카메라 높이와 서버 쪽 히트박스(블록 충돌, 투사체 판정)가 플레이어 크기로 남습니다. Paper 1.20.5 이상에서는 `scale` 속성으로 자동 조정합니다.
- 스킨 변경은 Paper의 `Player#setPlayerProfile`을 쓰므로 변신 시작·종료 때 화면이 한 번씩 끊깁니다(월드·인벤토리·효과·비행은 유지).
- 몹 위에 플레이어 이름표가 표시되지 않습니다.
- 변신한 플레이어를 처음 보여 줄 때 ProtocolLib이 패킷 타입 변경 경고를 한 번 남깁니다. 정상입니다.
- 서버는 이동 키를 알 수 없으므로 거미의 벽 오르기는 인접한 벽을 바라볼 때 발동합니다.
