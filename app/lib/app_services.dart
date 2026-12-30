import 'package:flutter/foundation.dart';
import 'package:url_launcher/url_launcher.dart';

import 'admin/admin_api.dart';
import 'api/api_client.dart';
import 'auth/auth_controller.dart';
import 'gym/gym_api.dart';
import 'gym/location_picker.dart';
import 'location/location_service.dart';
import 'match/match_api.dart';
import 'match/mode_preference.dart';

/// "내 쪽에서 서버 상태를 바꿨다"(체크인·체육관 등록)는 신호. 홈과 체육관 목록이 듣고 다시 읽는다.
/// 둘러보기 중 로그인하면 그 화면들이 새로 만들어져서 콜백 대신 이 신호로 알린다.
class RefreshSignal extends ChangeNotifier {
  void fire() => notifyListeners();
}

typedef PhoneDialer = Future<void> Function(String phone);

/// 전화 앱에 번호를 띄운다 (바로 걸지는 않음, 전화 권한 필요 없음)
Future<void> launchDialer(String phone) async {
  await launchUrl(Uri(scheme: 'tel', path: phone.replaceAll(RegExp(r'[^0-9+]'), '')));
}

/// 하단 탭 (주변 체육관 / 내 게임 / 내 정보)
enum HomeTab { gyms, myGame, myInfo }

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
    this.clockTick = const Duration(seconds: 1),
    this.gymListInterval = const Duration(seconds: 30),
    PhoneDialer? dial,
    LocationPicker? pickLocation,
  }) : dial = dial ?? launchDialer,
       pickLocation = pickLocation ?? pickLocationOnMap,
       admin = AdminApi(api),
       gyms = GymApi(api),
       match = MatchApi(api),
       refresh = RefreshSignal(),
       homeTab = ValueNotifier(HomeTab.gyms),
       gymSort = ValueNotifier(GymSort.distance);

  final ApiClient api;
  final AuthController auth;
  final GymApi gyms;
  final AdminApi admin;

  /// 전화 앱을 연다 (관리자 화면의 대표번호). 테스트에서는 가짜로
  final PhoneDialer dial;

  /// 지도에서 위치를 고르게 한다 (체육관 등록). 테스트에서는 가짜로
  final LocationPicker pickLocation;
  final MatchApi match;
  final ModePreference modePreference;
  final RefreshSignal refresh;

  /// 매칭·게임이 진행 중일 때 화면이 켜져 있으면 이 간격으로 상태를 다시 읽는다 (푸시가 늦거나 안 와도 화면이 바뀌도록).
  /// null이면 끈다 (테스트).
  final Duration? pollInterval;

  /// 첫 화면(주변 체육관)이 보이는 동안 목록을 다시 읽는 간격. null이면 끈다 (테스트)
  final Duration? gymListInterval;

  /// 지금 고른 하단 탭. 로그인 전에 '내 정보' 등을 눌러 로그인하면 홈이 새로 만들어져도 그 탭으로 열리게 여기 둔다
  final ValueNotifier<HomeTab> homeTab;

  /// 첫 화면 정렬. '내 급수 비슷'을 누르고 로그인하면 새 화면도 그 정렬로 시작하게 여기 둔다
  final ValueNotifier<GymSort> gymSort;

  /// 매칭 대기 타이머가 다시 그리는 간격. null이면 멈춘다 (테스트: pumpAndSettle이 끝나도록)
  final Duration? clockTick;
  final LocationService location;

  /// FCM 설치 ID (등록 전에는 null)
  final ValueListenable<String?> fid;

  /// 앱이 떠 있을 때 마지막으로 받은 푸시. 바뀌면 화면을 새로 고친다 (푸시 = "상태가 바뀌었다"는 신호).
  final ValueListenable<String?> lastMessage;
}
