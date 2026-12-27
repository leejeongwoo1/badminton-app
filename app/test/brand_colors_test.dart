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

  testWidgets('로그인 화면 위쪽에 밝은 배경용 워드마크', (tester) async {
    await pumpApp(tester);
    expect(find.byType(Wordmark), findsOneWidget);
    expect(assetOf(tester), Wordmark.lightAsset);
    expect(find.bySemanticsLabel('번개민턴'), findsOneWidget);
    // 워드마크가 입력란보다 위
    expect(tester.getTopLeft(find.byType(Wordmark)).dy,
        lessThan(tester.getTopLeft(find.widgetWithText(TextFormField, '이메일')).dy));
  });

  testWidgets('스플래시는 어두운 배경 + 어두운 배경용 워드마크', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: SplashScreen()));
    expect(tester.widget<Scaffold>(find.byType(Scaffold)).backgroundColor, BrandColors.dark);
    expect(assetOf(tester), Wordmark.darkAsset);
  });
}
