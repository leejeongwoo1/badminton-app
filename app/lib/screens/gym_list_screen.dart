import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../auth/auth_controller.dart';
import '../auth/login_gate.dart';
import '../gym/gym_api.dart';
import '../gym/gym_card.dart';
import '../gym/gym_map.dart';
import '../location/location_service.dart';
import '../theme/tokens.dart';
import '../theme/wordmark.dart';
import 'gym_detail_screen.dart';
import 'gym_register_screen.dart';

/// 첫 화면: 주변 체육관 (docs/ui/첫화면.png). 로그인 없이도 볼 수 있다.
/// - 상단: 로고 + 번개민턴, 이름 검색(돋보기), 현재 동네 버튼(누르면 위치를 다시 확인)
/// - '지금 칠 수 있는 곳 N곳'(서버가 지금 운영 중인 곳만 준다) + 목록/지도 전환
/// - 정렬 칩: 가까운 순 / 사람 많은 순 / 내 급수 비슷(로그인 필요, 앱에서 정렬)
/// - 보이는 동안 [AppServices.gymListInterval]마다 자동으로, 당기면 위치부터 다시 읽는다
/// - 위치 권한이 없으면 목록 자리에 안내 + 이름 검색, 목록 맨 아래에 체육관 등록
class GymListScreen extends StatefulWidget {
  const GymListScreen({super.key, required this.services, this.visible = true});

  final AppServices services;

  /// 다른 탭을 보고 있으면 false → 자동 새로 고침을 멈춘다
  final bool visible;

  @override
  State<GymListScreen> createState() => _GymListScreenState();
}

enum _View { list, map }

class _GymListScreenState extends State<GymListScreen> with WidgetsBindingObserver {
  final _searchController = TextEditingController();
  LocationResult? _location;
  String? _place;
  List<GymSummary>? _gyms;
  String? _error;
  bool _loading = true;
  _View _view = _View.list;
  Timer? _timer;
  bool _foreground = true;

  /// 내 급수 ('내 급수 비슷' 정렬용, 처음 고를 때 한 번 읽는다)
  Grade? _myGrade;

  /// 돋보기를 눌러 검색창을 열었는가, 검색 결과를 보고 있는가
  bool _searchOpen = false;
  bool _searching = false;

  /// 늦게 도착한 이전 응답이 새 응답을 덮어쓰지 않게
  int _loadSeq = 0;

  AppServices get _services => widget.services;
  GymSort get _sort => _services.gymSort.value;

  LatLng? get _myPosition => switch (_location) {
    LocationOk(:final position) => position,
    _ => null,
  };

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _services.refresh.addListener(_reload);
    _locateAndLoad();
  }

  @override
  void didUpdateWidget(GymListScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.visible != widget.visible) {
      if (widget.visible) {
        _reload(); // 다른 탭에 있는 동안 바뀌었을 수 있다
      } else {
        _timer?.cancel();
      }
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    final foreground = state == AppLifecycleState.resumed;
    if (foreground == _foreground) return;
    _foreground = foreground;
    if (foreground && widget.visible) {
      _reload();
    } else {
      _timer?.cancel();
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    _services.refresh.removeListener(_reload);
    _searchController.dispose();
    super.dispose();
  }

  /// 위치를 확인하고(처음이면 권한을 묻는다) 목록을 읽는다. 동네 이름은 따로 채운다
  Future<void> _locateAndLoad() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    final location = await _services.location.current();
    if (!mounted) return;
    setState(() => _location = location);
    if (location is LocationOk) {
      _services.location.placeName(location.position).then((place) {
        if (mounted) setState(() => _place = place);
      });
    }
    await _load();
  }

  /// 지금 보던 목록(주변 또는 검색)을 위치는 그대로 두고 다시 읽는다
  Future<void> _load() async {
    final seq = ++_loadSeq;
    _timer?.cancel();
    final position = _myPosition;
    final query = _searchController.text.trim();
    if (!_searching && position == null) {
      setState(() => _loading = false);
      return;
    }
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final sort = _sort;
      var gyms = _searching
          ? await _services.gyms.search(query, at: position)
          : await _services.gyms.nearby(position!, sort: sort);
      if (!_searching && sort == GymSort.similarGrade) {
        gyms = _bySimilarGrade(gyms, _myGrade ??= await _loadMyGrade());
      }
      if (mounted && seq == _loadSeq) setState(() => _gyms = gyms);
    } on ApiException catch (e) {
      if (mounted && seq == _loadSeq) setState(() => _error = e.message);
    } finally {
      if (mounted && seq == _loadSeq) setState(() => _loading = false);
    }
    _scheduleAutoRefresh();
  }

  Future<Grade?> _loadMyGrade() async {
    final me = await _services.match.me();
    return Grade.values.where((g) => g.apiValue == me.grade).firstOrNull;
  }

  /// 주 급수가 내 급수와 가까운 순 (같으면 서버가 준 가까운 순). 주 급수가 없는(아무도 없는) 곳은 맨 뒤
  static List<GymSummary> _bySimilarGrade(List<GymSummary> gyms, Grade? mine) {
    if (mine == null) return gyms;
    int gap(GymSummary g) => g.mainGrade == null ? 99 : (g.mainGrade!.index - mine.index).abs();
    final indexed = gyms.indexed.toList()
      ..sort((a, b) {
        final byGap = gap(a.$2) - gap(b.$2);
        return byGap != 0 ? byGap : a.$1 - b.$1;
      });
    return [for (final (_, g) in indexed) g];
  }

  void _scheduleAutoRefresh() {
    _timer?.cancel();
    final interval = _services.gymListInterval;
    if (interval == null || !widget.visible || !_foreground || !mounted) return;
    _timer = Timer(interval, _load);
  }

  /// 당겨서 새로 고침·체크인 후: 주변 목록이면 위치부터 다시
  Future<void> _reload() => _searching ? _load() : _locateAndLoad();

  Future<void> _selectSort(GymSort sort) async {
    if (sort == _sort) return;
    if (sort == GymSort.similarGrade && _services.auth.status != AuthStatus.loggedIn) {
      // 로그인하면 홈이 새로 만들어진다 → 새 화면이 이 정렬로 시작하도록 먼저 적어 둔다
      final navigator = Navigator.of(context);
      final previous = _sort;
      _services.gymSort.value = sort;
      if (!await ensureLoggedIn(navigator, _services.auth)) {
        _services.gymSort.value = previous;
      }
      return;
    }
    setState(() => _services.gymSort.value = sort);
    await _load();
  }

  Future<void> _search(String query) async {
    if (query.trim().isEmpty) {
      _closeSearch();
      return;
    }
    setState(() => _searching = true);
    await _load();
  }

  void _closeSearch() {
    _searchController.clear();
    setState(() {
      _searchOpen = false;
      _searching = false;
      _gyms = null;
    });
    _locateAndLoad();
  }

  /// 체크인하면 상세 화면이 [RefreshSignal]로 알리고, 홈이 '내 게임' 탭으로 바꾼다
  void _open(GymSummary gym) {
    Navigator.of(context).push<bool>(
      MaterialPageRoute(
        builder: (_) => GymDetailScreen(services: _services, gym: gym),
      ),
    );
  }

  /// 로그인 전이면 로그인부터. 로그인하면 이 화면은 홈의 새 목록으로 바뀌므로 navigator·messenger를 미리 잡아 둔다
  Future<void> _register() async {
    final navigator = Navigator.of(context);
    final messenger = ScaffoldMessenger.of(context);
    if (!await ensureLoggedIn(navigator, _services.auth)) return;
    final registered = await navigator.push<bool>(
      MaterialPageRoute(builder: (_) => GymRegisterScreen(services: _services)),
    );
    if (registered != true) return;
    messenger.showSnackBar(const SnackBar(content: Text('등록 신청했어요. 운영자가 확인하고 승인하면 알려 드릴게요. (내 정보에서 확인)')));
    _services.refresh.fire();
  }

  String get _title {
    final count = _gyms?.length;
    if (_searching) return count == null ? '검색 결과' : '검색 결과 $count곳';
    return count == null || _myPosition == null ? '지금 칠 수 있는 곳' : '지금 칠 수 있는 곳 $count곳';
  }

  @override
  Widget build(BuildContext context) {
    final showMap = _view == _View.map && !_searching && _myPosition != null;
    return Scaffold(
      backgroundColor: AppColors.canvas,
      body: SafeArea(
        bottom: false,
        child: Column(
          crossAxisAlignment: .stretch,
          children: [
            _Header(
              place: _place,
              location: _location,
              searchOpen: _searchOpen,
              onSearch: () => _searchOpen ? _closeSearch() : setState(() => _searchOpen = true),
              onPlace: _locateAndLoad,
            ),
            if (_searchOpen)
              Padding(
                padding: const EdgeInsets.fromLTRB(AppSpacing.screen, 0, AppSpacing.screen, AppSpacing.md),
                child: _SearchField(controller: _searchController, onSubmitted: _search),
              ),
            Padding(
              padding: const EdgeInsets.fromLTRB(AppSpacing.screen, AppSpacing.xs, AppSpacing.screen, AppSpacing.md),
              child: Row(
                children: [
                  Expanded(child: Text(_title, style: AppTextStyles.screenTitle)),
                  if (!_searching) _ViewToggle(value: _view, onChanged: (v) => setState(() => _view = v)),
                ],
              ),
            ),
            if (!_searching)
              SizedBox(
                height: 36,
                child: ListView(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: AppSpacing.screen),
                  children: [
                    for (final sort in GymSort.values)
                      Padding(
                        padding: const EdgeInsets.only(right: AppSpacing.sm),
                        child: _SortChip(label: sort.label, selected: sort == _sort, onTap: () => _selectSort(sort)),
                      ),
                  ],
                ),
              ),
            const SizedBox(height: AppSpacing.md),
            if (_loading) const LinearProgressIndicator(minHeight: 2) else const SizedBox(height: 2),
            Expanded(child: showMap ? _map() : _list()),
          ],
        ),
      ),
    );
  }

  Widget _map() {
    final gyms = _gyms ?? const [];
    if (naverMapClientId.isEmpty) {
      return const Center(child: Text('지도를 쓸 수 없어요. (네이버 지도 Client ID 필요)', style: AppTextStyles.cardMeta));
    }
    return GymMap(gyms: gyms, myPosition: _myPosition!, onTapGym: _open, height: null);
  }

  Widget _list() {
    final gyms = _gyms;
    return RefreshIndicator(
      onRefresh: _reload,
      child: ListView(
        padding: const EdgeInsets.fromLTRB(AppSpacing.screen, AppSpacing.sm, AppSpacing.screen, AppSpacing.xxl),
        children: [
          if (!_searching)
            if (_location case final LocationFailed failed)
              _LocationNotice(failed: failed, onRetry: _locateAndLoad, services: _services)
            else if (_location case LocationOk(precise: false))
              _Notice(
                message: '대략적인 위치만 허용돼 있어요. 체크인하려면 \'정확한 위치\'를 켜 주세요.',
                action: TextButton(onPressed: _services.location.openSettings, child: const Text('설정 열기')),
              ),
          if (_error != null) _Notice(message: _error!),
          if (!_loading && _error == null && gyms != null && gyms.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: AppSpacing.xxl),
              child: Text(
                _searching ? '\'${_searchController.text.trim()}\' 이름의 체육관이 없어요.' : '5km 안에 지금 운영 중인 체육관이 없어요.',
                style: AppTextStyles.cardMeta,
                textAlign: TextAlign.center,
              ),
            ),
          if (gyms != null && (_searching || _myPosition != null))
            for (final gym in gyms)
              Padding(
                padding: const EdgeInsets.only(bottom: AppSpacing.md),
                child: GymCard(gym: gym, onTap: () => _open(gym)),
              ),
          if (!_loading) _RegisterLink(onTap: _register),
        ],
      ),
    );
  }
}

class _Header extends StatelessWidget {
  const _Header({
    required this.place,
    required this.location,
    required this.searchOpen,
    required this.onSearch,
    required this.onPlace,
  });

  final String? place;
  final LocationResult? location;
  final bool searchOpen;
  final VoidCallback onSearch;
  final VoidCallback onPlace;

  @override
  Widget build(BuildContext context) {
    final label = switch (location) {
      LocationFailed() => '위치 꺼짐',
      LocationOk() => place ?? '내 위치',
      null => '위치 확인 중',
    };
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppSpacing.screen, AppSpacing.md, AppSpacing.screen, AppSpacing.lg),
      child: Row(
        children: [
          const BrandMark(),
          const SizedBox(width: AppSpacing.sm),
          const Text('번개민턴', style: AppTextStyles.brand),
          const Spacer(),
          IconButton(
            tooltip: searchOpen ? '검색 닫기' : '이름으로 찾기',
            icon: Icon(searchOpen ? Icons.close : Icons.search, color: AppColors.text),
            onPressed: onSearch,
          ),
          Material(
            color: AppColors.surface,
            shape: const StadiumBorder(side: BorderSide(color: AppColors.line)),
            child: InkWell(
              customBorder: const StadiumBorder(),
              onTap: onPlace,
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: AppSpacing.md, vertical: AppSpacing.sm),
                child: Row(
                  mainAxisSize: .min,
                  children: [
                    const Icon(Icons.location_on_outlined, size: 16, color: AppColors.text),
                    const SizedBox(width: AppSpacing.xs),
                    Text(label, style: AppTextStyles.chip),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _SearchField extends StatelessWidget {
  const _SearchField({required this.controller, required this.onSubmitted});

  final TextEditingController controller;
  final ValueChanged<String> onSubmitted;

  @override
  Widget build(BuildContext context) {
    final border = OutlineInputBorder(
      borderRadius: BorderRadius.circular(AppRadius.segment),
      borderSide: const BorderSide(color: AppColors.line),
    );
    return TextField(
      controller: controller,
      autofocus: true,
      decoration: InputDecoration(
        hintText: '체육관 이름으로 찾기',
        prefixIcon: const Icon(Icons.search),
        filled: true,
        fillColor: AppColors.surface,
        isDense: true,
        border: border,
        enabledBorder: border,
      ),
      textInputAction: TextInputAction.search,
      onSubmitted: onSubmitted,
    );
  }
}

/// 목록/지도 전환 (회색 바탕 + 고른 쪽만 흰 알약)
class _ViewToggle extends StatelessWidget {
  const _ViewToggle({required this.value, required this.onChanged});

  final _View value;
  final ValueChanged<_View> onChanged;

  @override
  Widget build(BuildContext context) {
    Widget segment(_View view, String label) {
      final selected = view == value;
      return GestureDetector(
        onTap: () => onChanged(view),
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg, vertical: AppSpacing.sm),
          decoration: BoxDecoration(
            color: selected ? AppColors.surface : Colors.transparent,
            borderRadius: BorderRadius.circular(AppRadius.segment - AppSpacing.xs),
          ),
          child: Text(
            label,
            style: AppTextStyles.chip.copyWith(color: selected ? AppColors.text : AppColors.textSecondary),
          ),
        ),
      );
    }

    return Container(
      padding: const EdgeInsets.all(AppSpacing.xs),
      decoration: BoxDecoration(color: AppColors.chipFill, borderRadius: BorderRadius.circular(AppRadius.segment)),
      child: Row(mainAxisSize: .min, children: [segment(_View.list, '목록'), segment(_View.map, '지도')]),
    );
  }
}

/// 정렬 칩: 고르면 검정 바탕 흰 글자, 아니면 흰 바탕 + 테두리
class _SortChip extends StatelessWidget {
  const _SortChip({required this.label, required this.selected, required this.onTap});

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: selected ? AppColors.text : AppColors.surface,
      shape: StadiumBorder(side: BorderSide(color: selected ? AppColors.text : AppColors.line)),
      child: InkWell(
        customBorder: const StadiumBorder(),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
          child: Center(
            widthFactor: 1,
            child: Text(
              label,
              style: AppTextStyles.chip.copyWith(color: selected ? AppColors.surface : AppColors.text),
            ),
          ),
        ),
      ),
    );
  }
}

class _RegisterLink extends StatelessWidget {
  const _RegisterLink({required this.onTap});

  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(top: AppSpacing.sm),
      child: Row(
        mainAxisAlignment: .center,
        children: [
          const Text('찾는 체육관이 없나요?', style: AppTextStyles.cardMeta),
          TextButton(onPressed: onTap, child: const Text('체육관 등록')),
        ],
      ),
    );
  }
}

class _LocationNotice extends StatelessWidget {
  const _LocationNotice({required this.failed, required this.onRetry, required this.services});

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
    return _Notice(message: '${failed.message}\n위 돋보기로 체육관 이름을 찾아 현황을 볼 수 있어요.', action: action);
  }
}

class _Notice extends StatelessWidget {
  const _Notice({required this.message, this.action});

  final String message;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    return Container(
      margin: const EdgeInsets.only(bottom: AppSpacing.md),
      padding: const EdgeInsets.fromLTRB(AppSpacing.lg, AppSpacing.md, AppSpacing.sm, AppSpacing.sm),
      decoration: BoxDecoration(color: AppColors.surface, borderRadius: BorderRadius.circular(AppRadius.card)),
      child: Column(
        crossAxisAlignment: .stretch,
        children: [
          Text(message, style: AppTextStyles.cardMeta.copyWith(color: AppColors.text)),
          if (action != null) Align(alignment: Alignment.centerRight, child: action),
          if (action == null) const SizedBox(height: AppSpacing.sm),
        ],
      ),
    );
  }
}
