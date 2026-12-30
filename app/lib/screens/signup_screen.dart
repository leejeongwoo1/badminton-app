import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../auth/auth_controller.dart';

class SignupScreen extends StatefulWidget {
  const SignupScreen({super.key, required this.auth});

  final AuthController auth;

  @override
  State<SignupScreen> createState() => _SignupScreenState();
}

class _SignupScreenState extends State<SignupScreen> {
  final _formKey = GlobalKey<FormState>();
  final _email = TextEditingController();
  final _password = TextEditingController();
  final _passwordConfirm = TextEditingController();
  final _nickname = TextEditingController();
  final _birthYear = TextEditingController();
  Gender? _gender;
  Grade? _grade;
  bool _submitted = false; // 제출을 한 번 누른 뒤부터 성별·급수 미선택 안내를 보여 준다
  bool _submitting = false;
  String? _error;

  /// 출생연도 범위: 1930 ~ 올해-10 (서버와 같은 규칙)
  static const minBirthYear = 1930;
  static int get maxBirthYear => DateTime.now().year - 10;

  static String? validateBirthYear(String? value) {
    final year = int.tryParse(value?.trim() ?? '');
    if (year == null || year < minBirthYear || year > maxBirthYear) {
      return '출생연도를 4자리로 입력해 주세요. ($minBirthYear~$maxBirthYear)';
    }
    return null;
  }

  static final _emailPattern = RegExp(r'^[^\s@]+@[^\s@]+\.[^\s@]+$');

  @override
  void dispose() {
    _email.dispose();
    _password.dispose();
    _passwordConfirm.dispose();
    _nickname.dispose();
    _birthYear.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    setState(() => _submitted = true);
    final formOk = _formKey.currentState!.validate();
    if (!formOk || _gender == null || _grade == null) return;

    // 급수는 가입 후 바꿀 수 없으므로 한 번 더 확인
    final grade = _grade!;
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('급수 확인'),
        content: Text('급수는 가입 후 바꿀 수 없어요.\n${grade.label}급(시작 MMR ${grade.initialMmr})으로 가입할까요?'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('다시 고를게요')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('가입하기')),
        ],
      ),
    );
    if (confirmed != true || !mounted) return;

    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      await widget.auth.signup(
        email: _email.text.trim(),
        password: _password.text,
        nickname: _nickname.text.trim(),
        gender: _gender!,
        grade: grade,
        birthYear: int.parse(_birthYear.text.trim()),
      );
      // 가입과 동시에 로그인됨 → true로 닫으면 로그인 화면도 닫히고 하려던 일(체크인 등)로 돌아간다
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final errorColor = Theme.of(context).colorScheme.error;
    return Scaffold(
      appBar: AppBar(title: const Text('회원가입')),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: .stretch,
              spacing: 16,
              children: [
                TextFormField(
                  controller: _email,
                  decoration: const InputDecoration(labelText: '이메일'),
                  keyboardType: TextInputType.emailAddress,
                  textInputAction: TextInputAction.next,
                  validator: (v) => _emailPattern.hasMatch(v?.trim() ?? '') ? null : '이메일 형식이 올바르지 않아요.',
                ),
                TextFormField(
                  controller: _password,
                  decoration: const InputDecoration(labelText: '비밀번호', helperText: '8~64자'),
                  obscureText: true,
                  textInputAction: TextInputAction.next,
                  validator: (v) => (v == null || v.length < 8 || v.length > 64) ? '비밀번호는 8~64자로 입력해 주세요.' : null,
                ),
                TextFormField(
                  controller: _passwordConfirm,
                  decoration: const InputDecoration(labelText: '비밀번호 확인'),
                  obscureText: true,
                  textInputAction: TextInputAction.next,
                  validator: (v) => v != _password.text ? '비밀번호가 서로 달라요.' : null,
                ),
                TextFormField(
                  controller: _nickname,
                  decoration: const InputDecoration(labelText: '닉네임', helperText: '2~30자, 다른 사람에게 보여요'),
                  validator: (v) {
                    final length = v?.trim().length ?? 0;
                    return (length < 2 || length > 30) ? '닉네임은 2~30자로 입력해 주세요.' : null;
                  },
                ),
                TextFormField(
                  controller: _birthYear,
                  decoration: const InputDecoration(
                    labelText: '출생연도',
                    hintText: '예: 1998',
                    helperText: '체육관의 주 연령대를 보여 줄 때만 써요 (개인별로는 안 보여요)',
                  ),
                  keyboardType: TextInputType.number,
                  inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(4)],
                  validator: validateBirthYear,
                ),
                Text('성별', style: Theme.of(context).textTheme.titleSmall),
                SegmentedButton<Gender>(
                  segments: const [
                    ButtonSegment(value: Gender.male, label: Text('남성')),
                    ButtonSegment(value: Gender.female, label: Text('여성')),
                  ],
                  selected: {?_gender},
                  emptySelectionAllowed: true,
                  onSelectionChanged: (s) => setState(() => _gender = s.firstOrNull),
                ),
                if (_submitted && _gender == null) Text('성별을 골라 주세요.', style: TextStyle(color: errorColor)),
                Text('급수 (가입 후 바꿀 수 없어요)', style: Theme.of(context).textTheme.titleSmall),
                SegmentedButton<Grade>(
                  segments: [for (final g in Grade.values) ButtonSegment(value: g, label: Text(g.label))],
                  selected: {?_grade},
                  emptySelectionAllowed: true,
                  showSelectedIcon: false,
                  onSelectionChanged: (s) => setState(() => _grade = s.firstOrNull),
                ),
                if (_grade != null) Text('시작 MMR ${_grade!.initialMmr}. 이후에는 경기 결과로만 바뀌어요.'),
                if (_submitted && _grade == null) Text('급수를 골라 주세요.', style: TextStyle(color: errorColor)),
                if (_error != null) Text(_error!, style: TextStyle(color: errorColor)),
                FilledButton(
                  onPressed: _submitting ? null : _submit,
                  child: _submitting
                      ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Text('가입하기'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
