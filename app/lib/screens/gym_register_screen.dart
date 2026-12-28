import 'package:flutter/services.dart';
import 'package:material_ui/material_ui.dart';

import '../api/api_client.dart';
import '../app_services.dart';
import '../gym/gym_api.dart';
import '../gym/gym_map.dart';
import '../gym/location_picker.dart';
import '../location/location_service.dart';

/// 체육관 등록: 지도에서 체육관 위치를 골라 신청한다 (체육관에 가지 않아도 됨). 운영자가 승인하면 신청한 사람이 관리자가 된다.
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

  /// 지도를 시작할 곳으로 쓰는 내 현재 위치 (모르면 null)
  LatLng? _me;
  bool _locating = true;

  /// 지도에서 고른 체육관 위치 (아직 안 골랐으면 null)
  LatLng? _position;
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

  /// 현재 위치는 지도를 시작할 곳으로만 쓴다. 못 가져와도 등록할 수 있다.
  Future<void> _locate() async {
    final location = await widget.services.location.current();
    if (mounted) {
      setState(() {
        if (location is LocationOk) _me = location.position;
        _locating = false;
      });
    }
  }

  Future<void> _pickPosition() async {
    final picked = await widget.services.pickLocation(context, initial: _position ?? _me ?? defaultMapCenter, me: _me);
    if (picked != null && mounted) {
      setState(() {
        _position = picked;
        _error = null;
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
    final position = _position;
    if (position == null) {
      setState(() => _error = '지도에서 체육관 위치를 정해 주세요.');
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
          position: position,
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
                _PositionCard(position: _position, locating: _locating, onPick: _pickPosition),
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
                  onPressed: _submitting ? null : _submit,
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

class _PositionCard extends StatelessWidget {
  const _PositionCard({required this.position, required this.locating, required this.onPick});

  final LatLng? position;
  final bool locating;
  final VoidCallback onPick;

  @override
  Widget build(BuildContext context) {
    final position = this.position;
    final pick = locating
        ? const OutlinedButton(onPressed: null, child: Text('현재 위치 확인 중…'))
        : OutlinedButton.icon(
            onPressed: onPick,
            icon: const Icon(Icons.place_outlined),
            label: Text(position == null ? '지도에서 위치 정하기' : '위치 다시 정하기'),
          );
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: .stretch,
          spacing: 12,
          children: [
            if (position == null)
              const Text('체육관 위치를 지도에서 정해 주세요. 체육관에 가지 않아도 돼요.')
            else ...[
              const Text('체육관 위치'),
              GymLocationMap(key: ObjectKey(position), name: '체육관', position: position, height: 160),
            ],
            pick,
          ],
        ),
      ),
    );
  }
}
