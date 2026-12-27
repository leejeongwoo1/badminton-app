import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../auth/auth_controller.dart';
import '../theme/wordmark.dart';
import 'signup_screen.dart';

/// 로그인 화면. 둘러보기 중 로그인이 필요할 때 [ensureLoggedIn]이 띄우고, 로그인(또는 가입)하면 true를 돌려주며 닫힌다.
class LoginScreen extends StatefulWidget {
  const LoginScreen({super.key, required this.auth});

  final AuthController auth;

  @override
  State<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends State<LoginScreen> {
  final _formKey = GlobalKey<FormState>();
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _submitting = false;
  String? _error;

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      await widget.auth.login(email: _email.text.trim(), password: _password.text);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  /// 가입하면 바로 로그인되므로 이 화면도 함께 닫는다
  Future<void> _openSignup() async {
    final signedUp = await Navigator.of(context)
        .push<bool>(MaterialPageRoute(builder: (_) => SignupScreen(auth: widget.auth)));
    if (signedUp == true && mounted) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: .stretch,
              spacing: 16,
              children: [
                const Padding(
                  padding: EdgeInsets.only(bottom: 8),
                  child: Center(child: Wordmark()),
                ),
                TextFormField(
                  controller: _email,
                  decoration: const InputDecoration(labelText: '이메일'),
                  keyboardType: TextInputType.emailAddress,
                  autofillHints: const [AutofillHints.email],
                  textInputAction: TextInputAction.next,
                  validator: (v) => (v == null || v.trim().isEmpty) ? '이메일을 입력해 주세요.' : null,
                ),
                TextFormField(
                  controller: _password,
                  decoration: const InputDecoration(labelText: '비밀번호'),
                  obscureText: true,
                  autofillHints: const [AutofillHints.password],
                  onFieldSubmitted: (_) => _submit(),
                  validator: (v) => (v == null || v.isEmpty) ? '비밀번호를 입력해 주세요.' : null,
                ),
                if (_error != null) Text(_error!, style: TextStyle(color: Theme.of(context).colorScheme.error)),
                FilledButton(
                  onPressed: _submitting ? null : _submit,
                  child: _submitting
                      ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Text('로그인'),
                ),
                TextButton(
                  onPressed: _submitting ? null : _openSignup,
                  child: const Text('처음이신가요? 회원가입'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
