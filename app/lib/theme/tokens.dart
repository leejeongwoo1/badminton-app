import 'package:material_ui/material_ui.dart';

import 'brand_colors.dart';

/// 화면에서 쓰는 색·간격·모서리·글자 크기 (첫 화면 시안 docs/ui/첫화면.png 기준).
/// 화면 코드는 숫자·색을 직접 쓰지 않고 여기 값을 가져다 쓴다.
abstract final class AppColors {
  /// 화면 바탕 (카드 뒤 연한 회색)
  static const canvas = Color(0xFFF4F4F1);

  /// 카드·칩·버튼 면
  static const surface = Colors.white;

  /// 기본 글자 (번개 검정)
  static const text = BrandColors.dark;

  /// 보조 글자 (라벨, '· 코트 6면')
  static const textSecondary = Color(0xFF5B5F69);

  /// 비활성 탭·아이콘
  static const textTertiary = Color(0xFF8A8F99);

  /// 카드 안 구분선, 칩 테두리
  static const line = Color(0xFFE6E6E2);

  /// 혼잡도 배지(한산·보통)·목록/지도 전환 바탕
  static const chipFill = Color(0xFFEDEDE9);

  /// 혼잡도 막대 중 꺼진 칸
  static const barOff = Color(0xFFC9C9C4);

  /// '1시간 후 종료' 같은 주의 글자
  static const warning = Color(0xFFB45F06);
}

abstract final class AppSpacing {
  static const xxs = 2.0;
  static const xs = 4.0;
  static const sm = 8.0;
  static const md = 12.0;
  static const lg = 16.0;
  static const xl = 20.0;
  static const xxl = 24.0;

  /// 화면 좌우 여백
  static const screen = 16.0;
}

abstract final class AppRadius {
  static const badge = 6.0;
  static const card = 18.0;
  static const segment = 12.0;
  static const pill = 999.0;
}

abstract final class AppTextStyles {
  /// 앱 이름 (상단 로고 옆)
  static const brand = TextStyle(fontSize: 20, fontWeight: FontWeight.w800, color: AppColors.text, letterSpacing: -0.4);

  /// 화면 제목 ('지금 칠 수 있는 곳 4곳')
  static const screenTitle = TextStyle(
    fontSize: 21,
    fontWeight: FontWeight.w800,
    color: AppColors.text,
    letterSpacing: -0.4,
  );

  /// 칩·전환 버튼·동네 버튼 글자
  static const chip = TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: AppColors.text);

  /// 카드 제목 (체육관 이름)
  static const cardTitle = TextStyle(
    fontSize: 17,
    fontWeight: FontWeight.w800,
    color: AppColors.text,
    letterSpacing: -0.3,
  );

  /// 카드 둘째 줄 ('0.8km · 코트 6면')
  static const cardMeta = TextStyle(fontSize: 13, fontWeight: FontWeight.w500, color: AppColors.textSecondary);

  /// 카드 아래 칸의 라벨 ('현재 인원')
  static const statLabel = TextStyle(fontSize: 12, fontWeight: FontWeight.w500, color: AppColors.textSecondary);

  /// 카드 아래 칸의 큰 값 ('48', 'C')
  static const statValue = TextStyle(fontSize: 20, fontWeight: FontWeight.w800, color: AppColors.text, height: 1.1);

  /// 큰 값 뒤 단위 ('명', '조')
  static const statUnit = TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: AppColors.text);

  /// 글자로 된 값 ('20대 후반')
  static const statText = TextStyle(fontSize: 15, fontWeight: FontWeight.w800, color: AppColors.text, height: 1.3);

  /// 혼잡도 배지 글자
  static const badge = TextStyle(fontSize: 12, fontWeight: FontWeight.w700);

  /// 하단 탭 이름
  static const tabLabel = TextStyle(fontSize: 12, fontWeight: FontWeight.w600);
}
