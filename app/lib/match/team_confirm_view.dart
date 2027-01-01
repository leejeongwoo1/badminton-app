import 'dart:async';
import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../gym/gym_api.dart';
import '../theme/brand_colors.dart';
import '../theme/tokens.dart';
import 'match_api.dart';

/// 매칭 3: 팀 확정 → 4명 확인 → 코트 대기 (시안 docs/ui/매칭/06·07·08, 전환 10).
/// - ① 확인 전: "확인해 주세요" + 남은 시간, 우리 팀 카드(나만 이름, 나머지 "?"), 확인했어요 / 이번엔 빠질게요
/// - ② 나는 확인: "n/4명 확인했어요" + 남은 시간, 버튼 없음 (빠지려면 ⋯ 메뉴)
/// - ③ 4명 확인: 이름·급수 공개, 우리 팀이 코트 기다리는 팀 목록에 들어감, "내 앞 n팀", ⋯ 메뉴의 "팀에서 빠지기"
/// ②→③은 약 3초 전환(마지막 체크 → "?" 칸이 뒤집히며 이름 공개 → 위 박스 교체 → 카드가 목록으로). "동작 줄이기"면 바로 ③.
class TeamConfirmView extends StatefulWidget {
  const TeamConfirmView({
    super.key,
    required this.game,
    required this.myUserId,
    required this.gymName,
    required this.checkedInAt,
    required this.waitingTeams,
    required this.tick,
    required this.busy,
    required this.onConfirm,
    required this.onDecline,
    required this.onLeaveTeam,
  });

  /// status = CONFIRMING 또는 WAITING_COURT
  final GameSummary game;
  final int myUserId;
  final String gymName;
  final DateTime? checkedInAt;

  /// 코트 대기 줄 (체육관 현황, 아직 못 읽었으면 null)
  final List<WaitingTeam>? waitingTeams;

  /// 남은 시간을 다시 그리는 간격 (null이면 멈춤: 테스트)
  final Duration? tick;
  final bool busy;
  final VoidCallback onConfirm;
  final VoidCallback onDecline;
  final VoidCallback onLeaveTeam;

  /// 팀 확인 시간 (서버 matching.confirm-timeout과 같음). 남은 시간 막대의 전체 길이
  static const confirmWindow = Duration(minutes: 3);

  /// ②→③ 전환 길이
  static const revealDuration = Duration(milliseconds: 3000);

  @override
  State<TeamConfirmView> createState() => _TeamConfirmViewState();
}

class _TeamConfirmViewState extends State<TeamConfirmView> with SingleTickerProviderStateMixin {
  late final AnimationController _reveal = AnimationController(vsync: this, duration: TeamConfirmView.revealDuration)
    ..value = _confirming ? 0 : 1;
  Timer? _timer;

  /// 전환 직전(확인 중)의 게임: 마지막으로 확인한 칸에 체크 팝을 주려고 기억한다
  GameSummary? _before;

  bool get _confirming => widget.game.status == 'CONFIRMING';
  double get _t => _reveal.value;

  @override
  void initState() {
    super.initState();
    final tick = widget.tick;
    if (tick != null) _timer = Timer.periodic(tick, (_) => setState(() {}));
  }

  @override
  void didUpdateWidget(TeamConfirmView old) {
    super.didUpdateWidget(old);
    final sameGame = old.game.gameId == widget.game.gameId;
    if (sameGame && old.game.status == 'CONFIRMING' && !_confirming) {
      _before = old.game;
      if (MediaQuery.of(context).disableAnimations) {
        _reveal.value = 1;
      } else {
        _reveal.forward(from: 0);
      }
    } else if (!sameGame) {
      _before = null;
      _reveal.value = _confirming ? 0 : 1;
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    _reveal.dispose();
    super.dispose();
  }

  /// 전환 구간 [begin, end]에서의 진행률 0~1 (확인 중이면 0)
  double _phase(double begin, double end) => _confirming ? 0 : Interval(begin, end).transform(_t);

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _reveal,
      builder: (context, _) {
        final me = widget.game.myTeam(widget.myUserId).first;
        final askConfirm = _confirming && !me.teamConfirmed;
        return Column(
          crossAxisAlignment: .stretch,
          children: [
            _header(context, showMenu: !askConfirm),
            Expanded(
              child: ListView(
                padding: const EdgeInsets.fromLTRB(AppSpacing.screen, 0, AppSpacing.screen, AppSpacing.lg),
                children: [
                  _topBox(),
                  const SizedBox(height: AppSpacing.md),
                  // 확인 중에는 우리 팀 카드를 목록 밖 위에 따로. 전환 끝(2.4~3.0초)에 접히고 목록으로 들어간다
                  if (_confirming || _t < 1)
                    SizeTransition(
                      sizeFactor: AlwaysStoppedAnimation(1 - _phase(0.8, 1)),
                      child: Opacity(
                        opacity: 1 - _phase(0.8, 1),
                        child: Padding(
                          padding: const EdgeInsets.only(bottom: AppSpacing.md),
                          child: _ourCard(inList: false),
                        ),
                      ),
                    ),
                  _queueCard(),
                ],
              ),
            ),
            if (askConfirm) _confirmButtons(),
          ],
        );
      },
    );
  }

  /// showMenu: 오른쪽 위 ⋯ 메뉴("팀에서 빠지기"). 확인 버튼이 있는 ①에서는 "이번엔 빠질게요"가 대신한다
  Widget _header(BuildContext context, {required bool showMenu}) {
    final top = MediaQuery.paddingOf(context).top;
    final since = widget.checkedInAt;
    return Padding(
      padding: EdgeInsets.fromLTRB(AppSpacing.xl, top + AppSpacing.lg, AppSpacing.sm, AppSpacing.md),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: .start,
              children: [
                if (since != null)
                  Row(
                    children: [
                      Container(
                        width: 8,
                        height: 8,
                        decoration: const BoxDecoration(color: Color(0xFF22A35A), shape: BoxShape.circle),
                      ),
                      const SizedBox(width: AppSpacing.xs + 2),
                      Text('입장 중 · ${_elapsed(DateTime.now().difference(since))}', style: AppTextStyles.cardMeta),
                    ],
                  ),
                const SizedBox(height: AppSpacing.xs),
                Text(widget.gymName, style: AppTextStyles.screenTitle.copyWith(fontSize: 24)),
              ],
            ),
          ),
          if (showMenu)
            PopupMenuButton<String>(
              icon: const Icon(Icons.more_horiz),
              tooltip: '더 보기',
              enabled: !widget.busy,
              onSelected: (_) => widget.onLeaveTeam(),
              itemBuilder: (context) => const [PopupMenuItem(value: 'leave', child: Text('팀에서 빠지기'))],
            ),
        ],
      ),
    );
  }

  static String _elapsed(Duration d) {
    final h = d.inHours;
    final m = d.inMinutes % 60;
    return h > 0 ? '$h시간 $m분째' : '${d.inMinutes}분째';
  }

  /// 위 검은 박스. 전환 중에는 1.7~2.2초에 ②에서 ③으로 바뀐다
  Widget _topBox() {
    final Widget box;
    if (_confirming || _t < 0.6) {
      final deadline = widget.game.confirmDeadline;
      final remaining = deadline == null || !_confirming
          ? Duration.zero
          : deadline.difference(DateTime.now()) < Duration.zero
          ? Duration.zero
          : deadline.difference(DateTime.now());
      final meConfirmed = widget.game.myTeam(widget.myUserId).first.teamConfirmed;
      final count = widget.game.confirmedCount;
      box = _DarkBox(
        key: const ValueKey('confirming'),
        caption: meConfirmed ? '나는 확인했어요' : '팀이 정해졌어요',
        title: meConfirmed ? '$count/4명 확인했어요' : '확인해 주세요',
        trailing: _confirming
            ? Text(
                '${remaining.inMinutes}:${(remaining.inSeconds % 60).toString().padLeft(2, '0')}',
                style: const TextStyle(
                  color: BrandColors.primary,
                  fontSize: 44,
                  fontWeight: FontWeight.w900,
                  fontFeatures: [FontFeature.tabularFigures()],
                ),
              )
            : null,
        progress: _confirming ? remaining.inMilliseconds / TeamConfirmView.confirmWindow.inMilliseconds : null,
      );
    } else {
      final ahead = _myQueueIndex();
      box = _DarkBox(
        key: const ValueKey('waiting'),
        caption: '4명 모두 확인했어요',
        title: '코트가 비면 바로 들어가요',
        trailing: Column(
          crossAxisAlignment: .end,
          children: [
            const Text('내 앞', style: TextStyle(color: Colors.white70, fontSize: 13)),
            Text.rich(
              TextSpan(
                children: [
                  TextSpan(
                    text: '$ahead',
                    style: const TextStyle(fontSize: 44, fontWeight: FontWeight.w900, height: 1),
                  ),
                  const TextSpan(
                    text: '팀',
                    style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800),
                  ),
                ],
              ),
              style: const TextStyle(color: BrandColors.primary),
            ),
          ],
        ),
      );
    }
    return AnimatedSwitcher(duration: const Duration(milliseconds: 400), child: box);
  }

  /// 코트 대기 줄에서 우리 팀 앞에 있는 팀 수 (목록에 아직 없으면 맨 뒤)
  int _myQueueIndex() {
    final teams = widget.waitingTeams ?? const [];
    final index = teams.indexWhere((t) => t.gameId == widget.game.gameId);
    return index < 0 ? teams.length : index;
  }

  /// 우리 팀 카드 (노란 면). inList면 코트 대기 줄 안의 카드(순번 표시, 확인 표시 없음)
  Widget _ourCard({required bool inList}) {
    final game = widget.game;
    final myTeam = game.myTeam(widget.myUserId);
    final opponents = game.opponents(widget.myUserId);
    final showChecks = _confirming || _t < 0.4;
    final title = inList ? '${_myQueueIndex() + 1} · 우리 팀 · ${game.mode.longLabel}' : '우리 팀 · ${game.mode.longLabel}';
    return Container(
      padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.lg, AppSpacing.xl, AppSpacing.lg),
      decoration: BoxDecoration(
        color: BrandColors.primary,
        borderRadius: BorderRadius.circular(AppRadius.card),
        border: Border.all(color: BrandColors.dark, width: 2),
      ),
      child: Column(
        crossAxisAlignment: .start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(title, style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w800)),
              ),
              if (!inList && showChecks)
                Text('${game.confirmedCount}/4명 확인', style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w800)),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: .start,
                  children: [for (final (i, p) in myTeam.indexed) _slot(p, i, '팀원', showChecks && !inList)],
                ),
              ),
              const Text('vs', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w900)),
              const SizedBox(width: AppSpacing.lg),
              Expanded(
                child: Column(
                  crossAxisAlignment: .start,
                  children: [for (final (i, p) in opponents.indexed) _slot(p, i + 2, '상대', showChecks && !inList)],
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }

  /// 한 칸: 급수 배지 + 이름 (+ 확인 표시). 전환 중 1.2~1.6초에 칸마다 차례로 뒤집히며 이름이 나온다
  Widget _slot(Player p, int index, String hiddenLabel, bool showCheck) {
    final isMe = p.userId == widget.myUserId;
    final flip = isMe ? 1.0 : _phase(0.40 + 0.04 * index, 0.50 + 0.04 * index);
    final hiddenFace = flip < 0.5 && !isMe;
    final face = hiddenFace
        ? _slotFace(badge: '?', name: hiddenLabel, bold: false, faded: true)
        : _slotFace(
            badge: p.grade == null ? '?' : gradeText(p.grade!),
            name: isMe ? '${p.nickname ?? ''} (나)' : p.nickname ?? hiddenLabel,
            bold: isMe,
            faded: p.nickname == null,
          );
    final angle = hiddenFace ? flip * math.pi : (flip - 1) * math.pi;

    // 전환 직전에 확인 안 했던 칸(마지막으로 확인한 사람)은 0~1초에 체크가 튀어나온다
    final wasLate = _before != null && !_beforeConfirmed(index);
    final pop = wasLate ? Curves.elasticOut.transform(_phase(0, 0.33)) : 1.0;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: AppSpacing.xs),
      child: Row(
        children: [
          Flexible(
            child: Transform(
              alignment: Alignment.center,
              transform: Matrix4.identity()
                ..setEntry(3, 2, 0.002)
                ..rotateX(angle),
              child: face,
            ),
          ),
          if (showCheck) ...[
            const SizedBox(width: AppSpacing.xs + 2),
            p.teamConfirmed
                ? Transform.scale(
                    scale: pop,
                    child: const Icon(Icons.check, size: 20, color: Color(0xFF22A35A), semanticLabel: '확인함'),
                  )
                : const Icon(Icons.more_horiz, size: 18, color: AppColors.textSecondary, semanticLabel: '확인 전'),
          ],
        ],
      ),
    );
  }

  bool _beforeConfirmed(int index) {
    final before = _before!;
    final all = [...before.myTeam(widget.myUserId), ...before.opponents(widget.myUserId)];
    return index < all.length && all[index].teamConfirmed;
  }

  Widget _slotFace({required String badge, required String name, required bool bold, required bool faded}) {
    return Row(
      mainAxisSize: .min,
      children: [
        Container(
          width: 24,
          height: 24,
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: Colors.black.withValues(alpha: 0.08),
            borderRadius: BorderRadius.circular(badge == '?' ? 12 : AppRadius.badge),
          ),
          child: Text(badge, style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w900)),
        ),
        const SizedBox(width: AppSpacing.sm),
        Flexible(
          child: Text(
            name,
            overflow: TextOverflow.ellipsis,
            style: TextStyle(
              fontSize: 17,
              fontWeight: bold ? FontWeight.w800 : FontWeight.w500,
              color: faded ? AppColors.textSecondary : AppColors.text,
            ),
          ),
        ),
      ],
    );
  }

  /// 코트 기다리는 팀 (한 팀 한 줄). ③이면 우리 팀이 제자리에 노란 카드로 들어간다
  Widget _queueCard() {
    final teams = widget.waitingTeams;
    final others = [...?teams?.where((t) => t.gameId != widget.game.gameId)];
    final inQueue = !_confirming;
    final total = others.length + (inQueue ? 1 : 0);
    final myIndex = _myQueueIndex();
    final rows = <Widget>[];
    for (var i = 0; i <= others.length; i++) {
      if (inQueue && i == myIndex.clamp(0, others.length)) {
        final appear = _phase(0.8, 1);
        rows.add(
          SizeTransition(
            sizeFactor: AlwaysStoppedAnimation(appear),
            child: Opacity(
              opacity: appear,
              child: Padding(
                padding: const EdgeInsets.only(bottom: AppSpacing.sm),
                child: _ourCard(inList: true),
              ),
            ),
          ),
        );
      }
      if (i < others.length) rows.add(_teamRow(i < myIndex || !inQueue ? i + 1 : i + 2, others[i]));
    }
    return Container(
      padding: const EdgeInsets.all(AppSpacing.lg),
      decoration: BoxDecoration(color: AppColors.surface, borderRadius: BorderRadius.circular(AppRadius.card)),
      child: Column(
        crossAxisAlignment: .stretch,
        children: [
          Row(
            children: [
              const Expanded(child: Text('코트 기다리는 팀', style: AppTextStyles.cardTitle)),
              Text(inQueue ? '총 $total팀' : '$total팀', style: AppTextStyles.cardMeta),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          if (teams == null)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: AppSpacing.md),
              child: Text('불러오는 중…', style: AppTextStyles.cardMeta),
            )
          else if (rows.isEmpty)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: AppSpacing.md),
              child: Text('코트를 기다리는 팀이 없어요', style: AppTextStyles.cardMeta),
            )
          else
            ...rows,
        ],
      ),
    );
  }

  Widget _teamRow(int order, WaitingTeam team) {
    String names(List<String>? n) => n == null ? '?' : n.join('·');
    return Container(
      margin: const EdgeInsets.only(bottom: AppSpacing.sm),
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.md),
      decoration: BoxDecoration(color: AppColors.canvas, borderRadius: BorderRadius.circular(AppRadius.segment)),
      child: Row(
        children: [
          SizedBox(
            width: 24,
            child: Text('$order', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800)),
          ),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: AppSpacing.sm, vertical: AppSpacing.xxs),
            decoration: BoxDecoration(color: AppColors.chipFill, borderRadius: BorderRadius.circular(AppRadius.badge)),
            child: Text(team.mode.label, style: AppTextStyles.badge),
          ),
          const SizedBox(width: AppSpacing.md),
          Expanded(
            child: Text.rich(
              TextSpan(
                children: [
                  TextSpan(text: names(team.teamA)),
                  const TextSpan(
                    text: ' vs ',
                    style: TextStyle(color: AppColors.textSecondary, fontWeight: FontWeight.w800),
                  ),
                  TextSpan(text: names(team.teamB)),
                ],
              ),
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 15),
            ),
          ),
        ],
      ),
    );
  }

  Widget _confirmButtons() {
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppSpacing.screen, 0, AppSpacing.screen, AppSpacing.sm),
      child: Column(
        crossAxisAlignment: .stretch,
        children: [
          SizedBox(
            height: 58,
            child: FilledButton(
              style: FilledButton.styleFrom(
                backgroundColor: BrandColors.primary,
                foregroundColor: BrandColors.dark,
                shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppRadius.card)),
              ),
              onPressed: widget.busy ? null : widget.onConfirm,
              child: const Text('확인했어요', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
            ),
          ),
          TextButton(
            onPressed: widget.busy ? null : widget.onDecline,
            child: const Text(
              '이번엔 빠질게요',
              style: TextStyle(color: AppColors.textSecondary, fontWeight: FontWeight.w700),
            ),
          ),
        ],
      ),
    );
  }
}

/// 위쪽 검은 박스: 작은 설명 + 큰 제목 + 오른쪽 숫자 (+ 남은 시간 막대)
class _DarkBox extends StatelessWidget {
  const _DarkBox({super.key, required this.caption, required this.title, this.trailing, this.progress});

  final String caption;
  final String title;
  final Widget? trailing;

  /// 남은 시간 비율 0~1 (null이면 막대 없음)
  final double? progress;

  @override
  Widget build(BuildContext context) {
    final progress = this.progress;
    return Container(
      padding: const EdgeInsets.fromLTRB(AppSpacing.xl, AppSpacing.xl, AppSpacing.xl, AppSpacing.xl),
      decoration: BoxDecoration(color: BrandColors.dark, borderRadius: BorderRadius.circular(24)),
      child: Column(
        crossAxisAlignment: .stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: .start,
                  children: [
                    Text(caption, style: const TextStyle(color: Colors.white70, fontSize: 14)),
                    const SizedBox(height: AppSpacing.xs),
                    Text(
                      title,
                      style: const TextStyle(color: Colors.white, fontSize: 22, fontWeight: FontWeight.w800),
                    ),
                  ],
                ),
              ),
              ?trailing,
            ],
          ),
          if (progress != null) ...[
            const SizedBox(height: AppSpacing.md),
            ClipRRect(
              borderRadius: BorderRadius.circular(AppRadius.pill),
              child: LinearProgressIndicator(
                value: progress.clamp(0, 1),
                minHeight: 8,
                color: BrandColors.primary,
                backgroundColor: Colors.white24,
              ),
            ),
          ],
        ],
      ),
    );
  }
}
