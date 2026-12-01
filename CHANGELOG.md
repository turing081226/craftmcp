# 변경 기록

CraftMCP의 버전별 변경 사항입니다.

## 0.1.0 — 2026-12-01

첫 배포 버전입니다.

### 도구

- 서버: 등록된 서버 조회·상태 관찰, 관리 서버 시작·종료, 접속자·서버 로그 조회
- 명령 job: 허용된 RCON 명령 실행, job 조회·취소
- 플러그인: Gradle 빌드, `build_id` 기반 배포·롤백, 활성화 상태 확인
- 디버거: JDWP 연결, 중단점, 스택·변수 조회, 재개 (8개)
- 화면·게임 조작: 화면 캡처 5개, 게임 창 포커스·입력 3개 (Windows)

### 저장소

- `release` 브랜치는 MCP 서버만 담습니다. 예제·실험 플러그인은 이력을 유지한 채 `plugin/wildbound`, `plugin/mob-morph`, `plugin/marvel-heroes`, `plugin/blaze-fireball`, `plugin/weight-movement` 브랜치로 분리했습니다.
- 재배포할 수 없는 Paper·Mojang JAR와 로컬 빌드 산출물, 내부 작업 기록 문서를 제거했습니다.
- 문서를 8개로 정리하고 형식을 통일했습니다.
- GitHub Actions 시험(`ci.yml`)을 추가했습니다.
