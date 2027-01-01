import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../match/match_api.dart';
import 'admin_gym_list_screen.dart';
import 'delete_account_screen.dart';

/// 내 정보: 닉네임·급수·MMR, 내가 신청한 체육관(승인 상태), 운영자면 '체육관 승인', 로그아웃·회원 탈퇴
class MyInfoScreen extends StatefulWidget {
  const MyInfoScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<MyInfoScreen> createState() => _MyInfoScreenState();
}

class _MyInfoScreenState extends State<MyInfoScreen> {
  late Future<(MyInfo, List<MyGym>)> _load = _fetch();

  Future<(MyInfo, List<MyGym>)> _fetch() async {
    final results = await Future.wait<Object>([widget.services.match.me(), widget.services.gyms.mine()]);
    return (results[0] as MyInfo, results[1] as List<MyGym>);
  }

  Future<void> _reload() async {
    setState(() {
      _load = _fetch();
    });
    await _load.then((_) {}, onError: (_) {});
  }

  @override
  Widget build(BuildContext context) {
    final services = widget.services;
    return Scaffold(
      appBar: AppBar(title: const Text('내 정보')),
      body: RefreshIndicator(
        onRefresh: _reload,
        child: FutureBuilder(
          future: _load,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done && !snapshot.hasData) {
              return const Center(child: CircularProgressIndicator());
            }
            if (snapshot.error case final ApiException e) {
              return ListView(
                padding: const EdgeInsets.all(24),
                children: [
                  Text(e.message),
                  TextButton(onPressed: _reload, child: const Text('다시 시도')),
                ],
              );
            }
            final (me, gyms) = snapshot.data!;
            return ListView(
              padding: const EdgeInsets.symmetric(vertical: 16),
              children: [
                _Profile(me: me),
                if (me.isAdmin) ...[
                  const _SectionTitle('운영'),
                  ListTile(
                    leading: const Icon(Icons.verified_outlined),
                    title: const Text('체육관 승인'),
                    subtitle: const Text('등록 신청을 확인하고 승인·반려해요'),
                    trailing: const Icon(Icons.chevron_right),
                    onTap: () =>
                        Navigator.of(context)
                            .push(MaterialPageRoute<void>(builder: (_) => AdminGymListScreen(services: services))),
                  ),
                ],
                const _SectionTitle('내가 신청한 체육관'),
                if (gyms.isEmpty)
                  const Padding(
                    padding: EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                    child: Text('신청한 체육관이 없어요.'),
                  ),
                for (final gym in gyms) _MyGymTile(gym: gym),
                const Divider(height: 32),
                ListTile(leading: const Icon(Icons.logout), title: const Text('로그아웃'), onTap: services.auth.logout),
                ListTile(
                  leading: const Icon(Icons.person_remove_outlined),
                  title: const Text('회원 탈퇴'),
                  onTap: () =>
                      Navigator.of(context)
                          .push(MaterialPageRoute<void>(builder: (_) => DeleteAccountScreen(auth: services.auth))),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}

class _Profile extends StatelessWidget {
  const _Profile({required this.me});

  final MyInfo me;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
      child: Column(
        crossAxisAlignment: .start,
        spacing: 4,
        children: [
          Text(me.nickname, style: theme.textTheme.headlineSmall),
          Text(
            [
              me.gender.name == 'female' ? '여성' : '남성',
              '${me.gradeLabel}급',
              'MMR ${me.mmr}',
              '게임 ${me.gamesPlayed}판',
            ].join(' · '),
            style: theme.textTheme.bodyMedium,
          ),
        ],
      ),
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 24, 16, 4),
      child: Text(text, style: Theme.of(context).textTheme.titleSmall),
    );
  }
}

class _MyGymTile extends StatelessWidget {
  const _MyGymTile({required this.gym});

  final MyGym gym;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final reason = gym.rejectReason;
    return ListTile(
      title: Text(gym.name),
      subtitle: Text(
        [gym.address, if (gym.status == ApprovalStatus.rejected && reason != null) '반려 사유: $reason'].join('\n'),
      ),
      isThreeLine: gym.status == ApprovalStatus.rejected && reason != null,
      trailing: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
        decoration: BoxDecoration(
          color: switch (gym.status) {
            ApprovalStatus.approved => theme.colorScheme.primaryContainer,
            ApprovalStatus.rejected => theme.colorScheme.errorContainer,
            ApprovalStatus.pending => theme.colorScheme.surfaceContainerHighest,
          },
          borderRadius: BorderRadius.circular(12),
        ),
        child: Text(gym.status.label, style: theme.textTheme.labelMedium),
      ),
    );
  }
}
