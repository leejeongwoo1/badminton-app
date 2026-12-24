import 'package:flutter/foundation.dart';

import 'api/api_client.dart';
import 'auth/auth_controller.dart';
import 'gym/gym_api.dart';
import 'location/location_service.dart';

/// 화면들이 함께 쓰는 객체 묶음. 테스트에서는 가짜로 바꿔 끼운다.
class AppServices {
  AppServices({
    required this.api,
    required this.auth,
    required this.location,
    required this.fid,
    required this.lastMessage,
  }) : gyms = GymApi(api);

  final ApiClient api;
  final AuthController auth;
  final GymApi gyms;
  final LocationService location;

  /// FCM 설치 ID (등록 전에는 null)
  final ValueListenable<String?> fid;

  /// 앱이 떠 있을 때 마지막으로 받은 푸시. 바뀌면 화면을 새로 고친다 (푸시 = "상태가 바뀌었다"는 신호).
  final ValueListenable<String?> lastMessage;
}
