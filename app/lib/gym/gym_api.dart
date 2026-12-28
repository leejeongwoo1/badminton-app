import '../api/api_client.dart';
import '../location/location_service.dart';

/// 체육관 목록의 한 줄 (GET /gyms)
class GymSummary {
  GymSummary.fromJson(Map<String, dynamic> json)
    : id = json['gymId'] as int,
      name = json['name'] as String,
      address = json['address'] as String,
      position = LatLng((json['latitude'] as num).toDouble(), (json['longitude'] as num).toDouble()),
      distanceM = json['distanceM'] as int?,
      openTime = json['openTime'] as String,
      closeTime = json['closeTime'] as String,
      isOpenNow = json['isOpenNow'] as bool,
      courtCount = json['courtCount'] as int,
      checkedInCount = json['checkedInCount'] as int;

  final int id;
  final String name;
  final String address;
  final LatLng position;
  final int? distanceM;
  final String openTime;
  final String closeTime;
  final bool isOpenNow;
  final int courtCount;
  final int checkedInCount;

  /// 00:00~00:00은 24시간
  String get hoursLabel => openTime == closeTime ? '24시간' : '$openTime~$closeTime';

  String? get distanceLabel {
    final d = distanceM;
    if (d == null) return null;
    return d < 1000 ? '${d}m' : '${(d / 1000).toStringAsFixed(1)}km';
  }
}

class CourtState {
  CourtState.fromJson(Map<String, dynamic> json)
    : number = json['courtNumber'] as int,
      inUse = json['status'] == 'IN_USE',
      startedAt = json['startedAt'] == null ? null : DateTime.parse(json['startedAt'] as String),
      teamA = _names(json['teamA']),
      teamB = _names(json['teamB']);

  final int number;
  final bool inUse;
  final DateTime? startedAt;

  /// 게임 중인 사람 닉네임. 이 체육관에 체크인했을 때만 서버가 준다 (아니면 null)
  final List<String>? teamA;
  final List<String>? teamB;

  bool get hasPlayers => teamA != null && teamB != null;

  static List<String>? _names(Object? team) =>
      team == null ? null : [for (final p in team as List) (p as Map<String, dynamic>)['nickname'] as String];
}

/// 체육관 현황 (GET /gyms/{id}/status)
class GymStatus {
  GymStatus.fromJson(Map<String, dynamic> json)
    : checkedInCount = json['checkedInCount'] as int,
      waitingCount = json['waitingCount'] as int,
      waitingGames = json['waitingGames'] as int,
      courts = [for (final c in json['courts'] as List) CourtState.fromJson(c as Map<String, dynamic>)];

  final int checkedInCount;
  final int waitingCount;
  final int waitingGames;
  final List<CourtState> courts;
}

/// 체육관 등록 요청 (POST /gyms)
class GymRegistration {
  const GymRegistration({
    required this.name,
    required this.address,
    required this.position,
    required this.openTime,
    required this.closeTime,
    required this.courtCount,
    required this.phone,
  });

  final String name;
  final String address;
  final LatLng position;

  /// "HH:mm"
  final String openTime;
  final String closeTime;
  final int courtCount;

  /// 대표번호 (운영자가 승인 전에 전화로 확인)
  final String phone;
}

enum ApprovalStatus {
  pending('승인 대기'),
  approved('승인됨'),
  rejected('반려됨');

  const ApprovalStatus(this.label);

  final String label;

  static ApprovalStatus parse(String value) => switch (value) {
    'APPROVED' => approved,
    'REJECTED' => rejected,
    _ => pending,
  };

  String get apiValue => name.toUpperCase();
}

/// 내가 신청한 체육관 (GET /users/me/gyms)
class MyGym {
  MyGym.fromJson(Map<String, dynamic> json)
    : id = json['gymId'] as int,
      name = json['name'] as String,
      address = json['address'] as String,
      status = ApprovalStatus.parse(json['status'] as String),
      rejectReason = json['rejectReason'] as String?;

  final int id;
  final String name;
  final String address;
  final ApprovalStatus status;
  final String? rejectReason;
}

class GymApi {
  GymApi(this._api);

  final ApiClient _api;

  Future<List<GymSummary>> nearby(LatLng at) async {
    final list = await _api.getList('/gyms?lat=${at.latitude}&lng=${at.longitude}');
    return [for (final g in list) GymSummary.fromJson(g as Map<String, dynamic>)];
  }

  Future<List<GymSummary>> search(String query, {LatLng? at}) async {
    final params = {'query': query, if (at != null) 'lat': '${at.latitude}', if (at != null) 'lng': '${at.longitude}'};
    final list = await _api.getList('/gyms?${Uri(queryParameters: params).query}');
    return [for (final g in list) GymSummary.fromJson(g as Map<String, dynamic>)];
  }

  Future<GymStatus> status(int gymId) async => GymStatus.fromJson((await _api.get('/gyms/$gymId/status'))!);

  /// 서버가 운영 시간·반경·중복 체크인을 검사한다 (실패하면 ApiException에 안내 메시지)
  Future<void> checkIn(int gymId, LatLng at) =>
      _api.post('/gyms/$gymId/check-ins', {'latitude': _round(at.latitude), 'longitude': _round(at.longitude)});

  Future<void> checkOut() => _api.delete('/check-ins/current');

  /// 등록한 체육관 id
  Future<int> register(GymRegistration r) async {
    final json = await _api.post('/gyms', {
      'name': r.name,
      'address': r.address,
      'latitude': _round(r.position.latitude),
      'longitude': _round(r.position.longitude),
      'openTime': r.openTime,
      'closeTime': r.closeTime,
      'courtCount': r.courtCount,
      'phone': r.phone,
    });
    return json!['gymId'] as int;
  }

  /// 내가 신청한 체육관 (최근 신청부터)
  Future<List<MyGym>> mine() async {
    final list = await _api.getList('/users/me/gyms');
    return [for (final g in list) MyGym.fromJson(g as Map<String, dynamic>)];
  }

  /// DB 컬럼이 소수점 6자리(약 10cm)라 맞춰 보낸다
  static double _round(double v) => double.parse(v.toStringAsFixed(6));
}
