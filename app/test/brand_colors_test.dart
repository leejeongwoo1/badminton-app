import 'package:badminton_app/theme/brand_colors.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

void main() {
  test('브랜드 색은 아이콘과 같은 값', () {
    expect(BrandColors.primary, const Color(0xFFFFD400));
    expect(BrandColors.dark, const Color(0xFF14161B));
  });
}
