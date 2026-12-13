import 'package:flutter/foundation.dart' show kIsWeb;

/// Build-time settings. Override with --dart-define, for example:
///   flutter run --dart-define=API_BASE_URL=http://192.168.1.20:8081
///
/// Defaults: in a browser (Chrome/Edge) the backend is at localhost; on the Android emulator,
/// 10.0.2.2 is how the emulator reaches the computer it runs on.
class AppConfig {
  AppConfig._();

  static const String _override = String.fromEnvironment('API_BASE_URL');

  static String get apiBaseUrl =>
      _override.isNotEmpty ? _override : (kIsWeb ? 'http://localhost:8081' : 'http://10.0.2.2:8081');
  /// ws:// or wss:// URL of the STOMP endpoint, derived from the API URL.
  static String get webSocketUrl {
    final uri = Uri.parse(apiBaseUrl);
    final scheme = uri.scheme == 'https' ? 'wss' : 'ws';
    return uri.replace(scheme: scheme, path: '/ws').toString();
  }

  /// Turns a server path such as "/api/v1/users/x/photo" into a full URL.
  static String absolute(String path) =>
      path.startsWith('http') ? path : '$apiBaseUrl$path';

  /// OpenStreetMap standard tiles: free, no API key (fair-use policy). For heavy production use,
  /// switch to your own tile server or a paid provider (MapTiler, Stadia, CARTO; these need a key).
  static const String tileUrl = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
  static const String userAgentPackage = 'com.pravasa.app';

  /// Public legal pages (the website/ folder, hosted at pravasa.com). Google Play links to the same URLs.
  static const String websiteUrl = 'https://pravasa.com';
  static const String privacyUrl = '$websiteUrl/privacy.html';
  static const String termsUrl = '$websiteUrl/terms.html';
  static const String deleteAccountUrl = '$websiteUrl/delete-account.html';
}
