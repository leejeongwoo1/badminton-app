import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../gym/gym_status_view.dart';
import '../match/game_dialogs.dart';
import '../match/game_widgets.dart';
import '../match/match_api.dart';
import 'home_screen.dart';

/// 체크인 중인 체육관 화면. 내 상태(check_ins.status)에 따라 위쪽이 바뀐다.
/// - RESTING: 모드 고르기 + 매칭 시작 (지난 게임 결과가 있으면 함께)
/// - QUEUED: 대기 시간 + 매칭 취소
/// - MATCHED: 팀 + 코트 기다리는 중
/// - PLAYING: 코트 번호·팀 + 점수 입력(= 게임 종료) + 불참 신고(시작 후 3~10분)
/// - AWAITING_RESULT: 다른 사람이 낸 점수 + 내 점수 입력
/// 아래쪽은 체육관 현황, 맨 아래는 체크아웃.
class CheckedInScreen extends StatefulWidget {
  const CheckedInScreen({
    super.key,
    required this.services,
    required this.current,
    required this.me,
    required this.onChanged,
  });

  final AppServices services;

  /// checkIn은 null이 아니다
  final MeCurrent current;
  final MyInfo me;

  /// 내 상황이 바뀌는 일을 하면 부른다 (홈이 /me/current를 다시 읽음)
  final Future<void> Function() onChanged;

  @override
  State<CheckedInScreen> createState() => _CheckedInScreenState();
}

class _CheckedInScreenState extends State<CheckedInScreen> {
  CheckInInfo get _checkIn => widget.current.checkIn!;
  MatchApi get _match => widget.services.match;
  int get _myId => widget.me.userId;

  late Future<GymStatus> _status = widget.services.gyms.status(_checkIn.gymId);
  bool _busy = false;

  /// 켜 둔 모드 (지난 선택을 불러오기 전에는 null)
  Set<GameMode>? _modes;

  @override
  void initState() {
    super.initState();
    _loadModes();
  }

  Future<void> _loadModes() async {
    final allowed = widget.me.allowedModes.toSet();
    final saved = (await widget.services.modePreference.load())?.intersection(allowed);
    if (!mounted) return;
    // 처음이거나(저장 없음) 저장된 게 지금 성별에 안 맞으면 전부 켠다
    setState(() => _modes = saved == null || saved.isEmpty ? allowed : saved);
  }

  @override
  void didUpdateWidget(CheckedInScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    // 홈이 /me/current를 다시 읽으면(푸시 수신·주기적 새로 고침) 현황도 새로 읽는다
    _status = widget.services.gyms.status(_checkIn.gymId);
  }

  Future<void> _refresh() async {
    setState(() {
      _status = widget.services.gyms.status(_checkIn.gymId);
    });
    await Future.wait([widget.onChanged(), _status.then((_) {}, onError: (_) {})]);
  }

  /// 버튼 동작: 실행 중에는 버튼을 막고, 실패하면 서버 메시지를 띄우고, 끝나면 상태를 다시 읽는다
  Future<void> _run(Future<void> Function() action) async {
    setState(() => _busy = true);
    try {
      await action();
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
    await widget.onChanged();
  }

  Future<void> _startMatching() async {
    final modes = _modes!;
    await _run(() async {
      await _match.enqueue(modes);
      await widget.services.modePreference.save(modes);
    });
  }

  Future<void> _openScore(GameSummary game, [GameDetail? detail]) async {
    final submitted = await openScoreDialog(context, game: game, myUserId: _myId, api: _match, detail: detail);
    if (submitted) await widget.onChanged();
  }

  Future<void> _reportNoShow(GameSummary game) async {
    final reported = await showNoShowDialog(
      context,
      game: game,
      myUserId: _myId,
      report: (userIds) => _match.reportNoShow(game.gameId, userIds),
    );
    if (reported) await widget.onChanged();
  }

  Future<void> _checkOut() async {
    final warning = switch (_checkIn.status) {
      'QUEUED' => '\n매칭 대기도 취소돼요.',
      'MATCHED' => '\n코트를 기다리던 게임이 해체돼요.',
      _ => '',
    };
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('체크아웃'),
        content: Text('${_checkIn.gymName}에서 나갈까요?$warning'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('취소')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('나가기')),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;
    await _run(widget.services.gyms.checkOut);
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final playing = _checkIn.status == 'PLAYING';
    return Scaffold(
      appBar: AppBar(
        title: Text(_checkIn.gymName),
        actions: [AccountMenu(services: widget.services)],
      ),
      body: RefreshIndicator(
        onRefresh: _refresh,
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            ..._mySection(context),
            const SizedBox(height: 32),
            Text('체육관 현황', style: theme.textTheme.titleMedium),
            const SizedBox(height: 12),
            FutureBuilder(
              future: _status,
              builder: (context, snapshot) {
                // 다시 읽는 동안에도 이전 현황을 보여 준다
                if (snapshot.hasData) return GymStatusView(status: snapshot.data!);
                if (snapshot.error case final ApiException e) return Text(e.message);
                return const LinearProgressIndicator();
              },
            ),
          ],
        ),
      ),
      bottomNavigationBar: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(16),
          child: OutlinedButton(
            onPressed: _busy || playing ? null : _checkOut,
            child: Text(playing ? '게임 중에는 나갈 수 없어요' : '체크아웃'),
          ),
        ),
      ),
    );
  }

  List<Widget> _mySection(BuildContext context) {
    final theme = Theme.of(context);
    final now = DateTime.now();
    final game = widget.current.game;
    final queue = widget.current.queue;
    final lastGame = widget.current.lastGame;
    final mmr = Text('MMR ${widget.me.mmr}', style: theme.textTheme.bodyMedium);

    Widget headline(String text) => Text(text, style: theme.textTheme.headlineSmall);
    Widget lastGameCard() => lastGame == null
        ? const SizedBox.shrink()
        : Padding(
            padding: const EdgeInsets.only(top: 24),
            child: GameDetailLoader(
              gameId: lastGame.gameId,
              load: _match.game,
              builder: (context, detail) =>
                  GameResultCard(detail: detail, myUserId: _myId, onScore: () => _openScore(detail, detail)),
            ),
          );

    switch (_checkIn.status) {
      case 'RESTING':
        final modes = _modes;
        return [
          headline('휴식 중'),
          mmr,
          const SizedBox(height: 20),
          Text('게임 모드 (여러 개 고를 수 있어요)', style: theme.textTheme.titleSmall),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            children: [
              for (final m in widget.me.allowedModes)
                FilterChip(
                  label: Text(m.label),
                  selected: modes?.contains(m) ?? false,
                  onSelected: modes == null
                      ? null
                      : (on) => setState(() => _modes = on ? {...modes, m} : ({...modes}..remove(m))),
                ),
            ],
          ),
          const SizedBox(height: 12),
          FilledButton(
            onPressed: _busy || modes == null || modes.isEmpty ? null : _startMatching,
            child: Text(modes != null && modes.isEmpty ? '모드를 하나 이상 골라 주세요' : '매칭 시작'),
          ),
          lastGameCard(),
        ];
      case 'QUEUED':
        return [
          headline('매칭 상대를 찾는 중'),
          if (queue != null) ...[
            const SizedBox(height: 8),
            Center(
              child: StopwatchText(
                since: queue.enqueuedAt,
                tick: widget.services.clockTick,
                style: theme.textTheme.displaySmall?.copyWith(fontFeatures: const [FontFeature.tabularFigures()]),
              ),
            ),
            Text(
              '대기 시간 · ${queue.modes.map((m) => m.label).join(', ')}',
              style: theme.textTheme.bodyMedium,
              textAlign: TextAlign.center,
            ),
          ],
          const SizedBox(height: 12),
          const LinearProgressIndicator(),
          const SizedBox(height: 12),
          Text('매칭되면 알림을 보내 드려요. 오래 기다릴수록 MMR 차이가 큰 상대와도 매칭돼요.', style: theme.textTheme.bodySmall),
          const SizedBox(height: 12),
          OutlinedButton(onPressed: _busy ? null : () => _run(_match.cancelQueue), child: const Text('매칭 취소')),
          lastGameCard(),
        ];
      case 'MATCHED':
        return [
          headline('매칭됐어요!'),
          Text('코트가 비면 바로 게임이 시작돼요.', style: theme.textTheme.bodyMedium),
          if (game != null) ...[
            const SizedBox(height: 16),
            Text(game.mode.label, style: theme.textTheme.titleSmall),
            const SizedBox(height: 8),
            TeamsView(game: game, myUserId: _myId),
          ],
        ];
      case 'PLAYING':
        if (game == null) return [headline('게임 중')];
        final started = game.startedAt;
        final minutes = started == null ? 0 : now.difference(started).inMinutes;
        final noShowOpen = minutes >= 3 && minutes < 10;
        return [
          headline('${game.courtNumber}번 코트에서 게임 중'),
          Text(
            '${game.mode.label}${started == null ? '' : ' · ${elapsedLabel(started, now)}'}',
            style: theme.textTheme.bodyMedium,
          ),
          const SizedBox(height: 16),
          TeamsView(game: game, myUserId: _myId),
          const SizedBox(height: 16),
          FilledButton(onPressed: _busy ? null : () => _openScore(game), child: const Text('게임 끝 · 점수 입력')),
          const SizedBox(height: 4),
          Text('점수를 처음 낸 순간 게임이 끝나고 코트가 다음 게임에 넘어가요.', style: theme.textTheme.bodySmall),
          const SizedBox(height: 8),
          TextButton(
            onPressed: _busy || !noShowOpen ? null : () => _reportNoShow(game),
            child: Text(switch (minutes) {
              < 3 => '불참 신고 (시작 3분 뒤부터)',
              < 10 => '안 온 사람이 있어요 (불참 신고)',
              _ => '불참 신고 시간이 지났어요',
            }),
          ),
        ];
      case 'AWAITING_RESULT':
        final gameId = widget.current.pendingResultGameId ?? game?.gameId;
        return [
          headline('게임이 끝났어요'),
          Text('점수를 내야 다음 매칭을 시작할 수 있어요.', style: theme.textTheme.bodyMedium),
          const SizedBox(height: 16),
          if (gameId != null)
            GameDetailLoader(
              gameId: gameId,
              load: _match.game,
              builder: (context, detail) =>
                  GameResultCard(detail: detail, myUserId: _myId, onScore: () => _openScore(detail, detail)),
            ),
        ];
      default:
        return [headline(_checkIn.status)];
    }
  }
}
