import 'package:flutter/material.dart' show ThemeMode;
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../data/api_service.dart';
import '../data/models.dart';
import 'api/api_client.dart';
import 'api/token_storage.dart';
import 'push/push_service.dart';
import 'realtime/realtime_service.dart';

/// Created in main() after the tokens are loaded from secure storage.
final tokenStorageProvider = Provider<TokenStorage>((ref) => throw UnimplementedError());

final apiClientProvider = Provider<ApiClient>((ref) {
  return ApiClient(ref.watch(tokenStorageProvider),
      onSessionExpired: () => ref.read(sessionProvider.notifier).expired());
});

final apiProvider = Provider<ApiService>((ref) => ApiService(ref.watch(apiClientProvider)));

final realtimeProvider = Provider<RealtimeService>((ref) {
  final service = RealtimeService(ref.watch(tokenStorageProvider));
  ref.onDispose(service.disconnect);
  return service;
});

final appSettingsProvider = FutureProvider<AppSettings>((ref) => ref.watch(apiProvider).appConfig());

enum SessionStatus { unknown, loggedOut, loggedIn }

class SessionState {
  const SessionState(this.status, [this.me]);

  final SessionStatus status;
  final Me? me;
}

/// Who is logged in. Screens watch this; the router redirects on changes.
class SessionNotifier extends Notifier<SessionState> {
  @override
  SessionState build() => const SessionState(SessionStatus.unknown);

  TokenStorage get _tokens => ref.read(tokenStorageProvider);

  ApiService get _api => ref.read(apiProvider);

  /// Called at start-up: restores the session if a refresh token is stored.
  /// Checks the saved login. [minimum] keeps the start screen up at least that long (for its
  /// opening animation); the check itself runs at the same time, so nothing extra is waited for.
  Future<void> restore({Duration minimum = Duration.zero}) async {
    final shown = Future<void>.delayed(minimum);
    if (!_tokens.hasSession) {
      await shown;
      state = const SessionState(SessionStatus.loggedOut);
      return;
    }
    try {
      final me = await _api.me();
      await shown;
      _loggedIn(me);
    } catch (_) {
      await shown;
      if (!_tokens.hasSession) {
        state = const SessionState(SessionStatus.loggedOut);
      } else {
        // Offline at start-up: keep the session; data screens will show retry options.
        state = const SessionState(SessionStatus.loggedIn);
      }
    }
  }

  /// Stores tokens from a login/register response.
  Future<void> signedIn(Map<String, dynamic> authResponse) async {
    await _tokens.save(authResponse['accessToken'] as String, authResponse['refreshToken'] as String);
    _loggedIn(Me.fromJson(authResponse['user'] as Map<String, dynamic>));
  }

  void _loggedIn(Me me) {
    state = SessionState(SessionStatus.loggedIn, me);
    ref.read(realtimeProvider).reconnect();
    PushService(_api).registerDevice();
  }

  Future<void> refreshMe() async {
    final me = await _api.me();
    state = SessionState(SessionStatus.loggedIn, me);
  }

  void updateMe(Me me) => state = SessionState(SessionStatus.loggedIn, me);

  Future<void> logout() async {
    final refresh = _tokens.refreshToken;
    if (refresh != null) {
      try {
        await _api.logout(refresh);
      } catch (_) {
        // Logging out locally is what matters.
      }
    }
    await _tokens.clear();
    ref.read(realtimeProvider).disconnect();
    state = const SessionState(SessionStatus.loggedOut);
  }

  void expired() {
    ref.read(realtimeProvider).disconnect();
    state = const SessionState(SessionStatus.loggedOut);
  }
}

final sessionProvider = NotifierProvider<SessionNotifier, SessionState>(SessionNotifier.new);

/// Increases every time the user switches bottom-navigation tab, so tab screens
/// (kept alive by the navigation shell) can reload fresh data when they are shown again.
class TabVisitNotifier extends Notifier<int> {
  @override
  int build() => 0;

  void visited() => state++;
}

final tabVisitProvider = NotifierProvider<TabVisitNotifier, int>(TabVisitNotifier.new);

/// Unread notification count for the badge; refreshed by screens and real-time events.
final unreadCountProvider = FutureProvider.autoDispose<int>((ref) async {
  final session = ref.watch(sessionProvider);
  if (session.status != SessionStatus.loggedIn) return 0;
  return ref.watch(apiProvider).unreadCount();
});

/// The app's own Light / Dark / Same-as-phone choice (Settings → Appearance). Light by default,
/// remembered on this device.
class ThemeModeNotifier extends Notifier<ThemeMode> {
  static const _key = 'appearance';

  @override
  ThemeMode build() {
    _restore();
    return ThemeMode.light;
  }

  Future<void> _restore() async {
    try {
      final prefs = await SharedPreferences.getInstance();
      final saved = prefs.getString(_key);
      final mode = ThemeMode.values.where((m) => m.name == saved).firstOrNull;
      if (mode != null && mode != state) state = mode;
    } catch (_) {
      // Storage unavailable: keep the default.
    }
  }

  Future<void> set(ThemeMode mode) async {
    state = mode;
    try {
      final prefs = await SharedPreferences.getInstance();
      await prefs.setString(_key, mode.name);
    } catch (_) {}
  }
}

final themeModeProvider = NotifierProvider<ThemeModeNotifier, ThemeMode>(ThemeModeNotifier.new);
