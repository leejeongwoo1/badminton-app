import 'package:material_ui/material_ui.dart';

import '../admin/admin_api.dart';
import '../api/api_client.dart';
import '../app_services.dart';
import 'admin_gym_detail_screen.dart';

/// 체육관 승인 대기 목록 (운영자만, 오래된 신청부터)
class AdminGymListScreen extends StatefulWidget {
  const AdminGymListScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<AdminGymListScreen> createState() => _AdminGymListScreenState();
}

class _AdminGymListScreenState extends State<AdminGymListScreen> {
  late Future<List<GymApplication>> _load = widget.services.admin.gyms();

  Future<void> _reload() async {
    setState(() {
      _load = widget.services.admin.gyms();
    });
    await _load.then((_) {}, onError: (_) {});
  }

  Future<void> _open(GymApplication app) async {
    final processed = await Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => AdminGymDetailScreen(services: widget.services, application: app),
      ),
    );
    if (processed == true && mounted) await _reload();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('체육관 승인')),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: FutureBuilder(
          future: _load,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) return const LinearProgressIndicator();
            if (snapshot.error case final ApiException e) {
              return ListView(padding: const EdgeInsets.all(24), children: [Text(e.message)]);
            }
            final apps = snapshot.data!;
            if (apps.isEmpty) {
              return ListView(padding: const EdgeInsets.all(24), children: const [Text('승인 대기 중인 신청이 없어요.')]);
            }
            return ListView(
              children: [
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 4),
                  child: Text('승인 대기 ${apps.length}건', style: Theme.of(context).textTheme.titleSmall),
                ),
                for (final app in apps)
                  ListTile(
                    title: Text(app.name),
                    subtitle: Text(
                      '${app.address}\n신청 ${formatDateTime(app.createdAt)} · ${app.applicantNickname ?? '알 수 없음'}',
                    ),
                    isThreeLine: true,
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () => _open(app),
                  ),
              ],
            );
          },
        ),
      ),
    );
  }
}

/// 2026.12.27 21:05 (기기 시간대)
String formatDateTime(DateTime t) {
  final l = t.toLocal();
  String two(int n) => n.toString().padLeft(2, '0');
  return '${l.year}.${two(l.month)}.${two(l.day)} ${two(l.hour)}:${two(l.minute)}';
}
