import 'dart:convert';

import 'package:badminton_app/auth/token_store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

void main() {
  testWidgets('토큰이 없으면 로그인 화면, 저장된 토큰이 있으면 바로 홈', (tester) async {
    await pumpApp(tester);
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);

    await pumpApp(
      tester,
      savedTokens: const Tokens(accessToken: 'a', refreshToken: 'r'),
    );
    expect(find.text('체육관 찾기'), findsOneWidget);
  });

  testWidgets('회원가입: 입력이 잘못되면 안내하고 서버로 보내지 않는다', (tester) async {
    final (server, _) = await pumpApp(tester);
    await tester.tap(find.text('처음이신가요? 회원가입'));
    await tester.pumpAndSettle();

    await fill(tester, '이메일', 'not-an-email');
    await fill(tester, '비밀번호', 'short');
    await fill(tester, '비밀번호 확인', 'different');
    await fill(tester, '닉네임', 'a');
    await tester.ensureVisible(find.widgetWithText(FilledButton, '가입하기'));
    await tester.tap(find.widgetWithText(FilledButton, '가입하기'));
    await tester.pumpAndSettle();

    expect(find.text('이메일 형식이 올바르지 않아요.'), findsOneWidget);
    expect(find.text('비밀번호는 8~64자로 입력해 주세요.'), findsOneWidget);
    expect(find.text('비밀번호가 서로 달라요.'), findsOneWidget);
    expect(find.text('닉네임은 2~30자로 입력해 주세요.'), findsOneWidget);
    expect(find.text('성별을 골라 주세요.'), findsOneWidget);
    expect(find.text('급수를 골라 주세요.'), findsOneWidget);
    expect(server.requests, isEmpty);
  });

  testWidgets('회원가입 → 급수 확인 → 자동 로그인 → 홈, FID를 서버에 등록', (tester) async {
    final (server, store) = await pumpApp(tester);
    await tester.tap(find.text('처음이신가요? 회원가입'));
    await tester.pumpAndSettle();

    await fill(tester, '이메일', 'new@test.com');
    await fill(tester, '비밀번호', 'password123');
    await fill(tester, '비밀번호 확인', 'password123');
    await fill(tester, '닉네임', '정우');
    await tester.tap(find.text('남성'));
    await tester.tap(find.text('C'));
    await tester.pumpAndSettle();
    expect(find.text('시작 MMR 1200. 이후에는 경기 결과로만 바뀌어요.'), findsOneWidget);

    await tester.ensureVisible(find.widgetWithText(FilledButton, '가입하기'));
    await tester.tap(find.widgetWithText(FilledButton, '가입하기'));
    await tester.pumpAndSettle();
    expect(find.textContaining('급수는 가입 후 바꿀 수 없어요.'), findsOneWidget);
    await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('가입하기')));
    await tester.pumpAndSettle();

    expect(find.text('체육관 찾기'), findsOneWidget);
    expect(server.users['new@test.com'], containsPair('gender', 'MALE'));
    expect(server.users['new@test.com'], containsPair('grade', 'C'));
    expect(server.calls, containsAllInOrder(['POST /auth/signup', 'POST /auth/login']));
    expect(server.calls, contains('PUT /users/me/push-token'));
    final pushRequest = server.requests.firstWhere((r) => r.url.path.endsWith('/push-token'));
    expect(jsonDecode(pushRequest.body), {'fcmToken': 'test-fid'});
    expect(pushRequest.headers['Authorization'], 'Bearer access');
    expect(await store.read(), isNotNull);
  });

  testWidgets('로그인 실패 메시지를 보여 주고, 성공하면 홈 → 로그아웃하면 로그인 화면', (tester) async {
    final (server, store) = await pumpApp(tester);
    server.users['a@test.com'] = {'email': 'a@test.com', 'password': 'password123'};

    await fill(tester, '이메일', 'a@test.com');
    await fill(tester, '비밀번호', 'wrong-password');
    await tester.tap(find.widgetWithText(FilledButton, '로그인'));
    await tester.pumpAndSettle();
    expect(find.text('이메일 또는 비밀번호가 맞지 않아요.'), findsOneWidget);

    await fill(tester, '비밀번호', 'password123');
    await tester.tap(find.widgetWithText(FilledButton, '로그인'));
    await tester.pumpAndSettle();
    expect(find.text('체육관 찾기'), findsOneWidget);
    expect(server.calls, contains('PUT /users/me/push-token'));

    await tester.tap(find.byTooltip('메뉴'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('로그아웃'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);
    expect(server.calls, contains('POST /auth/logout'));
    expect(await store.read(), isNull);
  });
}
