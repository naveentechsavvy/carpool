import 'dart:async';
import 'dart:io';

import 'package:firebase_app_check/firebase_app_check.dart';
import 'package:firebase_core/firebase_core.dart';
import 'package:firebase_messaging/firebase_messaging.dart';
import 'package:flutter/foundation.dart';

import '../../data/api_service.dart';

/// Firebase setup. Push notifications and Firebase phone sign-in need the platform config files
/// (android/app/google-services.json, ios/Runner/GoogleService-Info.plist) from your Firebase
/// project. Without them the app still works: notifications are then delivered in-app only.
class FirebaseSetup {
  FirebaseSetup._();

  static bool ready = false;

  static Future<void> init() async {
    // On the web Firebase needs explicit FirebaseOptions (from `flutterfire configure`); skip it there.
    if (kIsWeb) return;
    try {
      await Firebase.initializeApp();
      ready = true;
    } catch (e) {
      debugPrint('Firebase not configured; push notifications are off ($e)');
      return;
    }
    await _activateAppCheck();
  }

  /// A test build installed outside Google Play passes App Check with this token, registered in the
  /// Firebase console (App Check → Apps → Manage debug tokens). Never set it for a Play Store build:
  /// anyone who opens the APK could read it.
  static const _appCheckDebugToken = String.fromEnvironment('APP_CHECK_DEBUG_TOKEN');

  /// App Check proves to Firebase that a request, such as "send an OTP SMS", comes from our real app
  /// installed from Google Play on a real phone, not from a script or a copied app. Firebase rejects
  /// requests without it once enforcement is turned on in the console.
  static Future<void> _activateAppCheck() async {
    final debug = kDebugMode || _appCheckDebugToken.isNotEmpty;
    final token = _appCheckDebugToken.isEmpty ? null : _appCheckDebugToken;
    try {
      await FirebaseAppCheck.instance.activate(
        providerAndroid: debug ? AndroidDebugProvider(debugToken: token) : const AndroidPlayIntegrityProvider(),
        providerApple: debug
            ? AppleDebugProvider(debugToken: token)
            : const AppleAppAttestWithDeviceCheckFallbackProvider(),
      );
    } catch (e) {
      debugPrint('App Check could not start ($e)');
    }
  }
}

class PushService {
  PushService(this.api);

  final ApiService api;
  static StreamSubscription<String>? _subscription;

  /// Asks for permission and registers this device's FCM token with the backend.
  Future<void> registerDevice() async {
    // Web push needs extra Firebase setup (VAPID key, service worker); in a browser the app relies on
    // in-app and WebSocket notifications.
    if (!FirebaseSetup.ready || kIsWeb) return;
    try {
      final messaging = FirebaseMessaging.instance;
      await messaging.requestPermission();
      // onRegistered fires with the FCM token after register(), and again whenever it changes.
      _subscription ??= messaging.onRegistered
          .listen((t) => api.registerDevice(t, Platform.isIOS ? 'IOS' : 'ANDROID').catchError((_) {}));
      await messaging.register();
    } catch (e) {
      debugPrint('Push registration failed: $e');
    }
  }
}
