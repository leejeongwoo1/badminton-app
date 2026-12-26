import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import 'match_api.dart';

String names(List<Player> team) => team.map((p) => p.nickname).join('·');

/// 점수 입력. 입력은 "우리 팀 / 상대 팀"으로 받고, 서버에는 A팀·B팀 점수로 보낸다.
/// 서버 검사(21점제)에 걸리면 창을 닫지 않고 메시지를 보여 준다. 제출되면 true를 돌려준다.
Future<bool> showScoreDialog(
  BuildContext context, {
  required GameSummary game,
  required int myUserId,
  required Future<void> Function(int teamAScore, int teamBScore) submit,
  String title = '점수 입력',
  ScoreSubmission? initial,
}) async {
  final result = await showDialog<bool>(
    context: context,
    builder: (context) =>
        _ScoreDialog(game: game, myUserId: myUserId, submit: submit, title: title, initial: initial),
  );
  return result == true;
}

class _ScoreDialog extends StatefulWidget {
  const _ScoreDialog({
    required this.game,
    required this.myUserId,
    required this.submit,
    required this.title,
    required this.initial,
  });

  final GameSummary game;
  final int myUserId;
  final Future<void> Function(int teamAScore, int teamBScore) submit;
  final String title;
  final ScoreSubmission? initial;

  @override
  State<_ScoreDialog> createState() => _ScoreDialogState();
}

class _ScoreDialogState extends State<_ScoreDialog> {
  late final bool _iAmTeamA = widget.game.isTeamA(widget.myUserId);
  late final _mine = TextEditingController(text: _initial(mine: true));
  late final _theirs = TextEditingController(text: _initial(mine: false));
  bool _sending = false;
  String? _error;

  String _initial({required bool mine}) {
    final s = widget.initial;
    if (s == null) return '';
    return '${mine == _iAmTeamA ? s.teamAScore : s.teamBScore}';
  }

  @override
  void dispose() {
    _mine.dispose();
    _theirs.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    final mine = int.tryParse(_mine.text);
    final theirs = int.tryParse(_theirs.text);
    if (mine == null || theirs == null) {
      setState(() => _error = '두 팀 점수를 모두 입력해 주세요.');
      return;
    }
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      await widget.submit(_iAmTeamA ? mine : theirs, _iAmTeamA ? theirs : mine);
      if (mounted) Navigator.pop(context, true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final myTeam = _iAmTeamA ? widget.game.teamA : widget.game.teamB;
    final otherTeam = _iAmTeamA ? widget.game.teamB : widget.game.teamA;
    return AlertDialog(
      title: Text(widget.title),
      content: Column(
        mainAxisSize: .min,
        crossAxisAlignment: .stretch,
        spacing: 12,
        children: [
          _field(_mine, '우리 팀 (${names(myTeam)})'),
          _field(_theirs, '상대 팀 (${names(otherTeam)})'),
          Text(
            '21점제: 21점을 먼저 내면 승리, 20:20부터는 2점 차 (30점까지)',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (_error != null) Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
        ],
      ),
      actions: [
        TextButton(onPressed: _sending ? null : () => Navigator.pop(context, false), child: const Text('취소')),
        FilledButton(onPressed: _sending ? null : _send, child: const Text('제출')),
      ],
    );
  }

  Widget _field(TextEditingController controller, String label) => TextField(
    controller: controller,
    decoration: InputDecoration(labelText: label, border: const OutlineInputBorder()),
    keyboardType: TextInputType.number,
    inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(2)],
  );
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
    final others = widget.game.players.where((p) => p.userId != widget.myUserId);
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
              title: Text(p.nickname),
              contentPadding: EdgeInsets.zero,
              onChanged: (on) => setState(() => on == true ? _selected.add(p.userId) : _selected.remove(p.userId)),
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
