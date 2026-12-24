import 'package:material_ui/material_ui.dart';

import 'gym_api.dart';

/// 체육관 현황: 인원 요약 + 코트별 사용 상태
class GymStatusView extends StatelessWidget {
  const GymStatusView({super.key, required this.status, this.now});

  final GymStatus status;

  /// 테스트용 현재 시각
  final DateTime? now;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final current = now ?? DateTime.now();
    return Column(
      crossAxisAlignment: .stretch,
      spacing: 12,
      children: [
        Row(
          spacing: 8,
          children: [
            _Stat(label: '체크인', value: '${status.checkedInCount}명'),
            _Stat(label: '매칭 대기', value: '${status.waitingCount}명'),
            _Stat(label: '코트 대기 게임', value: '${status.waitingGames}개'),
          ],
        ),
        Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final c in status.courts)
              Container(
                width: 96,
                padding: const EdgeInsets.symmetric(vertical: 12),
                decoration: BoxDecoration(
                  color: c.inUse ? theme.colorScheme.primaryContainer : theme.colorScheme.surfaceContainerHighest,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Column(
                  children: [
                    Text('${c.number}번 코트', style: theme.textTheme.labelLarge),
                    Text(c.inUse ? _elapsed(c.startedAt, current) : '비어 있음', style: theme.textTheme.bodySmall),
                  ],
                ),
              ),
          ],
        ),
      ],
    );
  }

  static String _elapsed(DateTime? startedAt, DateTime now) {
    if (startedAt == null) return '게임 중';
    final minutes = now.difference(startedAt).inMinutes;
    return minutes < 1 ? '방금 시작' : '$minutes분째 게임 중';
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(vertical: 12),
        decoration: BoxDecoration(
          border: Border.all(color: theme.colorScheme.outlineVariant),
          borderRadius: BorderRadius.circular(12),
        ),
        child: Column(
          children: [
            Text(value, style: theme.textTheme.titleMedium),
            Text(label, style: theme.textTheme.bodySmall),
          ],
        ),
      ),
    );
  }
}
