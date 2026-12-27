import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:http/http.dart' as http;
import 'package:material_ui/material_ui.dart';

import 'api/api_client.dart';
import 'app_services.dart';
import 'auth/auth_controller.dart';
import 'auth/token_store.dart';
import 'config.dart';
import 'firebase_options.dart';
import 'gym/gym_map.dart';
import 'location/location_service.dart';
import 'match/mode_preference.dart';
import 'push/push_service.dart';
import 'push/push_token_sync.dart';
import 'screens/home_screen.dart';
import 'screens/gym_list_screen.dart';
import 'theme/app_theme.dart';
import 'theme/wordmark.dart';

final _messengerKey = GlobalKey<ScaffoldMessengerState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp(options: DefaultFirebaseOptions.currentPlatform);
  FirebaseMessaging.onBackgroundMessage(firebaseBackgroundMessageHandler);
  await initNaverMap();

  final tokenStore = SecureTokenStore();
  final api = ApiClient(httpClient: http.Client(), baseUrl: apiBaseUrl, tokenStore: tokenStore);
  final auth = AuthController(api: api, tokenStore: tokenStore);
  await auth.init();

  final push = PushService(FirebaseMessaging.instance);
  final lastMessage = ValueNotifier<String?>(null);
  push.foregroundMessages.listen((message) {
    final text = [message.notification?.title, message.notification?.body].whereType<String>().join(' · ');
    lastMessage.value = text.isEmpty ? message.data.toString() : text;
    _messengerKey.currentState?.showSnackBar(SnackBar(content: Text(lastMessage.value!)));
  });
  PushTokenSync(auth: auth, fid: push.fid, api: api);

  runApp(
    BadmintonApp(
      services: AppServices(
        api: api,
        auth: auth,
        location: GeolocatorLocationService(),
        fid: push.fid,
        lastMessage: lastMessage,
        modePreference: StoredModePreference(),
      ),
    ),
  );
  // 권한 대화상자는 화면이 뜬 뒤에 물어야 하므로 runApp 다음에 시작한다.
  await push.start();
}

class BadmintonApp extends StatefulWidget {
  const BadmintonApp({super.key, required this.services});

  final AppServices services;

  @override
  State<BadmintonApp> createState() => _BadmintonAppState();
}

class _BadmintonAppState extends State<BadmintonApp> {
  final _navigatorKey = GlobalKey<NavigatorState>();

  AppServices get services => widget.services;

  @override
  void initState() {
    super.initState();
    services.auth.addListener(_onAuthChanged);
  }

  @override
  void dispose() {
    services.auth.removeListener(_onAuthChanged);
    super.dispose();
  }

  /// 로그아웃·로그인 만료·회원 탈퇴: 위에 쌓인 화면(체육관 상세 등)을 모두 닫고 둘러보기 화면만 남긴다.
  /// 만료·탈퇴 안내가 있으면 스낵바로 한 번 보여 준다.
  void _onAuthChanged() {
    final auth = services.auth;
    if (auth.status != AuthStatus.loggedOut) return;
    _navigatorKey.currentState?.popUntil((route) => route.isFirst);
    final message = auth.sessionMessage;
    if (message != null) {
      auth.sessionMessage = null;
      _messengerKey.currentState?.showSnackBar(SnackBar(content: Text(message)));
    }
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: '번개민턴',
      navigatorKey: _navigatorKey,
      scaffoldMessengerKey: _messengerKey,
      theme: AppTheme.light(),
      // 로그인 상태가 바뀌면 첫 화면을 바꾼다 (둘러보기 ↔ 홈). 로그인 화면은 체크인 등을 누를 때 위에 띄운다
      home: ListenableBuilder(
        listenable: services.auth,
        builder: (context, _) => switch (services.auth.status) {
          AuthStatus.loading => const SplashScreen(),
          AuthStatus.loggedOut => GymListScreen(key: const ValueKey('guest'), services: services),
          AuthStatus.loggedIn => HomeScreen(services: services),
        },
      ),
    );
  }
}
