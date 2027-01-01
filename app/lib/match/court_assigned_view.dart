import 'package:material_ui/material_ui.dart';

import '../theme/brand_colors.dart';
import '../theme/tokens.dart';
import 'match_api.dart';

/// 매칭 4: 코트 배정 = 게임 시작 (시안 docs/ui/매칭/09a).
/// 위: 큰 코트 번호(노란 면), 가운데: 우리 팀 vs 상대 팀, 아래: "게임 끝" + 불참 신고 안내.
/// "게임 끝"은 결과 시트만 연다. 실제 종료는 시트에서 이겼어요/졌어요를 고르는 순간(서버).
class CourtAssignedView extends StatelessWidget {
  const CourtAssignedView({
    super.key,
    required this.game,
    required this.myUserId,
    required this.now,
    required this.busy,
    required this.onEndGame,
    required this.onReportNoShow,
  });

  final GameSummary game;
  final int myUserId;
  final DateTime now;
  final bool busy;
  final VoidCallback onEndGame;
  final VoidCallback onReportNoShow;

  /// 불참 신고는 게임 시작 3~10분 사이에만 (서버 규칙과 같음)
  static const noShowFrom = 3;
  static const noShowUntil = 10;

  @override
  Widget build(BuildContext context) {
    final started = game.startedAt;
    final minutes = started == null ? 0 : now.difference(started).inMinutes;
    return Column(
      crossAxisAlignment: .stretch,
      children: [
        _header(context),
        Expanded(
          child: ListView(padding: const EdgeInsets.all(AppSpacing.screen), children: [_teams(context)]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(AppSpacing.screen, 0, AppSpacing.screen, AppSpacing.sm),
          child: Column(
            crossAxisAlignment: .stretch,
            children: [
              SizedBox(
                height: 58,
                child: FilledButton(
                  style: FilledButton.styleFrom(
                    backgroundColor: BrandColors.dark,
                    foregroundColor: BrandColors.primary,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(AppRadius.card)),
                  ),
                  onPressed: busy ? null : onEndGame,
                  child: const Text('게임 끝', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                ),
              ),
              _noShowLink(minutes),
            ],
          ),
        ),
      ],
    );
  }

  Widget _header(BuildContext context) {
    final top = MediaQuery.paddingOf(context).top;
    const onYellow = AppColors.text;
    return Container(
      padding: EdgeInsets.fromLTRB(AppSpacing.xl, top + AppSpacing.xl, AppSpacing.xl, AppSpacing.xxl),
      decoration: const BoxDecoration(
        color: BrandColors.primary,
        borderRadius: BorderRadius.vertical(bottom: Radius.circular(28)),
      ),
      child: Column(
        children: [
          const Text(
            '코트 배정 완료! 게임 시작',
            style: TextStyle(fontSize: 17, fontWeight: FontWeight.w800, color: onYellow),
          ),
          Row(
            mainAxisAlignment: .center,
            crossAxisAlignment: .baseline,
            textBaseline: TextBaseline.alphabetic,
            spacing: AppSpacing.sm,
            children: [
              Text(
                '${game.courtNumber ?? '-'}',
                style: const TextStyle(fontSize: 112, fontWeight: FontWeight.w800, color: onYellow, height: 1.1),
              ),
              const Text(
                '번 코트',
                style: TextStyle(fontSize: 30, fontWeight: FontWeight.w800, color: onYellow),
              ),
            ],
          ),
          Text(
            '지금 바로 이동해 주세요 · ${game.mode.longLabel}',
            style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: onYellow),
          ),
        ],
      ),
    );
  }

  Widget _teams(BuildContext context) {
    final mineIsA = game.isTeamA(myUserId);
    return Container(
      padding: const EdgeInsets.all(AppSpacing.lg),
      decoration: BoxDecoration(color: AppColors.surface, borderRadius: BorderRadius.circular(AppRadius.card)),
      child: Row(
        crossAxisAlignment: .start,
        children: [
          Expanded(child: _team('우리 팀', mineIsA ? game.teamA : game.teamB)),
          const Padding(
            padding: EdgeInsets.only(top: 34, left: AppSpacing.sm, right: AppSpacing.sm),
            child: Text(
              'vs',
              style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: AppColors.textSecondary),
            ),
          ),
          Expanded(child: _team('상대 팀', mineIsA ? game.teamB : game.teamA)),
        ],
      ),
    );
  }

  Widget _team(String label, List<Player> team) => Column(
    crossAxisAlignment: .start,
    spacing: AppSpacing.md,
    children: [
      Text(label, style: AppTextStyles.statLabel),
      for (final p in team)
        Text(
          p.userId == myUserId ? '${p.nickname} (나)' : p.nickname ?? '',
          style: TextStyle(
            fontSize: 17,
            fontWeight: p.userId == myUserId ? FontWeight.w800 : FontWeight.w500,
            color: AppColors.text,
          ),
          overflow: TextOverflow.ellipsis,
        ),
    ],
  );

  Widget _noShowLink(int minutes) {
    final open = minutes >= noShowFrom && minutes < noShowUntil;
    final text = switch (minutes) {
      < noShowFrom => '상대가 안 왔나요? 게임 시작 $noShowFrom분 후 신고할 수 있어요',
      < noShowUntil => '안 온 사람이 있어요 (불참 신고)',
      _ => '불참 신고는 게임 시작 후 $noShowUntil분까지만 할 수 있어요',
    };
    return TextButton(
      onPressed: busy || !open ? null : onReportNoShow,
      child: Text(
        text,
        textAlign: .center,
        style: TextStyle(
          color: AppColors.textSecondary,
          decoration: open ? TextDecoration.underline : TextDecoration.none,
        ),
      ),
    );
  }
}
