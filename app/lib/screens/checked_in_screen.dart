import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../gym/gym_status_view.dart';
import '../match/court_assigned_view.dart';
import '../match/game_dialogs.dart';
import '../match/game_widgets.dart';
import '../match/match_api.dart';
import '../match/team_confirm_view.dart';
import '../theme/tokens.dart';

/// 체크인 중인 체육관 화면. 내 상태(check_ins.status)에 따라 위쪽이 바뀐다.
/// - RESTING: 모드 고르기 + 매칭 시작 (지난 게임 결과가 있으면 함께)
/// - QUEUED: 대기 시간 + 매칭 취소
/// - MATCHED: 매칭 3 화면(팀 확인 → 4명 확인 → 코트 대기, [TeamConfirmView])
/// - PLAYING: 매칭 4 화면(코트 번호·팀 + "게임 끝" → 이겼어요/졌어요 시트 + 불참 신고)
/// 아래쪽은 체육관 현황, 맨 아래는 체크아웃.
/// 다른 사람이 "게임 끝"을 눌러 내가 고를 결과가 생기면(pendingResultGameId) 결과 시트를 한 번 자동으로 띄운다.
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

  /// 결과 시트를 자동으로 띄운 게임 ("아직 안 끝났어요"로 닫으면 다시 띄우지 않고, 카드의 버튼으로 연다)
  int? _autoSheetFor;

  @override
  void initState() {
    super.initState();
    _loadModes();
    _maybeShowPendingResult();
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
    _maybeShowPendingResult();
  }

  /// 다른 참가자가 게임을 끝내 내가 고를 결과가 생겼으면 시트를 띄운다 (게임마다 한 번)
  void _maybeShowPendingResult() {
    final gameId = widget.current.pendingResultGameId;
    if (gameId == null || gameId == _autoSheetFor) return;
    _autoSheetFor = gameId;
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      if (!mounted) return;
      try {
        final detail = await _match.game(gameId);
        if (mounted && detail.player(_myId)?.won == null) await _pickResult(detail, endedAt: detail.endedAt);
      } on ApiException {
        // 못 읽었으면 카드의 "결과 고르기" 버튼으로 고를 수 있다
      }
    });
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

  /// 이겼어요/졌어요 시트. 게임 중이면 고르는 순간 게임이 끝난다
  Future<void> _pickResult(GameSummary game, {DateTime? endedAt}) async {
    final sent = await showResultSheet(
      context,
      caption: resultCaption(game, endedAt: endedAt),
      report: (won) => _match.reportResult(game.gameId, won: won),
    );
    if (sent) await widget.onChanged();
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

  Future<void> _confirmTeam(GameSummary game) => _run(() => _match.confirmTeam(game.gameId));

  /// 확인 전 "이번엔 빠질게요" / 확인 후 ⋯ "팀에서 빠지기": 팀이 해산되고 나는 매칭 대기에서도 빠진다
  Future<void> _leaveTeam(GameSummary game, {required bool beforeConfirm}) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(beforeConfirm ? '이번엔 빠질까요?' : '팀에서 빠질까요?'),
        content: const Text('팀이 해산되고 나머지 3명은 다시 팀을 찾아요. 나는 매칭 대기에서도 빠지고, 빠진 기록이 남아요.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('취소')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('빠지기')),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    await _run(() => _match.leaveTeam(game.gameId));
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
    final game = widget.current.game;
    if (playing && game != null) {
      return Scaffold(
        backgroundColor: AppColors.canvas,
        body: CourtAssignedView(
          game: game,
          myUserId: _myId,
          now: DateTime.now(),
          busy: _busy,
          onEndGame: () => _pickResult(game),
          onReportNoShow: () => _reportNoShow(game),
        ),
      );
    }
    if (_checkIn.status == 'MATCHED' && game != null) {
      final beforeConfirm = game.status == 'CONFIRMING' && !game.myTeam(_myId).first.teamConfirmed;
      return Scaffold(
        backgroundColor: AppColors.canvas,
        body: FutureBuilder(
          future: _status,
          builder: (context, snapshot) => RefreshIndicator(
            onRefresh: _refresh,
            child: TeamConfirmView(
              game: game,
              myUserId: _myId,
              gymName: _checkIn.gymName,
              checkedInAt: _checkIn.checkedInAt,
              waitingTeams: snapshot.data?.waitingTeams,
              tick: widget.services.clockTick,
              busy: _busy,
              onConfirm: () => _confirmTeam(game),
              onDecline: () => _leaveTeam(game, beforeConfirm: true),
              onLeaveTeam: () => _leaveTeam(game, beforeConfirm: beforeConfirm),
            ),
          ),
        ),
      );
    }
    return Scaffold(
      appBar: AppBar(title: Text(_checkIn.gymName)),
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
              builder: (context, detail) => GameResultCard(
                detail: detail,
                myUserId: _myId,
                onPick: () => _pickResult(detail, endedAt: detail.endedAt),
              ),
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
      case 'MATCHED': // 게임 정보를 못 읽은 경우만 (보통은 build에서 매칭 3 화면)
        return [headline('팀이 정해졌어요')];
      case 'PLAYING': // 게임 정보를 못 읽은 경우만 (보통은 build에서 매칭 4 화면)
        return [headline('게임 중')];
      default:
        return [headline(_checkIn.status)];
    }
  }
}
