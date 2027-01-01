# CLAUDE.md

**번개민턴** — 배드민턴 현장 매칭 앱. 체육관에 체크인한 사람들끼리 실력(MMR)과 게임 모드에 맞춰 4명을 자동 매칭하고 빈 코트까지 배정한다. "롤처럼 원할 때 바로 매칭해서 치는 문화"가 목표.
처음엔 포트폴리오용이었지만 **지금 목표는 실제 상용화**다.

## 작업자(정우)에 대해

- 답변은 **한국어**로.
- Java/Spring은 처음 쓰는 단계. 지금은 **Claude가 빠르게 직접 구현**하고, 정우가 이해 안 되는 부분을 물으면 그때 **기초 개념부터 단계적으로** 설명한다. 묻지 않은 긴 강의는 하지 않는다.
- 설계를 바꾸는 결정(규칙, 상태, API 모양)은 임의로 하지 말고 먼저 묻는다. 구현 세부(클래스 구조, 쿼리 방식)는 알아서 정하고 짧게 알린다.

## 기술 스택

| 영역 | 기술 |
|---|---|
| 서버 | Spring Boot **4.1** + Java 21, Gradle (`server/`) |
| DB | PostgreSQL 17 (로컬은 `server/compose.yaml`, `docker compose up -d`) |
| 마이그레이션 | Flyway (`server/src/main/resources/db/migration`) |
| 앱 | Flutter 3.50, **Android만** (iOS 보류) (`app/`). 표시 이름 **번개민턴**(`AndroidManifest.xml`의 `android:label`, `MaterialApp.title`). 아이콘은 `app/assets/icon/app_icon.png`(C안) → `dart run flutter_launcher_icons`로 생성(설정은 `pubspec.yaml`). 브랜드 색은 `lib/theme/brand_colors.dart`(`BrandColors.primary` #FFD400, `dark` #14161B), 앱 테마는 `lib/theme/app_theme.dart`(`AppTheme.light()`: 노랑은 면으로만, 그 위·흰 배경 위 글자는 검정, 배경은 중립 흰색·회색). 워드마크 로고는 `Wordmark` 위젯(`lib/theme/wordmark.dart`, 밝은/어두운 배경용 2종, 작은 로고 `BrandMark`). 화면의 색·간격·모서리·글자 크기는 `lib/theme/tokens.dart`(`AppColors`·`AppSpacing`·`AppRadius`·`AppTextStyles`, 바탕 #F4F4F1)에서만 가져다 쓴다. 임시 패키지 `com.badmintonmatch.app`(출시 빌드 #38에서 확정, 그 전엔 바꾸지 않음). Firebase 설정 파일은 커밋 안 함 → `app/README.md` |
| 배포 | **Fly.io**(서버, 도쿄, `badminton-match-api.fly.dev`) + **Supabase**(PostgreSQL 무료, 도쿄). `main` 머지 → CI 통과 → 자동 배포. **상용화 전이라 개발할 때만 켠다**(`server/fly.sh on`/`off`, 꺼져 있으면 배포돼도 꺼진 채). 운영 설정·비밀 값·명령은 `docs/배포.md` |
| 푸시 | Firebase Cloud Messaging (`firebase-admin`), 기기 식별은 **설치 ID(FID)** (`setFid`). 키(`FCM_CREDENTIALS_FILE`)가 없으면 로그만 남김 |

Spring Boot 4는 인터넷 자료 대부분(3.x)과 의존성 이름 등이 다르다. 예: `spring-boot-starter-web` → `spring-boot-starter-webmvc`. 막히면 4.x 기준으로 확인할 것.

## 명령어 (`server/`에서)

```bash
docker compose up -d     # 로컬 DB
./gradlew test           # 테스트 (Docker만 켜져 있으면 됨, 개발 DB는 안 씀)
./gradlew bootRun        # 서버 실행 (localhost:8080, local 프로필 = 개발용 봇 API 켜짐)
./gradlew compileJava    # 컴파일만
```
앱은 `app/`에서 `flutter run` / `flutter test` / `flutter analyze` (에뮬레이터: `flutter emulators --launch Pixel_9`).
수동 API 테스트 요청은 `server/http/*.http` (IntelliJ HTTP 클라이언트). `auth.http`의 로그인을 먼저 실행하면 `{{accessToken}}`이 채워진다.

## 설계 문서 (`docs/`)

- `docs/배포.md` — 운영 서버 구성, 비밀 값 목록, 배포·로그·되돌리기 명령
- `docs/API 명세.md` — **API를 바꾸거나 구현하면 같은 PR에서 반드시 업데이트** (구현된 항목에 ✅ 표시)
- `docs/diagram/*.drawio` — 유스케이스, 플로우차트(체육관 등록/체크인/매칭), 상태 다이어그램(사용자/게임/코트), ERD, 시퀀스(매칭/결과/스케줄러)
- `docs/시나리오.docx` — 초기 문제 정의

## 확정된 도메인 규칙 (바꾸려면 정우에게 먼저 확인)

- **체육관**: 누구나 신청(대표번호 필수. 위치는 **지도에서 핀으로 지정**해 체육관에 가지 않아도 됨, 지도는 현재 위치에서 시작) → **ADMIN이 앱에서 승인**해야 목록·검색·상세·체크인에 나옴(승인 전·반려는 404, 신청자만 `GET /users/me/gyms`에서 상태·반려 사유 확인). 위도·경도 ±0.0005도(약 50m) 안에 승인·대기 중인 체육관이 있으면 `DUPLICATE_GYM`(반려된 자리는 재신청 가능). **승인될 때** 신청자가 관리자(`gym_managers`). 승인·반려는 `PENDING`일 때만(아니면 409), 반려는 사유 필수, 이력은 `gym_reviews`. 푸시: 신청 → ADMIN 모두, 결과 → 신청자. 국세청 확인 없음(ADMIN이 대표번호로 직접 확인).
- **ADMIN**: `users.role`(USER/ADMIN). **API로 부여 불가, DB에서 직접 지정**(README '운영자(ADMIN) 지정'), Flyway에 특정 계정 넣지 않음. 권한은 요청마다 DB에서 확인(`AdminGuard`, 토큰에 역할 없음). 관리자 화면은 앱 안(내 정보 → 체육관 승인)에만, 별도 관리자 웹 없음. 관리자도 일반 플레이어 기능을 모두 씀(모드 전환 없음, 권한만 추가). 코트 점검 기능 없음.
- **체크인**: 운영 시간(Asia/Seoul, 자정 넘김·24시간 지원) + GPS 반경 안에서만(반경은 **모든 체육관 500m 고정**, 신청자가 정하지 않음, `GymService.AUTH_RADIUS_M`, V8). 위치는 **체크인할 때 한 번만** 확인(heartbeat·백그라운드 위치 추적 없음). 사용자당 진행 중인 체크인 1개.
- **자동 체크아웃**: `last_active_at`(체크인·매칭 시작·게임 시작 때 갱신) 후 **90분**. 게임 중이면 제외.
- **체육관 목록 카드**(`GET /gyms` 주변 목록, 첫 화면): **지금 운영 중인 곳만**(이름 검색은 닫힌 곳도). 정렬 `distance`/`people`. 혼잡도 = 코트 1면당 체크인 인원 6명 미만 QUIET / 6~10 NORMAL / 10 초과 BUSY(`gym.congestion.*` 설정). 주 급수 = 체크인 중 최빈 가입 급수(같으면 높은 급수). 주 연령대 = 최빈 구간("20대 후반", 같으면 어린 구간), **출생연도를 아는 체크인 인원 10명 이상일 때만**(아니면 null). 종료 60분 이내면 `closingInMinutes`.
- **출생연도**: 회원가입 필수(`birthYear`, 1930~올해-10, 생년월일 전체는 받지 않음, V10). 기존 회원은 NULL, 탈퇴하면 NULL로 지움. 주 연령대 계산에만 쓴다.
- **급수/MMR**: 가입 시 급수(BEGINNER/D/C/B/A, **수정 불가**)로 초기 MMR(800/1000/1200/1400/1600). 이후 매칭은 MMR만 사용. 배치고사·승급전·강등 없음.
- **게임 모드**: 남복 / 여복 / 혼복(팀마다 남녀 1명씩) / 성별 무관(성별 구성 제한 없음, **MMR로만 균형**). 매칭 시작 시 **복수 선택**. 성별과 안 맞는 모드는 거부.
- **매칭 → 팀 확인 → 코트 대기**: 매칭되면 게임 `CONFIRMING`, 4명 모두 **3분**(`matching.confirm-timeout`) 안에 "확인했어요"(`POST /games/{id}/confirm`)를 눌러야 코트 대기 줄(`WAITING_COURT`)에 들어간다. 코트 대기 줄은 **4명 확인이 끝난 순서**(`games.team_confirmed_at`), **빈 코트가 배정되는 순간 바로 게임 시작**(시작 버튼 없음). 확인 전에는 나 말고 3명의 이름·급수를 숨긴다(닷지 방지). 한 명이라도 빠지기(`POST /games/{id}/leave`, 확인 전·코트 대기 중)·체크아웃·시간 초과 → **팀 해산**: 남은 사람은 원래 매칭 시작 시각 그대로 다시 대기하고 바로 재매칭, 빠진 사람은 대기에서 제외(휴식, 시간 초과는 "매칭이 취소됐어요" 푸시), 이유는 `game_players.left_reason`(DECLINED/LEFT/TIMEOUT/CHECKED_OUT)에 기록(제재는 미정). 빈자리만 채우는 규칙 없음.
- **매칭 알고리즘**: 가장 오래 기다린 사람(기준)을 반드시 포함, 나머지 3명은 같은 모드를 고른 사람 중 기준과 MMR이 가장 가까운 사람(같으면 먼저 온 사람). 4명 MMR 차이 허용 = 처음 200, 기준 대기 2분마다 +100, 10분 이상이면 제한 없음. 기준으로 못 만들면 다음 사람을 기준으로. 팀은 MMR 합 차이 최소. (알고리즘은 #80에서 `docs/매칭 시스템.md`의 새 방식으로 바뀔 예정)
- **불참**: 게임 시작 후 **3~10분** 사이에만 신고 가능 → 게임 폐기(CANCELLED), 코트 반납, 불참자는 휴식, 나머지는 원래 대기 순번 유지하고 다시 매칭 대기.
- **게임 결과 (승패만, 점수는 저장하지 않음, `docs/매칭 시스템.md`)**: "게임 끝" 버튼은 결과 시트만 열고, **이겼어요/졌어요를 처음 고르는 순간 게임 종료**(`POST /games/{id}/result`: 게임 `ENDED`, 코트 반납, 다음 대기 팀에 코트 배정, **4명 모두 바로 휴식**, 나머지 3명에게 `GAME_ENDED` 푸시 → 결과 시트). "아직 안 끝났어요"는 그냥 닫기. 각자 1회, 수정 없음. 고른 결과를 팀 기준으로 바꿔 **제출한 사람이 모두 같을 때만** 확정(`CONFIRMED`, 1명만 내도) + MMR, 다르거나 0건이면 `VOIDED`. 판정은 4명이 다 고르면 즉시, 아니면 게임 끝 후 `game.result.collect-window`(초안 10분, 마감 시점은 아직 미정). 기존 점수 데이터는 V11에서 `winner_team`으로 옮기고 삭제.
- **MMR 계산**: Elo, K=32, 승패만(점수는 저장하지 않음). 두 팀 평균 MMR로 계산해 같은 팀은 같은 변화량, 두 팀 합은 0.
- **다음 게임**: 게임이 끝나면 결과를 고르기 전이라도 바로 다시 매칭 가능(결과 입력 중 상태 없음, 안 고른 결과는 `/me/current`의 `pendingResultGameId`로 나중에 고름). "계속 매칭" 기능 없음(매칭 1로 돌아가서 매칭 시작을 다시 누름).
- **방치된 게임**: "게임 끝" 없이 시작 후 40분 초과, 또는 4명 모두 체크아웃 → 무효, 코트 반납.
- **인증**: access 토큰(JWT) 30분 / refresh 토큰 14일, refresh는 DB에 해시로 저장하고 재발급마다 교체(1회용). **한 계정 = 한 기기**(새 로그인 시 이전 refresh 무효). 로그아웃 = refresh 폐기.
- **회원 탈퇴**: **익명화**(이메일·닉네임·비밀번호 `NULL` + `deleted_at`, V6 CHECK 제약으로 보장). 게임·결과·체크인 기록은 남고 다른 사람에게 "탈퇴한 사용자"로 보임. **체크인 중이면 거부**, **비밀번호 다시 입력**. 같은 이메일로 재가입 가능. 탈퇴한 사용자의 access 토큰은 `ActiveUserTokenValidator`가 요청마다 401. 앱(`DELETE /users/me`) + 웹 페이지(`/account/delete`, 스토어 요건).
- **둘러보기(로그인 전)**: 토큰이 없으면 스플래시 → 체육관 찾기(지도·목록). 체육관 조회 3개(`GET /gyms`, `/gyms/{id}`, `/gyms/{id}/status`)만 토큰 없이 허용(토큰 없으면 IP당 1분 120번). 체크인·체육관 등록을 누르면 로그인(→ 회원가입) 후 하던 일로 돌아온다(체크인은 이어서 바로 실행). 저장된 토큰이 있으면 바로 홈(자동 로그인).
- **앱 하단 탭**: 주변 체육관(첫 화면, 로그인 없이) / 내 게임(체크인한 체육관의 매칭·게임·결과, 체크인하면 자동 이동·체크아웃하면 주변 체육관으로) / 내 정보. 로그인 전에 내 게임·내 정보를 누르면 로그인. '내 급수 비슷' 정렬은 앱에서(주 급수와 내 급수 차이 → 거리, 로그인 필요). 동네 버튼은 휴대폰 주소 변환(`geocoding`)으로 '구 동', 동을 모르면 '시 구'.
- **조회 공개 범위**: `GET /games/{id}`는 참가자만, 고른 승패는 참가자끼리 공개. 체육관 현황의 코트별 게임 중인 사람·코트 대기 줄(`waitingTeams`) 닉네임은 **그 체육관에 체크인한 사람에게만**(둘러보기·다른 체육관이면 null). 팀 확인 중(4명 확인 전)인 게임은 `/me/current`·`GET /games/{id}`에서 나 말고 3명의 userId·닉네임·급수가 null. `GET /me/current`는 체크인 안 했어도 200(모두 null).
- **MVP 제외**: 상호 평가, 결과 이의 제기 별도 기능, 체육관 전광판 화면.

## 상태 (DB 값 = 상태 다이어그램)

- `check_ins.status`(사용자): RESTING / QUEUED / MATCHED / PLAYING / CHECKED_OUT (V11에서 AWAITING_RESULT 없앰)
- `games.status`: CONFIRMING(팀 확인 중, V12) / WAITING_COURT(코트 대기 줄) / IN_PROGRESS / ENDED(게임 끝, 승패 모으는 중) / CONFIRMED / VOIDED / CANCELLED(해산·불참 폐기) (V11에서 COLLECTING_SCORES·DISPUTED 없앰)
- `courts.status`: AVAILABLE / IN_USE (게임 상태에 따라 서버만 바꿈)
- `gyms.status`: PENDING / APPROVED / REJECTED (ADMIN 승인·반려, V7. 기존 체육관은 APPROVED)
- `users.role`: USER / ADMIN (DB에서만 바꿈)
- `queue_entries.status`: WAITING / MATCHED / CANCELLED

## 코드 규칙

- 패키지: 기능별 `io.github.leejeongwoo1.badminton.{user,gym,checkin,...}`, 공통은 `global/{config,error}`. 각 기능은 Entity / Repository / Service / Controller / `dto/`(record).
- 엔티티: `@NoArgsConstructor(access = PROTECTED)` + `static create(...)` 생성 메서드. setter 없음. enum은 `@Enumerated(STRING)`. 시각은 `Instant`(DB `TIMESTAMPTZ`), 현지 시각이 필요하면 주입받은 `Clock`(Asia/Seoul) 사용.
- 컬럼 이름 자동 변환이 어긋나는 경우(`authRadiusM` 등)는 `@Column(name=...)` 명시. `ddl-auto=validate`라 어긋나면 서버 시작 시 실패한다.
- **잠금 순서는 항상 체육관 → 게임**: 매칭·코트 배정·팀 확인·팀 해산(빠지기·체크아웃·확인 시간 초과, `TeamService`)·코트 반납(처음 고른 승패, 불참 신고, 40분 방치)은 `GymRepository.lockById`(SELECT FOR UPDATE)로 체육관을 먼저 잠그고 실행. 승패 집계 마감은 `GameRepository.lockById`로 게임만 잠금. 코트를 반납하면 `MatchingRequestedEvent` 발행.
- **푸시**: 상태를 바꾸는 트랜잭션 안에서 `PushEvent`를 발행 → `PushNotifier`가 커밋 후 비동기 발송. 테스트는 `@RecordApplicationEvents`로 발행을 확인.
- **상태 변경은 항상 조건부 UPDATE**: `UPDATE ... SET status = :next WHERE id = :id AND status IN (:allowed)` → 바뀐 행 0개면 `409`. 동시 요청은 이 방식으로 하나만 성공. 여러 엔티티를 함께 바꾸면 `@Transactional`.
- 1차 검사(exists) + DB 제약(UNIQUE/부분 인덱스)으로 최종 보장, `DataIntegrityViolationException`을 `BusinessException`으로 변환.
- 에러: `ErrorCode` enum에 추가 → `throw new BusinessException(ErrorCode.X)` → `GlobalExceptionHandler`가 `{ "code", "message" }`로 응답. 메시지는 사용자에게 보일 한국어 존댓말.
- **Flyway: 이미 적용된 `V1__...sql`은 절대 수정 금지.** 스키마 변경은 `V2__설명.sql`처럼 새 파일.
- 테스트: `@SpringBootTest @Transactional`로 실제 PostgreSQL 사용. DB는 **Testcontainers**가 `./gradlew test` 실행마다 새 `postgres:17` 컨테이너를 띄워 Flyway부터 적용한다(개발 DB와 분리). `support/TestDatabase`가 `src/test/resources/META-INF/spring.factories`로 모든 스프링 테스트에 자동 연결되므로 테스트 클래스에 따로 붙일 것은 없다.
  - 한 번의 실행 안에서는 모든 테스트가 같은 컨테이너를 쓴다 → `@Transactional`로 롤백하고, 커밋이 필요한 테스트는 만든 데이터를 직접 지운다. 테스트끼리 이메일·닉네임·좌표(50m 중복 검사)가 겹치지 않게 UUID 접미사 등을 쓴다.
  - 운영 시간 의존 테스트는 24시간 체육관(00:00~00:00) 사용.
- **개발 전용 기능**은 `dev` 패키지에 두고 모든 빈에 `@Profile("local")`(운영에선 빈이 없어 404). `BotDisabledTest`가 빠뜨림을 잡는다. local 설정은 `application-local.properties`, 운영은 local 프로필을 켜지 않는다(`bootRun`만 기본 local).
- **개발용 봇**: `POST/DELETE /api/v1/dev/gyms/{gymId}/bots`(`server/http/bots.http`). 봇 = 이메일 `@bot.local`인 실제 사용자(회원가입은 이 도메인 거부), `BotRunner`가 10초마다 팀 확인(항상, `bot.confirm-delay` 5초 뒤)·승패 고르기(`resultMode`)·재대기. 혼자서 매칭·게임 흐름을 시험할 때 쓴다.
- **보안**: 남의 데이터를 다루는 API는 서비스에서 권한 확인(예: 게임은 `requireParticipant` → `403 NOT_PARTICIPANT`, 관리자 API는 `AdminGuard.requireAdmin` → `403 NOT_ADMIN`)하고 `AuthorizationApiTest`에 외부인 테스트 추가. 새 보호 API는 `AuthorizationApiTest.protectedApis`에도 넣는다. 토큰 없이 여는 경로를 늘리면 횟수 제한(`RateLimiter`) 검토. 운영 설정은 `ProductionProfileTest`(prod 프로필)로 확인. 자세한 건 `docs/배포.md`의 보안.
- 사용자 식별: 컨트롤러 파라미터에 `@CurrentUserId Long userId` (access 토큰의 `sub`). 토큰 없이 허용할 경로는 `SecurityConfig`에 추가. 테스트에서 토큰이 필요하면 `AccessTokenIssuer.issue(userId)`.

## Git 작업 방식

- GitHub: `leejeongwoo1/badminton-app` (public). `main`은 항상 동작하는 상태.
- 흐름: 이슈 생성(`gh issue create`) → `feat/xxx` 브랜치 → 커밋 → PR(본문에 `Closes #번호`) → `gh pr merge --squash --delete-branch`.
- **작업 보드**: GitHub Projects [배드민턴 매칭 출시](https://github.com/users/leejeongwoo1/projects/2) (비공개, 열 = 할 일 / 진행 중 / 완료). 이슈 라벨은 `개발`(앱·서버) / `운영`(계정·인프라·사용자 확보) / `출시`(스토어·브랜딩) / `법률`(약관·신고).
  - 이슈를 만들면 보드에 넣는다: `gh project item-add 2 --owner leejeongwoo1 --url <이슈 URL>` (나온 item id는 상태 바꿀 때 사용)
  - 작업을 시작하면 '진행 중', 머지(또는 개발 외 작업이 끝남)하면 '완료'로 옮긴다. 보드의 자동 이동(이슈 닫힘 → 완료)은 꺼져 있으므로 직접 바꾼다:
    `gh project item-edit --project-id PVT_kwHOBg1Tts4BxJGH --id <item id> --field-id PVTSSF_lAHOBg1Tts4BxJGHzhvCefo --single-select-option-id <할 일 1a617e3b | 진행 중 38f9f0b9 | 완료 73535fac>`
  - item id 찾기: `gh project item-list 2 --owner leejeongwoo1 --format json` (gh 토큰에 `project` 권한 필요: `gh auth refresh -s project`)
- 커밋 메시지: Conventional Commits + 한국어. `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.
- PR 전에 `./gradlew test`(앱을 바꿨으면 `flutter analyze`·`flutter test`도) 통과 확인. PR·main push마다 GitHub Actions(`.github/workflows/ci.yml`)가 서버 테스트와 앱 analyze·test를 돌린다 — 머지 전 CI 통과 확인. CI에는 Firebase 설정 파일이 없어 `.github/ci/firebase_options.dart`(가짜 값)를 복사해 쓴다. 비밀 정보(키, 실제 비밀번호, `google-services.json` 등)는 절대 커밋 금지(`.gitignore` 참고).

## 진행 상황 / 다음 할 일

완료: 프로젝트 세팅, DB 스키마(V1), 회원가입, 체육관 등록·조회, 체크인/체크아웃 + 90분 자동 체크아웃, 로그인(JWT, V2 `refresh_tokens`), 매칭(대기열 진입/취소, 매처, 코트 배정 = 게임 시작, 게임 해체, 2027-01 팀 확인 단계 V12 + 앱 매칭 3 화면·전환 연출), 게임 결과(불참 신고, 결과 확정 + MMR, 40분 방치 무효, 2027-01 점수 → 승패 전환 V11), `GET /me/current`·`GET /games/{gameId}`, 개발용 봇(local 프로필), 푸시(토큰 등록, 7가지 알림 발행·발송, V4 `push_tokens`), Flutter 앱 시작(Firebase 연결, FID 등록, 푸시 수신), 앱 로그인·회원가입(토큰 저장·자동 refresh, 로그인 시 FID 서버 등록), 네이버 지도 실제 확인(Client ID는 `app/README.md`), 배포(Fly.io + Supabase, 자동 배포, V5 Supabase 공개 역할 권한 제거), 체육관 찾기·체크인(주변/검색 `GET /gyms`, 현황 `GET /gyms/{id}/status`, 앱 목록·지도·등록·체크인·체크아웃 화면), 앱 매칭·게임·결과 화면(매칭 4 코트 배정 + 이겼어요/졌어요 시트)(`GET /users/me`, `/me/current`의 `lastGame`, 모드 칩·지난 선택 기억, 진행 중엔 10초 폴링), 보안 점검(횟수 제한·운영 JWT 검사·Dependabot), 회원 탈퇴(익명화, V6, 앱 화면 + 웹 페이지), 첫 화면 체육관 카드용 목록 API(혼잡도·주 급수·주 연령대·종료 임박, 회원가입 출생연도 V10), 앱 첫 화면(`docs/ui/첫화면.png` 시안: 하단 탭 주변 체육관/내 게임/내 정보, 체육관 카드, 정렬 칩, 목록/지도, 30초 자동 새로고침, 가입 화면 출생연도).

다음 순서 (자세한 할 일·진행 상태는 작업 보드):
1. **출시 준비** — 개발: #38 출시 빌드, #40 약관 동의 화면 / 출시: #45 개발자 계정, #46 앱 이름·로고, #47 스토어 등록 / 법률: #48 위치기반서비스사업자 신고 확인, #49 약관·개인정보처리방침
2. **시범 운영** — #43 시범 체육관 섭외, #44 초기 플레이어 모집

알려진 개선 과제: 대기열 성능이 문제 되면 Redis 검토. 실제 데이터가 쌓이면 DB 백업(Supabase 무료는 자동 백업 없음)·무중단 배포 검토 (`docs/배포.md`).
