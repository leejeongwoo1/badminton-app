import '../api/api_client.dart';
import '../auth/auth_controller.dart';

/// 게임 모드. 순서 = 화면에 보여 주는 순서
enum GameMode {
  menDoubles('MEN_DOUBLES', '남복', '남자 복식'),
  womenDoubles('WOMEN_DOUBLES', '여복', '여자 복식'),
  mixedDoubles('MIXED_DOUBLES', '혼복', '혼합 복식'),
  any('ANY', '성별 무관', '성별 무관');

  const GameMode(this.apiValue, this.label, this.longLabel);

  final String apiValue;

  /// 짧은 이름 (목록 배지: '혼복')
  final String label;

  /// 긴 이름 (코트 배정 화면: '혼합 복식')
  final String longLabel;

  static GameMode fromApi(String value) => values.firstWhere((m) => m.apiValue == value);

  /// 이 성별이 고를 수 있는 모드 (서버 GameMode.allows와 같은 규칙)
  bool allows(Gender gender) => switch (this) {
    menDoubles => gender == Gender.male,
    womenDoubles => gender == Gender.female,
    mixedDoubles || any => true,
  };
}

DateTime? _time(Object? value) => value == null ? null : DateTime.parse(value as String);

/// GET /users/me
class MyInfo {
  MyInfo.fromJson(Map<String, dynamic> json)
    : userId = json['userId'] as int,
      nickname = json['nickname'] as String,
      gender = json['gender'] == 'FEMALE' ? Gender.female : Gender.male,
      grade = json['grade'] as String? ?? '',
      mmr = json['mmr'] as int,
      gamesPlayed = json['gamesPlayed'] as int,
      isAdmin = json['role'] == 'ADMIN';

  final int userId;
  final String nickname;
  final Gender gender;

  /// 서버 값 (BEGINNER/D/C/B/A)
  final String grade;
  final int mmr;
  final int gamesPlayed;

  /// 운영자(체육관 승인). 역할은 DB에서만 바꾼다
  final bool isAdmin;

  /// 화면에 보일 급수 (초심/D/C/B/A)
  String get gradeLabel => gradeText(grade);

  List<GameMode> get allowedModes => [
    for (final m in GameMode.values)
      if (m.allows(gender)) m,
  ];
}

/// 화면에 보일 급수 (BEGINNER → 초심)
String gradeText(String grade) => grade == 'BEGINNER' ? '초심' : grade;

class Player {
  Player.fromJson(Map<String, dynamic> json)
    : userId = json['userId'] as int?,
      nickname = json['nickname'] as String?,
      grade = json['grade'] as String?,
      teamConfirmed = json['teamConfirmed'] as bool? ?? true,
      noShow = json['noShow'] as bool? ?? false,
      won = switch (json['result']) {
        'WIN' => true,
        'LOSS' => false,
        _ => null,
      },
      mmrBefore = json['mmrBefore'] as int?,
      mmrAfter = json['mmrAfter'] as int?;

  /// 팀 확인 중(4명이 다 확인하기 전)에는 나 말고 3명의 userId·nickname·grade가 null (닷지 방지)
  final int? userId;
  final String? nickname;

  /// 가입 급수 (BEGINNER/D/C/B/A)
  final String? grade;

  /// 팀 확인("확인했어요")을 눌렀나
  final bool teamConfirmed;
  final bool noShow;

  bool get hidden => userId == null;

  /// 이 사람이 고른 우리 팀 결과 (이겼어요 true / 졌어요 false, 안 골랐으면 null). 게임 상세에만 있음
  final bool? won;

  /// 확정된 게임 상세에만 있음
  final int? mmrBefore;
  final int? mmrAfter;
}

/// 게임 요약 (/me/current의 game) — 상세(GET /games/{id})도 같은 필드를 가진다
class GameSummary {
  GameSummary.fromJson(Map<String, dynamic> json)
    : gameId = json['gameId'] as int,
      mode = GameMode.fromApi(json['mode'] as String),
      status = json['status'] as String,
      courtNumber = json['courtNumber'] as int?,
      startedAt = _time(json['startedAt']),
      confirmDeadline = _time(json['confirmDeadline']),
      teamA = [for (final p in json['teamA'] as List) Player.fromJson(p as Map<String, dynamic>)],
      teamB = [for (final p in json['teamB'] as List) Player.fromJson(p as Map<String, dynamic>)];

  final int gameId;
  final GameMode mode;

  /// games.status (CONFIRMING / WAITING_COURT / IN_PROGRESS / ENDED / CONFIRMED / VOIDED / CANCELLED)
  final String status;

  /// 팀 확인 중(CONFIRMING)에만: 이때까지 4명이 다 확인하지 않으면 해산
  final DateTime? confirmDeadline;

  /// 코트 대기 중이면 null
  final int? courtNumber;
  final DateTime? startedAt;
  final List<Player> teamA;
  final List<Player> teamB;

  List<Player> get players => [...teamA, ...teamB];

  /// 내가 A팀이면 true
  bool isTeamA(int userId) => teamA.any((p) => p.userId == userId);

  /// 우리 팀 (나 먼저)
  List<Player> myTeam(int userId) {
    final team = isTeamA(userId) ? teamA : teamB;
    return [...team.where((p) => p.userId == userId), ...team.where((p) => p.userId != userId)];
  }

  List<Player> opponents(int userId) => isTeamA(userId) ? teamB : teamA;

  /// 팀 확인을 누른 인원 (0~4)
  int get confirmedCount => players.where((p) => p.teamConfirmed).length;
}

/// GET /games/{gameId}
class GameDetail extends GameSummary {
  GameDetail.fromJson(super.json)
    : endedAt = _time(json['endedAt']),
      resultDeadline = _time(json['resultDeadline']),
      winnerTeam = json['winnerTeam'] as String?,
      super.fromJson();

  final DateTime? endedAt;

  /// 승패를 모으는 중(ENDED)에만: 이때까지 안 고르면 고른 사람 것만으로 판정
  final DateTime? resultDeadline;

  /// 확정(CONFIRMED)됐을 때만 'A' / 'B'
  final String? winnerTeam;

  Player? player(int userId) => players.where((p) => p.userId == userId).firstOrNull;

  /// 확정된 게임에서 우리 팀이 이겼나 (확정 전이면 null)
  bool? wonBy(int userId) => winnerTeam == null ? null : (winnerTeam == 'A') == isTeamA(userId);
}

/// GET /me/current
class MeCurrent {
  MeCurrent.fromJson(Map<String, dynamic> json)
    : checkIn = json['checkIn'] == null ? null : CheckInInfo.fromJson(json['checkIn'] as Map<String, dynamic>),
      queue = json['queue'] == null ? null : QueueInfo.fromJson(json['queue'] as Map<String, dynamic>),
      game = json['game'] == null ? null : GameSummary.fromJson(json['game'] as Map<String, dynamic>),
      pendingResultGameId = json['pendingResultGameId'] as int?,
      lastGame = json['lastGame'] == null ? null : LastGame.fromJson(json['lastGame'] as Map<String, dynamic>);

  final CheckInInfo? checkIn;
  final QueueInfo? queue;
  final GameSummary? game;

  /// 승패를 모으는 중인데 내가 아직 안 고른 게임 (결과 팝업을 띄운다)
  final int? pendingResultGameId;
  final LastGame? lastGame;
}

class CheckInInfo {
  CheckInInfo.fromJson(Map<String, dynamic> json)
    : gymId = json['gymId'] as int,
      gymName = json['gymName'] as String,
      status = json['status'] as String,
      checkedInAt = _time(json['checkedInAt']);

  final int gymId;
  final String gymName;
  final DateTime? checkedInAt;

  /// check_ins.status (RESTING / QUEUED / MATCHED / PLAYING)
  final String status;
}

class QueueInfo {
  QueueInfo.fromJson(Map<String, dynamic> json)
    : modes = [for (final m in json['modes'] as List) GameMode.fromApi(m as String)],
      enqueuedAt = DateTime.parse(json['enqueuedAt'] as String);

  final List<GameMode> modes;
  final DateTime enqueuedAt;
}

class LastGame {
  LastGame.fromJson(Map<String, dynamic> json) : gameId = json['gameId'] as int, status = json['status'] as String;

  final int gameId;
  final String status;
}

class MatchApi {
  MatchApi(this._api);

  final ApiClient _api;

  Future<MyInfo> me() async => MyInfo.fromJson((await _api.get('/users/me'))!);

  Future<MeCurrent> current() async => MeCurrent.fromJson((await _api.get('/me/current'))!);

  Future<void> enqueue(Set<GameMode> modes) => _api.post('/queue', {
    'modes': [
      for (final m in GameMode.values)
        if (modes.contains(m)) m.apiValue,
    ],
  });

  Future<void> cancelQueue() => _api.delete('/queue/current');

  Future<GameDetail> game(int gameId) async => GameDetail.fromJson((await _api.get('/games/$gameId'))!);

  /// 팀 확인 ("확인했어요"). 4번째 확인이면 코트 대기 줄로 (빈 코트가 있으면 바로 게임 시작)
  Future<void> confirmTeam(int gameId) => _api.post('/games/$gameId/confirm');

  /// 팀에서 빠지기 (확인 전 "이번엔 빠질게요" / 코트 대기 중 "팀에서 빠지기") → 팀 해산, 나는 휴식
  Future<void> leaveTeam(int gameId) => _api.post('/games/$gameId/leave');

  Future<void> reportNoShow(int gameId, List<int> userIds) =>
      _api.post('/games/$gameId/no-shows', {'userIds': userIds});

  /// 우리 팀 결과 고르기 (1번만). 게임의 첫 제출이면 그 순간 게임이 끝난다
  Future<void> reportResult(int gameId, {required bool won}) =>
      _api.post('/games/$gameId/result', {'result': won ? 'WIN' : 'LOSS'});
}
