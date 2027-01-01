import 'package:badminton_app/theme/app_theme.dart';
import 'package:badminton_app/theme/brand_colors.dart';
import 'package:badminton_app/theme/wordmark.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

String? assetOf(WidgetTester tester) {
  final image = tester.widget<Image>(find.descendant(of: find.byType(Wordmark), matching: find.byType(Image)));
  return (image.image as AssetImage).assetName;
}

void main() {
  test('브랜드 색은 아이콘과 같은 값', () {
    expect(BrandColors.primary, const Color(0xFFFFD400));
    expect(BrandColors.dark, const Color(0xFF14161B));
  });

  test('앱 테마: 노랑 면 위 글자는 검정, 흰 배경 위 글자 버튼도 검정', () {
    final theme = AppTheme.light();
    expect(theme.colorScheme.primary, BrandColors.primary);
    expect(theme.colorScheme.onPrimary, BrandColors.dark);
    expect(theme.textButtonTheme.style!.foregroundColor!.resolve({}), BrandColors.dark);
    expect(theme.floatingActionButtonTheme.backgroundColor, BrandColors.primary);
  });

  testWidgets('앱은 브랜드 테마를 쓴다', (tester) async {
    await pumpApp(tester);
    final app = tester.widget<MaterialApp>(find.byType(MaterialApp));
    expect(app.theme!.colorScheme.primary, BrandColors.primary);
  });

  testWidgets('로그인 화면 위쪽에 밝은 배경용 워드마크', (tester) async {
    await pumpApp(tester);
    await openLogin(tester);
    expect(find.byType(Wordmark), findsOneWidget);
    expect(assetOf(tester), Wordmark.lightAsset);
    expect(find.bySemanticsLabel('번개민턴'), findsOneWidget);
    // 워드마크가 입력란보다 위
    expect(
      tester.getTopLeft(find.byType(Wordmark)).dy,
      lessThan(tester.getTopLeft(find.widgetWithText(TextFormField, '이메일')).dy),
    );
  });

  testWidgets('스플래시는 어두운 배경 + 어두운 배경용 워드마크', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: SplashScreen()));
    expect(tester.widget<Scaffold>(find.byType(Scaffold)).backgroundColor, BrandColors.dark);
    expect(assetOf(tester), Wordmark.darkAsset);
  });
}
