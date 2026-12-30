import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/match/match_api.dart';
import 'package:badminton_app/match/mode_preference.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'access', refreshToken: 'refresh');

/// 나(userId 1)는 B팀. A팀 = 철수·영수, B팀 = 나·민수
Map<String, dynamic> gameJson({
  int id = 301,
  String status = 'IN_PROGRESS',
  int? court = 2,
  Duration startedAgo = const Duration(minutes: 5),
  List<Map<String, dynamic>> submissions = const [],
  int? teamAScore,
  int? teamBScore,
  bool confirmed = false,
}) {
  Map<String, dynamic> p(int id, String name, int before, int after) => {
    'userId': id,
    'nickname': name,
    'noShow': false,
    'mmrBefore': confirmed ? before : null,
    'mmrAfter': confirmed ? after : null,
  };
  return {
    'gameId': id,
    'mode': 'MEN_DOUBLES',
    'status': status,
    'courtNumber': court,
    'startedAt': court == null ? null : DateTime.now().toUtc().subtract(startedAgo).toIso8601String(),
    'endedAt': null,
    'resultDeadline': status == 'COLLECTING_SCORES' || status == 'DISPUTED'
        ? DateTime.now().toUtc().add(const Duration(minutes: 7, seconds: 30)).toIso8601String()
        : null,
    'teamAScore': teamAScore,
    'teamBScore': teamBScore,
    'teamA': [p(2, '철수', 1200, 1184), p(3, '영수', 1200, 1184)],
    'teamB': [p(1, '나', 1200, 1216), p(4, '민수', 1200, 1216)],
    'submissions': [...submissions],
  };
}

Map<String, dynamic> submission(int userId, int a, int b) => {
  'userId': userId,
  'teamAScore': a,
  'teamBScore': b,
  'updatedAt': '2026-12-24T02:00:00Z',
};

FakeServer checkedIn({String status = 'RESTING'}) => FakeServer()
  ..gyms = [gymJson(1, '우리체육관', distanceM: 100)]
  ..checkedInGym = gymJson(1, '우리체육관', distanceM: 100)
  ..status = status;

/// 진행 중인 게임 301에 참가 중
FakeServer playing({Duration startedAgo = const Duration(minutes: 5)}) {
  final server = checkedIn(status: 'PLAYING');
  server.games[301] = gameJson(startedAgo: startedAgo);
  server.game = server.games[301];
  return server;
}

Finder chip(String label) => find.widgetWithText(FilterChip, label);

/// 대기 중 화면은 진행 표시가 계속 움직여 pumpAndSettle이 끝나지 않으므로 몇 프레임만 넘긴다
Future<void> settle(WidgetTester tester) async {
  for (var i = 0; i < 5; i++) {
    await tester.pump(const Duration(milliseconds: 100));
  }
}

bool selected(WidgetTester tester, String label) => tester.widget<FilterChip>(chip(label)).selected;

void main() {
  testWidgets('성별에 맞는 모드만 보이고 처음엔 전부 켜짐 → 하나 끄고 매칭 시작 → 대기 중 → 취소', (tester) async {
    final server = checkedIn();
    final modes = MemoryModePreference();
    await pumpApp(tester, savedTokens: loggedIn, server: server, modes: modes);

    expect(find.text('휴식 중'), findsOneWidget);
    expect(find.text('MMR 1200'), findsOneWidget);
    expect(chip('여복'), findsNothing); // 남자
    expect([selected(tester, '남복'), selected(tester, '혼복'), selected(tester, '성별 무관')], [true, true, true]);

    await tester.tap(chip('혼복'));
    await tester.pump();
    await tester.tap(find.widgetWithText(FilledButton, '매칭 시작'));
    await settle(tester);

    expect(server.lastBody('POST /queue'), {
      'modes': ['MEN_DOUBLES', 'ANY'],
    });
    expect(await modes.load(), {GameMode.menDoubles, GameMode.any}); // 다음에도 이대로
    expect(find.text('매칭 상대를 찾는 중'), findsOneWidget);
    expect(find.textContaining(RegExp(r'^03:\d\d$')), findsOneWidget); // 대기 타이머 mm:ss
    expect(find.text('대기 시간 · 남복, 성별 무관'), findsOneWidget);

    await tester.tap(find.widgetWithText(OutlinedButton, '매칭 취소'));
    await settle(tester);
    expect(server.calls, contains('DELETE /queue/current'));
    expect(find.text('휴식 중'), findsOneWidget);
  });

  testWidgets('지난번 고른 모드를 기억해 켜 두고, 모두 끄면 매칭을 시작할 수 없다 (여자는 여복이 보임)', (tester) async {
    final server = checkedIn()..me = {...FakeServer().me, 'gender': 'FEMALE'};
    await pumpApp(tester, savedTokens: loggedIn, server: server, modes: MemoryModePreference({GameMode.any}));

    expect(chip('남복'), findsNothing);
    expect([selected(tester, '여복'), selected(tester, '혼복'), selected(tester, '성별 무관')], [false, false, true]);

    await tester.tap(chip('성별 무관'));
    await tester.pump();
    final button = tester.widget<FilledButton>(find.widgetWithText(FilledButton, '모드를 하나 이상 골라 주세요'));
    expect(button.onPressed, isNull);
  });

  testWidgets('푸시를 받으면 다시 읽어 화면이 바뀐다: 대기 중 → 매칭됨(코트 대기, 팀 표시)', (tester) async {
    final server = checkedIn(status: 'QUEUED')
      ..queue = {
        'queueEntryId': 1,
        'modes': ['ANY'],
        'enqueuedAt': DateTime.now().toUtc().toIso8601String(),
      };
    final push = ValueNotifier<String?>(null);
    await pumpApp(tester, savedTokens: loggedIn, server: server, lastMessage: push, settle: false);
    expect(find.textContaining(RegExp(r'^00:0\d$')), findsOneWidget);
    expect(find.text('대기 시간 · 성별 무관'), findsOneWidget);

    server
      ..status = 'MATCHED'
      ..queue = null
      ..game = gameJson(status: 'WAITING_COURT', court: null);
    push.value = '매칭 완료 · 매칭됐어요! 코트가 비면 알려드릴게요';
    await settle(tester);

    expect(find.text('매칭됐어요!'), findsOneWidget);
    expect(find.text('우리 팀'), findsOneWidget);
    expect(find.text('민수'), findsOneWidget);
    expect(find.text('철수'), findsOneWidget);
  });

  testWidgets('게임 중: 코트·팀 표시, 체크아웃 막힘 → 점수 입력(우리 팀 기준)하면 A/B팀 점수로 보내고 결과 확인 중으로', (tester) async {
    final server = playing();
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('2번 코트에서 게임 중'), findsOneWidget);
    expect(find.text('남복 · 5분째'), findsOneWidget);
    expect(tester.widget<OutlinedButton>(find.widgetWithText(OutlinedButton, '게임 중에는 나갈 수 없어요')).onPressed, isNull);

    await tester.tap(find.widgetWithText(FilledButton, '게임 끝 · 점수 입력'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, '우리 팀 (나·민수)'), '21');
    await tester.enterText(find.widgetWithText(TextField, '상대 팀 (철수·영수)'), '18');
    await tester.tap(find.widgetWithText(FilledButton, '제출'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /games/301/scores'), {'teamAScore': 18, 'teamBScore': 21}); // 나는 B팀
    expect(find.text('휴식 중'), findsOneWidget); // 점수를 내면 바로 다음 매칭 가능
    expect(find.text('다른 참가자 확인 중 · 8분 남음'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, '내 점수 수정'), findsOneWidget);
  });

  testWidgets('점수 규칙에 안 맞으면 창을 닫지 않고 서버 메시지를 보여 준다', (tester) async {
    final server = playing()..scoreError = {'code': 'INVALID_SCORE', 'message': '점수가 배드민턴 규칙에 맞지 않아요.'};
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    await tester.tap(find.widgetWithText(FilledButton, '게임 끝 · 점수 입력'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, '우리 팀 (나·민수)'), '21');
    await tester.enterText(find.widgetWithText(TextField, '상대 팀 (철수·영수)'), '20');
    await tester.tap(find.widgetWithText(FilledButton, '제출'));
    await tester.pumpAndSettle();

    expect(find.text('점수가 배드민턴 규칙에 맞지 않아요.'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, '제출'), findsOneWidget);
  });

  testWidgets('불참 신고는 시작 3분 전엔 막힌다', (tester) async {
    await pumpApp(
      tester,
      savedTokens: loggedIn,
      server: playing(startedAgo: const Duration(minutes: 1)),
    );
    expect(tester.widget<TextButton>(find.widgetWithText(TextButton, '불참 신고 (시작 3분 뒤부터)')).onPressed, isNull);
  });

  testWidgets('불참 신고: 3~10분 사이엔 안 온 사람을 골라 신고 → 나는 다시 대기', (tester) async {
    final server = playing();
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await tester.tap(find.widgetWithText(TextButton, '안 온 사람이 있어요 (불참 신고)'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(CheckboxListTile, '나'), findsNothing); // 본인은 신고 못 함
    await tester.tap(find.widgetWithText(CheckboxListTile, '철수'));
    await tester.pump();
    await tester.tap(find.widgetWithText(FilledButton, '신고'));
    await settle(tester);

    expect(server.lastBody('POST /games/301/no-shows'), {
      'userIds': [2],
    });
    expect(find.text('매칭 상대를 찾는 중'), findsOneWidget); // 나머지는 다시 대기
  });

  testWidgets('다른 사람이 먼저 점수를 냈으면: 그 점수를 보여 주고, 같은 점수가 미리 채워진 채로 제출', (tester) async {
    final server = checkedIn(status: 'AWAITING_RESULT')
      ..pendingResultGameId = 301
      ..games[301] = gameJson(status: 'COLLECTING_SCORES', submissions: [submission(2, 21, 15)]);
    server.game = server.games[301];
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('게임이 끝났어요'), findsOneWidget);
    expect(find.text('점수를 입력해 주세요 · 8분 남음'), findsOneWidget);
    expect(find.text('15 : 21'), findsOneWidget); // 철수가 낸 점수, 우리 팀 기준

    await tester.tap(find.widgetWithText(FilledButton, '점수 입력'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(TextField, '15'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilledButton, '제출'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /games/301/scores'), {'teamAScore': 21, 'teamBScore': 15});
    expect(find.text('휴식 중'), findsOneWidget);
  });

  testWidgets('점수가 다르면(불일치): 모두의 점수를 보여 주고 내 점수를 PUT으로 수정', (tester) async {
    final server = checkedIn()
      ..lastGame = {'gameId': 301, 'status': 'DISPUTED'}
      ..games[301] = gameJson(status: 'DISPUTED', submissions: [submission(2, 21, 15), submission(1, 15, 21)]);
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('점수가 서로 달라요 · 8분 남음'), findsOneWidget);
    expect(find.text('15 : 21'), findsOneWidget); // 철수
    expect(find.text('21 : 15'), findsOneWidget); // 나

    await tester.ensureVisible(find.widgetWithText(FilledButton, '내 점수 수정'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '내 점수 수정'));
    await tester.pumpAndSettle();
    await tester.enterText(find.widgetWithText(TextField, '우리 팀 (나·민수)'), '15');
    await tester.enterText(find.widgetWithText(TextField, '상대 팀 (철수·영수)'), '21');
    await tester.tap(find.widgetWithText(FilledButton, '제출'));
    await tester.pumpAndSettle();

    expect(server.lastBody('PUT /games/301/scores/me'), {'teamAScore': 21, 'teamBScore': 15});
    expect(server.calls, isNot(contains('POST /games/301/scores')));
  });

  testWidgets('확정된 지난 게임: 우리 팀 기준 점수와 승패, MMR 변화', (tester) async {
    final server = checkedIn()
      ..lastGame = {'gameId': 301, 'status': 'CONFIRMED'}
      ..games[301] = gameJson(status: 'CONFIRMED', teamAScore: 18, teamBScore: 21, confirmed: true);
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('21 : 18 승리!'), findsOneWidget);
    expect(find.text('MMR 1200 → 1216 (+16)'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, '내 점수 수정'), findsNothing);
  });

  testWidgets('홈을 불러오지 못하면(계정이 없어짐 등) 에러 화면에서 로그아웃할 수 있다', (tester) async {
    final server = checkedIn()..meError = {'code': 'USER_NOT_FOUND', 'message': '사용자를 찾을 수 없어요.'};
    final (_, store) = await pumpApp(tester, savedTokens: loggedIn, server: server);
    // 주변 체육관은 그대로 볼 수 있고, 내 게임 탭에서 에러와 로그아웃
    expect(isNearbyHome(tester), isTrue);
    await tester.tap(tab('내 게임'));
    await tester.pumpAndSettle();

    expect(find.text('사용자를 찾을 수 없어요.'), findsOneWidget);
    await tester.tap(find.widgetWithText(TextButton, '로그아웃'));
    await tester.pumpAndSettle();

    expect(server.calls, contains('POST /auth/logout'));
    expect(await store.read(), isNull);
    expect(isGuestHome(tester), isTrue);
  });
}
