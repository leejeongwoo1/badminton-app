import 'dart:async';

import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';

import '../firebase_options.dart';

/// 앱이 꺼져 있거나 백그라운드일 때 온 메시지.
/// 알림(notification)이 담긴 메시지는 안드로이드가 알아서 알림창에 띄우므로 여기서는 기록만 한다.
/// 별도 isolate에서 실행되므로 최상위 함수 + entry-point 표시가 필요하다.
@pragma('vm:entry-point')
Future<void> firebaseBackgroundMessageHandler(RemoteMessage message) async {
  await Firebase.initializeApp(options: DefaultFirebaseOptions.currentPlatform);
  debugPrint('[push] 백그라운드 수신: ${message.data}');
}

/// FCM 연결 담당.
/// 기기 식별은 등록 토큰(getToken, deprecated) 대신 설치 ID(FID)를 쓴다.
/// 서버(PUT /users/me/push-token)에는 이 FID를 올린다 — 로그인 화면을 만들 때 연결 예정.
class PushService {
  PushService(this._messaging);

  final FirebaseMessaging _messaging;

  /// 현재 기기의 FID. 등록이 끝나기 전에는 null.
  final ValueNotifier<String?> fid = ValueNotifier(null);

  /// 앱이 화면에 떠 있을 때 온 메시지 (이때는 안드로이드가 알림을 띄우지 않으므로 앱이 직접 보여 준다).
  Stream<RemoteMessage> get foregroundMessages => FirebaseMessaging.onMessage;

  StreamSubscription<String>? _registeredSub;

  Future<void> start() async {
    // FID는 바뀔 수 있으므로(앱 데이터 삭제 등) 계속 구독한다. register() 전에 구독해야 첫 값을 놓치지 않는다.
    _registeredSub = _messaging.onRegistered.listen((value) {
      debugPrint('[push] FID 등록: $value');
      fid.value = value;
    });
    // 등록은 알림 권한과 무관하므로 먼저 한다 (권한 대화상자에 답할 때까지 기다리지 않도록).
    await _messaging.register();

    // 안드로이드 13+에서는 알림 권한이 있어야 알림이 뜬다. 거부해도 등록은 유지된다.
    final settings = await _messaging.requestPermission();
    debugPrint('[push] 알림 권한: ${settings.authorizationStatus}');
  }

  Future<void> dispose() async {
    await _registeredSub?.cancel();
    fid.dispose();
  }
}
