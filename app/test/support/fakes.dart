import 'dart:convert';

import 'package:badminton_app/api/api_client.dart';
import 'package:badminton_app/app_services.dart';
import 'package:badminton_app/auth/auth_controller.dart';
import 'package:badminton_app/auth/token_store.dart';
import 'package:badminton_app/location/location_service.dart';
import 'package:badminton_app/main.dart';
import 'package:badminton_app/match/mode_preference.dart';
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

Map<String, dynamic> gymJson(
  int id,
  String name, {
  int? distanceM,
  bool open = true,
  int courts = 4,
  int checkedIn = 0,
  String congestion = 'QUIET',
  String? mainGrade,
  String? mainAgeGroup,
  int? closingInMinutes,
}) => {
  'gymId': id,
  'name': name,
  'address': '테스트시 $name로 1',
  'latitude': 37.5 + id / 1000,
  'longitude': 127.0,
  'distanceM': distanceM,
  'openTime': '06:00',
  'closeTime': '22:00',
  'isOpenNow': open,
  'courtCount': courts,
  'checkedInCount': checkedIn,
  'distanceKm': distanceM == null ? null : (distanceM / 100).round() / 10,
  'congestion': congestion,
  'mainGrade': mainGrade,
  'mainAgeGroup': mainAgeGroup,
  'closingInMinutes': closingInMinutes,
};

/// 코트 대기 줄 한 팀 (GET /gyms/{id}/status의 waitingTeams)
Map<String, dynamic> waitingTeamJson(int gameId, String mode, List<String> teamA, List<String> teamB) => {
  'gameId': gameId,
  'mode': mode,
  'teamA': [
    for (final (i, n) in teamA.indexed) {'userId': gameId * 10 + i, 'nickname': n},
  ],
  'teamB': [
    for (final (i, n) in teamB.indexed) {'userId': gameId * 10 + 2 + i, 'nickname': n},
  ],
};

/// 가짜 서버: 받은 요청을 기록하고, 경로별로 응답한다. 체크인 상태도 흉내 낸다.
class FakeServer {
  final requests = <http.Request>[];
  final users = <String, Map<String, dynamic>>{}; // email → 가입 정보
  List<Map<String, dynamic>> gyms = [];

  /// 지금 체크인한 체육관 (없으면 null)
  Map<String, dynamic>? checkedInGym;

  /// 체크인 요청에 돌려줄 에러 (null이면 성공)
  Map<String, dynamic>? checkInError;

  /// GET /users/me
  Map<String, dynamic> me = {
    'userId': 1,
    'nickname': '나',
    'gender': 'MALE',
    'grade': 'C',
    'mmr': 1200,
    'gamesPlayed': 0,
  };

  /// GET /users/me에 돌려줄 에러 (예: 계정이 없어짐). null이면 [me]
  Map<String, dynamic>? meError;

  /// 내 체크인 상태와 /me/current의 나머지 항목 (테스트가 직접 바꿔서 상황을 만든다)
  String status = 'RESTING';
  Map<String, dynamic>? queue;
  Map<String, dynamic>? game;
  int? pendingResultGameId;
  Map<String, dynamic>? lastGame;

  /// 체육관 현황의 코트 대기 줄 (waitingTeamJson)
  List<Map<String, dynamic>> waitingTeams = [];

  /// GET /games/{id} 응답 (gameId → 상세)
  final games = <int, Map<String, dynamic>>{};

  /// 회원 탈퇴(DELETE /users/me)에 맞는 비밀번호
  String accountPassword = 'password123';

  /// 승패 제출에 돌려줄 에러 (null이면 성공)
  Map<String, dynamic>? resultError;

  /// 내가 신청한 체육관 (GET /users/me/gyms, 최근 신청부터)
  final myGyms = <Map<String, dynamic>>[];

  /// 승인 대기 신청 (GET /admin/gyms). 운영자는 me['role'] = 'ADMIN'
  final applications = <Map<String, dynamic>>[];

  /// 승인·반려에 돌려줄 에러 (null이면 성공, 예: 이미 처리됨 409)
  Map<String, dynamic>? reviewError;

  bool get isAdmin => me['role'] == 'ADMIN';

  late final client = MockClient((req) async {
    requests.add(req);
    final path = req.url.path.replaceFirst('/api/v1', '');
    final body = req.body.isEmpty ? null : jsonDecode(req.body) as Map<String, dynamic>;
    // 실제 서버처럼: 토큰 없이 되는 건 가입·로그인·재발급과 체육관 조회(둘러보기)뿐
    if (req.headers['Authorization'] == null && !isPublic(req.method, path)) {
      return json(401, {'code': 'UNAUTHORIZED', 'message': '로그인이 필요해요.'});
    }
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
        final gym = checkedInGym;
        return json(200, {
          'checkIn': gym == null
              ? null
              : {
                  'checkInId': 1,
                  'gymId': gym['gymId'],
                  'gymName': gym['name'],
                  'status': status,
                  'checkedInAt': '2026-12-24T01:00:00Z',
                },
          'queue': gym == null ? null : queue,
          'game': gym == null ? null : game,
          'pendingResultGameId': gym == null ? null : pendingResultGameId,
          'lastGame': gym == null ? null : lastGame,
        });
      case ('GET', '/users/me'):
        return meError == null ? json(200, me) : json(404, meError);
      case ('POST', '/queue'):
        status = 'QUEUED';
        queue = {
          'queueEntryId': 1,
          'modes': body!['modes'],
          'enqueuedAt': DateTime.now().toUtc().subtract(const Duration(minutes: 3)).toIso8601String(),
        };
        return json(201, {'queueEntryId': 1, 'status': 'WAITING', 'enqueuedAt': queue!['enqueuedAt']});
      case ('DELETE', '/queue/current'):
        status = 'RESTING';
        queue = null;
        return json(204, null);
      case ('GET', '/gyms'):
        final query = req.url.queryParameters['query'];
        final found = query == null ? [...gyms] : gyms.where((g) => (g['name'] as String).contains(query)).toList();
        // 서버처럼: 사람 많은 순(같으면 원래 순서 = 가까운 순)
        if (query == null && req.url.queryParameters['sort'] == 'people') {
          final order = {for (final (i, g) in gyms.indexed) g['gymId']: i};
          found.sort((a, b) {
            final byPeople = (b['checkedInCount'] as int) - (a['checkedInCount'] as int);
            return byPeople != 0 ? byPeople : order[a['gymId']]! - order[b['gymId']]!;
          });
        }
        return json(200, [
          for (final g in found) {...g, if (query != null && req.url.queryParameters['lat'] == null) 'distanceM': null},
        ]);
      case ('POST', '/gyms'):
        // 실제 서버처럼 승인 대기로 저장: 목록에는 안 나오고 내 신청에만
        final id = gyms.length + myGyms.length + 100;
        myGyms.insert(0, {
          'gymId': id,
          'name': body!['name'],
          'address': body['address'],
          'status': 'PENDING',
          'createdAt': '2026-12-27T12:00:00Z',
          'rejectReason': null,
          'reviewedAt': null,
        });
        return json(201, {'gymId': id, 'name': body['name'], 'courtCount': body['courtCount']});
      case ('GET', '/users/me/gyms'):
        return json(200, myGyms);
      case ('GET', '/admin/gyms'):
        if (!isAdmin) return json(403, {'code': 'NOT_ADMIN', 'message': '관리자만 할 수 있어요.'});
        return json(200, applications.where((a) => a['status'] == 'PENDING').toList());
      case ('DELETE', '/check-ins/current'):
        checkedInGym = null;
        status = 'RESTING';
        return json(204, null);
      case ('DELETE', '/users/me'):
        if (body?['password'] != accountPassword) {
          return json(400, {'code': 'WRONG_PASSWORD', 'message': '비밀번호가 맞지 않아요.'});
        }
        if (checkedInGym != null) {
          return json(409, {'code': 'CHECKED_IN_CANNOT_DELETE', 'message': '체크아웃한 뒤에 탈퇴할 수 있어요.'});
        }
        return json(204, null);
      case ('PUT', '/users/me/push-token'):
      case ('POST', '/auth/logout'):
        return json(204, null);
    }
    final checkIn = RegExp(r'^/gyms/(\d+)/check-ins$').firstMatch(path);
    if (checkIn != null && req.method == 'POST') {
      if (checkInError != null) return json(403, checkInError);
      checkedInGym = gyms.firstWhere((g) => g['gymId'] == int.parse(checkIn.group(1)!));
      return json(201, {'checkInId': 1, 'gymId': checkedInGym!['gymId'], 'status': 'RESTING'});
    }
    final review = RegExp(r'^/admin/gyms/(\d+)/(approve|reject)$').firstMatch(path);
    if (review != null && req.method == 'POST') {
      if (!isAdmin) return json(403, {'code': 'NOT_ADMIN', 'message': '관리자만 할 수 있어요.'});
      if (reviewError != null) return json(409, reviewError);
      final app = applications.firstWhere((a) => a['gymId'] == int.parse(review.group(1)!));
      final approved = review.group(2) == 'approve';
      app['status'] = approved ? 'APPROVED' : 'REJECTED';
      return json(200, {'gymId': app['gymId'], 'status': app['status'], 'reason': body?['reason']});
    }
    final gameMatch = RegExp(r'^/games/(\d+)(/.*)?$').firstMatch(path);
    if (gameMatch != null) {
      final id = int.parse(gameMatch.group(1)!);
      final detail = games[id];
      if (detail == null) return json(404, {'code': 'GAME_NOT_FOUND', 'message': '게임을 찾을 수 없어요.'});
      switch ((req.method, gameMatch.group(2))) {
        case ('GET', null):
          return json(200, detail);
        case ('POST', '/result'):
          if (resultError != null) return json(409, resultError);
          for (final p in [...detail['teamA'] as List, ...detail['teamB'] as List]) {
            if ((p as Map)['userId'] == me['userId']) p['result'] = body!['result'];
          }
          if (detail['status'] == 'IN_PROGRESS') {
            detail['status'] = 'ENDED'; // 처음 고른 승패 = 게임 종료, 4명 모두 바로 휴식
            detail['endedAt'] = DateTime.now().toUtc().toIso8601String();
          }
          status = 'RESTING';
          game = null;
          pendingResultGameId = null;
          lastGame = {'gameId': id, 'status': detail['status']};
          return json(200, {'gameId': id, 'status': detail['status']});
        case ('POST', '/confirm'):
          final players = [...detail['teamA'] as List, ...detail['teamB'] as List].cast<Map<String, dynamic>>();
          for (final p in players) {
            if (p['userId'] == me['userId']) p['teamConfirmed'] = true;
          }
          final count = players.where((p) => p['teamConfirmed'] == true).length;
          return json(200, {'gameId': id, 'status': detail['status'], 'confirmedCount': count});
        case ('POST', '/leave'):
          detail['status'] = 'CANCELLED';
          status = 'RESTING';
          game = null;
          return json(204, null);
        case ('POST', '/no-shows'):
          detail['status'] = 'CANCELLED';
          status = 'QUEUED';
          game = null;
          return json(204, null);
      }
    }
    final gymStatus = RegExp(r'^/gyms/(\d+)/status$').firstMatch(path);
    if (gymStatus != null) {
      final statusGymId = int.parse(gymStatus.group(1)!);
      // 서버처럼: 이 체육관에 체크인했을 때만 코트별 참가자
      final here = checkedInGym?['gymId'] == statusGymId;
      List<Map<String, dynamic>> team(List<String> names) => [
        for (final (i, n) in names.indexed) {'userId': 100 + i, 'nickname': n},
      ];
      return json(200, {
        'gymId': statusGymId,
        'checkedInCount': 7,
        'waitingCount': 3,
        'waitingGames': waitingTeams.length,
        'waitingTeams': [
          for (final t in waitingTeams)
            if (here) t else {...t, 'teamA': null, 'teamB': null},
        ],
        'courts': [
          {
            'courtNumber': 1,
            'status': 'IN_USE',
            'startedAt': DateTime.now().toUtc().subtract(const Duration(minutes: 12)).toIso8601String(),
            'teamA': here ? team(['코트A1', '코트A2']) : null,
            'teamB': here ? team(['코트B1', '코트B2']) : null,
          },
          {
            'courtNumber': 2,
            'status': 'AVAILABLE',
            'startedAt': null,
            'teamA': here ? [] : null,
            'teamB': here ? [] : null,
          },
        ],
      });
    }
    return json(404, {'code': 'NOT_FOUND', 'message': '없음'});
  });

  static bool isPublic(String method, String path) =>
      (method == 'POST' && const {'/auth/signup', '/auth/login', '/auth/refresh'}.contains(path)) ||
      (method == 'GET' && RegExp(r'^/gyms(/\d+(/status)?)?$').hasMatch(path));

  List<String> get calls => [for (final r in requests) '${r.method} ${r.url.path.replaceFirst('/api/v1', '')}'];

  Map<String, dynamic> lastBody(String call) =>
      jsonDecode(requests.lastWhere((r) => '${r.method} ${r.url.path.replaceFirst('/api/v1', '')}' == call).body)
          as Map<String, dynamic>;
}

class FakeLocation implements LocationService {
  FakeLocation(this.result);

  LocationResult result;
  int settingsOpened = 0;

  @override
  Future<LocationResult> current({bool askPermission = true}) async => result;

  @override
  Future<void> openSettings() async => settingsOpened++;

  /// 동네 버튼에 보일 이름
  String? place = '테스트동';

  @override
  Future<String?> placeName(LatLng at) async => place;
}

const here = LatLng(37.5, 127.0);

/// 가짜 지도에서 고르는 위치 (현재 위치와 다른 곳 = 체육관에 가지 않고 등록)
const pickedOnMap = LatLng(37.51, 127.02);

/// 가짜 지도: 시작 위치를 기록하고 [pickedOnMap]을 고른다
class FakeMapPicker {
  final List<LatLng> openedAt = [];

  Future<LatLng?> call(BuildContext context, {required LatLng initial, LatLng? me}) async {
    openedAt.add(initial);
    return pickedOnMap;
  }
}

Future<(FakeServer, MemoryTokenStore)> pumpApp(
  WidgetTester tester, {
  Tokens? savedTokens,
  FakeServer? server,
  LocationService? location,
  ModePreference? modes,
  ValueNotifier<String?>? lastMessage,
  List<String>? dialed,
  FakeMapPicker? mapPicker,
  Duration? gymListInterval,
  bool settle = true,
}) async {
  server ??= FakeServer();
  final store = MemoryTokenStore(savedTokens);
  final api = ApiClient(httpClient: server.client, baseUrl: 'http://test/api/v1', tokenStore: store);
  final auth = AuthController(api: api, tokenStore: store);
  await auth.init();
  final fid = ValueNotifier<String?>('test-fid');
  PushTokenSync(auth: auth, fid: fid, api: api);
  await tester.pumpWidget(
    BadmintonApp(
      services: AppServices(
        api: api,
        auth: auth,
        location: location ?? FakeLocation(const LocationOk(here, precise: true)),
        fid: fid,
        lastMessage: lastMessage ?? ValueNotifier(null),
        modePreference: modes ?? MemoryModePreference(),
        pollInterval: null,
        clockTick: null,
        gymListInterval: gymListInterval,
        dial: (phone) async => dialed?.add(phone),
        pickLocation: (mapPicker ?? FakeMapPicker()).call,
      ),
    ),
  );
  if (settle) {
    await tester.pumpAndSettle();
  } else {
    // 계속 움직이는 화면(매칭 대기 중 진행 표시)은 끝나기를 기다릴 수 없어 몇 프레임만 넘긴다
    for (var i = 0; i < 5; i++) {
      await tester.pump(const Duration(milliseconds: 100));
    }
  }
  return (server, store);
}

/// 하단 탭 하나
Finder tab(String label) => find.descendant(of: find.byType(NavigationBar), matching: find.text(label));

/// 둘러보기 화면에서 하단 '내 정보' 탭을 눌러 로그인 화면을 연다 (로그인하면 내 정보 탭으로 열린다)
Future<void> openLogin(WidgetTester tester) async {
  await tester.tap(tab('내 정보'));
  await tester.pumpAndSettle();
}

/// 로그인 화면에서 로그인
Future<void> login(WidgetTester tester, String email, String password) async {
  await fill(tester, '이메일', email);
  await fill(tester, '비밀번호', password);
  await tester.tap(find.widgetWithText(FilledButton, '로그인'));
  await tester.pumpAndSettle();
}

/// 첫 화면(주변 체육관 탭)이 보이는가
bool isNearbyHome(WidgetTester tester) =>
    find.textContaining('지금 칠 수 있는 곳').hitTestable().evaluate().isNotEmpty && tab('주변 체육관').evaluate().isNotEmpty;

/// 둘러보기(로그인 전) 첫 화면인가: 첫 화면 + 로그인 화면이 아님 + 토큰 없는 화면
bool isGuestHome(WidgetTester tester) =>
    isNearbyHome(tester) && find.widgetWithText(FilledButton, '로그인').evaluate().isEmpty;

/// 하단 '내 정보' 탭을 연다 (로그아웃·회원 탈퇴·체육관 승인이 여기에)
Future<void> openMyInfo(WidgetTester tester) async {
  await tester.tap(tab('내 정보'));
  await tester.pumpAndSettle();
}

/// 회원가입 화면의 출생연도
Future<void> fillBirthYear(WidgetTester tester, [String year = '1998']) => fill(tester, '출생연도', year);

/// 승인 대기 신청 하나 (GET /admin/gyms 한 줄)
Map<String, dynamic> applicationJson(int id, String name, {String? phone = '031-123-4567'}) => {
  'gymId': id,
  'name': name,
  'address': '경기도 용인시 기흥구 신청로 1',
  'latitude': 37.27,
  'longitude': 127.11,
  'phone': phone,
  'openTime': '06:00',
  'closeTime': '22:00',
  'authRadiusM': 100,
  'courtCount': 4,
  'status': 'PENDING',
  'createdAt': '2026-12-27T03:05:00Z',
  'applicant': {'userId': 9, 'nickname': '신청자'},
  'lastReview': null,
};

Future<void> fill(WidgetTester tester, String label, String text) =>
    tester.enterText(find.widgetWithText(TextFormField, label), text);
