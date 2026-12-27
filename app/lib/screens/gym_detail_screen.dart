import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../auth/login_gate.dart';
import '../gym/gym_api.dart';
import '../gym/gym_status_view.dart';
import '../location/location_service.dart';

/// 체육관 정보 + 현황 + 체크인. 체크인에 성공하면 true를 돌려주며 닫힌다.
/// 로그인 없이도 볼 수 있고, 체크인을 누르면 로그인(→ 회원가입)부터 한 뒤 이어서 체크인한다.
class GymDetailScreen extends StatefulWidget {
  const GymDetailScreen({super.key, required this.services, required this.gym});

  final AppServices services;
  final GymSummary gym;

  @override
  State<GymDetailScreen> createState() => _GymDetailScreenState();
}

class _GymDetailScreenState extends State<GymDetailScreen> {
  late Future<GymStatus> _status = widget.services.gyms.status(widget.gym.id);
  bool _checkingIn = false;
  String? _error;
  bool _showSettings = false;

  Future<void> _onCheckInPressed() async {
    if (!await ensureLoggedIn(Navigator.of(context), widget.services.auth)) return;
    if (mounted) await _checkIn();
  }

  Future<void> _checkIn() async {
    setState(() {
      _checkingIn = true;
      _error = null;
      _showSettings = false;
    });
    try {
      // 위치는 체크인하는 이 순간에 한 번만 확인한다
      final location = await widget.services.location.current();
      switch (location) {
        case LocationFailed():
          setState(() {
            _error = location.message;
            _showSettings = location.problem == LocationProblem.deniedForever;
          });
          return;
        case LocationOk(precise: false):
          setState(() {
            _error = '대략적인 위치만 허용돼 있어요. 체크인하려면 설정에서 \'정확한 위치\'를 켜 주세요.';
            _showSettings = true;
          });
          return;
        case LocationOk(:final position):
          await widget.services.gyms.checkIn(widget.gym.id, position);
          widget.services.refresh.fire();
          if (mounted) Navigator.of(context).pop(true);
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _checkingIn = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final gym = widget.gym;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: Text(gym.name)),
      body: RefreshIndicator(
        onRefresh: () async {
          setState(() {
            _status = widget.services.gyms.status(gym.id);
          });
          await _status.then((_) {}, onError: (_) {}); // 에러는 FutureBuilder가 보여 준다
        },
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            Text(gym.address, style: theme.textTheme.bodyLarge),
            const SizedBox(height: 4),
            Text(
              [
                '운영 ${gym.hoursLabel}',
                if (!gym.isOpenNow) '지금은 운영 시간이 아니에요',
                if (gym.distanceLabel != null) '여기서 ${gym.distanceLabel}',
              ].join(' · '),
              style: theme.textTheme.bodyMedium,
            ),
            const SizedBox(height: 24),
            Text('지금 현황', style: theme.textTheme.titleMedium),
            const SizedBox(height: 12),
            FutureBuilder(
              future: _status,
              builder: (context, snapshot) {
                if (snapshot.connectionState != ConnectionState.done) return const LinearProgressIndicator();
                if (snapshot.error case final ApiException e) return Text(e.message);
                return GymStatusView(status: snapshot.data!);
              },
            ),
          ],
        ),
      ),
      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: Column(
            mainAxisSize: .min,
            crossAxisAlignment: .stretch,
            spacing: 8,
            children: [
              if (_error != null) Text(_error!, style: TextStyle(color: theme.colorScheme.error)),
              if (_showSettings)
                OutlinedButton(onPressed: widget.services.location.openSettings, child: const Text('설정 열기')),
              FilledButton(
                onPressed: _checkingIn ? null : _onCheckInPressed,
                child: _checkingIn
                    ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                    : const Text('체크인'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
