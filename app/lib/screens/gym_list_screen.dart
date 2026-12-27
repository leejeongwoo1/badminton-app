import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../auth/auth_controller.dart';
import '../auth/login_gate.dart';
import '../gym/gym_api.dart';
import '../gym/gym_map.dart';
import '../location/location_service.dart';
import 'gym_detail_screen.dart';
import 'gym_register_screen.dart';
import 'home_screen.dart';

/// 체육관 찾기 (체크인 전 화면, 로그인 전에는 둘러보기 화면)
/// - 로그인 없이도 목록·지도·상세·현황을 볼 수 있다. 체크인·체육관 등록을 누르면 로그인부터
/// - 위치 권한이 있으면 주변 5km 체육관을 가까운 순으로 (+ 지도)
/// - 권한이 없으면 안내 + 이름 검색 (체크인은 위치가 있어야 가능)
class GymListScreen extends StatefulWidget {
  const GymListScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<GymListScreen> createState() => _GymListScreenState();
}

class _GymListScreenState extends State<GymListScreen> {
  final _searchController = TextEditingController();
  LocationResult? _location;
  List<GymSummary>? _gyms;
  String? _error;
  bool _loading = true;

  /// 검색어로 찾은 결과를 보고 있는가 (아니면 주변 목록)
  bool _searching = false;

  LatLng? get _myPosition => switch (_location) {
    LocationOk(:final position) => position,
    _ => null,
  };

  @override
  void initState() {
    super.initState();
    widget.services.refresh.addListener(_reload);
    _locateAndLoad();
  }

  @override
  void dispose() {
    widget.services.refresh.removeListener(_reload);
    _searchController.dispose();
    super.dispose();
  }

  /// 위치를 확인하고(처음이면 권한을 묻는다) 주변 목록을 불러온다
  Future<void> _locateAndLoad() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    final location = await widget.services.location.current();
    if (!mounted) return;
    setState(() => _location = location);
    if (location is LocationOk && !_searching) {
      await _run(() => widget.services.gyms.nearby(location.position));
    } else {
      setState(() => _loading = false);
    }
  }

  Future<void> _search(String query) async {
    final q = query.trim();
    if (q.isEmpty) {
      setState(() => _searching = false);
      await _locateAndLoad();
      return;
    }
    setState(() => _searching = true);
    await _run(() => widget.services.gyms.search(q, at: _myPosition));
  }

  Future<void> _run(Future<List<GymSummary>> Function() load) async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final gyms = await load();
      if (mounted) setState(() => _gyms = gyms);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  /// 지금 보던 목록(주변 또는 검색)을 다시 읽는다
  Future<void> _reload() => _searching ? _search(_searchController.text) : _locateAndLoad();

  /// 체크인하면 상세 화면이 [RefreshSignal]로 알리고, 홈이 체크인 화면으로 바꾼다
  void _open(GymSummary gym) {
    Navigator.of(context).push<bool>(
      MaterialPageRoute(builder: (_) => GymDetailScreen(services: widget.services, gym: gym)),
    );
  }

  /// 로그인 전이면 로그인부터. 로그인하면 이 화면은 홈의 새 목록으로 바뀌므로 navigator·messenger를 미리 잡아 둔다
  Future<void> _register() async {
    final navigator = Navigator.of(context);
    final messenger = ScaffoldMessenger.of(context);
    if (!await ensureLoggedIn(navigator, widget.services.auth)) return;
    final registered = await navigator
        .push<bool>(MaterialPageRoute(builder: (_) => GymRegisterScreen(services: widget.services)));
    if (registered != true) return;
    messenger.showSnackBar(
      const SnackBar(content: Text('등록 신청했어요. 운영자가 확인하고 승인하면 알려 드릴게요. (내 정보에서 확인)')),
    );
    if (mounted) {
      _searchController.clear();
      _searching = false;
    }
    widget.services.refresh.fire();
  }

  @override
  Widget build(BuildContext context) {
    final gyms = _gyms;
    return Scaffold(
      appBar: AppBar(
        title: const Text('체육관 찾기'),
        actions: [
          if (widget.services.auth.status == AuthStatus.loggedIn)
            AccountMenu(services: widget.services)
          else
            TextButton(
              onPressed: () => ensureLoggedIn(Navigator.of(context), widget.services.auth),
              child: const Text('로그인'),
            ),
        ],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: _register,
        icon: const Icon(Icons.add_location_alt),
        label: const Text('체육관 등록'),
      ),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: ListView(
          padding: const EdgeInsets.only(bottom: 96),
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
              child: TextField(
                controller: _searchController,
                decoration: InputDecoration(
                  hintText: '체육관 이름으로 찾기',
                  prefixIcon: const Icon(Icons.search),
                  suffixIcon: _searching
                      ? IconButton(
                          tooltip: '검색 지우기',
                          icon: const Icon(Icons.clear),
                          onPressed: () {
                            _searchController.clear();
                            _search('');
                          },
                        )
                      : null,
                ),
                textInputAction: TextInputAction.search,
                onSubmitted: _search,
              ),
            ),
            if (_location case final LocationFailed failed)
              _LocationBanner(failed: failed, onRetry: _locateAndLoad, services: widget.services),
            if (_location case LocationOk(precise: false))
              _Banner(
                message: '대략적인 위치만 허용돼 있어요. 체크인하려면 \'정확한 위치\'를 켜 주세요.',
                action: TextButton(onPressed: widget.services.location.openSettings, child: const Text('설정 열기')),
              ),
            if (!_searching && gyms != null && gyms.isNotEmpty && _myPosition != null)
              GymMap(gyms: gyms, myPosition: _myPosition!, onTapGym: _open),
            if (_loading) const LinearProgressIndicator(),
            if (_error != null) Padding(padding: const EdgeInsets.all(16), child: Text(_error!)),
            if (!_loading && _error == null && gyms != null && gyms.isEmpty && (_searching || _myPosition != null))
              Padding(
                padding: const EdgeInsets.all(24),
                child: Text(
                  _searching
                      ? '\'${_searchController.text.trim()}\' 이름의 체육관이 없어요.'
                      : '5km 안에 등록된 체육관이 없어요.\n지금 체육관에 있다면 직접 등록해 보세요.',
                ),
              ),
            if (gyms != null && (_searching || _myPosition != null))
              for (final gym in gyms) _GymTile(gym: gym, onTap: () => _open(gym)),
          ],
        ),
      ),
    );
  }
}

class _GymTile extends StatelessWidget {
  const _GymTile({required this.gym, required this.onTap});

  final GymSummary gym;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      title: Text(gym.name),
      subtitle: Text(
        [
          gym.address,
          [
            gym.isOpenNow ? '운영 중' : '운영 시간 아님',
            gym.hoursLabel,
            '코트 ${gym.courtCount}면',
            '체크인 ${gym.checkedInCount}명',
          ].join(' · '),
        ].join('\n'),
      ),
      isThreeLine: true,
      trailing: gym.distanceLabel == null ? null : Text(gym.distanceLabel!),
      onTap: onTap,
    );
  }
}

class _LocationBanner extends StatelessWidget {
  const _LocationBanner({required this.failed, required this.onRetry, required this.services});

  final LocationFailed failed;
  final VoidCallback onRetry;
  final AppServices services;

  @override
  Widget build(BuildContext context) {
    final action = switch (failed.problem) {
      LocationProblem.deniedForever => TextButton(
        onPressed: services.location.openSettings,
        child: const Text('설정 열기'),
      ),
      LocationProblem.denied => TextButton(onPressed: onRetry, child: const Text('권한 허용하기')),
      LocationProblem.serviceDisabled ||
      LocationProblem.unavailable => TextButton(onPressed: onRetry, child: const Text('다시 확인')),
    };
    return _Banner(message: '${failed.message}\n위치 없이도 이름으로 체육관을 찾아 현황을 볼 수 있어요.', action: action);
  }
}

class _Banner extends StatelessWidget {
  const _Banner({required this.message, required this.action});

  final String message;
  final Widget action;

  @override
  Widget build(BuildContext context) {
    return Card(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 8, 8),
        child: Column(
          crossAxisAlignment: .stretch,
          children: [
            Text(message),
            Align(alignment: Alignment.centerRight, child: action),
          ],
        ),
      ),
    );
  }
}
