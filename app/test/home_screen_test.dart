import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/gym/gym_api.dart';
import 'package:badminton_app/gym/gym_card.dart';
import 'package:badminton_app/location/location_service.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'access', refreshToken: 'refresh');

/// 이름순으로 카드 제목들 (화면에 보이는 순서)
List<String> cardNames(WidgetTester tester) => [
  for (final card in tester.widgetList<GymCard>(find.byType(GymCard))) card.gym.name,
];

void main() {
  FakeServer cardsServer() => FakeServer()
    ..gyms = [
      gymJson(
        1,
        '한빛체육관',
        distanceM: 820,
        courts: 6,
        checkedIn: 48,
        congestion: 'NORMAL',
        mainGrade: 'C',
        mainAgeGroup: '20대 후반',
      ),
      gymJson(2, '새솔체육관', distanceM: 1400, courts: 4, checkedIn: 22, congestion: 'QUIET', mainGrade: 'B'),
      gymJson(
        3,
        '푸른숲체육관',
        distanceM: 2100,
        courts: 8,
        checkedIn: 80,
        congestion: 'BUSY',
        mainGrade: 'D',
        mainAgeGroup: '20대 중반',
        closingInMinutes: 60,
      ),
    ];

  testWidgets('첫 화면: 동네·N곳·정렬 칩·카드(혼잡도, 거리·코트·종료 임박, 현재 인원·주 급수·주 연령대)·하단 탭', (tester) async {
    final (server, _) = await pumpApp(tester, server: cardsServer());

    expect(find.text('번개민턴'), findsOneWidget);
    expect(find.text('테스트동'), findsOneWidget); // 동네 버튼
    expect(find.text('지금 칠 수 있는 곳 3곳'), findsOneWidget);
    for (final label in ['목록', '지도', '가까운 순', '사람 많은 순', '내 급수 비슷']) {
      expect(find.text(label), findsOneWidget);
    }
    for (final label in ['주변 체육관', '내 게임', '내 정보']) {
      expect(tab(label), findsOneWidget);
    }
    expect(server.requests.last.url.queryParameters['sort'], 'distance');

    // 첫 카드: 보통, 0.8km · 코트 6면, 48명 / C조 / 20대 후반
    expect(cardNames(tester), ['한빛체육관', '새솔체육관', '푸른숲체육관']);
    final first = find.byType(GymCard).first;
    Finder inFirst(String text) => find.descendant(of: first, matching: find.text(text, findRichText: true));
    expect(inFirst('보통'), findsOneWidget);
    expect(inFirst('0.8km · 코트 6면'), findsOneWidget);
    expect(inFirst('48명'), findsOneWidget);
    expect(inFirst('C조'), findsOneWidget);
    expect(inFirst('20대 후반'), findsOneWidget);

    // 주 연령대가 없으면 '-', 곧 닫으면 '1시간 후 종료', 붐빔은 검은 배지
    final second = find.byType(GymCard).at(1);
    expect(find.descendant(of: second, matching: find.text('-')), findsOneWidget);
    expect(find.descendant(of: second, matching: find.text('한산')), findsOneWidget);
    await tester.scrollUntilVisible(find.text('푸른숲체육관'), 200, scrollable: find.byType(Scrollable).last);
    expect(find.text('2.1km · 코트 8면 · 1시간 후 종료', findRichText: true), findsOneWidget);
    expect(find.text('붐빔'), findsOneWidget);
  });

  testWidgets('사람 많은 순을 누르면 서버에 sort=people로 다시 읽는다', (tester) async {
    final (server, _) = await pumpApp(tester, server: cardsServer());

    await tester.tap(find.text('사람 많은 순'));
    await tester.pumpAndSettle();

    expect(server.requests.last.url.queryParameters['sort'], 'people');
    expect(cardNames(tester), ['푸른숲체육관', '한빛체육관', '새솔체육관']);
    expect(server.requests.every((r) => r.headers['Authorization'] == null), isTrue); // 로그인 없이
  });

  testWidgets('내 급수 비슷: 로그인 전이면 로그인 화면, 로그인하면 내 급수와 가까운 순(같으면 가까운 순)', (tester) async {
    final server = cardsServer()..me = {...FakeServer().me, 'grade': 'B'};
    server.users['a@test.com'] = {'email': 'a@test.com', 'password': 'password123'};
    await pumpApp(tester, server: server);

    await tester.tap(find.text('내 급수 비슷'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);

    await login(tester, 'a@test.com', 'password123');
    // 내 급수 B → 새솔(B, 차이 0), 한빛(C, 1), 푸른숲(D, 2)
    expect(isNearbyHome(tester), isTrue);
    expect(cardNames(tester), ['새솔체육관', '한빛체육관', '푸른숲체육관']);
  });

  testWidgets('로그인 전에 내 게임·내 정보 탭을 누르면 로그인 화면, 닫으면 주변 체육관에 머문다', (tester) async {
    final (server, _) = await pumpApp(tester, server: cardsServer());

    await tester.tap(tab('내 게임'));
    await tester.pumpAndSettle();
    expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);

    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(isGuestHome(tester), isTrue);
    expect(server.calls, isNot(contains('GET /me/current')));
  });

  testWidgets('로그인했는데 체크인 안 했으면 내 게임 탭은 안내, 누르면 주변 체육관으로', (tester) async {
    await pumpApp(tester, savedTokens: loggedIn, server: cardsServer());

    await tester.tap(tab('내 게임'));
    await tester.pumpAndSettle();
    expect(find.text('체크인한 체육관이 없어요'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilledButton, '주변 체육관 보기'));
    await tester.pumpAndSettle();
    expect(isNearbyHome(tester), isTrue);
  });

  testWidgets('이미 체크인해 있으면 앱을 켤 때 내 게임 탭으로 열린다', (tester) async {
    final server = cardsServer();
    server.checkedInGym = server.gyms.first;
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('휴식 중'), findsOneWidget);
    expect(find.widgetWithText(AppBar, '한빛체육관'), findsOneWidget);
  });

  testWidgets('지도로 바꾸면 목록 대신 지도 자리 (테스트엔 지도 키가 없어 안내)', (tester) async {
    await pumpApp(tester, server: cardsServer());

    await tester.tap(find.text('지도'));
    await tester.pumpAndSettle();
    expect(find.byType(GymCard), findsNothing);
    expect(find.textContaining('지도를 쓸 수 없어요'), findsOneWidget);

    await tester.tap(find.text('목록'));
    await tester.pumpAndSettle();
    expect(find.byType(GymCard), findsNWidgets(3));
  });

  testWidgets('당겨서 새로 고침하면 위치부터 다시 읽는다', (tester) async {
    final (server, _) = await pumpApp(tester, server: cardsServer());
    final before = server.calls.where((c) => c == 'GET /gyms').length;
    server.gyms.removeLast();

    await tester.fling(find.byType(Scrollable).last, const Offset(0, 400), 1000);
    await tester.pumpAndSettle();

    expect(server.calls.where((c) => c == 'GET /gyms').length, before + 1);
    expect(find.text('지금 칠 수 있는 곳 2곳'), findsOneWidget);
  });

  testWidgets('보이는 동안 30초마다 목록을 다시 읽는다 (위치는 다시 묻지 않음)', (tester) async {
    final (server, _) = await pumpApp(
      tester,
      savedTokens: loggedIn,
      server: cardsServer(),
      gymListInterval: const Duration(seconds: 30),
    );
    int gymCalls() => server.calls.where((c) => c == 'GET /gyms').length;
    final before = gymCalls();

    await tester.pump(const Duration(seconds: 29));
    expect(gymCalls(), before);
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();
    expect(gymCalls(), before + 1);

    // 다른 탭에 가면 멈추고, 돌아오면 바로 다시 읽는다
    await tester.tap(tab('내 정보'));
    await tester.pumpAndSettle();
    final paused = gymCalls();
    await tester.pump(const Duration(seconds: 31));
    expect(gymCalls(), paused);
    await tester.tap(tab('주변 체육관'));
    await tester.pumpAndSettle();
    expect(gymCalls(), paused + 1);

    await tester.pumpWidget(const SizedBox()); // 남은 타이머 정리
  });

  test('카드 값 해석: 혼잡도, 종료 임박 글자, 거리 km', () {
    final gym = GymSummary.fromJson(gymJson(1, '체육관', distanceM: 2440, congestion: 'BUSY', closingInMinutes: 25));
    expect(gym.congestion, Congestion.busy);
    expect(gym.congestion.bars, 3);
    expect(gym.closingLabel, '25분 후 종료');
    expect(gym.distanceLabel, '2.4km');
    expect(GymSummary.fromJson(gymJson(2, '체육관')).closingLabel, isNull);
  });

  test('동네 이름: 구 동, 동을 모르면 시 구', () {
    expect(shortPlaceName(city: '수원시', district: '영통구', neighborhood: '매탄동'), '영통구 매탄동');
    expect(shortPlaceName(city: '수원시', district: '팔달구'), '수원시 팔달구');
    expect(shortPlaceName(city: '세종특별자치시', neighborhood: '보람동'), '세종특별자치시 보람동');
    expect(shortPlaceName(city: '춘천시'), '춘천시');
    expect(shortPlaceName(), isNull);
  });
}
