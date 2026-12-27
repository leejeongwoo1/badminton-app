# 번개민턴 앱 (Flutter)

Android 전용 (iOS는 보류). 패키지 이름은 임시로 `com.badmintonmatch.app` — Play 스토어 출시 전에 확정한다.

## 처음 받았을 때

Firebase 설정 파일은 저장소에 없다 (`android/app/google-services.json`, `lib/firebase_options.dart`, `.gitignore`).
Firebase 프로젝트에 접근 권한이 있는 계정으로 다시 만든다.
(CI는 진짜 파일 대신 `.github/ci/firebase_options.dart`의 가짜 값으로 analyze·test만 돌린다. `DefaultFirebaseOptions` 모양이 바뀌면 그 파일도 맞춰야 한다.)

```bash
npm i -g firebase-tools && firebase login
dart pub global activate flutterfire_cli   # ~/.pub-cache/bin 을 PATH에 추가
cd app
flutterfire configure --project=badminton-app-16c86 --platforms=android --android-package-name=com.badmintonmatch.app --yes
```

## 명령어 (`app/`에서)

```bash
flutter emulators --launch Pixel_9   # 에뮬레이터 (Google Play 이미지여야 푸시 수신)
flutter run                          # 실행 (서버: http://10.0.2.2:8080 = 내 컴퓨터의 localhost:8080)
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:18080/api/v1   # 서버 주소 바꾸기
flutter run --dart-define=API_BASE_URL=https://badminton-match-api.fly.dev/api/v1   # 운영 서버 (docs/배포.md)
flutter run --dart-define=NAVER_MAP_CLIENT_ID=발급받은ID           # 지도 켜기 (없으면 목록만 보임)
flutter test                         # 테스트
flutter analyze                      # 정적 분석
```

## 구조 (`lib/`)

| 위치 | 하는 일 |
|---|---|
| `api/api_client.dart` | 서버 호출. 에러를 `ApiException(code, message)`로 바꾸고, 401이면 refresh를 한 번 시도(동시 요청도 refresh는 1번), 실패하면 로그인 화면으로 |
| `auth/` | 토큰 저장(`flutter_secure_storage`), 로그인 상태(`AuthController`: 회원가입 → 자동 로그인, 로그아웃) |
| `push/` | FCM 연결(`PushService`), 로그인 상태 + FID가 있으면 서버에 등록(`PushTokenSync`) |
| `location/` | 현재 위치(`geolocator`). 권한 거부·위치 꺼짐·대략적 위치를 구분해 돌려준다 |
| `gym/` | 체육관 API(주변·검색·현황·등록·체크인·체크아웃), 현황 위젯, 네이버 지도(`flutter_naver_map`) |
| `app_services.dart` | 화면들이 함께 쓰는 객체 묶음 (테스트에서 가짜로 바꿔 끼움) |
| `screens/` | 로그인·회원가입, 홈(`GET /me/current`로 체크인 전/후 화면 선택), 체육관 찾기·상세·등록, 체크인 후 화면 |

debug 빌드만 암호화 없는 HTTP를 허용한다(`android/app/src/debug/AndroidManifest.xml`). 출시 빌드는 HTTPS 서버가 필요하다.

## 푸시(FCM)

- 기기 식별은 등록 토큰(`getToken`, deprecated)이 아니라 **설치 ID(FID)**: `register()` → `onRegistered`.
  `AndroidManifest.xml`의 `firebase_messaging_installation_id_enabled`로 켜져 있다 (켜면 `getToken()`은 실패).
- 서버(`FcmPushSender`)는 `setFid`로 보낸다. 앱은 로그인할 때·앱을 켤 때·FID가 바뀔 때 `PUT /users/me/push-token`의 `fcmToken`으로 올린다.
- 앱이 떠 있을 때(포그라운드)는 안드로이드가 알림을 띄우지 않으므로 앱이 SnackBar로 보여 준다.

## 위치

- 체크인·체육관 등록은 **정확한 위치**가 필요하다(대략적 위치만 허용하면 안내 후 막음). 목록은 위치 없이도 이름 검색으로 볼 수 있다.
- 먼저 Google 위치 서비스로 찾고, 사용자가 Google '위치 정확도' 안내를 거절하면 안드로이드 기본 위치(GPS)로 찾는다.
- 에뮬레이터 위치 바꾸기: `adb emu geo fix <경도> <위도>` (기본 위치 방식은 값을 계속 보내야 잡히는 경우가 있다).

## 네이버 지도

1. [네이버 클라우드 플랫폼](https://console.ncloud.com) → Services → Application Services → **Maps** → Application 등록
2. API는 **Dynamic Map**, Android 패키지 이름은 `com.badmintonmatch.app`
3. 발급된 **Client ID**를 `--dart-define=NAVER_MAP_CLIENT_ID=...`로 넘긴다 (커밋하지 않음). 없으면 지도 없이 목록만 보인다.

## 앱 아이콘·브랜드

- 원본: `assets/icon/app_icon.png`(1024x1024, 노란 배경 #FFD400 + 검은 번개 #14161B), 적응형 아이콘 전경: `assets/icon/app_icon_foreground.png`(배경만 지운 투명 PNG)
- 원본을 바꾸면 `dart run flutter_launcher_icons`로 안드로이드 아이콘을 다시 만든다 (설정: `pubspec.yaml`의 `flutter_launcher_icons`)
- iOS 아이콘은 iOS 프로젝트(`ios/`)를 만든 뒤 설정에서 `ios: true`로 켜고 다시 생성
- 브랜드 색 상수: `lib/theme/brand_colors.dart`
- 워드마크 로고(D안): `assets/logo/wordmark_light.png`(밝은 배경용, 검은 글자) / `wordmark_dark.png`(어두운 배경용, 흰 글자) → `Wordmark` 위젯(`lib/theme/wordmark.dart`). 로그인 화면 위쪽(밝은)과 스플래시(어두운)에 사용
- 시작 화면: 안드로이드 기본 시작 화면 배경도 브랜드 dark(`res/values/colors.xml`의 `launch_background`, Android 12+는 `values-v31`)
