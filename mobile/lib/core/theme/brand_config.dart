import 'package:flutter/material.dart';

/// Branding lives here only. Change the name, colours or font in this one file;
/// every screen reads them through the theme.
///
/// Theme: "Fresh Commute" - bright, friendly and trustworthy.
class BrandConfig {
  BrandConfig._();

  static const String appName = 'Carpooling App';
  static const String tagline = 'Share the ride. Share the cost.';

  /// Brand font (bundled in assets/fonts, see pubspec.yaml).
  static const String fontFamily = 'PlusJakartaSans';

  /// Electric blue: buttons, links, active tab, route line.
  static const Color primary = Color(0xFF2563EB);

  /// Darker blue for gradients and pressed states.
  static const Color primaryDark = Color(0xFF1D4ED8);

  /// Sunny yellow: highlights such as prices, ratings and "seats left".
  static const Color accent = Color(0xFFFACC15);

  /// Text on top of the yellow accent.
  static const Color onAccent = Color(0xFF0F172A);

  /// Page background and card colour.
  static const Color background = Color(0xFFF8FAFC);
  static const Color card = Color(0xFFFFFFFF);

  /// Main and secondary text.
  static const Color text = Color(0xFF0F172A);
  static const Color textMuted = Color(0xFF64748B);

  /// Hairlines and input borders.
  static const Color border = Color(0xFFE2E8F0);

  /// Kept for code that seeds colour schemes (same as [primary]).
  static const Color seed = primary;

  /// Status colours used consistently for booking/trip states.
  static const Color success = Color(0xFF16A34A);
  static const Color warning = Color(0xFFD97706);
  static const Color danger = Color(0xFFDC2626);

  /// Rating stars.
  static const Color star = Color(0xFFF59E0B);

  /// Subtle shadow for the few floating panels (cards use a thin border instead).
  static const List<BoxShadow> softShadow = [
    BoxShadow(color: Color(0x0A0F172A), blurRadius: 12, offset: Offset(0, 4)),
  ];
}
