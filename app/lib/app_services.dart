import 'package:flutter/foundation.dart';

import 'api/api_client.dart';
import 'auth/auth_controller.dart';
import 'gym/gym_api.dart';
import 'location/location_service.dart';
import 'match/match_api.dart';
import 'match/mode_preference.dart';

/// "내 쪽에서 서버 상태를 바꿨다"(체크인·체육관 등록)는 신호. 홈과 체육관 목록이 듣고 다시 읽는다.
/// 둘러보기 중 로그인하면 그 화면들이 새로 만들어져서 콜백 대신 이 신호로 알린다.
class RefreshSignal extends ChangeNotifier {
  void fire() => notifyListeners();
}

/// 화면들이 함께 쓰는 객체 묶음. 테스트에서는 가짜로 바꿔 끼운다.
class AppServices {
  AppServices({
    required this.api,
    required this.auth,
    required this.location,
    required this.fid,
    required this.lastMessage,
    required this.modePreference,
    this.pollInterval = const Duration(seconds: 10),
  }) : gyms = GymApi(api),
       match = MatchApi(api),
       refresh = RefreshSignal();

  final ApiClient api;
  final AuthController auth;
  final GymApi gyms;
  final MatchApi match;
  final ModePreference modePreference;
  final RefreshSignal refresh;

  /// 매칭·게임이 진행 중일 때 화면이 켜져 있으면 이 간격으로 상태를 다시 읽는다 (푸시가 늦거나 안 와도 화면이 바뀌도록).
  /// null이면 끈다 (테스트).
  final Duration? pollInterval;
  final LocationService location;

  /// FCM 설치 ID (등록 전에는 null)
  final ValueListenable<String?> fid;

  /// 앱이 떠 있을 때 마지막으로 받은 푸시. 바뀌면 화면을 새로 고친다 (푸시 = "상태가 바뀌었다"는 신호).
  final ValueListenable<String?> lastMessage;
}
