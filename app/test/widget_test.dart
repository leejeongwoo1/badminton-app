import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'package:badminton_app/main.dart';

void main() {
  testWidgets('FID가 오기 전에는 등록 중, 오면 FID와 수신 메시지를 보여 준다', (tester) async {
    final fid = ValueNotifier<String?>(null);
    final lastMessage = ValueNotifier<String?>(null);
    await tester.pumpWidget(BadmintonApp(fid: fid, lastMessage: lastMessage));

    expect(find.text('FCM 등록 중…'), findsOneWidget);
    expect(find.text('마지막 수신: 없음'), findsOneWidget);

    fid.value = 'test-fid';
    lastMessage.value = '게임 시작 · 3번 코트';
    await tester.pump();

    expect(find.text('FID: test-fid'), findsOneWidget);
    expect(find.byTooltip('FID 복사'), findsOneWidget);
    expect(find.text('마지막 수신: 게임 시작 · 3번 코트'), findsOneWidget);
  });
}
