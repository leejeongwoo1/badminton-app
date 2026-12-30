import 'package:flutter_naver_map/flutter_naver_map.dart';
import 'package:material_ui/material_ui.dart';

import '../location/location_service.dart';
import 'gym_api.dart';

/// 네이버 지도 Client ID. 저장소에 올리지 않고 실행할 때 넣는다:
/// flutter run --dart-define=NAVER_MAP_CLIENT_ID=발급받은_ID
const naverMapClientId = String.fromEnvironment('NAVER_MAP_CLIENT_ID');

/// 앱 시작 시 한 번. Client ID가 없으면 지도를 쓰지 않는다 (목록만).
Future<void> initNaverMap() async {
  if (naverMapClientId.isEmpty) return;
  await FlutterNaverMap().init(clientId: naverMapClientId, onAuthFailed: (e) => debugPrint('[map] 네이버 지도 인증 실패: $e'));
}

/// 지도를 체육관들에 맞출 때의 여백. 마커 좌표는 핀의 아래 끝이라
/// 핀 그림은 좌표 위로(약 40dp), 이름은 아래로 그려진다 → 위쪽 여백을 가장 크게, 좌우는 이름 절반 너비만큼.
const markerPadding = EdgeInsets.fromLTRB(64, 72, 64, 40);

/// 주변 체육관 지도: 내 위치 + 체육관 핀(이름), 핀을 누르면 상세로.
class GymMap extends StatefulWidget {
  const GymMap({super.key, required this.gyms, required this.myPosition, required this.onTapGym, this.height = 240});

  final List<GymSummary> gyms;

  /// null이면 주어진 공간을 모두 채운다 (첫 화면의 지도 보기)
  final double? height;
  final LatLng myPosition;
  final void Function(GymSummary gym) onTapGym;

  @override
  State<GymMap> createState() => _GymMapState();
}

class _GymMapState extends State<GymMap> {
  NaverMapController? _controller;

  NLatLng get _me => NLatLng(widget.myPosition.latitude, widget.myPosition.longitude);

  @override
  void didUpdateWidget(GymMap oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.gyms != widget.gyms || oldWidget.myPosition != widget.myPosition) _draw();
  }

  Future<void> _draw() async {
    final controller = _controller;
    if (controller == null) return;
    controller.getLocationOverlay()
      ..setPosition(_me)
      ..setIsVisible(true);
    await controller.clearOverlays(type: NOverlayType.marker);
    await controller.addOverlayAll({
      for (final gym in widget.gyms)
        NMarker(
          id: 'gym-${gym.id}',
          position: NLatLng(gym.position.latitude, gym.position.longitude),
          caption: NOverlayCaption(text: gym.name),
        )..setOnTapListener((_) => widget.onTapGym(gym)),
    });
    // 나와 체육관이 모두 보이게
    if (widget.gyms.isNotEmpty) {
      final bounds = NLatLngBounds.from([
        _me,
        for (final g in widget.gyms) NLatLng(g.position.latitude, g.position.longitude),
      ]);
      await controller.updateCamera(NCameraUpdate.fitBounds(bounds, padding: markerPadding));
    }
  }

  @override
  Widget build(BuildContext context) {
    if (naverMapClientId.isEmpty) return const SizedBox.shrink();
    return SizedBox(
      height: widget.height ?? double.infinity,
      child: NaverMap(
        options: NaverMapViewOptions(initialCameraPosition: NCameraPosition(target: _me, zoom: 13)),
        onMapReady: (controller) {
          _controller = controller;
          _draw();
        },
      ),
    );
  }
}

/// 체육관 하나의 위치 (관리자 승인 화면). Client ID가 없으면 지도 대신 좌표만 보여 준다
class GymLocationMap extends StatelessWidget {
  const GymLocationMap({super.key, required this.name, required this.position, this.height = 220});

  final String name;
  final LatLng position;
  final double height;

  @override
  Widget build(BuildContext context) {
    final at = NLatLng(position.latitude, position.longitude);
    final coords = '${position.latitude.toStringAsFixed(6)}, ${position.longitude.toStringAsFixed(6)}';
    if (naverMapClientId.isEmpty) {
      final theme = Theme.of(context);
      return Container(
        height: 96,
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: theme.colorScheme.surfaceContainerHighest,
          borderRadius: BorderRadius.circular(12),
        ),
        child: Text('지도 없음 (네이버 지도 Client ID 필요)\n$coords', textAlign: TextAlign.center),
      );
    }
    return ClipRRect(
      borderRadius: BorderRadius.circular(12),
      child: SizedBox(
        height: height,
        child: NaverMap(
          options: NaverMapViewOptions(initialCameraPosition: NCameraPosition(target: at, zoom: 16)),
          onMapReady: (controller) => controller.addOverlay(
            NMarker(
              id: 'gym',
              position: at,
              caption: NOverlayCaption(text: name),
            ),
          ),
        ),
      ),
    );
  }
}
