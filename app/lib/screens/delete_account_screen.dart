import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../auth/auth_controller.dart';

/// 회원 탈퇴 (#39). 비밀번호를 다시 입력하고 확인란에 체크해야 탈퇴된다.
/// 체크인 중이면 서버가 거부한다("체크아웃한 뒤에 탈퇴할 수 있어요.").
class DeleteAccountScreen extends StatefulWidget {
  const DeleteAccountScreen({super.key, required this.auth});

  final AuthController auth;

  @override
  State<DeleteAccountScreen> createState() => _DeleteAccountScreenState();
}

class _DeleteAccountScreenState extends State<DeleteAccountScreen> {
  final _formKey = GlobalKey<FormState>();
  final _password = TextEditingController();
  bool _confirmed = false;
  bool _submitting = false;
  String? _error;

  @override
  void dispose() {
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate() || !_confirmed) return;
    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      // 성공하면 로그인 상태가 바뀌어 앱이 이 화면을 닫고 로그인 화면으로 간다
      await widget.auth.deleteAccount(password: _password.text);
    } on SessionExpiredException {
      // 로그인 만료: 앱이 알아서 로그인 화면으로 보낸다
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final error = theme.colorScheme.error;
    return Scaffold(
      appBar: AppBar(title: const Text('회원 탈퇴')),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: .stretch,
              spacing: 16,
              children: [
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(16),
                    child: Column(
                      crossAxisAlignment: .start,
                      spacing: 6,
                      children: [
                        Text('삭제되는 정보', style: theme.textTheme.titleSmall),
                        const Text('• 이메일, 닉네임, 비밀번호\n• 로그인 정보와 푸시 알림 설정\n• 등록한 체육관의 관리자 권한'),
                        const SizedBox(height: 6),
                        Text('남는 정보 (누구인지 알 수 없게)', style: theme.textTheme.titleSmall),
                        const Text(
                          '• 함께 친 게임·승패 기록은 다른 참가자의 기록이기도 해서 "탈퇴한 사용자"로 남아요.\n'
                          '• 등록한 체육관은 다른 사람이 계속 쓸 수 있게 남아요.',
                        ),
                        const SizedBox(height: 6),
                        Text('탈퇴는 바로 처리되며 되돌릴 수 없어요. 같은 이메일로 다시 가입할 수 있어요.', style: theme.textTheme.bodySmall),
                      ],
                    ),
                  ),
                ),
                TextFormField(
                  controller: _password,
                  decoration: const InputDecoration(labelText: '비밀번호 확인'),
                  obscureText: true,
                  autofillHints: const [AutofillHints.password],
                  validator: (v) => (v == null || v.isEmpty) ? '비밀번호를 입력해 주세요.' : null,
                ),
                CheckboxListTile(
                  value: _confirmed,
                  onChanged: _submitting ? null : (v) => setState(() => _confirmed = v ?? false),
                  title: const Text('위 내용을 확인했고, 탈퇴합니다.'),
                  controlAffinity: ListTileControlAffinity.leading,
                  contentPadding: EdgeInsets.zero,
                ),
                if (_error != null) Text(_error!, style: TextStyle(color: error)),
                FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: error, foregroundColor: theme.colorScheme.onError),
                  onPressed: (_confirmed && !_submitting) ? _submit : null,
                  child: _submitting
                      ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Text('탈퇴하기'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
