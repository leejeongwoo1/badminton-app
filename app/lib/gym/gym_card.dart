import 'package:material_ui/material_ui.dart';

import '../auth/auth_controller.dart';
import '../theme/tokens.dart';
import 'gym_api.dart';

/// 첫 화면의 체육관 카드 (docs/ui/첫화면.png)
/// - 1줄: 이름 + 혼잡도 배지 + ›
/// - 2줄: 거리(진하게) · 코트 n면 · (곧 닫으면) n시간 후 종료
/// - 구분선 아래 3칸: 현재 인원 / 주 급수 / 주 연령대
class GymCard extends StatelessWidget {
  const GymCard({super.key, required this.gym, required this.onTap});

  final GymSummary gym;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.surface,
      borderRadius: BorderRadius.circular(AppRadius.card),
      child: InkWell(
        borderRadius: BorderRadius.circular(AppRadius.card),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.lg, AppSpacing.md, AppSpacing.lg),
          child: Column(
            crossAxisAlignment: .stretch,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(gym.name, style: AppTextStyles.cardTitle, maxLines: 1, overflow: TextOverflow.ellipsis),
                  ),
                  const SizedBox(width: AppSpacing.sm),
                  CongestionBadge(congestion: gym.congestion),
                  const SizedBox(width: AppSpacing.xs),
                  const Icon(Icons.chevron_right, color: AppColors.textSecondary, size: 22),
                ],
              ),
              const SizedBox(height: AppSpacing.xs),
              Padding(
                padding: const EdgeInsets.only(right: AppSpacing.xs),
                child: _MetaLine(gym: gym),
              ),
              const Padding(
                padding: EdgeInsets.only(top: AppSpacing.md, bottom: AppSpacing.md, right: AppSpacing.xs),
                child: Divider(height: 1, thickness: 1, color: AppColors.line),
              ),
              IntrinsicHeight(
                child: Row(
                  crossAxisAlignment: .stretch,
                  children: [
                    Expanded(
                      child: _Stat(label: '현재 인원', value: '${gym.checkedInCount}', unit: '명'),
                    ),
                    const _StatDivider(),
                    Expanded(child: _gradeStat(gym.mainGrade)),
                    const _StatDivider(),
                    Expanded(
                      child: _Stat.text(label: '주 연령대', text: gym.mainAgeGroup ?? '-'),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  /// 'C조'처럼 큰 글자 + 작은 '조'. 초심은 '초심', 아무도 없으면 '-'
  static Widget _gradeStat(Grade? grade) => switch (grade) {
    null => const _Stat.text(label: '주 급수', text: '-'),
    Grade.beginner => _Stat.text(label: '주 급수', text: grade.label),
    _ => _Stat(label: '주 급수', value: grade.label, unit: '조'),
  };
}

class _MetaLine extends StatelessWidget {
  const _MetaLine({required this.gym});

  final GymSummary gym;

  @override
  Widget build(BuildContext context) {
    const dot = TextSpan(text: ' · ');
    final distance = gym.distanceLabel;
    final closing = gym.closingLabel;
    return Text.rich(
      TextSpan(
        style: AppTextStyles.cardMeta,
        children: [
          if (distance != null) ...[
            TextSpan(
              text: distance,
              style: const TextStyle(color: AppColors.text, fontWeight: FontWeight.w800),
            ),
            dot,
          ],
          TextSpan(text: '코트 ${gym.courtCount}면'),
          if (!gym.isOpenNow) ...[dot, const TextSpan(text: '운영 시간 아님')],
          if (closing != null) ...[
            dot,
            TextSpan(
              text: closing,
              style: const TextStyle(color: AppColors.warning, fontWeight: FontWeight.w700),
            ),
          ],
        ],
      ),
      maxLines: 1,
      overflow: TextOverflow.ellipsis,
    );
  }
}

/// 카드 아래 한 칸: 작은 라벨 + 큰 값(+ 단위) 또는 글자 값
class _Stat extends StatelessWidget {
  const _Stat({required this.label, required String this.value, required String this.unit}) : text = null;

  const _Stat.text({required this.label, required String this.text}) : value = null, unit = null;

  final String label;
  final String? value;
  final String? unit;
  final String? text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md),
      child: Column(
        crossAxisAlignment: .start,
        mainAxisAlignment: .center,
        children: [
          Text(label, style: AppTextStyles.statLabel),
          const SizedBox(height: AppSpacing.sm),
          if (text != null)
            Text(text!, style: AppTextStyles.statText, maxLines: 1, overflow: TextOverflow.ellipsis)
          else
            Text.rich(
              TextSpan(
                children: [
                  TextSpan(text: value, style: AppTextStyles.statValue),
                  TextSpan(text: unit, style: AppTextStyles.statUnit),
                ],
              ),
              maxLines: 1,
            ),
        ],
      ),
    );
  }
}

class _StatDivider extends StatelessWidget {
  const _StatDivider();

  @override
  Widget build(BuildContext context) =>
      const VerticalDivider(width: 1, thickness: 1, color: AppColors.line, indent: AppSpacing.xxs);
}

/// 혼잡도 배지: 막대 3개(켜진 칸 = 한산 1, 보통 2, 붐빔 3) + 글자. 붐빔만 검은 바탕
class CongestionBadge extends StatelessWidget {
  const CongestionBadge({super.key, required this.congestion});

  final Congestion congestion;

  @override
  Widget build(BuildContext context) {
    final busy = congestion == Congestion.busy;
    final on = busy ? AppColors.surface : AppColors.text;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: AppSpacing.sm, vertical: AppSpacing.xs),
      decoration: BoxDecoration(
        color: busy ? AppColors.text : AppColors.chipFill,
        borderRadius: BorderRadius.circular(AppRadius.badge),
      ),
      child: Row(
        mainAxisSize: .min,
        crossAxisAlignment: .end,
        children: [
          for (var i = 0; i < 3; i++)
            Container(
              width: 3,
              height: 5.0 + i * 3,
              margin: const EdgeInsets.only(right: AppSpacing.xxs),
              decoration: BoxDecoration(
                color: i < congestion.bars ? on : (busy ? AppColors.textTertiary : AppColors.barOff),
                borderRadius: BorderRadius.circular(1),
              ),
            ),
          const SizedBox(width: AppSpacing.xs),
          Text(congestion.label, style: AppTextStyles.badge.copyWith(color: on)),
        ],
      ),
    );
  }
}
