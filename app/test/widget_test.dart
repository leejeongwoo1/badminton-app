import 'dart:convert';

import 'package:badminton_app/api/api_client.dart';
import 'package:badminton_app/auth/auth_controller.dart';
import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/main.dart';
import 'package:badminton_app/push/push_token_sync.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:material_ui/material_ui.dart';

http.Response json(int status, Object? body) => http.Response.bytes(
      utf8.encode(body == null ? '' : jsonEncode(body)),
      status,
      headers: {'content-type': 'application/json'},
    );

/// 가짜 서버: 받은 요청을 기록하고, 경로별로 응답한다.
class FakeServer {
  final requests = <http.Request>[];
  final users = <String, Map<String, dynamic>>{}; // email → 가입 정보

  late final client = MockClient((req) async {
    requests.add(req);
    final path = req.url.path.replaceFirst('/api/v1', '');
    final body = req.body.isEmpty ? null : jsonDecode(req.body) as Map<String, dynamic>;
    switch ((req.method, path)) {
      case ('POST', '/auth/signup'):
        if (users.containsKey(body!['email'])) {
          return json(409, {'code': 'DUPLICATE_EMAIL', 'message': '이미 가입된 이메일이에요.'});
        }
        users[body['email'] as String] = body;
        return json(201, {'userId': 1, 'nickname': body['nickname'], 'grade': body['grade'], 'mmr': 1200});
      case ('POST', '/auth/login'):
        final user = users[body!['email']];
        if (user == null || user['password'] != body['password']) {
          return json(401, {'code': 'INVALID_CREDENTIALS', 'message': '이메일 또는 비밀번호가 맞지 않아요.'});
        }
        return json(200, {'accessToken': 'access', 'refreshToken': 'refresh'});
      case ('GET', '/me/current'):
        return json(200, {'checkIn': null, 'queue': null, 'game': null, 'pendingResultGameId': null});
      case ('PUT', '/users/me/push-token'):
      case ('POST', '/auth/logout'):
        return json(204, null);
    }
    return json(404, {'code': 'NOT_FOUND', 'message': '없음'});
  });

  List<String> get calls => [for (final r in requests) '${r.method} ${r.url.path.replaceFirst('/api/v1', '')}'];
}

Future<(FakeServer, MemoryTokenStore)> pumpApp(WidgetTester tester, {Tokens? savedTokens}) async {
  final server = FakeServer();
  final store = MemoryTokenStore(savedTokens);
  final api = ApiClient(httpClient: server.client, baseUrl: 'http://test/api/v1', tokenStore: store);
  final auth = AuthController(api: api, tokenStore: store);
  await auth.init();
  final fid = ValueNotifier<String?>('test-fid');
  PushTokenSync(auth: auth, fid: fid, api: api);
  await tester.pumpWidget(BadmintonApp(auth: auth, api: api, fid: fid, lastMessage: ValueNotifier(null)));
  await tester.pumpAndSettle();
  return (server, store);
}

Future<void> fill(WidgetTester tester, String label, String text) =>
    tester.enterText(find.widgetWithText(TextFormField, label), text);

void main() {
  testWidgets('토큰이 없으면 로그인 화면, 저장된 토큰이 있으면 바로 홈', (tester) async {
    await pumpApp(tester);
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);

    await pumpApp(tester, savedTokens: const Tokens(accessToken: 'a', refreshToken: 'r'));
    expect(find.text('체크인하지 않았어요.'), findsOneWidget);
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

    expect(find.text('체크인하지 않았어요.'), findsOneWidget);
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
    expect(find.text('체크인하지 않았어요.'), findsOneWidget);
    expect(server.calls, contains('PUT /users/me/push-token'));

    await tester.tap(find.text('로그아웃'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);
    expect(server.calls, contains('POST /auth/logout'));
    expect(await store.read(), isNull);
  });
}
