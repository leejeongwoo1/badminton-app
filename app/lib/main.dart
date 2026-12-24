import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import 'api/api_client.dart';
import 'auth/auth_controller.dart';
import 'auth/token_store.dart';
import 'config.dart';
import 'firebase_options.dart';
import 'push/push_service.dart';
import 'push/push_token_sync.dart';
import 'screens/home_screen.dart';
import 'screens/login_screen.dart';

final _messengerKey = GlobalKey<ScaffoldMessengerState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp(options: DefaultFirebaseOptions.currentPlatform);
  FirebaseMessaging.onBackgroundMessage(firebaseBackgroundMessageHandler);

  final tokenStore = SecureTokenStore();
  final api = ApiClient(httpClient: http.Client(), baseUrl: apiBaseUrl, tokenStore: tokenStore);
  final auth = AuthController(api: api, tokenStore: tokenStore);
  await auth.init();

  final push = PushService(FirebaseMessaging.instance);
  final lastMessage = ValueNotifier<String?>(null);
  push.foregroundMessages.listen((message) {
    final text = [message.notification?.title, message.notification?.body]
        .whereType<String>()
        .join(' · ');
    lastMessage.value = text.isEmpty ? message.data.toString() : text;
    _messengerKey.currentState?.showSnackBar(SnackBar(content: Text(lastMessage.value!)));
  });
  PushTokenSync(auth: auth, fid: push.fid, api: api);

  runApp(BadmintonApp(auth: auth, api: api, fid: push.fid, lastMessage: lastMessage));
  // 권한 대화상자는 화면이 뜬 뒤에 물어야 하므로 runApp 다음에 시작한다.
  await push.start();
}

class BadmintonApp extends StatelessWidget {
  const BadmintonApp({
    super.key,
    required this.auth,
    required this.api,
    required this.fid,
    required this.lastMessage,
  });

  final AuthController auth;
  final ApiClient api;
  final ValueListenable<String?> fid;
  final ValueListenable<String?> lastMessage;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: '배드민턴 매칭',
      scaffoldMessengerKey: _messengerKey,
      theme: ThemeData(colorScheme: .fromSeed(seedColor: Colors.green)),
      // 로그인 상태가 바뀌면 첫 화면을 바꾼다 (로그인 ↔ 홈)
      home: ListenableBuilder(
        listenable: auth,
        builder: (context, _) => switch (auth.status) {
          AuthStatus.loading => const Scaffold(body: Center(child: CircularProgressIndicator())),
          AuthStatus.loggedOut => LoginScreen(key: const ValueKey('login'), auth: auth),
          AuthStatus.loggedIn => HomeScreen(auth: auth, api: api, fid: fid, lastMessage: lastMessage),
        },
      ),
    );
  }
}
