import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import 'match_api.dart';

/// 경과 시간 "02:37" (1시간 넘으면 "1:02:37")
String stopwatchLabel(Duration d) {
  if (d.isNegative) d = Duration.zero;
  String two(int n) => n.toString().padLeft(2, '0');
  final m = two(d.inMinutes % 60), s = two(d.inSeconds % 60);
  return d.inHours > 0 ? '${d.inHours}:$m:$s' : '$m:$s';
}

/// [since]부터 흐른 시간을 [tick]마다 다시 그린다 (롤 매칭 타이머처럼). tick이 null이면 처음 값만 (테스트)
class StopwatchText extends StatefulWidget {
  const StopwatchText({super.key, required this.since, required this.tick, this.style});

  final DateTime since;
  final Duration? tick;
  final TextStyle? style;

  @override
  State<StopwatchText> createState() => _StopwatchTextState();
}

class _StopwatchTextState extends State<StopwatchText> {
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    final tick = widget.tick;
    if (tick != null) _timer = Timer.periodic(tick, (_) => setState(() {}));
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) =>
      Text(stopwatchLabel(DateTime.now().difference(widget.since)), style: widget.style);
}

/// "N분째" (1분 미만이면 "방금")
String elapsedLabel(DateTime since, DateTime now) {
  final minutes = now.difference(since).inMinutes;
  return minutes < 1 ? '방금' : '$minutes분째';
}

/// 두 팀 (내 팀이 위, "우리 팀" 표시)
class TeamsView extends StatelessWidget {
  const TeamsView({super.key, required this.game, required this.myUserId});

  final GameSummary game;
  final int myUserId;

  @override
  Widget build(BuildContext context) {
    final mineIsA = game.isTeamA(myUserId);
    return Row(
      spacing: 8,
      children: [
        _team(context, '우리 팀', mineIsA ? game.teamA : game.teamB, highlight: true),
        Text('vs', style: Theme.of(context).textTheme.titleMedium),
        _team(context, '상대 팀', mineIsA ? game.teamB : game.teamA, highlight: false),
      ],
    );
  }

  Widget _team(BuildContext context, String label, List<Player> team, {required bool highlight}) {
    final theme = Theme.of(context);
    return Expanded(
      child: Container(
        padding: const EdgeInsets.all(12),
        decoration: BoxDecoration(
          color: highlight ? theme.colorScheme.primaryContainer : theme.colorScheme.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(12),
        ),
        child: Column(
          children: [
            Text(label, style: theme.textTheme.labelMedium),
            for (final p in team) Text(p.nickname, style: theme.textTheme.titleMedium),
          ],
        ),
      ),
    );
  }
}

/// GET /games/{id}를 읽어 그린다. 부모가 다시 그려질 때마다(푸시·주기적 새로 고침) 다시 읽되,
/// 읽는 동안에는 이전 내용을 그대로 보여 준다.
class GameDetailLoader extends StatefulWidget {
  const GameDetailLoader({super.key, required this.gameId, required this.load, required this.builder});

  final int gameId;
  final Future<GameDetail> Function(int gameId) load;
  final Widget Function(BuildContext context, GameDetail detail) builder;

  @override
  State<GameDetailLoader> createState() => _GameDetailLoaderState();
}

class _GameDetailLoaderState extends State<GameDetailLoader> {
  GameDetail? _detail;
  String? _error;
  int _seq = 0;

  @override
  void initState() {
    super.initState();
    _fetch();
  }

  @override
  void didUpdateWidget(GameDetailLoader oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.gameId != widget.gameId) _detail = null;
    _fetch();
  }

  Future<void> _fetch() async {
    final seq = ++_seq;
    try {
      final detail = await widget.load(widget.gameId);
      if (mounted && seq == _seq) {
        setState(() {
          _detail = detail;
          _error = null;
        });
      }
    } on ApiException catch (e) {
      if (mounted && seq == _seq) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    final detail = _detail;
    if (detail != null) return widget.builder(context, detail);
    if (_error != null) return Text(_error!);
    return const LinearProgressIndicator();
  }
}

/// 끝난 게임의 결과: 모으는 중 / 확정(승리·패배 + MMR) / 무효. 점수는 없다.
/// [onPick]이 있고 내가 아직 안 골랐으면 "결과 고르기" 버튼을 보여 준다.
class GameResultCard extends StatelessWidget {
  const GameResultCard({super.key, required this.detail, required this.myUserId, required this.onPick});

  final GameDetail detail;
  final int myUserId;

  /// 결과 고르기 시트를 연다
  final VoidCallback onPick;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final picked = detail.player(myUserId)?.won != null;

    final (String title, String? subtitle, bool canPick) = switch (detail.status) {
      'CONFIRMED' => (detail.wonBy(myUserId) == true ? '지난 게임 승리!' : '지난 게임 패배', _mmrLine(), false),
      'VOIDED' => (
        'MMR에 반영되지 않았어요',
        detail.endedAt == null ? '결과 없이 시간이 지나 무효 처리됐어요.' : '고른 결과가 서로 다르거나 아무도 고르지 않았어요.',
        false,
      ),
      _ =>
        picked
            ? ('다른 참가자 결과를 모으는 중이에요', '고른 결과가 모두 같으면 MMR에 반영돼요.', false)
            : ('지난 게임 결과를 골라 주세요', '모두 같은 결과를 고르면 MMR에 반영돼요.', true),
    };

    return Card.outlined(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: .stretch,
          spacing: 8,
          children: [
            Text(title, style: theme.textTheme.titleMedium),
            if (subtitle != null) Text(subtitle, style: theme.textTheme.bodyMedium),
            if (canPick) FilledButton.tonal(onPressed: onPick, child: const Text('결과 고르기')),
          ],
        ),
      ),
    );
  }

  String? _mmrLine() {
    final me = detail.player(myUserId);
    final before = me?.mmrBefore, after = me?.mmrAfter;
    if (before == null || after == null) return null;
    final delta = after - before;
    return 'MMR $before → $after (${delta >= 0 ? '+' : ''}$delta)';
  }
}
