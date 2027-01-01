import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../auth/auth_controller.dart';
import '../auth/login_gate.dart';
import '../gym/gym_api.dart';
import '../match/match_api.dart';
import '../theme/tokens.dart';
import 'checked_in_screen.dart';
import 'gym_list_screen.dart';
import 'my_info_screen.dart';

/// 앱의 맨 아래 화면: 하단 탭 3개 (주변 체육관 / 내 게임 / 내 정보). 로그인 전(둘러보기)에도 같은 화면이다.
/// - 주변 체육관: 첫 화면 [GymListScreen]. 로그인 없이 볼 수 있다
/// - 내 게임: 체크인한 체육관의 매칭·게임·결과 ([CheckedInScreen]). 체크인하면 자동으로 이 탭으로, 체크아웃하면 주변 체육관으로
/// - 내 정보: [MyInfoScreen]
/// 로그인 전에 내 게임·내 정보를 누르면 로그인 화면부터 띄운다.
///
/// 로그인한 뒤에는 GET /me/current로 지금 상황을 읽는다.
/// 새로 고침: 푸시를 받을 때, 앱으로 돌아올 때, 그리고 매칭·게임이 진행 중이면 [AppServices.pollInterval]마다.
/// 새로 읽는 동안에도 이전 화면을 그대로 보여 준다 (깜빡이지 않게).
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  late HomeTab _tab;
  MeCurrent? _current;
  MyInfo? _me;
  ApiException? _error;
  Timer? _poll;
  bool _foreground = true;

  /// 늦게 도착한 이전 응답이 새 응답을 덮어쓰지 않게
  int _loadSeq = 0;

  /// 이 상태면 화면이 켜져 있는 동안 주기적으로 새로 읽는다
  static const _activeStatuses = {'QUEUED', 'MATCHED', 'PLAYING'};
  static const _confirmPoll = Duration(seconds: 3);

  /// 마지막 게임이 승패를 모으는 중이면 확정·무효가 될 때까지 새로 읽는다
  static const _openResults = {'ENDED'};

  AppServices get _services => widget.services;
  bool get _loggedIn => _services.auth.status == AuthStatus.loggedIn;

  @override
  void initState() {
    super.initState();
    if (_loggedIn) {
      // 로그인 전에 고른 탭(내 정보 등)이 있으면 그 탭으로 연다
      _tab = _services.homeTab.value;
      WidgetsBinding.instance.addObserver(this);
      _services.lastMessage.addListener(_reload);
      _services.refresh.addListener(_reload);
      _reload();
    } else {
      _tab = HomeTab.gyms;
      _services.homeTab.value = HomeTab.gyms;
      if (_services.gymSort.value == GymSort.similarGrade) _services.gymSort.value = GymSort.distance;
    }
  }

  @override
  void dispose() {
    _poll?.cancel();
    // 로그인 전 화면이면 붙인 적이 없지만, 떼는 건 붙이지 않았어도 괜찮다
    WidgetsBinding.instance.removeObserver(this);
    _services.lastMessage.removeListener(_reload);
    _services.refresh.removeListener(_reload);
    super.dispose();
  }

  Future<void> _reload() async {
    final seq = ++_loadSeq;
    _poll?.cancel();
    try {
      final results = await Future.wait<Object>([_services.match.current(), _services.match.me()]);
      if (!mounted || seq != _loadSeq) return;
      final previous = _current;
      final current = results[0] as MeCurrent;
      setState(() {
        _current = current;
        _me = results[1] as MyInfo;
        _error = null;
        // 체크인하면(앱을 켰을 때 이미 체크인해 있어도) 내 게임으로, 체크아웃하면 주변 체육관으로
        final wasCheckedIn = previous?.checkIn != null;
        final isCheckedIn = current.checkIn != null;
        if (isCheckedIn && (previous == null || !wasCheckedIn)) _tab = HomeTab.myGame;
        if (!isCheckedIn && wasCheckedIn && _tab == HomeTab.myGame) _tab = HomeTab.gyms;
        _services.homeTab.value = _tab;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() => _error = e);
    }
    _schedulePoll();
  }

  void _schedulePoll() {
    _poll?.cancel();
    final interval = _services.pollInterval;
    final current = _current;
    if (interval == null || !_foreground || !mounted || current == null) return;
    final active = _activeStatuses.contains(current.checkIn?.status) || _openResults.contains(current.lastGame?.status);
    // 팀 확인 중(3분)에는 확인 인원이 금방 바뀌므로 더 자주
    final confirming = current.game?.status == 'CONFIRMING' && interval > _confirmPoll;
    if (active) _poll = Timer(confirming ? _confirmPoll : interval, _reload);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    final foreground = state == AppLifecycleState.resumed;
    if (foreground == _foreground) return;
    _foreground = foreground;
    if (foreground) {
      _reload(); // 백그라운드에 있는 동안 바뀌었을 수 있다
    } else {
      _poll?.cancel();
    }
  }

  /// 로그인 전이면 로그인부터. 로그인하면 이 화면은 새 홈으로 바뀌므로 고른 탭을 먼저 적어 둔다
  Future<void> _selectTab(HomeTab tab) async {
    if (tab == _tab) return;
    if (tab != HomeTab.gyms && !_loggedIn) {
      _services.homeTab.value = tab;
      if (!await ensureLoggedIn(Navigator.of(context), _services.auth)) {
        _services.homeTab.value = HomeTab.gyms;
      }
      return;
    }
    setState(() => _tab = tab);
    _services.homeTab.value = tab;
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: AppColors.canvas,
      body: Stack(
        fit: StackFit.expand,
        children: [
          // 주변 체육관은 다른 탭에 갔다 와도 위치·목록을 다시 읽지 않게 살려 둔다
          Offstage(
            offstage: _tab != HomeTab.gyms,
            child: TickerMode(
              enabled: _tab == HomeTab.gyms,
              child: GymListScreen(services: _services, visible: _tab == HomeTab.gyms),
            ),
          ),
          if (_tab == HomeTab.myGame) _myGame(),
          if (_tab == HomeTab.myInfo) MyInfoScreen(services: _services),
        ],
      ),
      bottomNavigationBar: _BottomTabs(tab: _tab, onSelect: _selectTab),
    );
  }

  Widget _myGame() {
    final current = _current;
    final me = _me;
    if (current == null || me == null) {
      final error = _error;
      if (error == null) return const Center(child: CircularProgressIndicator());
      // 다시 시도해도 안 되는 경우(저장된 로그인의 계정이 없어짐 등)를 위해 로그아웃도 둔다
      return _Empty(
        message: error.message,
        actions: [
          FilledButton(onPressed: _reload, child: const Text('다시 시도')),
          TextButton(onPressed: _services.auth.logout, child: const Text('로그아웃')),
        ],
      );
    }
    final checkIn = current.checkIn;
    if (checkIn == null) {
      return _Empty(
        title: '체크인한 체육관이 없어요',
        message: '체육관에 가서 체크인하면 여기서 매칭하고 게임해요.',
        actions: [FilledButton(onPressed: () => _selectTab(HomeTab.gyms), child: const Text('주변 체육관 보기'))],
      );
    }
    return CheckedInScreen(services: _services, current: current, me: me, onChanged: _reload);
  }
}

class _Empty extends StatelessWidget {
  const _Empty({this.title, required this.message, required this.actions});

  final String? title;
  final String message;
  final List<Widget> actions;

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Center(
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.xxl),
          child: Column(
            mainAxisSize: .min,
            spacing: AppSpacing.md,
            children: [
              if (title != null) Text(title!, style: AppTextStyles.cardTitle),
              Text(message, style: AppTextStyles.cardMeta, textAlign: TextAlign.center),
              ...actions,
            ],
          ),
        ),
      ),
    );
  }
}

/// 하단 탭: 흰 바탕 + 위 테두리, 고른 탭은 검정 굵게, 나머지는 회색
class _BottomTabs extends StatelessWidget {
  const _BottomTabs({required this.tab, required this.onSelect});

  final HomeTab tab;
  final ValueChanged<HomeTab> onSelect;

  @override
  Widget build(BuildContext context) {
    final labelStyle = WidgetStateTextStyle.resolveWith(
      (states) => AppTextStyles.tabLabel.copyWith(
        color: states.contains(WidgetState.selected) ? AppColors.text : AppColors.textTertiary,
        fontWeight: states.contains(WidgetState.selected) ? FontWeight.w800 : FontWeight.w600,
      ),
    );
    final iconTheme = WidgetStateProperty.resolveWith(
      (states) => IconThemeData(
        size: 26,
        color: states.contains(WidgetState.selected) ? AppColors.text : AppColors.textTertiary,
      ),
    );
    return DecoratedBox(
      decoration: const BoxDecoration(
        border: Border(top: BorderSide(color: AppColors.line)),
      ),
      child: NavigationBarTheme(
        data: NavigationBarThemeData(
          backgroundColor: AppColors.surface,
          indicatorColor: Colors.transparent,
          surfaceTintColor: Colors.transparent,
          elevation: 0,
          height: 68,
          labelTextStyle: labelStyle,
          iconTheme: iconTheme,
        ),
        child: NavigationBar(
          selectedIndex: tab.index,
          onDestinationSelected: (i) => onSelect(HomeTab.values[i]),
          destinations: const [
            NavigationDestination(icon: Icon(Icons.location_on_outlined), label: '주변 체육관'),
            NavigationDestination(icon: Icon(Icons.bolt_outlined), label: '내 게임'),
            NavigationDestination(icon: Icon(Icons.person_outline), label: '내 정보'),
          ],
        ),
      ),
    );
  }
}
