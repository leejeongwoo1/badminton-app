import '../api/api_client.dart';
import '../auth/auth_controller.dart';

/// 게임 모드. 순서 = 화면에 보여 주는 순서
enum GameMode {
  menDoubles('MEN_DOUBLES', '남복'),
  womenDoubles('WOMEN_DOUBLES', '여복'),
  mixedDoubles('MIXED_DOUBLES', '혼복'),
  any('ANY', '성별 무관');

  const GameMode(this.apiValue, this.label);

  final String apiValue;
  final String label;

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
  String get gradeLabel => grade == 'BEGINNER' ? '초심' : grade;

  List<GameMode> get allowedModes => [for (final m in GameMode.values) if (m.allows(gender)) m];
}

class Player {
  Player.fromJson(Map<String, dynamic> json)
    : userId = json['userId'] as int,
      nickname = json['nickname'] as String,
      noShow = json['noShow'] as bool? ?? false,
      mmrBefore = json['mmrBefore'] as int?,
      mmrAfter = json['mmrAfter'] as int?;

  final int userId;
  final String nickname;
  final bool noShow;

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
      teamA = [for (final p in json['teamA'] as List) Player.fromJson(p as Map<String, dynamic>)],
      teamB = [for (final p in json['teamB'] as List) Player.fromJson(p as Map<String, dynamic>)];

  final int gameId;
  final GameMode mode;

  /// games.status (WAITING_COURT / IN_PROGRESS / COLLECTING_SCORES / DISPUTED / CONFIRMED / VOIDED / CANCELLED)
  final String status;

  /// 코트 대기 중이면 null
  final int? courtNumber;
  final DateTime? startedAt;
  final List<Player> teamA;
  final List<Player> teamB;

  List<Player> get players => [...teamA, ...teamB];

  /// 내가 A팀이면 true
  bool isTeamA(int userId) => teamA.any((p) => p.userId == userId);
}

class ScoreSubmission {
  ScoreSubmission.fromJson(Map<String, dynamic> json)
    : userId = json['userId'] as int,
      teamAScore = json['teamAScore'] as int,
      teamBScore = json['teamBScore'] as int;

  final int userId;
  final int teamAScore;
  final int teamBScore;

  bool sameAs(ScoreSubmission other) => teamAScore == other.teamAScore && teamBScore == other.teamBScore;
}

/// GET /games/{gameId}
class GameDetail extends GameSummary {
  GameDetail.fromJson(super.json)
    : endedAt = _time(json['endedAt']),
      resultDeadline = _time(json['resultDeadline']),
      teamAScore = json['teamAScore'] as int?,
      teamBScore = json['teamBScore'] as int?,
      submissions = [
        for (final s in json['submissions'] as List) ScoreSubmission.fromJson(s as Map<String, dynamic>),
      ],
      super.fromJson();

  final DateTime? endedAt;

  /// 점수 입력 대기·불일치 중에만
  final DateTime? resultDeadline;

  /// 확정됐을 때만
  final int? teamAScore;
  final int? teamBScore;
  final List<ScoreSubmission> submissions;

  ScoreSubmission? submissionOf(int userId) => submissions.where((s) => s.userId == userId).firstOrNull;

  Player? player(int userId) => players.where((p) => p.userId == userId).firstOrNull;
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
  final int? pendingResultGameId;
  final LastGame? lastGame;
}

class CheckInInfo {
  CheckInInfo.fromJson(Map<String, dynamic> json)
    : gymId = json['gymId'] as int,
      gymName = json['gymName'] as String,
      status = json['status'] as String;

  final int gymId;
  final String gymName;

  /// check_ins.status (RESTING / QUEUED / MATCHED / PLAYING / AWAITING_RESULT)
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
    'modes': [for (final m in GameMode.values) if (modes.contains(m)) m.apiValue],
  });

  Future<void> cancelQueue() => _api.delete('/queue/current');

  Future<GameDetail> game(int gameId) async => GameDetail.fromJson((await _api.get('/games/$gameId'))!);

  Future<void> reportNoShow(int gameId, List<int> userIds) =>
      _api.post('/games/$gameId/no-shows', {'userIds': userIds});

  /// 처음 내면 POST, 이미 냈으면 PUT(수정)
  Future<void> submitScore(int gameId, int teamAScore, int teamBScore, {required bool update}) {
    final body = {'teamAScore': teamAScore, 'teamBScore': teamBScore};
    return update ? _api.put('/games/$gameId/scores/me', body) : _api.post('/games/$gameId/scores', body);
  }
}
