import 'package:flutter/material.dart';

/// Branding lives here only. Change the name, colours or font in this one file;
/// every screen reads them through the theme.
///
/// Brand: PRAVASA, by PRAVASA MARGA (Shared Mobility) - premium, trustworthy, modern.
/// Deep navy with a warm gold accent, taken from the logo (branding/logo.svg).
class BrandConfig {
  BrandConfig._();

  /// The app's name: what riders and drivers see everywhere in the app.
  static const String appName = 'PRAVASA';

  /// The company / platform identity behind the app (About screen, legal lines, admin console).
  static const String companyName = 'PRAVASA MARGA';
  static const String tagline = 'Journeys Connect Us';

  /// Brand font (bundled in assets/fonts, see pubspec.yaml).
  static const String fontFamily = 'PlusJakartaSans';

  /// Deep navy: buttons, links, active tab, route line.
  static const Color primary = Color(0xFF1E3A8A);

  /// Midnight navy for gradients and pressed states.
  static const Color primaryDark = Color(0xFF0B1B3F);

  /// Journey gold: highlights such as prices, ratings and "seats left".
  static const Color accent = Color(0xFFD4A23A);

  /// Text on top of the gold accent.
  static const Color onAccent = Color(0xFF0F172A);

  /// Page background (warm ivory, as in the logo) and card colour.
  static const Color background = Color(0xFFFBF8F1);
  static const Color card = Color(0xFFFFFFFF);

  /// Main and secondary text.
  static const Color text = Color(0xFF0F172A);
  static const Color textMuted = Color(0xFF6B6458);

  /// Hairlines and input borders (warm).
  static const Color border = Color(0xFFE9E2D3);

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
