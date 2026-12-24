// CI 전용 가짜 Firebase 설정. 진짜 파일(app/lib/firebase_options.dart)은 저장소에 없어서
// CI가 이 파일을 그 자리에 복사해 analyze·test만 돌린다 (테스트는 Firebase에 연결하지 않음).
// 실제 앱을 만들 때는 app/README.md대로 flutterfire configure로 진짜 파일을 만든다.
// ignore_for_file: type=lint
import 'package:firebase_core/firebase_core.dart' show FirebaseOptions;
import 'package:flutter/foundation.dart' show defaultTargetPlatform, kIsWeb, TargetPlatform;

class DefaultFirebaseOptions {
  static FirebaseOptions get currentPlatform {
    if (!kIsWeb && defaultTargetPlatform == TargetPlatform.android) return android;
    throw UnsupportedError('CI용 가짜 설정은 Android만 지원해요.');
  }

  static const FirebaseOptions android = FirebaseOptions(
    apiKey: 'ci-fake-api-key',
    appId: '1:000000000000:android:0000000000000000',
    messagingSenderId: '000000000000',
    projectId: 'ci-fake-project',
  );
}
