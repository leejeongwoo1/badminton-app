import 'dart:async';

import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../match/match_api.dart';
import 'checked_in_screen.dart';
import 'delete_account_screen.dart';
import 'gym_list_screen.dart';

/// 로그인 후 첫 화면 (로그인 전에는 둘러보기 = [GymListScreen]이 맨 아래 화면). GET /me/current로 지금 상황을 보고 화면을 고른다.
/// - 체크인 안 함 → 체육관 찾기
/// - 체크인 중 → 체육관 화면 (매칭·게임·점수)
///
/// 새로 고침: 푸시를 받을 때, 앱으로 돌아올 때, 그리고 매칭·게임이 진행 중이면 [AppServices.pollInterval]마다.
/// 새로 읽는 동안에도 이전 화면을 그대로 보여 준다 (깜빡이지 않게).
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  MeCurrent? _current;
  MyInfo? _me;
  ApiException? _error;
  Timer? _poll;
  bool _foreground = true;

  /// 늦게 도착한 이전 응답이 새 응답을 덮어쓰지 않게
  int _loadSeq = 0;

  /// 이 상태면 화면이 켜져 있는 동안 주기적으로 새로 읽는다
  static const _activeStatuses = {'QUEUED', 'MATCHED', 'PLAYING', 'AWAITING_RESULT'};
  static const _openResults = {'COLLECTING_SCORES', 'DISPUTED'};

  Future<void> _reload() async {
    final seq = ++_loadSeq;
    _poll?.cancel();
    try {
      final results = await Future.wait<Object>([widget.services.match.current(), widget.services.match.me()]);
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _current = results[0] as MeCurrent;
        _me = results[1] as MyInfo;
        _error = null;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() => _error = e);
    }
    _schedulePoll();
  }

  void _schedulePoll() {
    _poll?.cancel();
    final interval = widget.services.pollInterval;
    final current = _current;
    if (interval == null || !_foreground || !mounted || current == null) return;
    final active =
        _activeStatuses.contains(current.checkIn?.status) || _openResults.contains(current.lastGame?.status);
    if (active) _poll = Timer(interval, _reload);
  }

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    widget.services.lastMessage.addListener(_reload);
    widget.services.refresh.addListener(_reload);
    _reload();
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

  @override
  void dispose() {
    _poll?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    widget.services.lastMessage.removeListener(_reload);
    widget.services.refresh.removeListener(_reload);
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final current = _current;
    final me = _me;
    if (current == null || me == null) {
      final error = _error;
      if (error == null) return const Scaffold(body: Center(child: CircularProgressIndicator()));
      // 다시 시도해도 안 되는 경우(저장된 로그인의 계정이 없어짐 등)를 위해 로그아웃도 둔다
      return Scaffold(
        appBar: AppBar(
          title: const Text('번개민턴'),
          actions: [AccountMenu(services: widget.services)],
        ),
        body: Center(
          child: Column(
            mainAxisSize: .min,
            spacing: 12,
            children: [
              Text(error.message),
              FilledButton(onPressed: _reload, child: const Text('다시 시도')),
              TextButton(onPressed: widget.services.auth.logout, child: const Text('로그아웃')),
            ],
          ),
        ),
      );
    }
    if (current.checkIn == null) {
      return GymListScreen(services: widget.services);
    }
    return CheckedInScreen(services: widget.services, current: current, me: me, onChanged: _reload);
  }
}

/// 앱바 오른쪽 메뉴 (로그아웃)
class AccountMenu extends StatelessWidget {
  const AccountMenu({super.key, required this.services});

  final AppServices services;

  @override
  Widget build(BuildContext context) {
    return PopupMenuButton<String>(
      tooltip: '메뉴',
      onSelected: (value) {
        switch (value) {
          case 'logout':
            services.auth.logout();
          case 'delete':
            Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => DeleteAccountScreen(auth: services.auth)),
            );
        }
      },
      itemBuilder: (context) => const [
        PopupMenuItem(value: 'logout', child: Text('로그아웃')),
        PopupMenuItem(value: 'delete', child: Text('회원 탈퇴')),
      ],
    );
  }
}
