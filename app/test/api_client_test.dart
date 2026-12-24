import 'dart:convert';

import 'package:badminton_app/api/api_client.dart';
import 'package:badminton_app/auth/token_store.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

const base = 'http://test/api/v1';

http.Response json(int status, Object? body) => http.Response.bytes(
  utf8.encode(body == null ? '' : jsonEncode(body)),
  status,
  headers: {'content-type': 'application/json'},
);

void main() {
  test('401이면 refresh 후 새 토큰으로 다시 보내고, 새 토큰을 저장한다', () async {
    final store = MemoryTokenStore(const Tokens(accessToken: 'old-access', refreshToken: 'old-refresh'));
    final api = ApiClient(
      httpClient: MockClient((req) async {
        if (req.url.path.endsWith('/auth/refresh')) {
          expect(jsonDecode(req.body), {'refreshToken': 'old-refresh'});
          return json(200, {'accessToken': 'new-access', 'refreshToken': 'new-refresh'});
        }
        return req.headers['Authorization'] == 'Bearer new-access'
            ? json(200, {'checkIn': null})
            : json(401, {'code': 'UNAUTHORIZED', 'message': '로그인이 필요해요.'});
      }),
      baseUrl: base,
      tokenStore: store,
    );

    expect(await api.get('/me/current'), {'checkIn': null});
    final saved = await store.read();
    expect(saved!.accessToken, 'new-access');
    expect(saved.refreshToken, 'new-refresh');
  });

  test('refresh도 실패하면 토큰을 지우고 세션 만료를 알린다', () async {
    final store = MemoryTokenStore(const Tokens(accessToken: 'a', refreshToken: 'r'));
    final api = ApiClient(
      httpClient: MockClient(
        (req) async => json(401, {'code': 'INVALID_REFRESH_TOKEN', 'message': '로그인이 만료됐어요. 다시 로그인해 주세요.'}),
      ),
      baseUrl: base,
      tokenStore: store,
    );
    String? expiredMessage;
    api.onSessionExpired = (m) => expiredMessage = m;

    await expectLater(api.get('/me/current'), throwsA(isA<SessionExpiredException>()));
    expect(await store.read(), isNull);
    expect(expiredMessage, isNotNull);
  });

  test('동시에 여러 요청이 401을 받아도 refresh는 한 번만 한다 (refresh 토큰은 1회용)', () async {
    var refreshCalls = 0;
    final store = MemoryTokenStore(const Tokens(accessToken: 'old', refreshToken: 'r1'));
    final api = ApiClient(
      httpClient: MockClient((req) async {
        if (req.url.path.endsWith('/auth/refresh')) {
          refreshCalls++;
          await Future<void>.delayed(const Duration(milliseconds: 10));
          return json(200, {'accessToken': 'new', 'refreshToken': 'r2'});
        }
        return req.headers['Authorization'] == 'Bearer new'
            ? json(200, {'ok': true})
            : json(401, {'code': 'UNAUTHORIZED', 'message': '로그인이 필요해요.'});
      }),
      baseUrl: base,
      tokenStore: store,
    );

    await Future.wait([api.get('/a'), api.get('/b'), api.get('/c')]);
    expect(refreshCalls, 1);
  });

  test('서버 에러는 code와 한국어 message를 담은 ApiException으로 바뀐다', () async {
    final api = ApiClient(
      httpClient: MockClient((req) async => json(409, {'code': 'DUPLICATE_EMAIL', 'message': '이미 가입된 이메일이에요.'})),
      baseUrl: base,
      tokenStore: MemoryTokenStore(),
    );

    await expectLater(
      api.postPublic('/auth/signup', {}),
      throwsA(
        isA<ApiException>()
            .having((e) => e.statusCode, 'statusCode', 409)
            .having((e) => e.code, 'code', 'DUPLICATE_EMAIL')
            .having((e) => e.message, 'message', '이미 가입된 이메일이에요.'),
      ),
    );
  });

  test('서버에 연결하지 못하면 NETWORK 에러', () async {
    final api = ApiClient(
      httpClient: MockClient((req) async => throw http.ClientException('connection refused')),
      baseUrl: base,
      tokenStore: MemoryTokenStore(),
    );

    await expectLater(api.postPublic('/auth/login', {}), throwsA(same(ApiException.network)));
  });
}
