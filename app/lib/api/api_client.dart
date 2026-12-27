import 'dart:async';
import 'dart:convert';

import 'package:http/http.dart' as http;

import '../auth/token_store.dart';

/// 서버가 돌려준 에러 ({ "code", "message" }) 또는 연결 실패.
class ApiException implements Exception {
  const ApiException(this.statusCode, this.code, this.message);

  /// 연결 실패면 0
  final int statusCode;
  final String code;

  /// 사용자에게 그대로 보여 줄 한국어 메시지
  final String message;

  static const network = ApiException(0, 'NETWORK', '서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요.');

  @override
  String toString() => 'ApiException($statusCode, $code, $message)';
}

/// refresh까지 실패해 다시 로그인해야 함
class SessionExpiredException extends ApiException {
  const SessionExpiredException(String message) : super(401, 'SESSION_EXPIRED', message);
}

/// 서버 호출 담당.
/// - 토큰이 필요한 요청은 access 토큰을 붙이고, 401이면 refresh를 한 번 시도한 뒤 다시 보낸다.
/// - refresh도 실패하면 토큰을 지우고 [onSessionExpired]를 부른다 → 로그인 화면으로.
class ApiClient {
  ApiClient({required this._httpClient, required this._baseUrl, required this._tokenStore});

  final http.Client _httpClient;
  final String _baseUrl;
  final TokenStore _tokenStore;

  void Function(String message)? onSessionExpired;

  /// 동시에 여러 요청이 401을 받아도 refresh는 한 번만 (refresh 토큰은 1회용이라 두 번 쓰면 실패한다)
  Future<bool>? _refreshing;

  Future<Map<String, dynamic>?> postPublic(String path, Map<String, dynamic> body) async {
    final response = await _send(() => _httpClient.post(_uri(path), headers: _jsonHeaders(), body: jsonEncode(body)));
    return _decode(response) as Map<String, dynamic>?;
  }

  Future<Map<String, dynamic>?> get(String path) async => await _authed('GET', path) as Map<String, dynamic>?;

  /// 응답이 JSON 배열인 GET
  Future<List<dynamic>> getList(String path) async => (await _authed('GET', path) as List<dynamic>?) ?? const [];

  Future<Map<String, dynamic>?> post(String path, [Map<String, dynamic>? body]) async =>
      await _authed('POST', path, body) as Map<String, dynamic>?;

  Future<Map<String, dynamic>?> put(String path, [Map<String, dynamic>? body]) async =>
      await _authed('PUT', path, body) as Map<String, dynamic>?;

  Future<void> delete(String path, [Map<String, dynamic>? body]) => _authed('DELETE', path, body);

  Future<Object?> _authed(String method, String path, [Map<String, dynamic>? body]) async {
    var response = await _sendAuthed(method, path, body);
    if (response.statusCode == 401) {
      if (!await _refreshOnce()) {
        await _tokenStore.clear();
        const expired = SessionExpiredException('로그인이 만료됐어요. 다시 로그인해 주세요.');
        onSessionExpired?.call(expired.message);
        throw expired;
      }
      response = await _sendAuthed(method, path, body);
    }
    return _decode(response);
  }

  Future<http.Response> _sendAuthed(String method, String path, Map<String, dynamic>? body) async {
    final tokens = await _tokenStore.read();
    final request = http.Request(method, _uri(path))..headers.addAll(_jsonHeaders(tokens?.accessToken));
    if (body != null) request.body = jsonEncode(body);
    return _send(() async => http.Response.fromStream(await _httpClient.send(request)));
  }

  Future<bool> _refreshOnce() {
    return _refreshing ??= _refresh().whenComplete(() => _refreshing = null);
  }

  Future<bool> _refresh() async {
    final tokens = await _tokenStore.read();
    if (tokens == null) return false;
    final response = await _send(
      () => _httpClient.post(
        _uri('/auth/refresh'),
        headers: _jsonHeaders(),
        body: jsonEncode({'refreshToken': tokens.refreshToken}),
      ),
    );
    if (response.statusCode != 200) return false;
    final json = jsonDecode(utf8.decode(response.bodyBytes)) as Map<String, dynamic>;
    await _tokenStore.save(
      Tokens(accessToken: json['accessToken'] as String, refreshToken: json['refreshToken'] as String),
    );
    return true;
  }

  Uri _uri(String path) => Uri.parse('$_baseUrl$path');

  Map<String, String> _jsonHeaders([String? accessToken]) => {
    'Content-Type': 'application/json',
    if (accessToken != null) 'Authorization': 'Bearer $accessToken',
  };

  Future<http.Response> _send(Future<http.Response> Function() send) async {
    try {
      return await send().timeout(const Duration(seconds: 15));
    } on ApiException {
      rethrow;
    } catch (_) {
      throw ApiException.network;
    }
  }

  Object? _decode(http.Response response) {
    final text = utf8.decode(response.bodyBytes);
    if (response.statusCode >= 200 && response.statusCode < 300) {
      return text.isEmpty ? null : jsonDecode(text);
    }
    try {
      final json = jsonDecode(text) as Map<String, dynamic>;
      throw ApiException(response.statusCode, json['code'] as String, json['message'] as String);
    } on ApiException {
      rethrow;
    } catch (_) {
      throw ApiException(response.statusCode, 'UNKNOWN', '문제가 생겼어요. 잠시 후 다시 시도해 주세요. (${response.statusCode})');
    }
  }
}
