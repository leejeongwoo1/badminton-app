import 'package:badminton_app/auth/token_store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'a', refreshToken: 'r');

FakeServer adminServer() => FakeServer()
  ..me['role'] = 'ADMIN'
  ..applications.addAll([applicationJson(7, '신청체육관'), applicationJson(8, '두번째체육관')]);

Future<void> openApprovals(WidgetTester tester) async {
  await openMyInfo(tester);
  await tester.tap(find.text('체육관 승인'));
  await tester.pumpAndSettle();
}

Future<void> openApplication(WidgetTester tester, String name) async {
  await tester.tap(find.text(name));
  await tester.pumpAndSettle();
}

void main() {
  testWidgets('일반 사용자: 내 정보에 체육관 승인 메뉴가 없고, 내가 신청한 체육관의 상태·반려 사유가 보인다', (tester) async {
    final server = FakeServer()
      ..myGyms.addAll([
        {'gymId': 2, 'name': '반려된체육관', 'address': '주소2', 'status': 'REJECTED', 'rejectReason': '대표번호 연결 안 됨'},
        {'gymId': 1, 'name': '대기체육관', 'address': '주소1', 'status': 'PENDING', 'rejectReason': null},
      ]);
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await openMyInfo(tester);

    expect(find.text('나'), findsOneWidget); // 닉네임
    expect(find.textContaining('MMR 1200'), findsOneWidget);
    expect(find.text('체육관 승인'), findsNothing);
    expect(find.text('승인 대기'), findsOneWidget);
    expect(find.text('반려됨'), findsOneWidget);
    expect(find.textContaining('반려 사유: 대표번호 연결 안 됨'), findsOneWidget);
    expect(server.calls, isNot(contains('GET /admin/gyms')));
  });

  testWidgets('운영자: 내 정보 → 체육관 승인 → 대기 목록 → 상세(정보, 대표번호 누르면 전화) → 승인', (tester) async {
    final server = adminServer();
    final dialed = <String>[];
    await pumpApp(tester, savedTokens: loggedIn, server: server, dialed: dialed);
    await openApprovals(tester);

    expect(find.text('승인 대기 2건'), findsOneWidget);
    expect(find.text('신청체육관'), findsOneWidget);
    expect(find.text('두번째체육관'), findsOneWidget);

    await openApplication(tester, '신청체육관');
    expect(find.text('031-123-4567'), findsOneWidget);
    expect(find.text('06:00~22:00'), findsOneWidget);
    expect(find.text('4면'), findsOneWidget);
    expect(find.text('신청자', skipOffstage: false), findsWidgets); // 아래쪽 정보 (스크롤해야 보일 수 있음)
    await tester.tap(find.byTooltip('전화 걸기'));
    expect(dialed, ['031-123-4567']);

    await tester.tap(find.widgetWithText(FilledButton, '승인'));
    await tester.pumpAndSettle();
    expect(find.text('승인할까요?'), findsOneWidget);
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('승인')));
    await tester.pumpAndSettle();

    expect(server.calls, contains('POST /admin/gyms/7/approve'));
    expect(find.text('승인했어요. 신청자에게 알렸어요.'), findsOneWidget);
    // 목록으로 돌아와 다시 읽음 → 처리한 신청은 빠짐
    expect(find.text('승인 대기 1건'), findsOneWidget);
    expect(find.text('신청체육관'), findsNothing);
  });

  testWidgets('반려: 사유가 없으면 보내지 않고, 입력하면 사유와 함께 보낸다', (tester) async {
    final server = adminServer();
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await openApprovals(tester);
    await openApplication(tester, '신청체육관');

    await tester.tap(find.widgetWithText(OutlinedButton, '반려'));
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.widgetWithText(FilledButton, '반려')));
    await tester.pumpAndSettle();
    expect(find.text('사유를 입력해 주세요.'), findsOneWidget);
    expect(server.calls.where((c) => c.contains('/reject')), isEmpty);

    await tester.enterText(
      find.descendant(of: find.byType(AlertDialog), matching: find.byType(TextField)),
      '  주소가 달라요  ',
    );
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.widgetWithText(FilledButton, '반려')));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /admin/gyms/7/reject'), {'reason': '주소가 달라요'});
    expect(find.text('반려했어요. 신청자에게 사유를 알렸어요.'), findsOneWidget);
    expect(find.text('신청체육관'), findsNothing);
  });

  testWidgets('이미 처리된 신청이면(409) 서버 안내를 보여 주고 상세에 머문다', (tester) async {
    final server = adminServer()..reviewError = {'code': 'GYM_NOT_PENDING', 'message': '이미 처리된 신청이에요.'};
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await openApprovals(tester);
    await openApplication(tester, '신청체육관');

    await tester.tap(find.widgetWithText(FilledButton, '승인'));
    await tester.pumpAndSettle();
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('승인')));
    await tester.pumpAndSettle();

    expect(find.text('이미 처리된 신청이에요.'), findsOneWidget);
    expect(find.widgetWithText(AppBar, '신청체육관'), findsOneWidget);
  });

  testWidgets('대표번호가 없는 옛 체육관은 "없음", 전화 버튼 없음', (tester) async {
    final server = FakeServer()
      ..me['role'] = 'ADMIN'
      ..applications.add(applicationJson(9, '번호없는체육관', phone: null));
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await openApprovals(tester);
    await openApplication(tester, '번호없는체육관');
    expect(find.text('없음'), findsOneWidget);
    expect(find.byTooltip('전화 걸기'), findsNothing);
  });
}
