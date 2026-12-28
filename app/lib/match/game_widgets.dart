import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import 'game_dialogs.dart';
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

/// 마감까지 "N분 남음" (1분 미만이면 "곧 마감")
String remainingLabel(DateTime deadline, DateTime now) {
  final seconds = deadline.difference(now).inSeconds;
  return seconds < 60 ? '곧 마감' : '${(seconds / 60).ceil()}분 남음';
}

/// 우리 팀 기준 점수 "21 : 18"
String myScoreLabel(GameSummary game, int myUserId, int teamAScore, int teamBScore) {
  final a = game.isTeamA(myUserId);
  return '${a ? teamAScore : teamBScore} : ${a ? teamBScore : teamAScore}';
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

/// 끝난 게임의 결과: 점수 확인 중 / 불일치 / 확정 / 무효.
/// [onEdit]이 있으면 점수 입력(처음 제출 또는 수정) 버튼을 보여 준다.
class GameResultCard extends StatelessWidget {
  const GameResultCard({super.key, required this.detail, required this.myUserId, required this.onScore, this.now});

  final GameDetail detail;
  final int myUserId;

  /// 점수 입력 창을 연다 (이미 냈으면 수정)
  final VoidCallback onScore;

  /// 테스트용 현재 시각
  final DateTime? now;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final current = now ?? DateTime.now();
    final mine = detail.submissionOf(myUserId);
    final deadline = detail.resultDeadline;
    final deadlineText = deadline == null ? '' : ' · ${remainingLabel(deadline, current)}';

    final (String title, String? subtitle, String? action) = switch (detail.status) {
      'CONFIRMED' => (_confirmedTitle(), _mmrLine(), null),
      'VOIDED' => ('무효 처리된 게임이에요', '점수가 확정되지 않아 MMR에 반영되지 않았어요.', null),
      'DISPUTED' => (
        '점수가 서로 달라요$deadlineText',
        mine == null ? '이미 낸 사람만 고칠 수 있어요.' : '마감 전에 모두 같은 점수로 맞추면 확정돼요.',
        mine == null ? null : '내 점수 수정',
      ),
      _ =>
        mine == null
            ? ('점수를 입력해 주세요$deadlineText', '먼저 낸 점수와 같으면 그대로 확정돼요.', '점수 입력')
            : ('다른 참가자 확인 중$deadlineText', '마감되면 낸 점수가 모두 같을 때 확정돼요.', '내 점수 수정'),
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
            if (detail.status != 'CONFIRMED' && detail.submissions.isNotEmpty) ...[
              const Divider(height: 8),
              for (final s in detail.submissions)
                Row(
                  children: [
                    Expanded(child: Text(s.userId == myUserId ? '나' : detail.player(s.userId)?.nickname ?? '')),
                    Text(myScoreLabel(detail, myUserId, s.teamAScore, s.teamBScore)),
                  ],
                ),
              Text('우리 팀 : 상대 팀', style: theme.textTheme.bodySmall, textAlign: .end),
            ],
            if (action != null) FilledButton.tonal(onPressed: onScore, child: Text(action)),
          ],
        ),
      ),
    );
  }

  String _confirmedTitle() {
    final a = detail.teamAScore, b = detail.teamBScore;
    if (a == null || b == null) return '결과가 확정됐어요';
    final won = detail.isTeamA(myUserId) ? a > b : b > a;
    return '${myScoreLabel(detail, myUserId, a, b)} ${won ? '승리!' : '패배'}';
  }

  String? _mmrLine() {
    final me = detail.player(myUserId);
    final before = me?.mmrBefore, after = me?.mmrAfter;
    if (before == null || after == null) return null;
    final delta = after - before;
    return 'MMR $before → $after (${delta >= 0 ? '+' : ''}$delta)';
  }
}

/// 점수 입력/수정 창을 열고 제출 (이미 냈으면 PUT). 기본값: 내가 낸 점수, 없으면 먼저 낸 사람 점수.
Future<bool> openScoreDialog(
  BuildContext context, {
  required GameSummary game,
  required int myUserId,
  required MatchApi api,
  GameDetail? detail,
}) {
  final mine = detail?.submissionOf(myUserId);
  return showScoreDialog(
    context,
    game: game,
    myUserId: myUserId,
    title: mine == null ? '점수 입력' : '내 점수 수정',
    initial: mine ?? detail?.submissions.firstOrNull,
    submit: (a, b) => api.submitScore(game.gameId, a, b, update: mine != null),
  );
}
