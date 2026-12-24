import 'package:flutter/foundation.dart';

import '../api/api_client.dart';
import '../auth/auth_controller.dart';

/// 로그인 상태이고 FID가 있으면 서버에 등록한다 (PUT /users/me/push-token).
/// 서버는 로그인할 때 이전 토큰을 지우므로, 로그인할 때마다·앱을 켤 때마다·FID가 바뀔 때마다 다시 보낸다.
class PushTokenSync {
  PushTokenSync({required this._auth, required this._fid, required this._api}) {
    _auth.addListener(_sync);
    _fid.addListener(_sync);
    _sync();
  }

  final AuthController _auth;
  final ValueListenable<String?> _fid;
  final ApiClient _api;

  /// 이번 로그인에서 서버에 보낸 FID. 로그아웃하면 비운다.
  String? _sent;

  Future<void> _sync() async {
    if (_auth.status != AuthStatus.loggedIn) {
      _sent = null;
      return;
    }
    final fid = _fid.value;
    if (fid == null || fid == _sent) return;
    _sent = fid;
    try {
      await _api.put('/users/me/push-token', {'fcmToken': fid});
      debugPrint('[push] 서버에 FID 등록 완료');
    } on ApiException catch (e) {
      // 실패하면 다음 기회(앱 재실행·재로그인)에 다시 보낸다. 로그인 만료는 ApiClient가 처리.
      if (_sent == fid) _sent = null;
      debugPrint('[push] 서버에 FID 등록 실패: $e');
    }
  }

  void dispose() {
    _auth.removeListener(_sync);
    _fid.removeListener(_sync);
  }
}
