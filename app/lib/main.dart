import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import 'firebase_options.dart';
import 'push/push_service.dart';

final _messengerKey = GlobalKey<ScaffoldMessengerState>();

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await Firebase.initializeApp(options: DefaultFirebaseOptions.currentPlatform);
  FirebaseMessaging.onBackgroundMessage(firebaseBackgroundMessageHandler);

  final push = PushService(FirebaseMessaging.instance);
  final lastMessage = ValueNotifier<String?>(null);
  push.foregroundMessages.listen((message) {
    final text = [message.notification?.title, message.notification?.body]
        .whereType<String>()
        .join(' · ');
    lastMessage.value = text.isEmpty ? message.data.toString() : text;
    _messengerKey.currentState?.showSnackBar(SnackBar(content: Text(lastMessage.value!)));
  });

  runApp(BadmintonApp(fid: push.fid, lastMessage: lastMessage));
  // 권한 대화상자는 화면이 뜬 뒤에 물어야 하므로 runApp 다음에 시작한다.
  await push.start();
}

class BadmintonApp extends StatelessWidget {
  const BadmintonApp({super.key, required this.fid, required this.lastMessage});

  final ValueListenable<String?> fid;
  final ValueListenable<String?> lastMessage;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: '배드민턴 매칭',
      scaffoldMessengerKey: _messengerKey,
      theme: ThemeData(colorScheme: .fromSeed(seedColor: Colors.green)),
      home: PushStatusScreen(fid: fid, lastMessage: lastMessage),
    );
  }
}

/// 임시 화면: FCM 연결 상태 확인용. 로그인·체크인 화면이 생기면 대체한다.
class PushStatusScreen extends StatelessWidget {
  const PushStatusScreen({super.key, required this.fid, required this.lastMessage});

  final ValueListenable<String?> fid;
  final ValueListenable<String?> lastMessage;

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('배드민턴 매칭')),
      body: Padding(
        padding: const EdgeInsets.all(24),
        child: Column(
          crossAxisAlignment: .start,
          spacing: 16,
          children: [
            Text('푸시 연결 상태', style: Theme.of(context).textTheme.titleLarge),
            ValueListenableBuilder(
              valueListenable: fid,
              builder: (context, value, _) => value == null
                  ? const Text('FCM 등록 중…')
                  : Row(
                      children: [
                        Expanded(child: SelectableText('FID: $value')),
                        IconButton(
                          tooltip: 'FID 복사',
                          icon: const Icon(Icons.copy),
                          onPressed: () => Clipboard.setData(ClipboardData(text: value)),
                        ),
                      ],
                    ),
            ),
            ValueListenableBuilder(
              valueListenable: lastMessage,
              builder: (context, value, _) => Text('마지막 수신: ${value ?? '없음'}'),
            ),
          ],
        ),
      ),
    );
  }
}
