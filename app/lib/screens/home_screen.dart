import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import 'checked_in_screen.dart';
import 'gym_list_screen.dart';

/// 로그인 후 첫 화면. GET /me/current로 지금 상황을 보고 화면을 고른다.
/// - 체크인 안 함 → 체육관 찾기
/// - 체크인 중 → 체육관 현황 (매칭은 다음 단계에서 이 화면에 붙인다)
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  late Future<Map<String, dynamic>?> _current = _load();

  Future<Map<String, dynamic>?> _load() => widget.services.api.get('/me/current');

  void _reload() => setState(() {
    _current = _load();
  });

  @override
  void initState() {
    super.initState();
    widget.services.lastMessage.addListener(_reload);
  }

  @override
  void dispose() {
    widget.services.lastMessage.removeListener(_reload);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return FutureBuilder(
      future: _current,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) {
          return const Scaffold(body: Center(child: CircularProgressIndicator()));
        }
        if (snapshot.error case final ApiException e) {
          return Scaffold(
            appBar: AppBar(title: const Text('배드민턴 매칭')),
            body: Center(
              child: Column(
                mainAxisSize: .min,
                spacing: 12,
                children: [
                  Text(e.message),
                  FilledButton(onPressed: _reload, child: const Text('다시 시도')),
                ],
              ),
            ),
          );
        }
        final checkIn = snapshot.data?['checkIn'] as Map<String, dynamic>?;
        if (checkIn == null) {
          return GymListScreen(services: widget.services, onCheckedIn: _reload);
        }
        return CheckedInScreen(
          services: widget.services,
          gymId: checkIn['gymId'] as int,
          gymName: checkIn['gymName'] as String,
          myStatus: checkIn['status'] as String,
          onChanged: _reload,
        );
      },
    );
  }
}

/// 앱바 오른쪽 메뉴 (로그아웃)
class AccountMenu extends StatelessWidget {
  const AccountMenu({super.key, required this.services});

  final AppServices services;

  @override
  Widget build(BuildContext context) {
    return PopupMenuButton<String>(
      tooltip: '메뉴',
      onSelected: (value) {
        if (value == 'logout') services.auth.logout();
      },
      itemBuilder: (context) => const [PopupMenuItem(value: 'logout', child: Text('로그아웃'))],
    );
  }
}
