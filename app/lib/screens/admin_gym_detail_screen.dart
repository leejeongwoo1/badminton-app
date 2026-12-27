import 'package:material_ui/material_ui.dart';

import '../admin/admin_api.dart';
import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_map.dart';
import 'admin_gym_list_screen.dart';

/// 체육관 신청 상세: 지도, 정보, 대표번호(누르면 전화), 승인/반려. 처리하면 true를 돌려주며 닫힌다
class AdminGymDetailScreen extends StatefulWidget {
  const AdminGymDetailScreen({super.key, required this.services, required this.application});

  final AppServices services;
  final GymApplication application;

  @override
  State<AdminGymDetailScreen> createState() => _AdminGymDetailScreenState();
}

class _AdminGymDetailScreenState extends State<AdminGymDetailScreen> {
  bool _busy = false;
  String? _error;

  GymApplication get app => widget.application;

  Future<void> _approve() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('승인할까요?'),
        content: Text('\'${app.name}\'이(가) 목록에 나오고 체크인할 수 있게 돼요. 신청자는 이 체육관의 관리자가 돼요.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('취소')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('승인')),
        ],
      ),
    );
    if (ok == true) await _run(() => widget.services.admin.approve(app.id), '승인했어요. 신청자에게 알렸어요.');
  }

  Future<void> _reject() async {
    final reason = await showDialog<String>(context: context, builder: (_) => const _RejectDialog());
    if (reason != null) {
      await _run(() => widget.services.admin.reject(app.id, reason), '반려했어요. 신청자에게 사유를 알렸어요.');
    }
  }

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
      Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final phone = app.phone;
    return Scaffold(
      appBar: AppBar(title: Text(app.name)),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          GymLocationMap(name: app.name, position: app.position),
          const SizedBox(height: 16),
          _Row('주소', app.address),
          ListTile(
            contentPadding: EdgeInsets.zero,
            title: const Text('대표번호'),
            subtitle: Text(phone ?? '없음', style: theme.textTheme.titleMedium),
            trailing: phone == null
                ? null
                : IconButton.filledTonal(
                    tooltip: '전화 걸기',
                    icon: const Icon(Icons.call),
                    onPressed: () => widget.services.dial(phone),
                  ),
            onTap: phone == null ? null : () => widget.services.dial(phone),
          ),
          _Row('운영 시간', app.hoursLabel),
          _Row('코트', '${app.courtCount}면'),
          _Row('체크인 인정 반경', '${app.authRadiusM}m'),
          _Row('신청자', app.applicantNickname ?? '알 수 없음'),
          _Row('신청 시각', formatDateTime(app.createdAt)),
        ],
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
              Row(
                spacing: 12,
                children: [
                  Expanded(
                    child: OutlinedButton(onPressed: _busy ? null : _reject, child: const Text('반려')),
                  ),
                  Expanded(
                    child: FilledButton(onPressed: _busy ? null : _approve, child: const Text('승인')),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.label, this.value);

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      contentPadding: EdgeInsets.zero,
      title: Text(label),
      subtitle: Text(value, style: Theme.of(context).textTheme.titleMedium),
    );
  }
}

/// 반려 사유 입력 (필수, 500자까지). 신청자에게 그대로 보인다
class _RejectDialog extends StatefulWidget {
  const _RejectDialog();

  @override
  State<_RejectDialog> createState() => _RejectDialogState();
}

class _RejectDialogState extends State<_RejectDialog> {
  final _reason = TextEditingController();
  bool _empty = false;

  @override
  void dispose() {
    _reason.dispose();
    super.dispose();
  }

  void _submit() {
    final text = _reason.text.trim();
    if (text.isEmpty) {
      setState(() => _empty = true);
      return;
    }
    Navigator.pop(context, text);
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('반려 사유'),
      content: TextField(
        controller: _reason,
        autofocus: true,
        maxLength: 500,
        minLines: 2,
        maxLines: 5,
        decoration: InputDecoration(
          hintText: '신청자에게 그대로 보여요',
          errorText: _empty ? '사유를 입력해 주세요.' : null,
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('취소')),
        FilledButton(onPressed: _submit, child: const Text('반려')),
      ],
    );
  }
}
