# API 명세 (MVP 핵심 흐름)

> 범위: 회원가입/로그인 → 체크인 → 매칭 → 게임 → 점수 제출 → 결과 확정
> 체육관 등록/관리 API는 마지막에 목록만 정리 (다음 단계에서 상세화)

## 0. 공통 규칙

| 항목 | 규칙 |
|---|---|
| Base URL | `/api/v1` |
| 인증 | `Authorization: Bearer {accessToken}` (회원가입·로그인·토큰 재발급, 체육관 조회 3개 제외 전부) |
| 형식 | JSON, 시각은 ISO-8601 (`2026-11-01T19:05:00+09:00`) |
| 에러 응답 | `{ "code": "ALREADY_CHECKED_IN", "message": "이미 다른 체육관에 체크인되어 있어요." }` |

### 헬스 체크 ✅ 구현됨

- `GET /actuator/health` (`/api/v1` 아님, 토큰 불필요) → `200 {"status":"UP"}`. 배포 플랫폼(Fly.io)이 서버가 살아 있는지 확인하는 용도. DB 등 내부 정보는 응답하지 않고, 다른 actuator 엔드포인트는 열지 않는다

### 공통 상태 코드

| HTTP | 의미 | 이 앱에서 주로 쓰는 경우 |
|---|---|---|
| 200 / 201 | 성공 / 생성됨 | |
| 400 | 요청 값이 잘못됨 | 점수 규칙 위반, 성별과 맞지 않는 모드 |
| 401 | 로그인 필요 | 토큰 없음/만료 |
| 403 | 권한 없음 | 반경 밖(체크인 시), 운영 시간 아님, 남의 게임, ADMIN 아님(`NOT_ADMIN`) |
| 404 | 대상 없음 | |
| 409 | **현재 상태에서 할 수 없는 요청** | 상태 다이어그램에 없는 전이 (예: 게임 중에 체크아웃) |
| 429 | 요청이 너무 많음 (`TOO_MANY_REQUESTS`) | 로그인·회원가입 횟수 제한 |

> **409 = 상태 다이어그램 위반.** 모든 상태 변경 API는 "지금 상태가 X일 때만 Y로 바꿔라" 조건부 UPDATE로 처리하고, 바뀐 행이 0개면 409를 돌려준다. 동시 요청도 이 방식으로 하나만 성공한다.

---

## 1. 회원 / 인증

### `POST /auth/signup` 회원가입 ✅ 구현됨

```json
// request
{ "email": "a@b.com", "password": "****", "nickname": "정우",
  "gender": "MALE", "grade": "C", "birthYear": 1998 }
// 201 response
{ "userId": 1, "nickname": "정우", "grade": "C", "mmr": 1200 }
```

- `grade`: `BEGINNER | D | C | B | A` — **가입 시 1회, 수정 불가**
- `mmr` 초기값 = 급수별 기준값 (예: 초심 800 / D 1000 / C 1200 / B 1400 / A 1600)
- `birthYear`: 출생연도 **필수**, 1930 ~ (올해 - 10). 생년월일 전체는 받지 않는다. 체육관 카드의 '주 연령대'에만 쓰고 다른 사람에게 개인별로 보이지 않음. 탈퇴하면 지운다. 기존 회원(이 필드가 생기기 전 가입)은 값이 없음
- 에러: `400 INVALID_REQUEST`(`birthYear` 없음·범위 밖 등), `400 RESERVED_EMAIL`(개발용 봇 도메인 `@bot.local`), `409 DUPLICATE_EMAIL`, `409 DUPLICATE_NICKNAME`, `429 TOO_MANY_REQUESTS`
- 횟수 제한: **같은 IP에서 1시간에 20번** (체육관에서는 여럿이 같은 와이파이를 쓰므로 넉넉하게)

### 인증 방식 ✅ 구현됨

- **access 토큰**: JWT(HS256), 유효 **30분**, `sub` = 사용자 번호. 모든 보호된 API에 `Authorization: Bearer {accessToken}`
- **refresh 토큰**: 무작위 문자열, 유효 **14일**. 서버 DB에 해시로 저장, **재발급할 때마다 새 것으로 교체(1회용)** → 재발급할 때마다 14일이 다시 시작됨
- **한 계정 = 한 기기**: 새로 로그인하면 이전 기기의 refresh 토큰은 무효(이전 기기는 access 토큰이 만료되면 다시 로그인)
- 토큰 없음/만료/위조, **탈퇴한 사용자의 토큰** → `401 UNAUTHORIZED`. 앱은 401을 받으면 `/auth/refresh`를 한 번 시도하고, 그것도 401이면 로그인 화면으로
- 토큰 없이 부를 수 있는 API: `signup`, `login`, `refresh`, 체육관 조회(`GET /gyms`, `GET /gyms/{gymId}`, `GET /gyms/{gymId}/status`, 로그인 전 둘러보기용)

### `POST /auth/login` 로그인 ✅ 구현됨

```json
// request
{ "email": "a@b.com", "password": "****" }
// 200 response
{ "accessToken": "...", "refreshToken": "..." }
```

- 에러: `401 INVALID_CREDENTIALS` (이메일이 없거나 비밀번호가 틀림, 어느 쪽인지 구분하지 않음), `429 TOO_MANY_REQUESTS`
- 횟수 제한 (비밀번호 대입 막기): **같은 IP에서 10분에 30번**, **한 계정에 비밀번호를 10분에 10번 틀리면** 그 계정은 남은 시간 동안 맞는 비밀번호도 `429`. 성공한 로그인은 세지 않음
- IP는 운영에서 Fly.io 프록시가 넣는 `Fly-Client-IP` 헤더, 로컬은 접속 주소. 제한 기록은 서버 메모리에만 있어 재시작하면 초기화

### `POST /auth/refresh` 토큰 재발급 ✅ 구현됨

```json
// request (토큰 헤더 불필요)
{ "refreshToken": "..." }
// 200 response — 두 토큰 모두 새로 발급, 앱은 refreshToken도 바꿔서 저장
{ "accessToken": "...", "refreshToken": "..." }
```

- 에러: `401 INVALID_REFRESH_TOKEN` (만료, 이미 사용함, 로그아웃함, 다른 기기에서 로그인함)

### `POST /auth/logout` 로그아웃 ✅ 구현됨 (204)

- 서버의 refresh 토큰을 폐기. 앱은 저장한 토큰을 지운다
- 이미 발급된 access 토큰은 만료(최대 30분)까지는 서버가 막지 않음

### `PUT /users/me/push-token` 푸시 토큰 등록 ✅ 구현됨 (204)

```json
{ "fcmToken": "..." }
```

- `fcmToken`에는 FCM **설치 ID(FID)** 를 넣는다 (앱: `FirebaseMessaging.register()` → `onRegistered`, 서버는 `setFid`로 발송). 예전 등록 토큰(`getToken`)은 쓰지 않는다
- 앱 실행 시마다 호출 (FID는 바뀔 수 있음). 비어 있거나 512자 초과면 `400 INVALID_REQUEST`
- 사용자당 1개 (한 계정 = 한 기기). 같은 폰의 토큰이 다른 계정에 있으면 이 계정으로 옮김
- **로그인·로그아웃하면 서버의 토큰을 지운다** → 이전 기기로 푸시가 가지 않음. 앱은 로그인 직후에도 이 API를 호출할 것

### `GET /users/me` 내 정보 ✅ 구현됨

```json
{ "userId": 1, "nickname": "정우", "gender": "MALE", "grade": "C",
  "mmr": 1234, "gamesPlayed": 12, "role": "USER" }
```

- `gamesPlayed`: 결과가 확정(`CONFIRMED`)된 게임 수
- `role`: `USER` / `ADMIN`. 앱은 `ADMIN`일 때만 내 정보에 '체육관 승인'을 보인다. **API로는 바꿀 수 없고 DB에서 직접 지정** (README '운영자(ADMIN) 지정'). 가입 요청에 `role`을 넣어도 무시하고 `USER`
- 앱은 성별에 맞는 게임 모드만 보여 주고, 게임 화면에서 내 팀을 찾는 데 쓴다

### `DELETE /users/me` 회원 탈퇴 ✅ 구현됨

```json
// request (본인 확인용 비밀번호를 다시 입력)
{ "password": "****" }
// 204 No Content
```

- **익명화**: 이메일·닉네임·비밀번호를 지우고(`NULL`) refresh 토큰·푸시 토큰·체육관 관리자 권한을 없앤다. 성별·급수·MMR과 게임·점수·체크인 기록은 남는다(함께 친 사람들의 기록이기도 함)
- 다른 참가자에게는 닉네임이 **"탈퇴한 사용자"** 로 보인다 (`GET /games/{id}`)
- 같은 이메일·닉네임으로 **다시 가입할 수 있다** (완전히 새 계정)
- 이미 받은 access 토큰은 바로 무효 → 이후 모든 요청 `401` (요청마다 사용자가 탈퇴하지 않았는지 확인)
- 에러: `400 WRONG_PASSWORD`(비밀번호 틀림, 401이 아닌 이유: 앱이 401을 로그인 만료로 처리하므로), `409 CHECKED_IN_CANNOT_DELETE`(체크인 중, "체크아웃한 뒤에 탈퇴할 수 있어요."), `429 TOO_MANY_REQUESTS`(한 사용자가 10분에 비밀번호를 10번 틀림)

### 웹 계정 삭제 페이지 ✅ 구현됨

- `GET /account/delete` (`/api/v1` 아님, 토큰 불필요) → HTML 페이지: 삭제되는/남는 정보 안내 + 이메일·비밀번호 폼
- `POST /account/delete` (폼: `email`, `password`, `confirm=yes`) → 결과 HTML. 규칙은 `DELETE /users/me`와 같고, 틀리면 `401` "이메일 또는 비밀번호가 맞지 않아요."(어느 쪽인지 구분 안 함), 횟수 제한은 로그인과 같다
- **Google Play 요건**(앱 밖에서도 계정 삭제를 요청할 수 있는 주소): 스토어 등록정보의 계정 삭제 URL = `https://badminton-match-api.fly.dev/account/delete` (#47). 상용화 전에는 서버를 꺼 두면 열리지 않음

---

## 2. 체육관 조회

> **승인된(`APPROVED`) 체육관만** 나온다. 승인 대기·반려된 체육관은 목록·검색에 없고 상세·현황·체크인은 `404 GYM_NOT_FOUND` (신청자는 `GET /users/me/gyms`에서 상태 확인).
> **토큰 없이도 된다** (로그인 전 둘러보기). 토큰 없이 부르면 IP당 1분에 120번까지(세 API 합산, 넘으면 `429 TOO_MANY_REQUESTS`), 토큰이 있으면 제한 없음. 체육관 등록(`POST /gyms`)·체크인은 토큰 필요.

### `GET /gyms?lat={lat}&lng={lng}&radiusKm=5&sort=distance` 주변 체육관 목록 ✅ 구현됨

```json
[{ "gymId": 3, "name": "OO체육관", "address": "경기도 용인시 기흥구",
   "latitude": 37.2410, "longitude": 127.0800, "distanceM": 820, "distanceKm": 0.8,
   "openTime": "06:00", "closeTime": "22:00", "isOpenNow": true,
   "courtCount": 6, "checkedInCount": 48,
   "congestion": "NORMAL", "mainGrade": "C", "mainAgeGroup": "20대 후반",
   "closingInMinutes": null }]
```

- **지금 운영 중인 체육관만** (운영 시간 외는 빠짐, 서울 시각 기준). 최대 50개. `radiusKm` 기본 5, 0 초과 20 이하
- `sort`: `distance`(기본, 가까운 순) | `people`(체크인 인원 많은 순, 같으면 가까운 순). 다른 값은 `400 INVALID_REQUEST`
- `latitude`·`longitude`는 지도 핀 표시용, `checkedInCount` = 지금 체크인한 인원(카드의 '현재 인원')
- `distanceKm` = 거리(km, 소수 1자리 반올림). `distanceM`도 그대로 준다
- `congestion` = 혼잡도, 코트 1면당 체크인 인원으로: **6명 미만 `QUIET`, 6~10명 `NORMAL`, 10명 초과 `BUSY`** (기준값은 서버 설정 `gym.congestion.*`). 코트가 0면이면 사람이 있으면 `BUSY`
- `mainGrade` = 체크인한 사람 중 가장 많은 가입 급수(같으면 높은 급수). 아무도 없으면 `null`
- `mainAgeGroup` = 체크인한 사람 중 가장 많은 연령 구간(예: `"20대 후반"`, 같으면 어린 구간). 나이 = 올해 - 출생연도, 끝자리 0~3 초반 / 4~6 중반 / 7~9 후반. **출생연도를 아는 체크인 인원이 10명 이상일 때만**, 아니면 `null` (개인정보 보호)
- `closingInMinutes` = 종료까지 60분 이내면 남은 분(1~60, 올림), 아니면 `null`. 24시간 체육관은 항상 `null`
- 에러: `lat`·`lng` 중 하나만 있음, 범위 밖, `radiusKm` 범위 밖, 모르는 `sort` → `400 INVALID_REQUEST`

### `GET /gyms?query={검색어}` 체육관 이름 검색 ✅ 구현됨

- 위치 권한이 없는 사용자용. 이름에 검색어가 들어간 체육관(대소문자 무시), 이름 순, 최대 50개
- 응답 모양은 주변 목록과 같고 `distanceM`·`distanceKm`은 `null`. `lat`·`lng`를 같이 보내면 거리를 채운다(반경 제한 없음)
- 주변 목록과 달리 **운영 시간 외 체육관도 나온다**(`isOpenNow`로 구분). `sort`는 무시(이름 순)
- 검색어는 앞뒤 공백 제거 후 1~50자, 아니면 `400 INVALID_REQUEST`. `query`가 있으면 `radiusKm`는 무시

### `GET /gyms/{gymId}/status` 체육관 현황 ✅ 구현됨

```json
{ "gymId": 3, "checkedInCount": 14, "waitingCount": 5,
  "courts": [
    { "courtNumber": 1, "status": "IN_USE", "startedAt": "2026-12-24T10:05:00Z",
      "teamA": [{ "userId": 1, "nickname": "정우" }, { "userId": 7, "nickname": "민지" }],
      "teamB": [{ "userId": 9, "nickname": "철수" }, { "userId": 4, "nickname": "영희" }] },
    { "courtNumber": 2, "status": "AVAILABLE", "startedAt": null, "teamA": [], "teamB": [] } ],
  "waitingGames": 1 }
```

- `waitingCount` = 매칭 대기열에서 기다리는 사람 수, `waitingGames` = 매칭됐지만 빈 코트를 기다리는 게임 수
- `startedAt`은 게임 중인 코트만 (첫 점수 제출 = 게임 종료 = 코트 반납이므로 `IN_PROGRESS` 게임의 시작 시각)
- `teamA`·`teamB`(게임 중인 사람, 팀마다 userId 순): **보는 사람이 이 체육관에 체크인해 있을 때만** (토큰 없음·체크인 안 함·다른 체육관이면 모든 코트가 `null`). 체크인했으면 빈 코트는 `[]`. 탈퇴한 사람은 "탈퇴한 사용자"
- 토큰은 선택: 보내면 체크인 여부를 확인하고, 없으면 둘러보기처럼 동작
- 에러: `404 GYM_NOT_FOUND`

---

## 3. 체크인 / 체크아웃

### `POST /gyms/{gymId}/check-ins` 체크인 ✅ 구현됨

- 운영 시간: 서비스 시간대 Asia/Seoul 기준. 여는 시각 > 닫는 시각이면 자정을 넘겨 운영, 같으면 24시간 운영

```json
// request
{ "latitude": 37.24, "longitude": 127.08 }
// 201 response
{ "checkInId": 55, "gymId": 3, "status": "RESTING" }
```

| 검사 | 실패 시 |
|---|---|
| 운영 시간인가 (`open_time ~ close_time`) | `403 OUTSIDE_OPERATING_HOURS` |
| 체육관 반경 안인가 (`auth_radius_m`) | `403 OUT_OF_RANGE` |
| 진행 중인 체크인이 없는가 | `409 ALREADY_CHECKED_IN` |

- 상태 전이: (없음) → `RESTING`

### 자동 체크아웃 (API 없음)

- 위치는 **체크인할 때 한 번만** 확인한다. 그 뒤로는 위치를 추적하지 않는다.
- **마지막 활동 후 90분**이 지나면 스케줄러가 자동 체크아웃 (→ 6장)
  - 마지막 활동(`last_active_at`) = 체크인 / 매칭 시작 / 게임 시작 중 가장 최근 시각
  - 게임 중(`PLAYING`)이면 체크아웃하지 않음
- 나가기를 안 누르고 가도 문제가 적은 이유: 게임이 끝나면 휴식 상태가 되고, **다시 "매칭 시작"을 눌러야만** 매칭되므로 집에 간 사람이 매칭되는 일은 없다. 자동 체크아웃은 체육관 현황의 "체크인 인원"을 정확하게 유지하는 용도.

### `GET /check-ins/current` 내 현재 체크인 ✅ 구현됨

- 체크인 정보(`checkInId`, `gymId`, `gymName`, `status`, `checkedInAt`). 없으면 `404 NOT_CHECKED_IN`

### `DELETE /check-ins/current` 체크아웃 (나가기) ✅ 구현됨 (204)

- 상태 전이: `RESTING | QUEUED | MATCHED | AWAITING_RESULT` → `CHECKED_OUT`
  - `QUEUED`면 대기열 취소
  - `MATCHED`면 **게임 해체**(게임 `WAITING_COURT` → `CANCELLED`), 나머지 3명은 **원래 대기 순번 그대로** 매칭 대기(`QUEUED`)로 복귀
- 에러: `409 CANNOT_CHECK_OUT` (게임 중에는 나가기 불가, 코트 대기 중이었는데 그 사이 코트가 배정된 경우 포함)

### `GET /me/current` 내 현재 상황 (앱 메인 화면용) ✅ 구현됨

앱을 열거나 푸시를 받았을 때 이것 하나로 화면을 그린다. **항상 200**, 해당 없는 항목은 `null` (키는 항상 있음).

```json
{
  "checkIn": { "checkInId": 55, "gymId": 3, "gymName": "OO체육관",
               "status": "PLAYING", "checkedInAt": "..." },
  "queue":   null,
  "game": {
    "gameId": 301, "mode": "MIXED_DOUBLES", "status": "IN_PROGRESS",
    "courtNumber": 2, "startedAt": "...",
    "teamA": [{ "userId": 1, "nickname": "정우" }, { "userId": 7, "nickname": "민지" }],
    "teamB": [{ "userId": 9, "nickname": "철수" }, { "userId": 4, "nickname": "영희" }]
  },
  "pendingResultGameId": null,
  "lastGame": { "gameId": 298, "status": "DISPUTED" }
}
```

| 항목 | 언제 값이 있나 |
|---|---|
| `checkIn` | 체크인 중 (체크인 안 했으면 5개 모두 `null`) |
| `queue` | `QUEUED`일 때: `{ "queueEntryId", "modes": [...], "enqueuedAt" }` |
| `game` | `MATCHED`(코트 대기: `courtNumber`·`startedAt`은 `null`) / `PLAYING` / `AWAITING_RESULT`일 때 그 게임 |
| `pendingResultGameId` | `AWAITING_RESULT`일 때 점수를 내야 하는 게임 번호 |
| `lastGame` | 이번 체크인 동안 매칭된 게임 중 **끝난**(`COLLECTING_SCORES`/`DISPUTED`/`CONFIRMED`/`VOIDED`) 가장 최근 게임 `{ "gameId", "status" }`. 점수를 내면 바로 휴식이 되어 `game`이 `null`이 되므로, 불일치 수정·확정 결과는 이것으로 따라간다 (자세한 내용은 `GET /games/{gameId}`). 해체·폐기(`CANCELLED`)는 빠짐 |

---

## 4. 매칭

### `POST /queue` 매칭 시작 ✅ 구현됨

```json
// request
{ "modes": ["MIXED_DOUBLES", "ANY"] }
// 201 response
{ "queueEntryId": 12, "status": "WAITING", "enqueuedAt": "..." }
```

| 검사 | 실패 시 |
|---|---|
| `modes`가 1개 이상 | `400 EMPTY_MODES` |
| 성별과 맞는 모드인가 (남자 → 여복 불가 등) | `400 INVALID_MODE_FOR_GENDER` |
| 체크인했는가 | `404 NOT_CHECKED_IN` |
| 체크인 상태가 `RESTING`인가 | `409 NOT_RESTING` |
| (특히) `AWAITING_RESULT`면 | `409 RESULT_PENDING` — **점수를 내야 다음 게임 가능** |

- 상태 전이: `RESTING` → `QUEUED`
- `last_active_at` 갱신
- 요청이 커밋된 직후 서버가 해당 체육관의 **매칭을 비동기로 시도** (→ 시퀀스 다이어그램 1). 응답은 항상 `WAITING`이고, 매칭 결과는 푸시(예정)·`GET /check-ins/current`의 `status`로 확인

### `DELETE /queue/current` 매칭 취소 ✅ 구현됨 (204)

- 상태 전이: `QUEUED` → `RESTING`
- 에러: `409 ALREADY_MATCHED` (취소 버튼을 누른 순간 매칭된 경우 — 동시성), `409 NOT_QUEUED` (대기 중이 아님), `404 NOT_CHECKED_IN`

### 매칭 규칙 (API 없음, 서버 내부) ✅ 구현됨

체육관마다 따로, 한 번에 하나씩 실행한다 (체육관 행 잠금). 대기열 진입·게임 해체 직후 + 15초마다.

1. **가장 오래 기다린 사람(기준)을 반드시 넣는다.** 나머지 3명은 같은 모드를 고른 사람 중 **기준과 MMR이 가장 가까운 사람** (같으면 먼저 온 사람)
2. **4명의 MMR 차이(최고 − 최저) 허용 범위**는 기준의 대기 시간에 따라: 처음 **200**, **2분마다 +100**, **10분 이상이면 제한 없음**
3. 기준으로 지금 만들 수 없으면(모드·성별·MMR) 다음으로 오래 기다린 사람을 기준으로 시도
4. 모드별 구성: 남복 = 남자 4명, 여복 = 여자 4명, 혼복 = 남녀 2명씩(팀마다 1명씩), 성별 무관 = 제한 없음
5. 기준이 고른 모드가 여러 개면 MMR 차이가 가장 작은 모드 (같으면 남복 → 여복 → 혼복 → 성별 무관 순)
6. **팀 나누기**: 두 팀의 MMR 합 차이가 가장 작게
7. 매칭되면 게임 `WAITING_COURT`, 참가자 `MATCHED`. 빈 코트가 있으면 곧바로 배정(번호가 작은 코트부터) = 게임 시작. 코트 대기 게임은 먼저 매칭된 순서대로 배정

## 5. 게임

### `GET /games/{gameId}` 게임 상세 ✅ 구현됨

- **그 게임 참가자만** (`403 NOT_PARTICIPANT`), 없으면 `404 GAME_NOT_FOUND`
- `GET /me/current`의 `game` + 결과 정보 + **점수 제출 현황(모두의 점수 공개)**

```json
{
  "gameId": 301, "mode": "ANY", "status": "COLLECTING_SCORES", "courtNumber": 2,
  "startedAt": "...", "endedAt": "...", "resultDeadline": "...",
  "teamAScore": null, "teamBScore": null,
  "teamA": [{ "userId": 1, "nickname": "정우", "noShow": false, "mmrBefore": null, "mmrAfter": null }, ...],
  "teamB": [...],
  "submissions": [{ "userId": 1, "teamAScore": 21, "teamBScore": 18, "updatedAt": "..." }]
}
```

- `teamAScore`·`teamBScore`, 참가자의 `mmrBefore`·`mmrAfter`: 확정(`CONFIRMED`)됐을 때만
- `resultDeadline`: 점수 입력 대기(첫 제출 + 10분)·불일치(+ 20분) 중에만
- `submissions`: 제출 순서대로

### 게임 시작 (API 없음)

- **시작 버튼이 없다.** 매칭 서비스가 코트를 배정하는 순간 바로 게임이 시작된다.
- 상태 전이: 게임 `WAITING_COURT` → `IN_PROGRESS` (`started_at = now`), 코트 `AVAILABLE` → `IN_USE`, 참가자 4명 `MATCHED` → `PLAYING`
- 참가자 4명의 `last_active_at` 갱신

### `POST /games/{gameId}/no-shows` 불참 신고 ✅ 구현됨 (204)

```json
{ "userIds": [9] }
```

- 신고는 그 게임 참가자만 가능 (`403 NOT_PARTICIPANT`), 없는 게임은 `404 GAME_NOT_FOUND`
- `userIds`는 1명 이상, 이 게임 참가자만, 본인 제외 → 아니면 `400 INVALID_NO_SHOW`
- **게임 시작(코트 배정) 후 3분 ~ 10분 사이에만** 가능
  - 3분 전 → `409 TOO_EARLY` (도착할 시간을 줌)
  - 10분 후 → `409 TOO_LATE` (이미 게임을 치고 있으므로, 지고 있는 쪽이 게임을 없애는 악용 방지)
- 게임이 `IN_PROGRESS`일 때만 → 아니면 `409 INVALID_GAME_STATUS`
- 상태 전이: 게임 `IN_PROGRESS` → `CANCELLED` (**폐기**, 기록 안 남음), 코트 → `AVAILABLE` (→ 대기 게임에 배정)
  - 불참자: `PLAYING` → `RESTING`
  - 나머지: `PLAYING` → `QUEUED` (**원래 대기 시작 시각을 유지**해서 다시 앞쪽 순번으로, 고른 모드도 그대로)
  - 불참자는 `game_players.is_no_show = true`로 표시

### `POST /games/{gameId}/scores` 점수 제출 ✅ 구현됨

```json
// request
{ "teamAScore": 21, "teamBScore": 18 }
// 201 response
{ "submissionId": 88, "gameStatus": "COLLECTING_SCORES",
  "resultDeadline": "2026-11-01T19:45:00+09:00" }
```

- **4명 모두 제출 가능**, 1인 1회 (`409 ALREADY_SUBMITTED` → 수정은 PUT)
- 점수 규칙 검사 (21점제) → 실패 시 `400 INVALID_SCORE`
  - 이긴 쪽 21점 & 진 쪽 19점 이하, 또는
  - 20:20 이후 2점 차 (22:20 … 30:28), 또는
  - 30:29
- **첫 제출이 게임 종료 신호**:
  - 게임 `IN_PROGRESS` → `COLLECTING_SCORES`, `ended_at = now`
  - 코트 `IN_USE` → `AVAILABLE` → **대기 중인 게임에 코트 배정**
  - 참가자 4명 `PLAYING` → `AWAITING_RESULT`
- 제출한 본인: `AWAITING_RESULT` → `RESTING` (바로 다음 매칭 가능)
- 4명이 모두 제출했으면 바로 판정: 모두 같으면 즉시 확정, 다르면 즉시 `DISPUTED`
- `resultDeadline`: `COLLECTING_SCORES`면 첫 제출 + 10분, `DISPUTED`면 첫 제출 + 20분, 확정됐으면 `null`
- 제출 가능한 게임 상태: `IN_PROGRESS`, `COLLECTING_SCORES`. 코트 대기 중이면 `409 INVALID_GAME_STATUS`, 그 밖(`DISPUTED` 포함)은 `409 RESULT_CLOSED` — **불일치 수정 대기 중에는 새로 낼 수 없고, 이미 낸 사람의 수정만**
- 그 밖의 에러: `403 NOT_PARTICIPANT`, `404 GAME_NOT_FOUND`

### `PUT /games/{gameId}/scores/me` 내 점수 수정 ✅ 구현됨

- 요청·응답(200) 형식은 점수 제출과 같음
- 게임이 `COLLECTING_SCORES` 또는 `DISPUTED`일 때만 → 아니면 `409 RESULT_CLOSED`
- 낸 점수가 없으면 `404 SCORE_NOT_SUBMITTED`
- 불일치 알림을 받은 사람이 고치는 용도. `DISPUTED`에서 입력된 점수가 모두 같아지면 **즉시 확정**

### MMR 반영 (결과 확정 시) ✅ 구현됨

- Elo, **K = 32**, 승패만 반영 (점수 차이는 반영 안 함)
- 팀 A 기대 승률 = `1 / (1 + 10^((팀B 평균 − 팀A 평균) / 400))`, 변화량 = `round(32 × (결과 − 기대 승률))` (이기면 결과 1, 지면 0)
- **같은 팀 2명은 같은 변화량**, 팀 B = −(팀 A) → 전체 MMR 합이 변하지 않음. 비슷한 팀끼리면 ±16
- `game_players.mmr_before / mmr_after`에 기록

---

## 6. 스케줄러 (API 아님, 서버 내부 작업)

30초마다 실행(매칭 재시도는 15초). 모든 상태 변경은 조건부 UPDATE, 게임마다 별도 트랜잭션.

| 작업 | 조건 | 처리 |
|---|---|---|
| 결과 확정 ✅ | `COLLECTING_SCORES` & `ended_at + 10분` 지남 | 입력값 모두 같음 → `CONFIRMED` + MMR 반영<br>다름 → `DISPUTED` + 입력자에게 푸시<br>0건 → `VOIDED` |
| 플레이어 해제 ✅ | 위와 같은 시점 | 그 게임의 `AWAITING_RESULT` 참가자 → `RESTING` |
| 불일치 마감 ✅ | `DISPUTED` & `ended_at + 20분` 지남 | 그 사이 모두 같아졌으면 `CONFIRMED`, 아니면 `VOIDED` |
| 방치된 게임 ✅ | `IN_PROGRESS` & `started_at + 40분` 지남 | `VOIDED`, 코트 반납, 참가자 → `RESTING` |
| 전원 이탈 (구현 안 함) | `IN_PROGRESS` & 참가자 4명 모두 체크아웃 | 게임 중(`PLAYING`)에는 체크아웃할 수 없어서 생기지 않음 → 40분 방치 규칙으로 처리됨 |
| 자동 체크아웃 ✅ | `last_active_at + 90분` 지남 & `PLAYING` 아님 | `CHECKED_OUT` (체크아웃 API와 같은 처리: 대기 중이면 대기열 취소, 코트 대기 중이면 게임 해체) |
| 매칭 재시도 ✅ | 대기자 또는 코트 대기 게임이 있는 체육관 (15초마다) | 코트 배정 + 매칭 시도 (대기열 진입·게임 해체 직후에도 실행) |

---

## 7. 푸시 알림 (서버 → 앱)

| type | 언제 | 받는 사람 | 문구 예시 |
|---|---|---|---|
| `MATCHED_WAITING_COURT` | 매칭됐는데 빈 코트 없음 | 4명 | "매칭됐어요! 코트가 비면 알려드릴게요" |
| `COURT_ASSIGNED` | 코트 배정 = 게임 시작 | 4명 | "2번 코트에서 바로 게임 시작!" |
| `GAME_CANCELLED` | 불참·이탈로 해체 | 남은 참가자 | "참가자 불참으로 다시 매칭할게요" |
| `SCORE_REQUEST` | 첫 점수 제출됨 | 아직 안 낸 참가자 | "점수를 확인해주세요 (10분)" |
| `SCORE_MISMATCH` | 불일치 | 점수 입력자 | "입력한 점수가 서로 달라요 (10분 안에 수정)" |
| `RESULT_CONFIRMED` | 확정 | 4명 | "21:18 승리! MMR +14" |
| `AUTO_CHECKED_OUT` | 자동 체크아웃 | 본인 | "90분 동안 활동이 없어 체크아웃됐어요" |
| `GYM_APPLIED` | 체육관 등록 신청 | ADMIN 모두 | "새 체육관 등록 신청: OO체육관" |
| `GYM_APPROVED` | 승인 | 신청자 | "'OO체육관' 체육관이 승인됐어요. 이제 체크인할 수 있어요." |
| `GYM_REJECTED` | 반려 | 신청자 | "'OO체육관' 체육관 등록이 반려됐어요. 사유: …" |

- ✅ 구현됨. 문구는 위 표대로(`GAME_CANCELLED`는 불참이면 "참가자 불참으로 다시 매칭할게요", 코트 대기 중 이탈이면 "참가자가 나가서 다시 매칭할게요", `RESULT_CONFIRMED`는 내 팀 기준 "21:18 승리! MMR +16" / "18:21 패배 MMR -16")
- 알림 제목: 매칭 완료 / 게임 시작 / 다시 매칭 중 / 점수 입력 / 점수 불일치 / 결과 확정 / 체크아웃 / 체육관 등록 신청 / 체육관 승인 / 체육관 반려
- 데이터: `{ "type": "COURT_ASSIGNED", "gameId": "301" }` (`gameId`는 게임 관련 알림만, 값은 문자열)
- 상태를 바꾼 트랜잭션이 **커밋된 뒤에만** 비동기로 발송 (롤백되면 안 보냄)
- 앱은 푸시를 받으면 `GET /me/current`로 최신 상태를 다시 불러온다. (푸시는 "뭔가 바뀌었다"는 신호로만 쓰고, 내용은 항상 서버에서 조회)

---

## 8. 체육관 관리

### `POST /gyms` 체육관 등록 신청 ✅ 구현됨

```json
// request
{ "name": "OO체육관", "address": "경기도 용인시 기흥구",
  "latitude": 37.2410, "longitude": 127.0800,
  "openTime": "06:00", "closeTime": "22:00", "courtCount": 6,
  "phone": "031-123-4567" }
// 201 response
{ "gymId": 1, "name": "OO체육관", "courtCount": 6 }
```

| 검사 | 실패 시 |
|---|---|
| 이름·주소 필수, 위도 -90~90, 경도 -180~180, 코트 1~30개 | `400 INVALID_REQUEST` |
| 대표번호 필수: `02-123-4567`, `02-1234-5678`, `031-123-4567`, `010-1234-5678`, `1588-1234` 꼴 (하이픈은 있어도 없어도 됨, 지역번호 두 자리는 `02`만) | `400 INVALID_REQUEST` |
| 등록하는 사용자가 존재하는가 | `404 USER_NOT_FOUND` |
| 위도·경도 ±0.0005도(약 50m) 안에 **승인됐거나 승인 대기 중인** 체육관이 있는가 (반려된 건 제외) | `409 DUPLICATE_GYM` |

- 위치는 신청자가 앱 지도에서 핀으로 정한 좌표 (체육관에 있지 않아도 됨)
- **대표번호는 항상 하이픈이 들어간 모양으로 저장** (`0311234567` → `031-123-4567`, `PhoneNumber.normalize`, 기존 값은 V9). 앱은 숫자만 입력받고 하이픈을 자동으로 넣는다
- **체크인 인정 반경은 모든 체육관 500m 고정** (`authRadiusM`은 요청에서 받지 않음, 보내도 무시. 조회 응답에는 그대로 나옴)
- **승인 대기(`PENDING`)로 저장**. ADMIN이 승인하면 목록·체크인에 나오고, 그때 신청자를 `gym_managers`에 관리자로 저장
- ADMIN 모두에게 `GYM_APPLIED` 푸시
- 코트는 1번 ~ `courtCount`번까지 `AVAILABLE` 상태로 생성 (승인 전에도 만들어 둠)

### `GET /users/me/gyms` 내가 신청한 체육관 ✅ 구현됨

```json
[{ "gymId": 5, "name": "OO체육관", "address": "…", "status": "REJECTED",
   "createdAt": "2026-12-27T03:05:00Z",
   "rejectReason": "대표번호로 연락이 안 돼요.", "reviewedAt": "2026-12-27T04:00:00Z" }]
```

- 최근 신청부터. `status`: `PENDING` / `APPROVED` / `REJECTED`. `rejectReason`·`reviewedAt`은 마지막 처리 (반려가 아니면 사유 null, 처리 전이면 둘 다 null)

### `GET /gyms/{gymId}` 체육관 조회 ✅ 구현됨

- 토큰 없이도 된다 (위 2. 체육관 조회와 같은 횟수 제한)

```json
// 200 response
{ "gymId": 1, "name": "OO체육관", "address": "경기도 용인시 기흥구",
  "latitude": 37.2410, "longitude": 127.0800, "authRadiusM": 500,
  "openTime": "06:00:00", "closeTime": "22:00:00",
  "courts": [ { "courtNumber": 1, "status": "AVAILABLE" }, … ] }
```

- 에러: `404 GYM_NOT_FOUND` (승인 전·반려된 체육관도)

### 체육관 승인 (ADMIN 전용) ✅ 구현됨

모두 토큰 필요 + **ADMIN만** (아니면 `403 NOT_ADMIN`). 역할은 요청마다 DB에서 확인(토큰에 넣지 않음). 관리자 화면은 앱 안에만 있다 (내 정보 → 체육관 승인).

#### `GET /admin/gyms?status=PENDING` 상태별 신청 목록

```json
[{ "gymId": 5, "name": "OO체육관", "address": "…", "latitude": 37.2410, "longitude": 127.0800,
   "phone": "031-123-4567", "openTime": "06:00", "closeTime": "22:00", "authRadiusM": 500,
   "courtCount": 6, "status": "PENDING", "createdAt": "2026-12-27T03:05:00Z",
   "applicant": { "userId": 9, "nickname": "신청자" },
   "lastReview": null }]
```

- `status`: `PENDING`(기본) / `APPROVED` / `REJECTED`, 잘못된 값이면 `400 INVALID_REQUEST`. 최대 100개, 대기는 오래된 신청부터·처리된 건 최근부터
- `phone`은 V7 이전에 등록된 체육관이면 null. `lastReview` = 마지막 처리 `{ result, reason, reviewerNickname, reviewedAt }`

#### `POST /admin/gyms/{gymId}/approve` 승인

```json
// 200 response
{ "gymId": 5, "status": "APPROVED", "reason": null, "reviewedAt": "2026-12-27T04:00:00Z" }
```

- `PENDING`일 때만 조건부 UPDATE → 아니면 `409 GYM_NOT_PENDING`, 없는 체육관 `404 GYM_NOT_FOUND`
- 이력(`gym_reviews`: 누가, 언제, 결과) 저장, 신청자를 관리자로 저장, 신청자에게 `GYM_APPROVED` 푸시

#### `POST /admin/gyms/{gymId}/reject` 반려

```json
// request
{ "reason": "대표번호로 연락이 안 돼요." }
```

- 사유 필수(앞뒤 공백 제거 후 1~500자, 아니면 `400 INVALID_REQUEST`), 신청자에게 그대로 보인다
- `PENDING`일 때만 → 아니면 `409 GYM_NOT_PENDING`. 이력(사유 포함) 저장, 신청자에게 `GYM_REJECTED` 푸시(사유 포함)
- 반려된 자리(50m)에는 다시 신청할 수 있다

### 나중에 구현

| API | 설명 |
|---|---|
| `GET /me/managed-gyms` | 내가 관리하는 체육관 |
| `PATCH /gyms/{gymId}` | 정보 수정 (관리자만) |

---

## 9. 개발용 (local 프로필 전용)

`local` 프로필에서만 등록된다(`./gradlew bootRun`은 기본으로 `local`). **그 밖의 환경(운영 포함)에서는 경로가 없어 `404`.** 로그인 토큰 필요.
봇은 이메일 `bot-…@bot.local`인 실제 사용자로, 사람과 똑같은 체크인·매칭·점수 로직을 탄다(로그인은 불가).

### `POST /dev/gyms/{gymId}/bots` 봇 추가 ✅ 구현됨 (201)
봇 N명을 만들어 그 체육관에 체크인(GPS·운영 시간 검사 생략)시키고 매칭 대기열에 넣는다.
```json
// 요청 (count 말고는 생략 가능)
{ "count": 3, "gender": "MALE", "grade": "C", "modes": ["ANY"], "scoreMode": "AGREE" }
// 응답
{ "bots": [ { "userId": 101, "nickname": "봇1a2b3c4d", "gender": "MALE", "grade": "C", "mmr": 1200,
              "modes": ["ANY"], "scoreMode": "AGREE" } ] }
```
- `count` 1~20. `gender`·`grade` 생략 시 봇마다 무작위(성별은 고른 모드를 모두 쓸 수 있는 쪽), `modes` 생략 시 성별에 맞는 모드 전부
- `scoreMode`(기본 `AGREE`): 게임 시작 후 `bot.score-delay`(기본 2분)가 지나면 봇이 점수를 낸다
  - `AGREE`: 이미 누가 냈으면 같은 점수, 아니면 무작위 유효 점수 → 확정 흐름
  - `RANDOM`: 봇마다 무작위 → 불일치(DISPUTED) 흐름
  - `NONE`: 내지 않음 → 10분 뒤 휴식·무효 흐름
- 게임 후 휴식이 되면 10초 안에 같은 모드로 **자동으로 다시 대기**(봇만 예외)
- 봇 설정(모드·scoreMode)은 메모리에 둔다 → 서버를 다시 켜면 기본값(성별에 맞는 모드 전부, AGREE)
- 에러: `400 INVALID_REQUEST`(count), `400 EMPTY_MODES`, `400 INVALID_MODE_FOR_GENDER`, `404 GYM_NOT_FOUND`

### `DELETE /dev/gyms/{gymId}/bots` 봇 내보내기 ✅ 구현됨
그 체육관의 봇을 모두 체크아웃한다. 게임 중인 봇은 건너뛴다.
```json
{ "checkedOut": 2, "skipped": 4 }
```

---

## 10. 아직 정하지 않은 것

- (현재 없음)
