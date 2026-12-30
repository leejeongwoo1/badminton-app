import 'dart:async';
import 'dart:ui' show Locale;

import 'package:geocoding/geocoding.dart' as geo;
import 'package:geolocator/geolocator.dart';

class LatLng {
  const LatLng(this.latitude, this.longitude);

  final double latitude;
  final double longitude;
}

/// 위치를 가져온 결과. 실패하면 이유별로 다른 안내를 보여 준다.
sealed class LocationResult {
  const LocationResult();
}

class LocationOk extends LocationResult {
  const LocationOk(this.position, {required this.precise});

  final LatLng position;

  /// 사용자가 '대략적인 위치'만 허용했으면 false (오차가 수 km라 체크인 반경 판단이 안 됨)
  final bool precise;
}

enum LocationProblem {
  /// 권한 거부 (다시 물을 수 있음)
  denied,

  /// '다시 묻지 않음'까지 거부 → 설정 앱에서 켜야 함
  deniedForever,

  /// 기기의 위치 기능 자체가 꺼짐
  serviceDisabled,

  /// 위치를 제때 못 받음 (실내 등)
  unavailable,
}

class LocationFailed extends LocationResult {
  const LocationFailed(this.problem);

  final LocationProblem problem;

  String get message => switch (problem) {
    LocationProblem.denied => '체크인하려면 위치 권한이 필요해요.',
    LocationProblem.deniedForever => '위치 권한이 꺼져 있어요. 설정에서 위치 권한을 허용해 주세요.',
    LocationProblem.serviceDisabled => '휴대폰의 위치 기능이 꺼져 있어요. 위치를 켜 주세요.',
    LocationProblem.unavailable => '현재 위치를 확인하지 못했어요. 잠시 후 다시 시도해 주세요.',
  };
}

/// 위치는 체크인할 때·체육관을 찾을 때 한 번씩만 가져온다 (계속 추적하지 않음).
abstract class LocationService {
  /// [askPermission]이 true면 권한이 없을 때 물어본다.
  Future<LocationResult> current({bool askPermission = true});

  Future<void> openSettings();

  /// 좌표의 동네 이름 (예: '영통구 매탄동'). 모르면 null. 첫 화면 상단 동네 버튼용
  Future<String?> placeName(LatLng at);
}

/// 주소 조각에서 동네 이름을 만든다: '구 동'(예: 영통구 매탄동), 동을 모르면 '시 구'(예: 수원시 팔달구).
/// Android 주소 변환은 한국에서 동을 주지 않는 경우가 많다(도로명 주소만). 같은 이름이 겹치면 한 번만
String? shortPlaceName({String? city, String? district, String? neighborhood}) {
  String? clean(String? v) => v == null || v.trim().isEmpty ? null : v.trim();
  final dong = clean(neighborhood);
  final parts = <String>[
    ?(dong == null ? clean(city) : null),
    ?(clean(district) ?? (dong == null ? null : clean(city))),
    ?dong,
  ];
  if (parts.isEmpty) return null;
  return parts.toSet().join(' ');
}

class GeolocatorLocationService implements LocationService {
  /// 사용자가 Google '위치 정확도' 안내를 한 번 거절하면, 앱이 켜져 있는 동안은 다시 묻지 않고 기본 위치(GPS)를 쓴다
  bool _useLocationManager = false;

  @override
  Future<LocationResult> current({bool askPermission = true}) async {
    if (!await Geolocator.isLocationServiceEnabled()) {
      return const LocationFailed(LocationProblem.serviceDisabled);
    }
    var permission = await Geolocator.checkPermission();
    if (permission == LocationPermission.denied && askPermission) {
      permission = await Geolocator.requestPermission();
    }
    switch (permission) {
      case LocationPermission.denied:
        return const LocationFailed(LocationProblem.denied);
      case LocationPermission.deniedForever:
        return const LocationFailed(LocationProblem.deniedForever);
      case LocationPermission.whileInUse:
      case LocationPermission.always:
      case LocationPermission.unableToDetermine:
        break;
    }
    try {
      final p = await _position();
      final accuracy = await Geolocator.getLocationAccuracy();
      return LocationOk(LatLng(p.latitude, p.longitude), precise: accuracy == LocationAccuracyStatus.precise);
    } catch (_) {
      return const LocationFailed(LocationProblem.unavailable);
    }
  }

  /// Google 위치 서비스(실내에서도 Wi-Fi로 빠름)로 먼저 시도한다.
  /// 사용자가 Google '위치 정확도' 안내를 거절하면 LocationServiceDisabledException이 나므로
  /// 그때는 안드로이드 기본 위치(GPS)로 다시 시도한다.
  Future<Position> _position() async {
    const timeLimit = Duration(seconds: 15);
    final locationManager = AndroidSettings(
      accuracy: LocationAccuracy.high,
      timeLimit: timeLimit,
      forceLocationManager: true,
    );
    if (_useLocationManager) return _fromLocationManager(locationManager);
    try {
      return await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: timeLimit),
      );
    } on LocationServiceDisabledException {
      _useLocationManager = true;
      return _fromLocationManager(locationManager);
    }
  }

  /// 기본 위치(GPS)는 실내에서 새 위치를 제때 못 받을 수 있다 → 2분 안의 마지막 위치가 있으면 그것을 쓴다
  Future<Position> _fromLocationManager(LocationSettings settings) async {
    try {
      return await Geolocator.getCurrentPosition(locationSettings: settings);
    } on TimeoutException {
      final last = await Geolocator.getLastKnownPosition(forceAndroidLocationManager: true);
      if (last != null && DateTime.now().difference(last.timestamp) < const Duration(minutes: 2)) return last;
      rethrow;
    }
  }

  @override
  Future<void> openSettings() async {
    await Geolocator.openAppSettings();
  }

  geo.Geocoding? _geocoding;

  /// 휴대폰의 주소 변환(Android Geocoder, 키 필요 없음)으로 동네 이름을 얻는다. 실패하면 null
  @override
  Future<String?> placeName(LatLng at) async {
    try {
      final marks = await (_geocoding ??= geo.Geocoding(
        locale: const Locale('ko', 'KR'),
      )).placemarkFromCoordinates(at.latitude, at.longitude);
      for (final m in marks) {
        final name = shortPlaceName(city: m.locality, district: m.subLocality, neighborhood: m.thoroughfare);
        if (name != null) return name;
      }
    } catch (_) {
      // 네트워크·서비스 문제면 동네 이름 없이 보여 준다
    }
    return null;
  }
}
