import 'dart:convert';

import 'package:badminton_app/auth/token_store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'a', refreshToken: 'r');

Future<void> openDeleteScreen(WidgetTester tester) async {
  await tester.tap(find.byTooltip('메뉴'));
  await tester.pumpAndSettle();
  await tester.tap(find.text('회원 탈퇴'));
  await tester.pumpAndSettle();
}

FilledButton deleteButton(WidgetTester tester) =>
    tester.widget<FilledButton>(find.widgetWithText(FilledButton, '탈퇴하기'));

void main() {
  testWidgets('회원 탈퇴: 확인란을 체크해야 버튼이 켜지고, 비밀번호가 틀리면 안내 → 맞으면 로그인 화면으로', (tester) async {
    final (server, store) = await pumpApp(tester, savedTokens: loggedIn);
    await openDeleteScreen(tester);

    expect(find.text('삭제되는 정보'), findsOneWidget);
    expect(deleteButton(tester).onPressed, isNull); // 확인란 체크 전

    await tester.tap(find.text('위 내용을 확인했고, 탈퇴합니다.'));
    await tester.pumpAndSettle();
    expect(deleteButton(tester).onPressed, isNotNull);

    await fill(tester, '비밀번호 확인', 'wrong');
    await tester.tap(find.widgetWithText(FilledButton, '탈퇴하기'));
    await tester.pumpAndSettle();
    expect(find.text('비밀번호가 맞지 않아요.'), findsOneWidget);
    expect(await store.read(), isNotNull); // 아직 로그인 상태

    await fill(tester, '비밀번호 확인', 'password123');
    await tester.tap(find.widgetWithText(FilledButton, '탈퇴하기'));
    await tester.pumpAndSettle();

    final request = server.requests.lastWhere((r) => r.method == 'DELETE' && r.url.path.endsWith('/users/me'));
    expect(jsonDecode(request.body), {'password': 'password123'});
    expect(await store.read(), isNull);
    // 탈퇴 화면은 닫히고 로그인 화면에 안내
    expect(find.text('회원 탈퇴'), findsNothing);
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);
    expect(find.text('탈퇴했어요. 그동안 이용해 주셔서 감사합니다.'), findsOneWidget);
  });

  testWidgets('비밀번호를 비우면 서버로 보내지 않는다', (tester) async {
    final (server, _) = await pumpApp(tester, savedTokens: loggedIn);
    await openDeleteScreen(tester);
    await tester.tap(find.text('위 내용을 확인했고, 탈퇴합니다.'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '탈퇴하기'));
    await tester.pumpAndSettle();

    expect(find.text('비밀번호를 입력해 주세요.'), findsOneWidget);
    expect(server.calls, isNot(contains('DELETE /users/me')));
  });

  testWidgets('체크인 중이면 서버 안내를 보여 주고 로그인 상태 유지', (tester) async {
    final server = FakeServer()
      ..gyms = [gymJson(1, '테스트체육관', distanceM: 10, courts: 2)]
      ..checkedInGym = gymJson(1, '테스트체육관', distanceM: 10, courts: 2);
    final (_, store) = await pumpApp(tester, savedTokens: loggedIn, server: server);
    await openDeleteScreen(tester);
    await tester.tap(find.text('위 내용을 확인했고, 탈퇴합니다.'));
    await tester.pumpAndSettle();
    await fill(tester, '비밀번호 확인', 'password123');
    await tester.tap(find.widgetWithText(FilledButton, '탈퇴하기'));
    await tester.pumpAndSettle();

    expect(find.text('체크아웃한 뒤에 탈퇴할 수 있어요.'), findsOneWidget);
    expect(await store.read(), isNotNull);
  });
}
