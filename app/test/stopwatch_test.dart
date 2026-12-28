import 'package:badminton_app/match/game_widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

void main() {
  test('대기 타이머는 mm:ss, 1시간 넘으면 h:mm:ss', () {
    expect(stopwatchLabel(Duration.zero), '00:00');
    expect(stopwatchLabel(const Duration(minutes: 2, seconds: 37)), '02:37');
    expect(stopwatchLabel(const Duration(hours: 1, minutes: 2, seconds: 3)), '1:02:03');
    expect(stopwatchLabel(const Duration(seconds: -5)), '00:00'); // 기기 시계가 서버보다 느려도
  });

  testWidgets('1초마다 다시 그린다', (tester) async {
    final since = DateTime.now().subtract(const Duration(seconds: 5));
    await tester.pumpWidget(
      MaterialApp(
        home: StopwatchText(since: since, tick: const Duration(seconds: 1)),
      ),
    );
    final first = tester.widget<Text>(find.byType(Text)).data;
    await tester.runAsync(() => Future<void>.delayed(const Duration(milliseconds: 1100)));
    await tester.pump(const Duration(seconds: 1));
    final later = tester.widget<Text>(find.byType(Text)).data;
    expect(first, matches(RegExp(r'^00:0[5-6]$')));
    expect(later, isNot(first));
  });
}
