# 배드민턴 매칭 앱 (Flutter)

Android 전용 (iOS는 보류). 패키지 이름은 임시로 `com.badmintonmatch.app` — Play 스토어 출시 전에 확정한다.

## 처음 받았을 때

Firebase 설정 파일은 저장소에 없다 (`android/app/google-services.json`, `lib/firebase_options.dart`, `.gitignore`).
Firebase 프로젝트에 접근 권한이 있는 계정으로 다시 만든다.

```bash
npm i -g firebase-tools && firebase login
dart pub global activate flutterfire_cli   # ~/.pub-cache/bin 을 PATH에 추가
cd app
flutterfire configure --project=badminton-app-16c86 --platforms=android --android-package-name=com.badmintonmatch.app --yes
```

## 명령어 (`app/`에서)

```bash
flutter emulators --launch Pixel_9   # 에뮬레이터 (Google Play 이미지여야 푸시 수신)
flutter run                          # 실행
flutter test                         # 테스트
flutter analyze                      # 정적 분석
```

## 푸시(FCM)

- 기기 식별은 등록 토큰(`getToken`, deprecated)이 아니라 **설치 ID(FID)**: `register()` → `onRegistered`.
  `AndroidManifest.xml`의 `firebase_messaging_installation_id_enabled`로 켜져 있다 (켜면 `getToken()`은 실패).
- 서버(`FcmPushSender`)는 `setFid`로 보낸다. 앱은 받은 FID를 `PUT /users/me/push-token`의 `fcmToken`으로 올린다 (로그인 화면과 함께 연결 예정).
- 앱이 떠 있을 때(포그라운드)는 안드로이드가 알림을 띄우지 않으므로 앱이 SnackBar로 보여 준다.
