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

  /// GET /games/{id} 응답 (gameId → 상세)
  final games = <int, Map<String, dynamic>>{};

  /// 회원 탈퇴(DELETE /users/me)에 맞는 비밀번호
  String accountPassword = 'password123';

  /// 점수 제출·수정에 돌려줄 에러 (null이면 성공)
  Map<String, dynamic>? scoreError;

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
        final found = query == null ? gyms : gyms.where((g) => (g['name'] as String).contains(query)).toList();
        return json(200, [
          for (final g in found) {...g, if (query != null && req.url.queryParameters['lat'] == null) 'distanceM': null},
        ]);
      case ('POST', '/gyms'):
        final id = gyms.length + 100;
        gyms.add(gymJson(id, body!['name'] as String, distanceM: 0, courts: body['courtCount'] as int));
        return json(201, {'gymId': id, 'name': body['name'], 'courtCount': body['courtCount']});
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
    final gameMatch = RegExp(r'^/games/(\d+)(/.*)?$').firstMatch(path);
    if (gameMatch != null) {
      final id = int.parse(gameMatch.group(1)!);
      final detail = games[id];
      if (detail == null) return json(404, {'code': 'GAME_NOT_FOUND', 'message': '게임을 찾을 수 없어요.'});
      final submissions = detail['submissions'] as List;
      switch ((req.method, gameMatch.group(2))) {
        case ('GET', null):
          return json(200, detail);
        case ('POST', '/scores') || ('PUT', '/scores/me'):
          if (scoreError != null) return json(400, scoreError);
          submissions.removeWhere((s) => s['userId'] == me['userId']);
          submissions.add({...body!, 'userId': me['userId'], 'updatedAt': '2026-12-24T02:00:00Z'});
          if (detail['status'] == 'IN_PROGRESS') {
            detail['status'] = 'COLLECTING_SCORES'; // 첫 제출 = 게임 종료, 10분 안에 확정
            detail['resultDeadline'] = DateTime.now()
                .toUtc()
                .add(const Duration(minutes: 7, seconds: 30))
                .toIso8601String();
          }
          status = 'RESTING';
          game = null;
          pendingResultGameId = null;
          lastGame = {'gameId': id, 'status': detail['status']};
          return json(req.method == 'POST' ? 201 : 200, {'submissionId': 1, 'gameStatus': detail['status']});
        case ('POST', '/no-shows'):
          detail['status'] = 'CANCELLED';
          status = 'QUEUED';
          game = null;
          return json(204, null);
      }
    }
    final gymStatus = RegExp(r'^/gyms/(\d+)/status$').firstMatch(path);
    if (gymStatus != null) {
      return json(200, {
        'gymId': int.parse(gymStatus.group(1)!),
        'checkedInCount': 7,
        'waitingCount': 3,
        'waitingGames': 1,
        'courts': [
          {
            'courtNumber': 1,
            'status': 'IN_USE',
            'startedAt': DateTime.now().toUtc().subtract(const Duration(minutes: 12)).toIso8601String(),
          },
          {'courtNumber': 2, 'status': 'AVAILABLE', 'startedAt': null},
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
}

const here = LatLng(37.5, 127.0);

Future<(FakeServer, MemoryTokenStore)> pumpApp(
  WidgetTester tester, {
  Tokens? savedTokens,
  FakeServer? server,
  LocationService? location,
  ModePreference? modes,
  ValueNotifier<String?>? lastMessage,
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

/// 둘러보기 화면 앱바의 '로그인'으로 로그인 화면을 연다
Future<void> openLogin(WidgetTester tester) async {
  await tester.tap(find.widgetWithText(TextButton, '로그인'));
  await tester.pumpAndSettle();
}

/// 로그인 화면에서 로그인
Future<void> login(WidgetTester tester, String email, String password) async {
  await fill(tester, '이메일', email);
  await fill(tester, '비밀번호', password);
  await tester.tap(find.widgetWithText(FilledButton, '로그인'));
  await tester.pumpAndSettle();
}

/// 둘러보기 화면인가 (앱바에 로그인 버튼, 계정 메뉴 없음)
bool isGuestHome(WidgetTester tester) =>
    find.text('체육관 찾기').evaluate().isNotEmpty &&
    find.widgetWithText(TextButton, '로그인').evaluate().isNotEmpty &&
    find.byTooltip('메뉴').evaluate().isEmpty;

Future<void> fill(WidgetTester tester, String label, String text) =>
    tester.enterText(find.widgetWithText(TextFormField, label), text);
