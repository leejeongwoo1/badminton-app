import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/gym/location_picker.dart';
import 'package:badminton_app/location/location_service.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'support/fakes.dart';

const loggedIn = Tokens(accessToken: 'access', refreshToken: 'refresh');

void main() {
  testWidgets('주변 체육관 → 상세(현황) → 체크인 → 체크인 화면 → 체크아웃 → 다시 목록', (tester) async {
    final server = FakeServer()
      ..gyms = [gymJson(1, '가까운체육관', distanceM: 300, checkedIn: 5), gymJson(2, '먼체육관', distanceM: 2400)];
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    expect(find.text('지금 칠 수 있는 곳 2곳'), findsOneWidget);
    expect(find.text('가까운체육관'), findsOneWidget);
    expect(find.textContaining('0.3km', findRichText: true), findsOneWidget);
    expect(find.textContaining('2.4km', findRichText: true), findsOneWidget);
    expect(find.text('5명', findRichText: true), findsOneWidget);

    await tester.tap(find.text('가까운체육관'));
    await tester.pumpAndSettle();
    expect(find.text('7명'), findsOneWidget); // 체크인 인원
    expect(find.text('12분째 게임 중'), findsOneWidget);
    expect(find.text('비어 있음'), findsOneWidget);
    expect(find.text('vs'), findsNothing); // 체크인 전에는 누가 치는지 안 보임

    await tester.tap(find.widgetWithText(FilledButton, '체크인'));
    await tester.pumpAndSettle();
    expect(server.lastBody('POST /gyms/1/check-ins'), {'latitude': here.latitude, 'longitude': here.longitude});
    expect(find.text('휴식 중'), findsOneWidget);
    expect(find.widgetWithText(AppBar, '가까운체육관'), findsOneWidget);
    await tester.scrollUntilVisible(find.text('vs'), 200);
    for (final name in ['코트A1', '코트A2', '코트B1', '코트B2']) {
      expect(find.text(name), findsOneWidget); // 체크인하면 코트별 참가자
    }

    await tester.tap(find.widgetWithText(OutlinedButton, '체크아웃'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '나가기'));
    await tester.pumpAndSettle();
    expect(server.calls, contains('DELETE /check-ins/current'));
    expect(isNearbyHome(tester), isTrue); // 체크아웃하면 주변 체육관 탭으로
  });

  testWidgets('체크인 거부(반경 밖)는 서버 메시지를 보여 주고 목록에 머문다', (tester) async {
    final server = FakeServer()
      ..gyms = [gymJson(1, '체육관', distanceM: 300)]
      ..checkInError = {'code': 'OUT_OF_RANGE', 'message': '체육관 근처에서만 체크인할 수 있어요.'};
    await pumpApp(tester, savedTokens: loggedIn, server: server);

    await tester.tap(find.text('체육관'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '체크인'));
    await tester.pumpAndSettle();

    expect(find.text('체육관 근처에서만 체크인할 수 있어요.'), findsOneWidget);
    expect(find.widgetWithText(FilledButton, '체크인'), findsOneWidget);
  });

  testWidgets('위치 권한을 거부하면 안내와 함께 이름 검색으로 찾을 수 있고, 체크인은 막힌다', (tester) async {
    final server = FakeServer()..gyms = [gymJson(1, '강남체육관'), gymJson(2, '수원체육관')];
    final location = FakeLocation(const LocationFailed(LocationProblem.deniedForever));
    await pumpApp(tester, savedTokens: loggedIn, server: server, location: location);

    expect(find.textContaining('위치 권한이 꺼져 있어요'), findsOneWidget);
    expect(find.text('강남체육관'), findsNothing); // 위치가 없으면 주변 목록을 부르지 않는다
    expect(find.textContaining('5km 안에'), findsNothing);
    await tester.tap(find.text('설정 열기'));
    expect(location.settingsOpened, 1);

    await tester.tap(find.byTooltip('이름으로 찾기'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), '수원');
    await tester.testTextInput.receiveAction(TextInputAction.search);
    await tester.pumpAndSettle();
    expect(find.text('수원체육관'), findsOneWidget);
    expect(find.text('강남체육관'), findsNothing);

    await tester.tap(find.text('수원체육관'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '체크인'));
    await tester.pumpAndSettle();
    expect(find.textContaining('위치 권한이 꺼져 있어요'), findsOneWidget);
    expect(server.calls.where((c) => c.endsWith('/check-ins')), isEmpty);
  });

  testWidgets('대략적인 위치만 허용하면 체크인하지 않고 정확한 위치를 켜 달라고 안내', (tester) async {
    final server = FakeServer()..gyms = [gymJson(1, '체육관', distanceM: 300)];
    await pumpApp(
      tester,
      savedTokens: loggedIn,
      server: server,
      location: FakeLocation(const LocationOk(here, precise: false)),
    );

    expect(find.textContaining('대략적인 위치만 허용돼 있어요'), findsOneWidget);
    await tester.tap(find.text('체육관'));
    await tester.pumpAndSettle();
    await tester.tap(find.widgetWithText(FilledButton, '체크인'));
    await tester.pumpAndSettle();
    expect(find.textContaining('정확한 위치'), findsOneWidget);
    expect(server.calls.where((c) => c.endsWith('/check-ins')), isEmpty);
  });

  testWidgets('주변에 체육관이 없으면 안내, 지도에서 위치를 골라 등록 신청(24시간·대표번호) → 목록엔 없고 내 정보에 승인 대기', (tester) async {
    final server = FakeServer();
    final map = FakeMapPicker();
    await pumpApp(tester, savedTokens: loggedIn, server: server, mapPicker: map);
    expect(find.textContaining('5km 안에 지금 운영 중인 체육관이 없어요'), findsOneWidget);

    await tester.tap(find.text('체육관 등록'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('지도에서 위치 정하기'));
    await tester.pumpAndSettle();
    expect(map.openedAt.single.latitude, here.latitude); // 지도는 현재 위치에서 시작
    expect(find.text('위치 다시 정하기'), findsOneWidget);

    await fill(tester, '체육관 이름', '새체육관');
    await fill(tester, '주소', '테스트시 새로 1');
    await fill(tester, '대표번호', '0311234567'); // 숫자만 치면 -는 자동
    expect(find.text('031-123-4567'), findsOneWidget);
    await fill(tester, '코트 수', '5');
    await tester.ensureVisible(find.text('24시간 운영'));
    await tester.tap(find.text('24시간 운영'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.tap(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /gyms'), {
      'name': '새체육관',
      'address': '테스트시 새로 1',
      'latitude': pickedOnMap.latitude,
      'longitude': pickedOnMap.longitude,
      'openTime': '00:00',
      'closeTime': '00:00',
      'courtCount': 5,
      'phone': '031-123-4567',
    });
    expect(isNearbyHome(tester), isTrue);
    expect(find.textContaining('등록 신청했어요'), findsOneWidget);
    expect(find.text('새체육관'), findsNothing); // 승인 전에는 목록에 없음

    await openMyInfo(tester);
    expect(find.text('새체육관'), findsOneWidget);
    expect(find.text('승인 대기'), findsOneWidget);
  });

  testWidgets('체육관 등록: 입력이 잘못되면 서버로 보내지 않는다', (tester) async {
    final server = FakeServer();
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await tester.tap(find.text('체육관 등록'));
    await tester.pumpAndSettle();

    await fill(tester, '대표번호', '12345');
    await fill(tester, '코트 수', '31');
    await tester.ensureVisible(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.tap(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.pumpAndSettle();

    expect(find.text('이름을 입력해 주세요. (100자 이하)'), findsOneWidget);
    expect(find.text('코트는 1~30면으로 입력해 주세요.'), findsOneWidget);
    expect(find.text('체크인 인정 반경'), findsNothing); // 반경은 서버가 500m로 고정
    expect(find.text('대표번호를 확인해 주세요. (예: 031-123-4567)'), findsOneWidget);
    expect(server.calls, isNot(contains('POST /gyms')));
  });

  testWidgets('체육관 등록: 위치를 안 정하면 서버로 보내지 않는다', (tester) async {
    final server = FakeServer();
    await pumpApp(tester, savedTokens: loggedIn, server: server);
    await tester.tap(find.text('체육관 등록'));
    await tester.pumpAndSettle();

    await fill(tester, '체육관 이름', '새체육관');
    await fill(tester, '주소', '테스트시 새로 1');
    await fill(tester, '대표번호', '031-123-4567');
    await fill(tester, '코트 수', '5');
    await tester.ensureVisible(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.tap(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.pumpAndSettle();

    expect(find.text('지도에서 체육관 위치를 정해 주세요.'), findsOneWidget);
    expect(server.calls, isNot(contains('POST /gyms')));
  });

  testWidgets('체육관 등록: 현재 위치를 못 가져와도 지도(기본 위치에서 시작)로 등록할 수 있다', (tester) async {
    final server = FakeServer();
    final map = FakeMapPicker();
    await pumpApp(
      tester,
      savedTokens: loggedIn,
      server: server,
      location: FakeLocation(const LocationFailed(LocationProblem.denied)),
      mapPicker: map,
    );
    await tester.tap(find.text('체육관 등록'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('지도에서 위치 정하기'));
    await tester.pumpAndSettle();
    expect(map.openedAt.single.latitude, defaultMapCenter.latitude);

    await fill(tester, '체육관 이름', '새체육관');
    await fill(tester, '주소', '테스트시 새로 1');
    await fill(tester, '대표번호', '031-123-4567');
    await fill(tester, '코트 수', '5');
    await tester.ensureVisible(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.tap(find.widgetWithText(FilledButton, '등록 신청'));
    await tester.pumpAndSettle();

    expect(server.lastBody('POST /gyms')['latitude'], pickedOnMap.latitude);
  });

  group('둘러보기 (로그인 전)', () {
    FakeServer guestServer() => FakeServer()..gyms = [gymJson(1, '가까운체육관', distanceM: 300, checkedIn: 5)];

    Future<void> openGymAndPressCheckIn(WidgetTester tester) async {
      await tester.tap(find.text('가까운체육관'));
      await tester.pumpAndSettle();
      expect(find.text('7명'), findsOneWidget); // 현황도 로그인 없이
      await tester.tap(find.widgetWithText(FilledButton, '체크인'));
      await tester.pumpAndSettle();
    }

    testWidgets('목록·상세·현황은 토큰 없이 → 체크인을 누르면 로그인 → 로그인하면 그 체육관에 바로 체크인', (tester) async {
      final server = guestServer();
      server.users['a@test.com'] = {'email': 'a@test.com', 'password': 'password123'};
      await pumpApp(tester, server: server);
      expect(isGuestHome(tester), isTrue);
      expect(find.text('가까운체육관'), findsOneWidget);

      await openGymAndPressCheckIn(tester);
      expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget); // 로그인 화면
      expect(server.calls.where((c) => c.endsWith('/check-ins')), isEmpty);
      // 여기까지는 토큰 없이 체육관 조회만
      expect(server.requests.every((r) => r.headers['Authorization'] == null), isTrue);
      expect(server.calls.every((c) => FakeServer.isPublic(c.split(' ')[0], c.split(' ')[1])), isTrue);

      await login(tester, 'a@test.com', 'password123');

      expect(server.lastBody('POST /gyms/1/check-ins'), {'latitude': here.latitude, 'longitude': here.longitude});
      final checkIn = server.requests.lastWhere((r) => r.url.path.endsWith('/check-ins'));
      expect(checkIn.headers['Authorization'], 'Bearer access');
      expect(find.text('휴식 중'), findsOneWidget);
      expect(find.widgetWithText(AppBar, '가까운체육관'), findsOneWidget);
    });

    testWidgets('로그인 화면에서 회원가입해도 끝나면 보던 체육관 체크인으로 돌아온다', (tester) async {
      final server = guestServer();
      await pumpApp(tester, server: server);
      await openGymAndPressCheckIn(tester);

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
      await tester.ensureVisible(find.widgetWithText(FilledButton, '가입하기'));
      await tester.tap(find.widgetWithText(FilledButton, '가입하기'));
      await tester.pumpAndSettle();
      await tester.tap(find.descendant(of: find.byType(AlertDialog), matching: find.text('가입하기')));
      await tester.pumpAndSettle();

      expect(server.calls, containsAllInOrder(['POST /auth/signup', 'POST /auth/login', 'POST /gyms/1/check-ins']));
      expect(find.text('휴식 중'), findsOneWidget);
      expect(find.widgetWithText(AppBar, '가까운체육관'), findsOneWidget);
    });

    testWidgets('로그인 화면을 그냥 닫으면 체크인하지 않고 체육관 상세에 머문다', (tester) async {
      final server = guestServer();
      await pumpApp(tester, server: server);
      await openGymAndPressCheckIn(tester);

      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(find.widgetWithText(AppBar, '가까운체육관'), findsOneWidget);
      expect(find.widgetWithText(FilledButton, '체크인'), findsOneWidget);
      expect(server.calls.where((c) => c.endsWith('/check-ins')), isEmpty);
    });

    testWidgets('체육관 등록도 로그인부터 → 로그인하면 등록 화면으로', (tester) async {
      final server = guestServer();
      server.users['a@test.com'] = {'email': 'a@test.com', 'password': 'password123'};
      await pumpApp(tester, server: server);

      await tester.tap(find.text('체육관 등록'));
      await tester.pumpAndSettle();
      expect(find.widgetWithText(FilledButton, '로그인'), findsOneWidget);

      await login(tester, 'a@test.com', 'password123');
      expect(find.text('지도에서 위치 정하기'), findsOneWidget);
    });
  });
}
