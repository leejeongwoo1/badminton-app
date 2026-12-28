import 'package:flutter_naver_map/flutter_naver_map.dart';
import 'package:material_ui/material_ui.dart';

import '../location/location_service.dart';
import 'gym_map.dart';

/// 위치를 하나 고르게 하고, 고른 좌표를 돌려준다 (취소하면 null). 테스트에서는 가짜로 바꿔 끼운다.
/// [me]는 지도에 표시할 내 현재 위치 (모르면 null).
typedef LocationPicker = Future<LatLng?> Function(BuildContext context, {required LatLng initial, LatLng? me});

/// 기본: 지도 화면을 띄운다.
Future<LatLng?> pickLocationOnMap(BuildContext context, {required LatLng initial, LatLng? me}) => Navigator.of(context)
    .push<LatLng>(
      MaterialPageRoute(
        builder: (_) => LocationPickerScreen(initial: initial, me: me),
      ),
    );

/// 현재 위치를 모를 때 지도를 시작하는 곳 (서울시청)
const defaultMapCenter = LatLng(37.5666, 126.9784);

/// 지도를 움직여 가운데 핀을 체육관 위에 맞추고 '이 위치로 정하기'를 누른다.
class LocationPickerScreen extends StatefulWidget {
  const LocationPickerScreen({super.key, required this.initial, this.me});

  final LatLng initial;
  final LatLng? me;

  @override
  State<LocationPickerScreen> createState() => _LocationPickerScreenState();
}

class _LocationPickerScreenState extends State<LocationPickerScreen> {
  NaverMapController? _controller;
  late LatLng _center = widget.initial;

  Future<void> _readCenter() async {
    final controller = _controller;
    if (controller == null) return;
    final target = (await controller.getCameraPosition()).target;
    if (mounted) setState(() => _center = LatLng(target.latitude, target.longitude));
  }

  Future<void> _moveTo(LatLng to) async {
    await _controller?.updateCamera(NCameraUpdate.scrollAndZoomTo(target: NLatLng(to.latitude, to.longitude)));
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final me = widget.me;
    return Scaffold(
      appBar: AppBar(title: const Text('체육관 위치 정하기')),
      body: Column(
        crossAxisAlignment: .stretch,
        children: [
          Expanded(
            child: naverMapClientId.isEmpty
                ? Center(
                    child: Text(
                      '지도 없음 (네이버 지도 Client ID 필요)\n시작 위치를 그대로 쓸 수 있어요.',
                      textAlign: TextAlign.center,
                      style: theme.textTheme.bodyMedium,
                    ),
                  )
                : Stack(
                    children: [
                      NaverMap(
                        options: NaverMapViewOptions(
                          initialCameraPosition: NCameraPosition(
                            target: NLatLng(widget.initial.latitude, widget.initial.longitude),
                            zoom: 17,
                          ),
                        ),
                        onMapReady: (controller) {
                          _controller = controller;
                          if (me != null) {
                            controller.getLocationOverlay()
                              ..setPosition(NLatLng(me.latitude, me.longitude))
                              ..setIsVisible(true);
                          }
                        },
                        onCameraIdle: _readCenter,
                      ),
                      // 가운데 고정 핀: 핀의 아래 끝이 지도 가운데에 오도록 위로 올린다
                      IgnorePointer(
                        child: Center(
                          child: Transform.translate(
                            offset: const Offset(0, -16),
                            child: Icon(Icons.location_on, size: 48, color: theme.colorScheme.error),
                          ),
                        ),
                      ),
                      if (me != null)
                        Positioned(
                          right: 12,
                          bottom: 12,
                          child: FloatingActionButton.small(
                            tooltip: '내 위치로',
                            onPressed: () => _moveTo(me),
                            child: const Icon(Icons.my_location),
                          ),
                        ),
                    ],
                  ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(24, 16, 24, 16),
              child: Column(
                crossAxisAlignment: .stretch,
                spacing: 12,
                children: [
                  Text('지도를 움직여 빨간 핀을 체육관 건물 위에 맞춰 주세요.', style: theme.textTheme.bodyMedium),
                  Text(
                    '${_center.latitude.toStringAsFixed(5)}, ${_center.longitude.toStringAsFixed(5)}',
                    style: theme.textTheme.bodySmall,
                  ),
                  FilledButton(onPressed: () => Navigator.of(context).pop(_center), child: const Text('이 위치로 정하기')),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}
