import 'dart:async';

import 'package:firebase_auth/firebase_auth.dart';

import '../../core/push/push_service.dart';
import '../../data/api_service.dart';

/// Proves phone ownership in whichever way the backend is configured for:
/// * "dev": the backend generates the code (visible in the backend log during development);
/// * "firebase": Firebase sends the SMS; we pass Firebase's ID token to the backend.
class PhoneOtp {
  PhoneOtp(this.api, this.provider);

  final ApiService api;
  final String provider;
  String? _verificationId;

  bool get usesFirebase => provider == 'firebase';

  /// Sends the code. Returns seconds until another code can be requested.
  /// The server is always asked first: it limits how many codes a number, a device and the whole service
  /// may get, because every Firebase SMS costs money.
  Future<int> send(String phone, String purpose) async {
    final allowed = await api.sendOtp(phone, purpose);
    if (!usesFirebase || !allowed.sendSms) return allowed.resendAfter;
    if (!FirebaseSetup.ready) {
      throw Exception('Firebase is not configured in this build');
    }
    final completer = Completer<int>();
    await FirebaseAuth.instance.verifyPhoneNumber(
      phoneNumber: phone,
      verificationCompleted: (_) {},
      verificationFailed: (e) {
        if (!completer.isCompleted) completer.completeError(Exception(e.message ?? 'Verification failed'));
      },
      codeSent: (id, _) {
        _verificationId = id;
        if (!completer.isCompleted) completer.complete(allowed.resendAfter);
      },
      codeAutoRetrievalTimeout: (id) => _verificationId = id,
    );
    return completer.future;
  }

  /// Returns the proof to send to the backend: (otpCode, firebaseIdToken).
  Future<(String?, String?)> proof(String code) async {
    if (!usesFirebase) return (code, null);
    final id = _verificationId;
    if (id == null) throw Exception('Request a code first');
    final cred = await FirebaseAuth.instance
        .signInWithCredential(PhoneAuthProvider.credential(verificationId: id, smsCode: code));
    final token = await cred.user?.getIdToken();
    await FirebaseAuth.instance.signOut();
    return (null, token);
  }
}

/// Accepts "9876543210" or "+91 98765 43210" and returns "+919876543210".
String normalizePhone(String input) {
  final digits = input.replaceAll(RegExp(r'[\s\-()]'), '');
  if (RegExp(r'^[6-9]\d{9}$').hasMatch(digits)) return '+91$digits';
  return digits;
}

String? validatePhone(String? v) {
  final p = normalizePhone(v ?? '');
  return RegExp(r'^\+[1-9]\d{7,14}$').hasMatch(p) ? null : 'Enter a valid mobile number';
}

final _emailPattern = RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$');

String? validateEmail(String? v) => _emailPattern.hasMatch((v ?? '').trim()) ? null : 'Enter a valid email';

/// Log-in field: a mobile number, or an email (anything with "@").
String? validatePhoneOrEmail(String? v) {
  final s = (v ?? '').trim();
  if (s.contains('@')) return validateEmail(s);
  return validatePhone(s) == null ? null : 'Enter a valid mobile number or email';
}

String? validatePassword(String? v) {
  final p = v ?? '';
  if (p.length < 8) return 'At least 8 characters';
  if (!p.contains(RegExp(r'[A-Za-z]')) || !p.contains(RegExp(r'\d'))) return 'Use letters and at least one digit';
  return null;
}
