import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../location/location_service.dart';

/// 체육관 등록: 체육관 안에서 현재 위치를 좌표로 등록한다. 등록한 사람이 관리자가 된다.
/// 등록에 성공하면 true를 돌려주며 닫힌다.
/// 대표번호: 02-123-4567, 031-1234-5678, 010-1234-5678, 1588-1234 (하이픈 생략 가능). 서버와 같은 규칙
final phonePattern = RegExp(r'^(0\d{1,2}-?\d{3,4}-?\d{4}|1\d{3}-?\d{4})$');

class GymRegisterScreen extends StatefulWidget {
  const GymRegisterScreen({super.key, required this.services});

  final AppServices services;

  @override
  State<GymRegisterScreen> createState() => _GymRegisterScreenState();
}

class _GymRegisterScreenState extends State<GymRegisterScreen> {
  final _formKey = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _address = TextEditingController();
  final _phone = TextEditingController();
  final _courtCount = TextEditingController();
  final _radius = TextEditingController(text: '100');
  bool _allDay = false;
  TimeOfDay _open = const TimeOfDay(hour: 6, minute: 0);
  TimeOfDay _close = const TimeOfDay(hour: 22, minute: 0);

  LocationResult? _location;
  bool _locating = true;
  bool _submitting = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _locate();
  }

  @override
  void dispose() {
    _name.dispose();
    _address.dispose();
    _phone.dispose();
    _courtCount.dispose();
    _radius.dispose();
    super.dispose();
  }

  Future<void> _locate() async {
    setState(() => _locating = true);
    final location = await widget.services.location.current();
    if (mounted) {
      setState(() {
        _location = location;
        _locating = false;
      });
    }
  }

  Future<void> _pickTime({required bool open}) async {
    final picked = await showTimePicker(context: context, initialTime: open ? _open : _close);
    if (picked != null) setState(() => open ? _open = picked : _close = picked);
  }

  static String _hhmm(TimeOfDay t) => '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    final location = _location;
    if (location is! LocationOk || !location.precise) {
      setState(() => _error = '정확한 현재 위치가 있어야 등록할 수 있어요.');
      return;
    }
    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      await widget.services.gyms.register(
        GymRegistration(
          name: _name.text.trim(),
          address: _address.text.trim(),
          position: location.position,
          authRadiusM: int.parse(_radius.text),
          // 서버 규칙: 여는 시각 == 닫는 시각이면 24시간 운영
          openTime: _allDay ? '00:00' : _hhmm(_open),
          closeTime: _allDay ? '00:00' : _hhmm(_close),
          courtCount: int.parse(_courtCount.text),
          phone: _phone.text.trim(),
        ),
      );
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _submitting = false);
    }
  }

  String? _intIn(String? v, int min, int max, String message) {
    final n = int.tryParse(v ?? '');
    return (n == null || n < min || n > max) ? message : null;
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final digitsOnly = [FilteringTextInputFormatter.digitsOnly];
    return Scaffold(
      appBar: AppBar(title: const Text('체육관 등록')),
      body: SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: .stretch,
              spacing: 16,
              children: [
                _LocationCard(location: _location, locating: _locating, onRetry: _locate, services: widget.services),
                TextFormField(
                  controller: _name,
                  decoration: const InputDecoration(labelText: '체육관 이름'),
                  textInputAction: TextInputAction.next,
                  validator: (v) {
                    final t = v?.trim() ?? '';
                    return (t.isEmpty || t.length > 100) ? '이름을 입력해 주세요. (100자 이하)' : null;
                  },
                ),
                TextFormField(
                  controller: _address,
                  decoration: const InputDecoration(labelText: '주소', helperText: '예: 경기도 용인시 기흥구 ○○로 12'),
                  textInputAction: TextInputAction.next,
                  validator: (v) {
                    final t = v?.trim() ?? '';
                    return (t.isEmpty || t.length > 255) ? '주소를 입력해 주세요.' : null;
                  },
                ),
                TextFormField(
                  controller: _phone,
                  decoration: const InputDecoration(
                    labelText: '대표번호',
                    helperText: '운영자가 이 번호로 체육관을 확인해요. 예: 031-123-4567',
                  ),
                  keyboardType: TextInputType.phone,
                  inputFormatters: [FilteringTextInputFormatter.allow(RegExp(r'[0-9-]'))],
                  textInputAction: TextInputAction.next,
                  validator: (v) => phonePattern.hasMatch(v?.trim() ?? '') ? null : '대표번호를 확인해 주세요. (예: 031-123-4567)',
                ),
                TextFormField(
                  controller: _courtCount,
                  decoration: const InputDecoration(labelText: '코트 수', suffixText: '면'),
                  keyboardType: TextInputType.number,
                  inputFormatters: digitsOnly,
                  validator: (v) => _intIn(v, 1, 30, '코트는 1~30면으로 입력해 주세요.'),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  title: const Text('24시간 운영'),
                  value: _allDay,
                  onChanged: (v) => setState(() => _allDay = v),
                ),
                if (!_allDay)
                  Row(
                    spacing: 12,
                    children: [
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () => _pickTime(open: true),
                          child: Text('여는 시각 ${_hhmm(_open)}'),
                        ),
                      ),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () => _pickTime(open: false),
                          child: Text('닫는 시각 ${_hhmm(_close)}'),
                        ),
                      ),
                    ],
                  ),
                if (!_allDay && _close.hour * 60 + _close.minute < _open.hour * 60 + _open.minute)
                  Text('자정을 넘겨 다음 날 ${_hhmm(_close)}까지 운영하는 것으로 등록돼요.', style: theme.textTheme.bodySmall),
                TextFormField(
                  controller: _radius,
                  decoration: const InputDecoration(
                    labelText: '체크인 인정 반경',
                    suffixText: 'm',
                    helperText: '체육관 중심에서 이 거리 안에 있어야 체크인돼요 (10~1000m)',
                  ),
                  keyboardType: TextInputType.number,
                  inputFormatters: digitsOnly,
                  validator: (v) => _intIn(v, 10, 1000, '반경은 10~1000m로 입력해 주세요.'),
                ),
                Text(
                  '운영자가 대표번호로 확인한 뒤 승인하면 목록에 나오고, 이 체육관의 관리자가 돼요. '
                  '같은 위치(약 50m 안)에 이미 등록됐거나 신청 중인 체육관이 있으면 신청할 수 없어요.',
                  style: theme.textTheme.bodySmall,
                ),
                if (_error != null) Text(_error!, style: TextStyle(color: theme.colorScheme.error)),
                FilledButton(
                  onPressed: _submitting || _locating ? null : _submit,
                  child: _submitting
                      ? const SizedBox.square(dimension: 20, child: CircularProgressIndicator(strokeWidth: 2))
                      : const Text('등록 신청'),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _LocationCard extends StatelessWidget {
  const _LocationCard({required this.location, required this.locating, required this.onRetry, required this.services});

  final LocationResult? location;
  final bool locating;
  final VoidCallback onRetry;
  final AppServices services;

  @override
  Widget build(BuildContext context) {
    final (String text, Widget? action) = switch (location) {
      _ when locating => ('현재 위치를 확인하는 중…', null),
      LocationOk(precise: false) => (
        '대략적인 위치만 허용돼 있어요. 설정에서 \'정확한 위치\'를 켜 주세요.',
        TextButton(onPressed: services.location.openSettings, child: const Text('설정 열기')),
      ),
      LocationOk(:final position) => (
        '현재 위치로 등록돼요\n${position.latitude.toStringAsFixed(5)}, ${position.longitude.toStringAsFixed(5)}',
        TextButton(onPressed: onRetry, child: const Text('다시 확인')),
      ),
      LocationFailed(problem: LocationProblem.deniedForever) && final LocationFailed f => (
        f.message,
        TextButton(onPressed: services.location.openSettings, child: const Text('설정 열기')),
      ),
      final LocationFailed f => (f.message, TextButton(onPressed: onRetry, child: const Text('다시 시도'))),
      null => ('', null),
    };
    return Card(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 8, 8),
        child: Column(
          crossAxisAlignment: .stretch,
          children: [
            Row(
              spacing: 8,
              children: [
                const Icon(Icons.my_location),
                Expanded(child: Text(text)),
              ],
            ),
            if (action != null) Align(alignment: Alignment.centerRight, child: action),
          ],
        ),
      ),
    );
  }
}
