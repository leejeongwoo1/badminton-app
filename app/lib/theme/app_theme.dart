import 'package:material_ui/material_ui.dart';

import 'brand_colors.dart';

/// 번개민턴 앱 테마. 브랜드 색(번개 노랑 + 번개 검정)을 화면 전체에 적용한다.
///
/// 노랑은 흰 배경 위 글자·선으로 쓰면 안 보이므로 규칙을 나눈다.
/// - 노랑: 채운 버튼·FAB·진행 막대처럼 "면"으로만 쓰고, 그 위 글자는 검정
/// - 검정: 흰 배경 위 글자 버튼·테두리 버튼·입력란 포커스·커서
/// - 연노랑: 강조 칸(우리 팀, 사용 중인 코트)·선택된 칩·tonal 버튼
abstract final class AppTheme {
  /// 강조 칸·선택 상태에 쓰는 연한 노랑
  static const paleYellow = Color(0xFFFFF1A8);

  static ThemeData light() {
    const dark = BrandColors.dark;
    final scheme = ColorScheme.fromSeed(seedColor: BrandColors.primary).copyWith(
      primary: BrandColors.primary,
      onPrimary: dark,
      primaryContainer: paleYellow,
      onPrimaryContainer: dark,
      secondary: dark,
      onSecondary: Colors.white,
      secondaryContainer: paleYellow,
      onSecondaryContainer: dark,
      inversePrimary: BrandColors.primary,
      surfaceTint: Colors.transparent,
      // 노랑 씨앗색에서 나온 배경은 누렇게 떠서, 배경·회색 계열은 중립 색으로 고정
      surface: Colors.white,
      onSurface: dark,
      onSurfaceVariant: const Color(0xFF5B5F69),
      surfaceContainerLowest: Colors.white,
      surfaceContainerLow: const Color(0xFFF7F7F8),
      surfaceContainer: const Color(0xFFF1F2F4),
      surfaceContainerHigh: const Color(0xFFEBECEF),
      surfaceContainerHighest: const Color(0xFFE4E6EA),
      outline: const Color(0xFF8A8F99),
      outlineVariant: const Color(0xFFD5D8DD),
    );

    return ThemeData(
      colorScheme: scheme,
      scaffoldBackgroundColor: scheme.surface,
      appBarTheme: AppBarTheme(
        backgroundColor: scheme.surface,
        foregroundColor: dark,
        scrolledUnderElevation: 0,
        centerTitle: false,
        titleTextStyle: TextStyle(color: dark, fontSize: 20, fontWeight: FontWeight.w700),
      ),
      textButtonTheme: TextButtonThemeData(style: TextButton.styleFrom(foregroundColor: dark)),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          foregroundColor: dark,
          side: BorderSide(color: scheme.outline),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(textStyle: const TextStyle(fontWeight: FontWeight.w700)),
      ),
      floatingActionButtonTheme: const FloatingActionButtonThemeData(
        backgroundColor: BrandColors.primary,
        foregroundColor: dark,
      ),
      progressIndicatorTheme: ProgressIndicatorThemeData(color: dark, linearTrackColor: scheme.surfaceContainerHighest),
      inputDecorationTheme: InputDecorationTheme(
        border: const OutlineInputBorder(),
        focusedBorder: const OutlineInputBorder(borderSide: BorderSide(color: dark, width: 2)),
        floatingLabelStyle: WidgetStateTextStyle.resolveWith(
          (states) => TextStyle(color: states.contains(WidgetState.error) ? scheme.error : dark),
        ),
      ),
      textSelectionTheme: TextSelectionThemeData(
        cursorColor: dark,
        selectionColor: BrandColors.primary.withValues(alpha: 0.5),
        selectionHandleColor: dark,
      ),
      dialogTheme: const DialogThemeData(backgroundColor: Colors.white),
      popupMenuTheme: const PopupMenuThemeData(color: Colors.white),
      snackBarTheme: const SnackBarThemeData(
        backgroundColor: dark,
        actionTextColor: BrandColors.primary,
        behavior: SnackBarBehavior.floating,
      ),
    );
  }
}
