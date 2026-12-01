# PresentationHall

슬라이드 이미지를 Minecraft 안의 시청각실 스크린에 띄워, 게임 안에서 발표할 수 있게 하는 Paper 플러그인입니다.
`/present start`를 입력하면 접속한 플레이어가 모두 시청각실로 이동하고, 정면의 16 × 9 지도 스크린에 첫 슬라이드가 뜹니다.

| 항목 | 내용 |
|---|---|
| 서버 | Paper 1.20.1, Java 17 |
| 의존 플러그인 | 없음 |
| 산출물 | `build/libs/PresentationHall.jar` (CraftMCP 프로젝트 발표 슬라이드 24장 포함) |
| 권한 | `presentationhall.present` (OP), `presentationhall.build` (OP) |

## 주요 기능

- **시청각실 자동 생성**: 별도의 빈 월드(`presentation_hall`)에 스크린, 무대, 강연대, 8줄 계단식 좌석, 조명을 갖춘 방을 짓습니다.
- **슬라이드 스크린**: 발광 아이템 액자 16 × 9개에 지도를 걸어 2048 × 1152 픽셀 화면을 만들고, PNG 슬라이드를 그대로 표시합니다.
- **한 번에 이동**: 시작하면 모든 플레이어를 좌석에, 발표자를 무대 강연대 옆에 배치하고 모두 스크린을 바라보게 합니다.
- **원래 위치로 복귀**: 끝내면 모든 플레이어를 원래 위치와 게임 모드로 되돌립니다. 발표 중에 나간 플레이어는 다음 접속 때 되돌립니다.
- **발표 리모컨**: 발표자에게 지급되는 아이템으로 우클릭은 다음 슬라이드, 좌클릭은 이전 슬라이드입니다.
- **시청각실 보호**: 블록 파괴·설치, 액자 회전·파괴, 피해·허기를 막습니다.

## 아키텍처

| 클래스 | 역할 |
|---|---|
| `PresentationHallPlugin` | 진입점. 설정, 내장 슬라이드 복사, 명령어·리스너 등록 |
| `SlideDeck` | `slides/` 폴더의 이미지를 지도 팔레트 픽셀로 변환. 6비트 색상표(262,144칸)로 한 번에 변환하고 최근 4장을 캐시 |
| `ScreenTile` | 지도 하나(128 × 128)에 현재 슬라이드의 해당 구역을 그림. 슬라이드가 바뀔 때만 다시 그림 |
| `Hall` | 빈 월드 생성, 시청각실 건축, 지도 144개 생성·재연결(`hall.yml`에 지도 ID 저장), 좌석·발표자 위치 계산 |
| `Presentation` | 현재 슬라이드, 플레이어 이동·복귀(복귀 정보는 플레이어 영구 데이터에 저장), 리모컨 |
| `PresentCommand` | `/present` 하위 명령과 탭 자동완성 |
| `HallListener` | 시청각실 보호, 리모컨 입력, 발표 중 접속한 플레이어 처리 |
| `VoidGenerator` | 지형이 없는 빈 월드 생성기 |

슬라이드 변환은 비동기 스레드에서 하고, 화면 전환은 메인 스레드에서 합니다. 지도는 Paper가 0.5초마다 플레이어에게 다시 보내므로 슬라이드는 최대 0.5초 안에 바뀝니다.

## 설치

1. [개발 및 테스트](#개발-및-테스트)의 명령으로 JAR를 빌드합니다.
2. `build/libs/PresentationHall.jar`를 서버의 `plugins/` 폴더에 넣고 서버를 시작합니다.
3. 첫 실행 때 `plugins/PresentationHall/slides/`에 내장 슬라이드 24장이 복사됩니다. 시청각실은 처음 `/present start`를 입력할 때 지어집니다.

## 설정

`plugins/PresentationHall/config.yml`:

| 키 | 기본값 | 설명 |
|---|---|---|
| `world` | `presentation_hall` | 시청각실을 지을 월드 이름 (없으면 빈 월드로 생성) |
| `gather-all-players` | `true` | 시작할 때 접속한 모든 플레이어를 데려옴 (`false`면 발표자만) |
| `adventure-mode` | `true` | 시청각실에 있는 동안 모험 모드로 전환 (끝나면 원래대로) |
| `join-during-presentation` | `true` | 발표 중에 접속한 플레이어도 바로 시청각실로 보냄 |
| `show-slide-number` | `true` | 슬라이드가 바뀔 때 액션 바에 `3 / 24` 표시 |

**다른 슬라이드로 바꾸기**: PowerPoint에서 내보낸 PNG(권장 크기 2048 × 1152, 16:9)를 `slides/` 폴더에 넣고 `/present reload`를 입력합니다. 파일 이름 순서대로 표시되며, 크기가 다르면 비율을 유지해 맞춥니다.

## 사용법

| 명령어 | 설명 |
|---|---|
| `/present start` | 시청각실로 모두 이동하고 1번 슬라이드부터 발표 시작 |
| `/present next` · `/present prev` | 다음·이전 슬라이드 |
| `/present goto <번호>` | 해당 슬라이드로 이동 |
| `/present end` | 발표를 마치고 모두 원래 위치로 복귀 |
| `/present remote` | 발표 리모컨 받기 (우클릭: 다음, 좌클릭: 이전) |
| `/present status` | 진행 상태와 슬라이드 수 |
| `/present reload` | 설정과 `slides/` 폴더 다시 읽기 |
| `/present rebuild` | 시청각실과 스크린을 다시 짓기 (발표 중에는 불가) |
| `/present preview <번호>` | 지도 색으로 변환한 결과를 `preview/slide-NN.png`로 저장 |

## 개발 및 테스트

```powershell
.\gradlew.bat build        # macOS/Linux: ./gradlew build
```

GitHub Actions(`.github/workflows/build.yml`)가 push마다 같은 빌드를 실행하고 JAR를 아티팩트로 올립니다.

서버 쪽 동작은 실제 Paper 1.20.1에서 콘솔 명령으로 확인했습니다.
- 내장 슬라이드 24장 복사와 변환
- `/present start`에서 시청각실과 지도 144개 생성
- `next`·`goto`·`end`·`status`·`preview` 실행 (오류 없음)
- 서버 재시작 후 기존 스크린 지도 재사용

변환 결과는 `/present preview <번호>`로 저장되는 이미지로 확인합니다.

## 제약 사항

- 지도는 Minecraft 지도 팔레트(약 240색)로 표시하므로 그라데이션과 미세한 색 차이는 가장 가까운 색으로 바뀝니다.
- 슬라이드를 바꿀 때마다 지도 144개(약 2.3 MB)를 시청각실 안의 플레이어에게 보냅니다. 여러 명이 접속한 원격 서버에서는 전환이 느릴 수 있습니다.
- 실제 게임 클라이언트로 시청각실과 스크린을 띄워 본 시각 검증은 아직 하지 않았습니다(서버 쪽 동작과 변환 결과만 확인).
- Paper 1.20.1에서만 확인했습니다.

## 라이선스

[MIT](LICENSE). 이 플러그인은 CraftMCP 저장소의 `plugin/presentation-hall` 브랜치에서 관리합니다.
