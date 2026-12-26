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
  const GymMap({super.key, required this.gyms, required this.myPosition, required this.onTapGym});

  final List<GymSummary> gyms;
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
      height: 240,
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
