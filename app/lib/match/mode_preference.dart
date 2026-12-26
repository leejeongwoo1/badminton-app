import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'match_api.dart';

/// 지난번 매칭에 고른 모드를 기억한다 (다음에 칩을 그대로 켜 둔다).
/// 테스트에서는 메모리 구현으로 바꿔 끼운다.
abstract class ModePreference {
  /// 저장된 적 없으면 null
  Future<Set<GameMode>?> load();
  Future<void> save(Set<GameMode> modes);
}

/// 이미 쓰고 있는 flutter_secure_storage에 저장 (작은 값 하나라 따로 패키지를 늘리지 않는다)
class StoredModePreference implements ModePreference {
  StoredModePreference([FlutterSecureStorage? storage]) : _storage = storage ?? const FlutterSecureStorage();

  final FlutterSecureStorage _storage;
  static const _key = 'lastModes';

  @override
  Future<Set<GameMode>?> load() async {
    final value = await _storage.read(key: _key);
    if (value == null) return null;
    return {
      for (final v in value.split(','))
        if (GameMode.values.any((m) => m.apiValue == v)) GameMode.fromApi(v),
    };
  }

  @override
  Future<void> save(Set<GameMode> modes) => _storage.write(key: _key, value: modes.map((m) => m.apiValue).join(','));
}

class MemoryModePreference implements ModePreference {
  MemoryModePreference([this._modes]);

  Set<GameMode>? _modes;

  @override
  Future<Set<GameMode>?> load() async => _modes;

  @override
  Future<void> save(Set<GameMode> modes) async => _modes = {...modes};
}
