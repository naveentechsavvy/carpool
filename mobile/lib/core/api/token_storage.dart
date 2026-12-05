import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Keeps the tokens in the platform keystore (Android Keystore / iOS Keychain), never in plain prefs.
class TokenStorage {
  static const _access = 'access_token';
  static const _refresh = 'refresh_token';

  final FlutterSecureStorage _storage = const FlutterSecureStorage();

  String? _cachedAccess;
  String? _cachedRefresh;

  Future<void> load() async {
    _cachedAccess = await _storage.read(key: _access);
    _cachedRefresh = await _storage.read(key: _refresh);
  }

  String? get accessToken => _cachedAccess;

  String? get refreshToken => _cachedRefresh;

  bool get hasSession => _cachedRefresh != null;

  Future<void> save(String access, String refresh) async {
    _cachedAccess = access;
    _cachedRefresh = refresh;
    await _storage.write(key: _access, value: access);
    await _storage.write(key: _refresh, value: refresh);
  }

  Future<void> clear() async {
    _cachedAccess = null;
    _cachedRefresh = null;
    await _storage.delete(key: _access);
    await _storage.delete(key: _refresh);
  }
}
