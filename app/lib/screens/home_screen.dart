import 'package:flutter/foundation.dart';
import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../auth/auth_controller.dart';

/// 임시 홈 화면: 로그인 확인용. 체육관·체크인 화면이 생기면 대체한다.
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.auth, required this.api, required this.fid, required this.lastMessage});

  final AuthController auth;
  final ApiClient api;
  final ValueListenable<String?> fid;
  final ValueListenable<String?> lastMessage;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  late Future<Map<String, dynamic>?> _current = _load();

  Future<Map<String, dynamic>?> _load() => widget.api.get('/me/current');

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('배드민턴 매칭'),
        actions: [
          TextButton(onPressed: widget.auth.logout, child: const Text('로그아웃')),
        ],
      ),
      body: RefreshIndicator(
        onRefresh: () async {
          setState(() => _current = _load());
          await _current.catchError((_) => null);
        },
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            Text('내 상황', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 8),
            FutureBuilder(
              future: _current,
              builder: (context, snapshot) {
                if (snapshot.connectionState != ConnectionState.done) return const LinearProgressIndicator();
                if (snapshot.error case final ApiException e) return Text(e.message);
                final checkIn = snapshot.data?['checkIn'] as Map<String, dynamic>?;
                return Text(checkIn == null ? '체크인하지 않았어요.' : '${checkIn['gymName']} · ${checkIn['status']}');
              },
            ),
            const SizedBox(height: 24),
            Text('푸시', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: 8),
            ValueListenableBuilder(
              valueListenable: widget.fid,
              builder: (context, value, _) => Text(value == null ? 'FCM 등록 중…' : 'FID: $value'),
            ),
            ValueListenableBuilder(
              valueListenable: widget.lastMessage,
              builder: (context, value, _) => Text('마지막 수신: ${value ?? '없음'}'),
            ),
          ],
        ),
      ),
    );
  }
}
