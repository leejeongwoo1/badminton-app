import '../api/api_client.dart';
import '../auth/auth_controller.dart';
import '../location/location_service.dart';
import '../match/match_api.dart';

/// 체육관 혼잡도 (코트 1면당 체크인 인원, 서버가 정한다). [bars] = 배지에 켜는 막대 수
enum Congestion {
  quiet('한산', 1),
  normal('보통', 2),
  busy('붐빔', 3);

  const Congestion(this.label, this.bars);

  final String label;
  final int bars;

  static Congestion parse(String? value) => switch (value) {
    'BUSY' => busy,
    'NORMAL' => normal,
    _ => quiet,
  };
}

/// 주변 체육관 정렬. [similarGrade]는 서버에 없어서 앱이 다시 정렬한다 (내 급수가 필요해 로그인해야 함)
enum GymSort {
  distance('가까운 순'),
  people('사람 많은 순'),
  similarGrade('내 급수 비슷');

  const GymSort(this.label);

  final String label;
}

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
      checkedInCount = json['checkedInCount'] as int,
      distanceKm = (json['distanceKm'] as num?)?.toDouble(),
      congestion = Congestion.parse(json['congestion'] as String?),
      mainGrade = _grade(json['mainGrade'] as String?),
      mainAgeGroup = json['mainAgeGroup'] as String?,
      closingInMinutes = json['closingInMinutes'] as int?;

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

  /// 거리(km, 소수 1자리). 위치 없이 검색했으면 null
  final double? distanceKm;
  final Congestion congestion;

  /// 체크인한 사람 중 가장 많은 급수. 아무도 없으면 null
  final Grade? mainGrade;

  /// 예: '20대 후반'. 출생연도를 아는 체크인 인원이 10명 미만이면 null (개인정보 보호)
  final String? mainAgeGroup;

  /// 종료까지 60분 이내면 남은 분, 아니면 null
  final int? closingInMinutes;

  /// '1시간 후 종료' / '25분 후 종료'. 곧 닫지 않으면 null
  String? get closingLabel {
    final m = closingInMinutes;
    if (m == null) return null;
    return m >= 60 ? '1시간 후 종료' : '$m분 후 종료';
  }

  static Grade? _grade(String? value) => Grade.values.where((g) => g.apiValue == value).firstOrNull;

  /// 00:00~00:00은 24시간
  String get hoursLabel => openTime == closeTime ? '24시간' : '$openTime~$closeTime';

  /// 카드의 거리: 시안처럼 km 한 자리 ('0.3km', '2.4km')
  String? get distanceLabel {
    final km = distanceKm ?? (distanceM == null ? null : distanceM! / 1000);
    return km == null ? null : '${km.toStringAsFixed(1)}km';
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
      courts = [for (final c in json['courts'] as List) CourtState.fromJson(c as Map<String, dynamic>)],
      waitingTeams = [
        for (final t in json['waitingTeams'] as List? ?? const []) WaitingTeam.fromJson(t as Map<String, dynamic>),
      ];

  final int checkedInCount;
  final int waitingCount;
  final int waitingGames;
  final List<CourtState> courts;

  /// 코트 대기 줄: 4명 확인이 끝난 순서 (맨 앞이 다음에 빈 코트로). 팀 확인 중인 팀은 없다
  final List<WaitingTeam> waitingTeams;
}

/// 코트 기다리는 팀 한 줄
class WaitingTeam {
  WaitingTeam.fromJson(Map<String, dynamic> json)
    : gameId = json['gameId'] as int,
      mode = GameMode.fromApi(json['mode'] as String),
      teamA = CourtState._names(json['teamA']),
      teamB = CourtState._names(json['teamB']);

  final int gameId;
  final GameMode mode;

  /// 닉네임. 이 체육관에 체크인했을 때만 (아니면 null)
  final List<String>? teamA;
  final List<String>? teamB;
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

  /// 지금 운영 중인 주변 체육관 (서버가 정렬). [GymSort.similarGrade]는 서버에 없어 가까운 순으로 받는다
  Future<List<GymSummary>> nearby(LatLng at, {GymSort sort = GymSort.distance}) async {
    final serverSort = sort == GymSort.people ? 'people' : 'distance';
    final list = await _api.getList('/gyms?lat=${at.latitude}&lng=${at.longitude}&sort=$serverSort');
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
