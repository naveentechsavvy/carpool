import 'package:flutter/material.dart';

/// Branding lives here only. Change the name, colours or font in this one file;
/// every screen reads them through the theme.
///
/// Brand: DriVIND ("Drive" + IND for India) - Shared Mobility, fresh, calm and modern.
/// Teal with a saffron accent, taken from the logo (branding/logo.svg): a road drawn as a D
/// with a saffron V inside it.
class BrandConfig {
  BrandConfig._();

  /// The brand and app name, used everywhere (app, admin console, legal lines).
  static const String appName = 'DriVIND';

  /// The wordmark is drawn in three colours: "Dri" in teal, "V" in maroon and "IND" (India) in saffron.
  static const String namePrimary = 'Dri';
  static const String nameV = 'V';
  static const String nameAccent = 'IND';

  /// Classic maroon for the "V" of the wordmark (light theme).
  static const Color wordmarkV = Color(0xFF800000);

  /// The "V" in dark theme: true maroon cannot be read on a near-black background.
  static const Color wordmarkVDark = Color(0xFFF28B82);

  /// Business category, shown under the name on the About screen.
  static const String category = 'Shared Mobility';

  static const String tagline = 'Empty Seats, Full Journeys.';

  /// Brand fonts, the same as on drivind.com (bundled in assets/fonts, see pubspec.yaml):
  /// Inter for text, Outfit for headings and buttons, Exo 2 italic for the DriVIND name.
  static const String fontFamily = 'Inter';
  static const String displayFontFamily = 'Outfit';
  static const String wordmarkFontFamily = 'Exo2';

  /// Teal: buttons, links, active tab, route line.
  static const Color primary = Color(0xFF0F766E);

  /// Deep teal for gradients and pressed states.
  static const Color primaryDark = Color(0xFF134E4A);

  /// Saffron: highlights such as prices, offers and "seats left", and the "IND" of the wordmark.
  static const Color accent = Color(0xFFF59E0B);

  /// Text on top of the saffron accent (dark: white on saffron is too faint to read).
  static const Color onAccent = Color(0xFF1C1A10);

  /// Page background (soft mint white) and card colour.
  static const Color background = Color(0xFFF4FAF9);
  static const Color card = Color(0xFFFFFFFF);

  /// Main and secondary text.
  static const Color text = Color(0xFF0F1F1E);
  static const Color textMuted = Color(0xFF44544F);

  /// Hairlines and input borders.
  static const Color border = Color(0xFFDCE8E6);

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
    BoxShadow(color: Color(0x0A0F1F1E), blurRadius: 12, offset: Offset(0, 4)),
  ];
}
