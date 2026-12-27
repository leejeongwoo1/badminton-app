import '../api/api_client.dart';
import '../gym/gym_api.dart';
import '../location/location_service.dart';

/// 승인 화면에 보일 체육관 신청 (GET /admin/gyms). 목록 한 줄로 상세까지 그린다
class GymApplication {
  GymApplication.fromJson(Map<String, dynamic> json)
    : id = json['gymId'] as int,
      name = json['name'] as String,
      address = json['address'] as String,
      position = LatLng((json['latitude'] as num).toDouble(), (json['longitude'] as num).toDouble()),
      phone = json['phone'] as String?,
      openTime = json['openTime'] as String,
      closeTime = json['closeTime'] as String,
      authRadiusM = json['authRadiusM'] as int,
      courtCount = json['courtCount'] as int,
      status = ApprovalStatus.parse(json['status'] as String),
      createdAt = DateTime.parse(json['createdAt'] as String),
      applicantNickname = (json['applicant'] as Map<String, dynamic>)['nickname'] as String?,
      lastReviewReason = (json['lastReview'] as Map<String, dynamic>?)?['reason'] as String?;

  final int id;
  final String name;
  final String address;
  final LatLng position;
  final String? phone;
  final String openTime;
  final String closeTime;
  final int authRadiusM;
  final int courtCount;
  final ApprovalStatus status;
  final DateTime createdAt;

  /// 신청자 닉네임 (탈퇴했으면 "탈퇴한 사용자")
  final String? applicantNickname;
  final String? lastReviewReason;

  String get hoursLabel => openTime == closeTime ? '24시간' : '$openTime~$closeTime';
}

/// 운영자(ADMIN) 전용 API. 아니면 서버가 403 NOT_ADMIN
class AdminApi {
  AdminApi(this._api);

  final ApiClient _api;

  Future<List<GymApplication>> gyms({ApprovalStatus status = ApprovalStatus.pending}) async {
    final list = await _api.getList('/admin/gyms?status=${status.apiValue}');
    return [for (final g in list) GymApplication.fromJson(g as Map<String, dynamic>)];
  }

  /// 이미 처리된 신청이면 409 GYM_NOT_PENDING
  Future<void> approve(int gymId) => _api.post('/admin/gyms/$gymId/approve');

  Future<void> reject(int gymId, String reason) => _api.post('/admin/gyms/$gymId/reject', {'reason': reason});
}
