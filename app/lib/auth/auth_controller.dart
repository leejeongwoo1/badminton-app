import 'package:flutter/foundation.dart';

import '../api/api_client.dart';
import 'token_store.dart';

enum AuthStatus { loading, loggedOut, loggedIn }

enum Gender {
  male('MALE'),
  female('FEMALE');

  const Gender(this.apiValue);

  /// 서버 API 값
  final String apiValue;
}

/// 급수. 가입 시 한 번만 고르고 바꿀 수 없다 (초기 MMR만 정함).
enum Grade {
  beginner('BEGINNER', '초심', 800),
  d('D', 'D', 1000),
  c('C', 'C', 1200),
  b('B', 'B', 1400),
  a('A', 'A', 1600);

  const Grade(this.apiValue, this.label, this.initialMmr);

  /// 서버 API 값
  final String apiValue;
  final String label;
  final int initialMmr;
}

/// 로그인 상태. 화면은 [status]를 보고 둘러보기(체육관 찾기)/홈 화면을 고른다.
class AuthController extends ChangeNotifier {
  AuthController({required this._api, required this._tokenStore}) {
    _api.onSessionExpired = (message) {
      sessionMessage = message;
      _setStatus(AuthStatus.loggedOut);
    };
  }

  final ApiClient _api;
  final TokenStore _tokenStore;

  AuthStatus status = AuthStatus.loading;

  /// 로그인이 풀릴 때 한 번 보여 줄 안내 (예: 로그인 만료, 탈퇴). 앱이 스낵바로 보여 주고 지운다
  String? sessionMessage;

  /// 저장된 토큰이 있으면 로그인 상태로 시작. 토큰이 실제로 유효한지는 첫 API 호출에서 확인된다
  /// (만료됐으면 refresh, 그것도 실패하면 로그인 화면으로).
  Future<void> init() async {
    final tokens = await _tokenStore.read();
    _setStatus(tokens == null ? AuthStatus.loggedOut : AuthStatus.loggedIn);
  }

  Future<void> login({required String email, required String password}) async {
    final json = await _api.postPublic('/auth/login', {'email': email, 'password': password});
    await _tokenStore.save(
      Tokens(accessToken: json!['accessToken'] as String, refreshToken: json['refreshToken'] as String),
    );
    sessionMessage = null;
    _setStatus(AuthStatus.loggedIn);
  }

  /// 가입이 되면 바로 로그인까지 한다.
  Future<void> signup({
    required String email,
    required String password,
    required String nickname,
    required Gender gender,
    required Grade grade,
    required int birthYear,
  }) async {
    await _api.postPublic('/auth/signup', {
      'email': email,
      'password': password,
      'nickname': nickname,
      'gender': gender.apiValue,
      'grade': grade.apiValue,
      'birthYear': birthYear,
    });
    await login(email: email, password: password);
  }

  /// 서버 로그아웃이 실패해도(네트워크 등) 이 기기에서는 로그아웃한다.
  Future<void> logout() async {
    try {
      await _api.post('/auth/logout');
    } on ApiException catch (e) {
      debugPrint('[auth] 서버 로그아웃 실패, 로컬만 정리: $e');
    }
    await _tokenStore.clear();
    _setStatus(AuthStatus.loggedOut);
  }

  /// 회원 탈퇴. 비밀번호가 틀리거나 체크인 중이면 [ApiException] (서버 메시지를 그대로 보여 주면 된다).
  /// 성공하면 이 기기의 토큰을 지우고 로그인 화면으로.
  Future<void> deleteAccount({required String password}) async {
    await _api.delete('/users/me', {'password': password});
    await _tokenStore.clear();
    sessionMessage = '탈퇴했어요. 그동안 이용해 주셔서 감사합니다.';
    _setStatus(AuthStatus.loggedOut);
  }

  void _setStatus(AuthStatus next) {
    status = next;
    notifyListeners();
  }
}
