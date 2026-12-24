import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../gym/gym_status_view.dart';
import 'home_screen.dart';

/// 체크인 중인 체육관 화면: 내 상태 + 체육관 현황 + 체크아웃.
/// 매칭 시작 버튼은 다음 단계에서 이 화면에 붙인다.
class CheckedInScreen extends StatefulWidget {
  const CheckedInScreen({
    super.key,
    required this.services,
    required this.gymId,
    required this.gymName,
    required this.myStatus,
    required this.onChanged,
  });

  final AppServices services;
  final int gymId;
  final String gymName;

  /// check_ins.status (RESTING / QUEUED / MATCHED / PLAYING / AWAITING_RESULT)
  final String myStatus;

  /// 체크아웃 등으로 내 상황이 바뀌면 부른다 (홈이 /me/current를 다시 읽음)
  final VoidCallback onChanged;

  @override
  State<CheckedInScreen> createState() => _CheckedInScreenState();
}

class _CheckedInScreenState extends State<CheckedInScreen> {
  late Future<GymStatus> _status = widget.services.gyms.status(widget.gymId);
  bool _checkingOut = false;

  static const _statusLabels = {
    'RESTING': '휴식 중',
    'QUEUED': '매칭 대기 중',
    'MATCHED': '매칭됨 · 코트 기다리는 중',
    'PLAYING': '게임 중',
    'AWAITING_RESULT': '점수 입력 기다리는 중',
  };

  @override
  void didUpdateWidget(CheckedInScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    // 홈이 /me/current를 다시 읽으면(푸시 수신 등) 현황도 새로 읽는다
    _status = widget.services.gyms.status(widget.gymId);
  }

  Future<void> _refresh() async {
    setState(() {
      _status = widget.services.gyms.status(widget.gymId);
    });
    await _status.then((_) {}, onError: (_) {}); // 에러는 FutureBuilder가 보여 준다
  }

  Future<void> _checkOut() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('체크아웃'),
        content: Text('${widget.gymName}에서 나갈까요?'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('취소')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('나가기')),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    setState(() => _checkingOut = true);
    try {
      await widget.services.gyms.checkOut();
      widget.onChanged();
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _checkingOut = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: Text(widget.gymName),
        actions: [AccountMenu(services: widget.services)],
      ),
      body: RefreshIndicator(
        onRefresh: _refresh,
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            Text('내 상태', style: theme.textTheme.titleMedium),
            const SizedBox(height: 4),
            Text(_statusLabels[widget.myStatus] ?? widget.myStatus, style: theme.textTheme.headlineSmall),
            const SizedBox(height: 24),
            Text('체육관 현황', style: theme.textTheme.titleMedium),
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
          child: OutlinedButton(onPressed: _checkingOut ? null : _checkOut, child: const Text('체크아웃')),
        ),
      ),
    );
  }
}
