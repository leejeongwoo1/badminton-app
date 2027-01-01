import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/match/match_api.dart';
import 'package:badminton_app/match/mode_preference.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'access', refreshToken: 'refresh');

/// 나(userId 1)는 B팀. A팀 = 철수·영수, B팀 = 나·민수. [results]는 userId → 'WIN'/'LOSS' (고른 결과)
Map<String, dynamic> gameJson({
  int id = 301,
  String status = 'IN_PROGRESS',
  int? court = 2,
  Duration startedAgo = const Duration(minutes: 5),
  Map<int, String> results = const {},
  String? winnerTeam,
  bool confirmed = false,
  Set<int>? teamConfirmed,
}) {
  // 팀 확인 중이면 나(1) 말고 3명은 숨김, teamConfirmed = 확인한 사람 (기본: 확인 중이면 아무도, 아니면 모두)
  final hidden = status == 'CONFIRMING';
  final confirmedIds = teamConfirmed ?? (hidden ? <int>{} : {1, 2, 3, 4});
  Map<String, dynamic> p(int id, String name, int before, int after) => {
    'userId': hidden && id != 1 ? null : id,
    'nickname': hidden && id != 1 ? null : name,
    'grade': hidden && id != 1 ? null : (id == 2 ? 'B' : 'C'),
    'teamConfirmed': confirmedIds.contains(id),
    'noShow': false,
    'result': results[id],
    'mmrBefore': confirmed ? before : null,
    'mmrAfter': confirmed ? after : null,
  };
  final started = DateTime.now().toUtc().subtract(startedAgo);
  final ended = const {'CONFIRMING', 'WAITING_COURT', 'IN_PROGRESS'}.contains(status)
      ? null
      : started.add(const Duration(minutes: 3));
  return {
    'gameId': id,
    'mode': 'MEN_DOUBLES',
    'status': status,
    'courtNumber': court,
    'startedAt': court == null ? null : started.toIso8601String(),
    'confirmDeadline': hidden ? DateTime.now().toUtc().add(const Duration(minutes: 2)).toIso8601String() : null,
    'endedAt': ended?.toIso8601String(),
    'resultDeadline': status == 'ENDED' ? ended!.add(const Duration(minutes: 10)).toIso8601String() : null,
    'winnerTeam': winnerTeam,
    'teamA': [p(2, '철수', 1200, 1184), p(3, '영수', 1200, 1184)],
    'teamB': [p(1, '나', 1200, 1216), p(4, '민수', 1200, 1216)],
  };
}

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

  testWidgets('푸시를 받으면 다시 읽어 화면이 바뀐다: 대기 중 → 팀 확정(팀원 숨김)', (tester) async {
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
      ..game = gameJson(status: 'CONFIRMING', court: null);
    push.value = '팀 확정 · 팀이 정해졌어요! 3분 안에 확인해 주세요';
    await settle(tester);

    expect(find.text('확인해 주세요'), findsOneWidget);
    expect(find.text('우리 팀 · 남자 복식'), findsOneWidget);
    expect(find.text('나 (나)'), findsOneWidget);
    expect(find.text('팀원'), findsOneWidget);
    expect(find.text('상대'), findsNWidgets(2));
    expect(find.text('민수'), findsNothing); // 확인 전에는 이름을 숨긴다
    expect(find.text('0/4명 확인'), findsOneWidget);
    expect(find.text('확인했어요'), findsOneWidget);
  });

  group('매칭 3 팀 확인', () {
    FakeServer confirming({Set<int> confirmed = const {}}) {
      final server = checkedIn(status: 'MATCHED');
      server.games[301] = gameJson(status: 'CONFIRMING', court: null, teamConfirmed: confirmed);
      server.game = server.games[301];
      return server;
    }

    testWidgets('① 확인했어요 → 서버에 확인 → ② n/4명 확인했어요 (버튼 없음)', (tester) async {
      final server = confirming(confirmed: {2, 3});
      await pumpApp(tester, savedTokens: loggedIn, server: server);
      expect(find.text('2/4명 확인'), findsOneWidget);

      await tester.tap(find.text('확인했어요'));
      await tester.pumpAndSettle();

      expect(server.calls, contains('POST /games/301/confirm'));
      expect(find.text('3/4명 확인했어요'), findsOneWidget);
      expect(find.text('나는 확인했어요'), findsOneWidget);
      expect(find.text('확인했어요'), findsNothing);
      expect(find.text('이번엔 빠질게요'), findsNothing);
    });

    testWidgets('① 이번엔 빠질게요 → 확인 창 → 빠지면 휴식으로', (tester) async {
      final server = confirming();
      await pumpApp(tester, savedTokens: loggedIn, server: server);

      await tester.tap(find.text('이번엔 빠질게요'));
      await tester.pumpAndSettle();
      expect(find.text('이번엔 빠질까요?'), findsOneWidget);
      await tester.tap(find.text('빠지기'));
      await tester.pumpAndSettle();

      expect(server.calls, contains('POST /games/301/leave'));
      expect(find.text('휴식 중'), findsOneWidget);
    });

    testWidgets('③ 4명 확인: 이름·급수 공개, 코트 기다리는 팀 목록에 우리 팀, 내 앞 n팀, ⋯ 팀에서 빠지기', (tester) async {
      final server = checkedIn(status: 'MATCHED');
      server.games[301] = gameJson(status: 'WAITING_COURT', court: null);
      server.game = server.games[301];
      server.waitingTeams = [
        waitingTeamJson(200, 'MIXED_DOUBLES', ['강태호', '오준서'], ['서지훈', '한도윤']),
        waitingTeamJson(301, 'MEN_DOUBLES', ['철수', '영수'], ['나', '민수']),
        waitingTeamJson(302, 'ANY', ['송하윤', '이서진'], ['김채원', '박예린']),
      ];
      await pumpApp(tester, savedTokens: loggedIn, server: server);

      expect(find.text('코트가 비면 바로 들어가요'), findsOneWidget);
      expect(find.text('2 · 우리 팀 · 남자 복식'), findsOneWidget);
      expect(find.text('민수'), findsOneWidget);
      expect(find.text('철수'), findsOneWidget);
      expect(find.text('강태호·오준서 vs 서지훈·한도윤'), findsOneWidget);
      expect(find.text('송하윤·이서진 vs 김채원·박예린'), findsOneWidget);
      expect(find.text('총 3팀'), findsOneWidget);
      expect(find.text('확인했어요'), findsNothing);

      await tester.tap(find.byTooltip('더 보기'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('팀에서 빠지기'));
      await tester.pumpAndSettle();
      expect(find.text('팀에서 빠질까요?'), findsOneWidget);
      await tester.tap(find.text('빠지기'));
      await tester.pumpAndSettle();

      expect(server.calls, contains('POST /games/301/leave'));
      expect(find.text('휴식 중'), findsOneWidget);
    });

    testWidgets('②→③ 4명이 다 확인하면 약 3초 전환 후 이름 공개·목록으로', (tester) async {
      final server = confirming(confirmed: {1, 2, 3});
      final push = ValueNotifier<String?>(null);
      await pumpApp(tester, savedTokens: loggedIn, server: server, lastMessage: push);
      expect(find.text('3/4명 확인했어요'), findsOneWidget);

      server.games[301] = gameJson(status: 'WAITING_COURT', court: null);
      server.game = server.games[301];
      server.waitingTeams = [
        waitingTeamJson(301, 'MEN_DOUBLES', ['철수', '영수'], ['나', '민수']),
      ];
      push.value = '코트 대기 · 4명 모두 확인했어요! 코트가 비면 바로 알려드릴게요';
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));
      expect(find.text('코트가 비면 바로 들어가요'), findsNothing); // 아직 전환 중

      await tester.pump(const Duration(seconds: 3));
      await tester.pumpAndSettle();
      expect(find.text('코트가 비면 바로 들어가요'), findsOneWidget);
      expect(find.text('1 · 우리 팀 · 남자 복식'), findsOneWidget);
      expect(find.text('민수'), findsOneWidget);
    });

    testWidgets('동작 줄이기면 전환 없이 바로 ③', (tester) async {
      tester.platformDispatcher.accessibilityFeaturesTestValue = const FakeAccessibilityFeatures(
        disableAnimations: true,
      );
      addTearDown(tester.platformDispatcher.clearAccessibilityFeaturesTestValue);
      final server = confirming(confirmed: {1, 2, 3});
      final push = ValueNotifier<String?>(null);
      await pumpApp(tester, savedTokens: loggedIn, server: server, lastMessage: push);

      server.games[301] = gameJson(status: 'WAITING_COURT', court: null);
      server.game = server.games[301];
      push.value = '코트 대기';
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 500)); // AnimatedSwitcher 한 번만

      expect(find.text('코트가 비면 바로 들어가요'), findsOneWidget);
      expect(find.text('민수'), findsOneWidget);
    });
  });

  testWidgets('매칭 4: 큰 코트 번호·팀 → 게임 끝 → 이겼어요 고르면 WIN을 보내고 휴식으로', (tester) async {
    final server = playing();
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('코트 배정 완료! 게임 시작'), findsOneWidget);
    expect(find.text('2'), findsOneWidget);
    expect(find.text('지금 바로 이동해 주세요 · 남자 복식'), findsOneWidget);
    expect(find.text('나 (나)'), findsOneWidget);
    expect(find.text('철수'), findsOneWidget);
    expect(find.widgetWithText(OutlinedButton, '체크아웃'), findsNothing); // 게임 중엔 나가기 없음

    await tester.tap(find.widgetWithText(FilledButton, '게임 끝'));
    await tester.pumpAndSettle();
    expect(find.text('우리 팀 결과는?'), findsOneWidget);
    expect(find.text('2번 코트 · 5분'), findsOneWidget);
    expect(server.calls, isNot(contains('POST /games/301/result'))); // 시트만 열림, 아직 안 끝남

    await tester.tap(find.widgetWithText(FilledButton, '이겼어요'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /games/301/result'), {'result': 'WIN'});
    expect(find.text('휴식 중'), findsOneWidget); // 바로 다음 매칭 가능
    expect(find.text('다른 참가자 결과를 모으는 중이에요'), findsOneWidget);
  });

  testWidgets('게임 끝을 잘못 눌렀으면 아직 안 끝났어요로 닫는다 (아무것도 안 보냄)', (tester) async {
    final server = playing();
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    await tester.tap(find.widgetWithText(FilledButton, '게임 끝'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(TextButton, '아직 안 끝났어요'));
    await tester.pumpAndSettle();

    expect(find.text('우리 팀 결과는?'), findsNothing);
    expect(find.text('코트 배정 완료! 게임 시작'), findsOneWidget);
    expect(server.calls.where((c) => c.startsWith('POST /games/301/result')), isEmpty);
  });

  testWidgets('서버가 거절하면 시트를 닫지 않고 메시지를 보여 준다', (tester) async {
    final server = playing()..resultError = {'code': 'ALREADY_SUBMITTED', 'message': '이미 결과를 골랐어요.'};
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    await tester.tap(find.widgetWithText(FilledButton, '게임 끝'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(OutlinedButton, '졌어요'));
    await tester.pumpAndSettle();

    expect(find.text('이미 결과를 골랐어요.'), findsOneWidget);
    expect(find.text('우리 팀 결과는?'), findsOneWidget);
  });

  testWidgets('불참 신고는 시작 3분 전엔 막힌다', (tester) async {
    await pumpApp(
      tester,
      savedTokens: loggedIn,
      server: playing(startedAgo: const Duration(minutes: 1)),
    );
    final link = find.widgetWithText(TextButton, '상대가 안 왔나요? 게임 시작 3분 후 신고할 수 있어요');
    expect(tester.widget<TextButton>(link).onPressed, isNull);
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

  testWidgets('다른 사람이 게임을 끝내면 결과 시트가 자동으로 뜨고, 닫아도 카드에서 다시 고를 수 있다', (tester) async {
    final server = checkedIn()
      ..pendingResultGameId = 301
      ..lastGame = {'gameId': 301, 'status': 'ENDED'}
      ..games[301] = gameJson(status: 'ENDED', results: {2: 'WIN'});
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('우리 팀 결과는?'), findsOneWidget);
    expect(find.text('2번 코트 · 3분'), findsOneWidget);
    await tester.tap(find.widgetWithText(TextButton, '아직 안 끝났어요'));
    await tester.pumpAndSettle();
    expect(find.text('우리 팀 결과는?'), findsNothing);

    // 휴식 중(바로 매칭 가능)이고, 지난 게임 카드에서 다시 연다
    expect(find.text('휴식 중'), findsOneWidget);
    expect(find.text('지난 게임 결과를 골라 주세요'), findsOneWidget);
    await tester.ensureVisible(find.widgetWithText(FilledButton, '결과 고르기'));
    await tester.tap(find.widgetWithText(FilledButton, '결과 고르기'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(OutlinedButton, '졌어요'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /games/301/result'), {'result': 'LOSS'});
    expect(find.text('다른 참가자 결과를 모으는 중이에요'), findsOneWidget);
  });

  testWidgets('확정된 지난 게임: 승패와 MMR 변화 (점수 없음)', (tester) async {
    final server = checkedIn()
      ..lastGame = {'gameId': 301, 'status': 'CONFIRMED'}
      ..games[301] = gameJson(status: 'CONFIRMED', winnerTeam: 'B', confirmed: true);
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('지난 게임 승리!'), findsOneWidget);
    expect(find.text('MMR 1200 → 1216 (+16)'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, '결과 고르기'), findsNothing);
  });

  testWidgets('승패가 안 맞아 무효된 지난 게임', (tester) async {
    final server = checkedIn()
      ..lastGame = {'gameId': 301, 'status': 'VOIDED'}
      ..games[301] = gameJson(status: 'VOIDED');
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('MMR에 반영되지 않았어요'), findsOneWidget);
    expect(find.text('고른 결과가 서로 다르거나 아무도 고르지 않았어요.'), findsOneWidget);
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
