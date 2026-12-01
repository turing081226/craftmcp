# MarvelHeroes

히어로 슈트를 입으면 능력을 쓸 수 있는 Paper 플러그인입니다. **아이언맨**(철 갑옷), **스파이더맨**(가죽 갑옷 풀세트), **토르**(묠니르)를 제공합니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/MarvelHeroes.jar` (리소스팩 `marvel_pack.zip` 포함) |
| 권한 | `marvel.kit` (모두), `marvel.kit.others` (OP), `marvel.pack` (모두) |

## 주요 기능

### 아이언맨 (철 갑옷)

별도 아이템 없이 아무 철 갑옷이나 입으면 아이언맨 슈트가 됩니다.

| 부위 | 기능 |
|---|---|
| 외형 (전 부위) | 빨강·금색 아이언맨 텍스처. 헬멧 페이스플레이트·눈, 흉갑 아크 리액터, 손바닥·발바닥 리펄서 |
| 철 흉갑 | 9번 칸에 **리펄서**가 고정됩니다. 들고 우클릭하면 하늘색 에너지 구체가 날아가 블록·몹에 닿으면 폭발합니다. |
| 철 부츠 | **스페이스 두 번**으로 이륙한 뒤 겉날개처럼 활공합니다. 비행 중 파란 추진 불꽃과 파티클이 나옵니다. |
| 철 부츠 (8번 칸) | 비어 보이는 **추진기** 칸. 비행 중 들고 우클릭하면 겉날개 폭죽처럼 가속합니다. |

리펄서:

- 흉갑을 입으면 9번 칸에 리펄서가 들어갑니다. 원래 있던 아이템은 인벤토리 빈칸으로 옮겨지고, 자리가 없으면 발밑에 떨어집니다.
- 착용 중에는 9번 칸에 아이템을 넣거나 리펄서를 빼낼 수 없습니다(클릭, 숫자키 9, 드래그, Q 버리기, F 손 바꾸기 모두 차단).
- 흉갑을 벗으면 리펄서는 사라지고 9번 칸이 다시 일반 칸이 됩니다. 사망 시 드롭되지 않습니다.
- 발사체는 속도 1.8블록/틱, 최대 40틱(약 72블록)이며 블록이나 생물·탈것에 닿으면 위력 2.0으로 폭발합니다. 시전자는 자기 폭발에 피해를 입지 않습니다.
- 기본값은 **블록 파괴·화재 없음**입니다(`repulsor.break-blocks`, `repulsor.set-fire`).

비행:

- 부츠를 신으면 8번 칸이 추진기 칸으로 잠깁니다(리펄서와 같은 방식). 빈손 우클릭은 클라이언트가 서버에 알리지 않으므로, 투명한 아이템을 넣어 비어 보이게 했습니다.
- 서바이벌·어드벤처 모드에서 동작합니다(크리에이티브는 원래의 비행 유지).
- 땅에서 스페이스 두 번 → 위로 솟구친 뒤 약 0.35초 후 활공합니다. 겉날개가 없어도 됩니다.
- 비행 중 스페이스 두 번 → 바라보는 방향으로 가속합니다(쿨다운 0.6초). Shift → 활공을 해제합니다. 착지하거나 물에 들어가면 비행이 끝납니다.
- 비행 중 8번 칸 우클릭 → 실제 폭죽 로켓(폭발 효과 없음)을 플레이어에게 붙여 바닐라와 똑같이 가속합니다(`flight.thruster-power` 1~3, 쿨다운 0.5초).
- 비행 중과 착지 직후 1초간 낙하·벽 충돌 피해를 받지 않습니다(`flight.negate-fall-damage`).

### 스파이더맨 (가죽 갑옷 풀세트)

가죽 갑옷 4종(색 무관)을 **모두** 입으면 스파이더맨이 됩니다. 하나라도 벗으면 모든 능력이 꺼집니다.

| 능력 | 동작 |
|---|---|
| 괴력 | 근접 공격(휩쓸기 포함) 피해 **4배** (`spiderman.attack-multiplier`) |
| 벽 타기 | 바로 앞의 벽을 바라보면 자동으로 오릅니다. 꼭대기에서는 살짝 뛰어 올라섭니다. 공중에서 Shift는 벽에 매달려 멈추고, 벽에서 고개를 돌리면 떨어집니다. |
| 웹 슈터 (9번 칸) | 비어 보이는 웹 슈터 칸. 들고 우클릭하면 거미줄이 날아갑니다(사거리 약 40블록). |
| 끌어당기기 | 거미줄이 **엔티티**에 붙은 상태에서 다시 우클릭 → 그 엔티티를 자기 앞 2블록으로 끌어옵니다. |
| 거미줄 이동 | 거미줄이 **블록**에 붙은 상태에서 다시 우클릭 → 그 위치로 날아갑니다. 벽이면 벽에 붙어 벽 타기로 이어집니다. |

- 붙은 거미줄은 15초 동안 유지되고(`spiderman.web.attach-seconds`), 48블록 이상 멀어지거나 대상이 사라지면 끊어집니다.
- 웹 슈터 칸은 투명한 아이템(종이 + CustomModelData 7003)으로 잠깁니다.
- 거미줄 이동 중과 끝난 뒤 2초간은 낙하 피해를 받지 않습니다. 벽 타기 자체에는 낙하 피해 보호가 없습니다.

### 토르 (묠니르)

1.20.1에는 철퇴(mace)가 없으므로, 철 검에 리소스팩 모델을 입힌 **묠니르** 커스텀 아이템을 씁니다. 부서지지 않습니다.

| 동작 | 결과 |
|---|---|
| 묠니르를 들고 우클릭 | 망치가 회전하며 날아갑니다(1.8블록/틱). 처음 맞은 몹에 피해 10과 넉백을 주고 그 자리에 떠 있습니다. 블록에 맞거나 40블록을 날아가도 멈춥니다. |
| 던진 상태에서 다시 우클릭 | 망치가 **블록을 뚫고** 돌아옵니다(2.0블록/틱). 돌아오는 길의 몹에도 피해 10 (던질 때 맞은 몹 제외) |

- 던진 동안 손 칸에는 같은 아이템이 "던짐" 상태로 남고, 이 아이템을 우클릭해 회수합니다. 던진 상태에서는 옮기기·버리기·손 바꾸기가 막힙니다.
- 플레이어가 나가거나 다른 월드로 가면 바로 손으로 돌아옵니다. 서버 재시작이나 사망 후에도 원래 상태로 돌아옵니다.

## 아키텍처

| 클래스 | 역할 |
|---|---|
| `MarvelHeroesPlugin` | 진입점, 모듈 등록 |
| `ResourcePackHost` | JAR 안의 리소스팩을 내장 HTTP 서버로 제공하고 접속 시 전송 |
| `KitCommand` | `/kit <히어로>` (기존 `/kit` 소유 플러그인으로의 위임 포함) |
| `SuitSlots` | 히어로별 잠긴 핫바 칸(리펄서·추진기·웹 슈터) 관리 |
| `ironman/IronManSuit` | 슈트 판정, 리펄서 아이템 생성·식별 |
| `ironman/RepulsorGauntlet` | 리펄서 우클릭 발사, 자폭 피해 방지 |
| `ironman/RepulsorBolt` | 리펄서 발사체 (레이 트레이스 이동, 파티클, 폭발) |
| `ironman/FlightBoots` | 이륙, 겉날개 없는 활공, 가속, 추진기, 낙하 피해 무시 |
| `thor/ThorHammer` | 묠니르 아이템 (일반/던짐 상태) |
| `thor/Mjolnir` | 던지기·멈춤·회수, 아이템 디스플레이 이동·회전, 던짐 상태 보호 |
| `spiderman/SpiderSuit` | 슈트 판정 (가죽 풀세트), 웹 슈터 아이템, 염색 세트 |
| `spiderman/SpiderStrength` | 근접 공격 배율 |
| `spiderman/WallCrawl` | 벽 타기·매달리기·꼭대기 올라서기 |
| `spiderman/WebShooter` | 거미줄 발사, 끌어당기기, 거미줄 이동 |

### 리소스팩

서버 플러그인만으로는 텍스처를 바꿀 수 없으므로, 빌드할 때 `resourcepack/`을 `marvel_pack.zip`으로 묶어 JAR에 넣고 플러그인이 내장 HTTP 서버(기본 포트 8765)로 접속한 플레이어에게 보냅니다.

- 철 갑옷 착용 모델(`iron_layer_1/2.png`)과 아이콘 4종을 아이언맨 디자인으로 바꿉니다.
- 가죽 갑옷은 기본 층을 비우고 덧씌움 층(`*_overlay.png`)에만 스파이더맨 디자인을 그렸으므로, 어떤 색으로 염색해도 같은 디자인으로 보입니다.
- 리펄서(바다의 심장 + CustomModelData 7001), 추진기(폭죽 탄약 + 7002, 완전 투명), 웹 슈터(종이 + 7003), 묠니르(철 검 모델) 아이템 모델을 추가합니다.
- 리소스팩이 없으면 바닐라 아이템으로 보입니다.

텍스처는 [tools/gen_hero_textures.py](tools/gen_hero_textures.py)에 픽셀 단위로 정의되어 있으며 바닐라 에셋을 쓰지 않습니다.

## 설치

1. [개발 및 테스트](#개발-및-테스트)의 명령으로 JAR를 빌드합니다.
2. `build/libs/MarvelHeroes.jar`를 서버의 `plugins/` 폴더에 복사하고 서버를 다시 시작합니다.
3. 로그에 `Serving Iron Man resource pack at http://127.0.0.1:8765/...`와 `MarvelHeroes enabled`가 나오는지 확인합니다.

다른 PC의 클라이언트가 접속한다면 `config.yml`의 `resource-pack.public-host`를 서버 PC의 IP로 바꾸고 방화벽에서 8765 포트를 엽니다.

## 설정

`plugins/MarvelHeroes/config.yml`:

| 키 | 기본값 | 설명 |
|---|---|---|
| `resource-pack.enabled` | `true` | 리소스팩 전송 여부 |
| `resource-pack.port` / `public-host` | `8765` / `127.0.0.1` | 내장 HTTP 서버 포트와 클라이언트가 접속할 주소 |
| `resource-pack.url` | `""` | 외부에 올린 팩 URL (비우면 내장 서버) |
| `resource-pack.force` | `false` | 거절 시 접속 종료 |
| `repulsor.cooldown-ms` | `350` | 발사 쿨다운 |
| `repulsor.speed` / `max-ticks` | `1.8` / `40` | 속도·사거리 |
| `repulsor.explosion-power` | `2.0` | 폭발 위력 |
| `repulsor.break-blocks` / `set-fire` | `false` / `false` | 블록 파괴·화재 |
| `flight.launch-power` / `boost-power` | `1.3` / `1.7` | 이륙·가속 세기 |
| `flight.boost-cooldown-ms` | `600` | 가속 쿨다운 |
| `flight.glide-delay-ticks` | `7` | 이륙 후 활공 전환까지 틱 |
| `flight.thruster-power` | `2` | 추진기 폭죽 체공 시간 (1~3) |
| `flight.thruster-cooldown-ms` | `500` | 추진기 쿨다운 |
| `flight.negate-fall-damage` | `true` | 낙하·벽 충돌 피해 무시 |
| `spiderman.attack-multiplier` | `4.0` | 근접 공격 피해 배율 |
| `spiderman.climb-speed` | `0.22` | 벽 오르는 속도 (블록/틱) |
| `spiderman.web.speed` / `max-ticks` | `2.5` / `16` | 거미줄 속도·사거리 |
| `spiderman.web.cooldown-ms` | `300` | 발사 쿨다운 |
| `spiderman.web.attach-seconds` / `max-length` | `15` / `48` | 붙은 거미줄 유지 시간·최대 길이 |
| `spiderman.web.pull-speed` / `zip-speed` | `1.2` / `1.4` | 끌어당기기·거미줄 이동 속도 (블록/틱) |
| `thor.throw-speed` / `return-speed` | `1.8` / `2.0` | 묠니르 날아가는·돌아오는 속도 (블록/틱) |
| `thor.max-distance` | `40` | 이 거리를 날아가면 멈춤 |
| `thor.damage` | `10.0` | 맞은 몹이 받는 피해 |
| `debug` | `false` | 비행·거미줄·벽 타기·공격 배율 동작을 서버 로그에 기록 |

이미 생성된 `config.yml`에는 새 키가 자동으로 추가되지 않습니다. 없는 키는 위 기본값으로 동작합니다.

## 사용법

1. 접속할 때 서버 리소스팩을 수락합니다. 거절했다면 `/marvelpack`으로 다시 받습니다.
2. `/kit ironman`, `/kit spiderman`, `/kit thor`로 세트를 받아 착용합니다.

| 명령어 | 권한 | 설명 |
|---|---|---|
| `/kit ironman` (`/kit 아이언맨`) | `marvel.kit` | 이름 붙은 철 갑옷 세트 지급 |
| `/kit spiderman` (`/kit 스파이더맨`) | `marvel.kit` | 빨강·파랑 가죽 갑옷 세트 지급 |
| `/kit thor` (`/kit 토르`) | `marvel.kit` | 묠니르 지급 |
| `/kit <히어로> <플레이어>` | `marvel.kit.others` | 다른 플레이어에게 지급 |
| `/marvelpack` | `marvel.pack` | 리소스팩 다시 받기 |

`/kit`을 이미 다른 플러그인(예: SimpleKit)이 쓰고 있으면, 서버 시작 직후 MarvelHeroes가 `/kit`을 가져옵니다.
히어로 이름 없이 `/kit`만 입력하면 원래 플러그인의 `/kit`이 실행됩니다(`/simplekit:kit`도 그대로 동작).

## 개발 및 테스트

```powershell
.\gradlew.bat build        # macOS/Linux: ./gradlew build
```

텍스처를 고쳤다면 다시 생성한 뒤 빌드합니다(Python, [Pillow](https://pypi.org/project/pillow/) 필요).

```powershell
python tools/gen_hero_textures.py
```

자동 시험은 없으며, 동작은 실제 서버에서 확인합니다. 설정의 `debug: true`로 능력 동작을 서버 로그에 남길 수 있습니다.
GitHub Actions(`.github/workflows/build.yml`)가 push마다 같은 빌드를 실행하고 JAR를 아티팩트로 올립니다.

## 제약 사항

- 1.20.1 서버는 이동 키 입력을 알 수 없으므로, 벽 타기는 "벽을 바라보고 있는가"로 판단합니다.
- 리소스팩을 받지 않은 플레이어에게는 바닐라 철 갑옷·가죽 갑옷·철 검·폭죽 탄약으로 보입니다.

## 라이선스

[MIT](LICENSE). 이 플러그인은 CraftMCP 저장소의 `plugin/marvel-heroes` 브랜치에서 관리합니다.
