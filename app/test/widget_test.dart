import 'dart:convert';

import 'package:badminton_app/auth/token_store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

void main() {
  testWidgets('토큰이 없으면 로그인 화면 없이 둘러보기(주변 체육관), 저장된 토큰이 있으면 바로 홈', (tester) async {
    final (guest, _) = await pumpApp(tester);
    expect(isGuestHome(tester), isTrue);
    expect(find.widgetWithText(FilledButton, '로그인'), findsNothing); // 로그인 화면이 아님
    expect(guest.calls, isNot(contains('GET /me/current')));
    expect(guest.requests.every((r) => r.headers['Authorization'] == null), isTrue);

    final (server, _) = await pumpApp(
      tester,
      savedTokens: const Tokens(accessToken: 'a', refreshToken: 'r'),
    );
    expect(isNearbyHome(tester), isTrue);
    expect(server.calls, contains('GET /me/current'));
  });

  testWidgets('회원가입: 입력이 잘못되면 안내하고 서버로 보내지 않는다', (tester) async {
    final (server, _) = await pumpApp(tester);
    await openLogin(tester);
    server.requests.clear();
    await tester.tap(find.text('처음이신가요? 회원가입'));
    await tester.pumpAndSettle();

    await fill(tester, '이메일', 'not-an-email');
    await fill(tester, '비밀번호', 'short');
    await fill(tester, '비밀번호 확인', 'different');
    await fill(tester, '닉네임', 'a');
    await fillBirthYear(tester, '1900');
    await tester.ensureVisible(find.widgetWithText(FilledButton, '가입하기'));
    await tester.tap(find.widgetWithText(FilledButton, '가입하기'));
    await tester.pumpAndSettle();

    expect(find.text('이메일 형식이 올바르지 않아요.'), findsOneWidget);
    expect(find.text('비밀번호는 8~64자로 입력해 주세요.'), findsOneWidget);
    expect(find.text('비밀번호가 서로 달라요.'), findsOneWidget);
    expect(find.text('닉네임은 2~30자로 입력해 주세요.'), findsOneWidget);
    expect(find.textContaining('출생연도를 4자리로 입력해 주세요.'), findsOneWidget);
    expect(find.text('성별을 골라 주세요.'), findsOneWidget);
    expect(find.text('급수를 골라 주세요.'), findsOneWidget);
    expect(server.requests, isEmpty);
  });

  testWidgets('회원가입 → 급수 확인 → 자동 로그인 → 홈, FID를 서버에 등록', (tester) async {
    final (server, store) = await pumpApp(tester);
    await openLogin(tester);
    await tester.tap(find.text('처음이신가요? 회원가입'));
    await tester.pumpAndSettle();

    await fill(tester, '이메일', 'new@test.com');
    await fill(tester, '비밀번호', 'password123');
    await fill(tester, '비밀번호 확인', 'password123');
    await fill(tester, '닉네임', '정우');
    await fillBirthYear(tester);
    await tester.ensureVisible(find.text('C'));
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

    // 가입·로그인 화면이 닫히고, 로그인하려고 누른 내 정보 탭
    expect(find.widgetWithText(AppBar, '내 정보'), findsOneWidget);
    expect(find.text('처음이신가요? 회원가입'), findsNothing);
    expect(server.users['new@test.com'], containsPair('gender', 'MALE'));
    expect(server.users['new@test.com'], containsPair('grade', 'C'));
    expect(server.users['new@test.com'], containsPair('birthYear', 1998));
    expect(server.calls, containsAllInOrder(['POST /auth/signup', 'POST /auth/login']));
    expect(server.calls, contains('PUT /users/me/push-token'));
    final pushRequest = server.requests.firstWhere((r) => r.url.path.endsWith('/push-token'));
    expect(jsonDecode(pushRequest.body), {'fcmToken': 'test-fid'});
    expect(pushRequest.headers['Authorization'], 'Bearer access');
    expect(await store.read(), isNotNull);
  });

  testWidgets('로그인 실패 메시지를 보여 주고, 성공하면 홈 → 로그아웃하면 둘러보기', (tester) async {
    final (server, store) = await pumpApp(tester);
    server.users['a@test.com'] = {'email': 'a@test.com', 'password': 'password123'};

    await openLogin(tester);
    await login(tester, 'a@test.com', 'wrong-password');
    expect(find.text('이메일 또는 비밀번호가 맞지 않아요.'), findsOneWidget);

    await login(tester, 'a@test.com', 'password123');
    expect(find.widgetWithText(AppBar, '내 정보'), findsOneWidget); // 로그인하려고 누른 탭으로
    await tester.tap(tab('주변 체육관'));
    await tester.pumpAndSettle();
    expect(isNearbyHome(tester), isTrue);
    expect(server.calls, contains('PUT /users/me/push-token'));

    await openMyInfo(tester);
    await tester.tap(find.text('로그아웃'));
    await tester.pumpAndSettle();
    expect(isGuestHome(tester), isTrue);
    expect(server.calls, contains('POST /auth/logout'));
    expect(await store.read(), isNull);
  });
}
