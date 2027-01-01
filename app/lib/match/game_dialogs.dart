import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../theme/brand_colors.dart';
import '../theme/tokens.dart';
import 'match_api.dart';

String names(List<Player> team) => team.map((p) => p.nickname ?? '?').join('·');

/// "우리 팀 결과는?" 바텀시트 (시안 09b). 이겼어요/졌어요 중 하나를 고르면 [report]로 보내고 닫는다.
/// "아직 안 끝났어요"를 누르거나 바깥을 누르면 아무것도 보내지 않고 닫는다.
/// 보냈으면 true. 서버가 거절하면(이미 골랐음 등) 시트 안에 메시지를 보여 준다.
Future<bool> showResultSheet(
  BuildContext context, {
  required String caption,
  required Future<void> Function(bool won) report,
}) async {
  final sent = await showModalBottomSheet<bool>(
    context: context,
    backgroundColor: AppColors.surface,
    showDragHandle: true,
    isScrollControlled: true,
    builder: (context) => _ResultSheet(caption: caption, report: report),
  );
  return sent == true;
}

/// 시트 위 작은 글자: "3번 코트 · 19분"
String resultCaption(GameSummary game, {DateTime? endedAt}) {
  final parts = <String>[
    if (game.courtNumber != null) '${game.courtNumber}번 코트',
    if (game.startedAt case final started?) '${(endedAt ?? DateTime.now()).difference(started).inMinutes}분',
  ];
  return parts.join(' · ');
}

class _ResultSheet extends StatefulWidget {
  const _ResultSheet({required this.caption, required this.report});

  final String caption;
  final Future<void> Function(bool won) report;

  @override
  State<_ResultSheet> createState() => _ResultSheetState();
}

class _ResultSheetState extends State<_ResultSheet> {
  bool _sending = false;
  String? _error;

  Future<void> _send(bool won) async {
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await widget.report(won);
      if (mounted) Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    const bigLabel = TextStyle(fontSize: 22, fontWeight: FontWeight.w800, color: AppColors.text);
    final shape = RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppRadius.card));
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(AppSpacing.xl, 0, AppSpacing.xl, AppSpacing.lg),
        child: Column(
          mainAxisSize: .min,
          crossAxisAlignment: .stretch,
          children: [
            if (widget.caption.isNotEmpty) Text(widget.caption, style: AppTextStyles.cardMeta),
            const SizedBox(height: AppSpacing.xs),
            const Text('우리 팀 결과는?', style: AppTextStyles.screenTitle),
            const SizedBox(height: AppSpacing.xl),
            Row(
              spacing: AppSpacing.md,
              children: [
                Expanded(
                  child: SizedBox(
                    height: 96,
                    child: FilledButton(
                      style: FilledButton.styleFrom(
                        backgroundColor: BrandColors.primary,
                        foregroundColor: AppColors.text,
                        shape: shape,
                      ),
                      onPressed: _sending ? null : () => _send(true),
                      child: const Text('이겼어요', style: bigLabel),
                    ),
                  ),
                ),
                Expanded(
                  child: SizedBox(
                    height: 96,
                    child: OutlinedButton(
                      style: OutlinedButton.styleFrom(
                        backgroundColor: AppColors.surface,
                        side: const BorderSide(color: AppColors.text, width: 2),
                        shape: shape,
                      ),
                      onPressed: _sending ? null : () => _send(false),
                      child: const Text('졌어요', style: bigLabel),
                    ),
                  ),
                ),
              ],
            ),
            if (_error != null) ...[
              const SizedBox(height: AppSpacing.md),
              Text(
                _error!,
                style: TextStyle(color: Theme.of(context).colorScheme.error),
                textAlign: .center,
              ),
            ],
            const SizedBox(height: AppSpacing.md),
            TextButton(
              onPressed: _sending ? null : () => Navigator.pop(context, false),
              child: const Text('아직 안 끝났어요', style: TextStyle(color: AppColors.textSecondary)),
            ),
          ],
        ),
      ),
    );
  }
}

/// 불참 신고: 오지 않은 사람을 고른다 (본인 제외). 신고되면 true.
Future<bool> showNoShowDialog(
  BuildContext context, {
  required GameSummary game,
  required int myUserId,
  required Future<void> Function(List<int> userIds) report,
}) async {
  final result = await showDialog<bool>(
    context: context,
    builder: (context) => _NoShowDialog(game: game, myUserId: myUserId, report: report),
  );
  return result == true;
}

class _NoShowDialog extends StatefulWidget {
  const _NoShowDialog({required this.game, required this.myUserId, required this.report});

  final GameSummary game;
  final int myUserId;
  final Future<void> Function(List<int> userIds) report;

  @override
  State<_NoShowDialog> createState() => _NoShowDialogState();
}

class _NoShowDialogState extends State<_NoShowDialog> {
  final _selected = <int>{};
  bool _sending = false;
  String? _error;

  Future<void> _send() async {
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await widget.report(_selected.toList());
      if (mounted) Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final others = widget.game.players.where((p) => p.userId != null && p.userId != widget.myUserId);
    return AlertDialog(
      title: const Text('불참 신고'),
      content: Column(
        mainAxisSize: .min,
        crossAxisAlignment: .stretch,
        children: [
          const Text('오지 않은 사람을 골라 주세요. 이 게임은 취소되고, 나머지는 원래 순번으로 다시 매칭돼요.'),
          const SizedBox(height: 8),
          for (final p in others)
            CheckboxListTile(
              value: _selected.contains(p.userId),
              title: Text(p.nickname ?? ''),
              contentPadding: EdgeInsets.zero,
              onChanged: (on) => setState(() => on == true ? _selected.add(p.userId!) : _selected.remove(p.userId)),
            ),
          if (_error != null) Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
        ],
      ),
      actions: [
        TextButton(onPressed: _sending ? null : () => Navigator.pop(context, false), child: const Text('취소')),
        FilledButton(onPressed: _sending || _selected.isEmpty ? null : _send, child: const Text('신고')),
      ],
    );
  }
}
