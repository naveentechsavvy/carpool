import 'package:flutter/material.dart';

import 'brand_config.dart';

/// One design system for the whole app: PRAVASA brand colours with a clean, bold layout.
/// Deep-navy primary and journey-gold accent on a warm ivory page (matching the logo); white cards with a thin border,
/// bold dark headings, big full-width buttons, a simple tab bar, and the Plus Jakarta Sans font.
class AppTheme {
  AppTheme._();

  static const double space1 = 4;
  static const double space2 = 8;
  static const double space3 = 12;
  static const double space4 = 16;
  static const double space5 = 24;
  static const double space6 = 32;

  /// Inputs, buttons, small panels.
  static const double radius = 12;

  /// Cards and large panels.
  static const double cardRadius = 16;

  /// Widest the app content gets (a phone-sized column on tablets and desktop browsers).
  static const double maxContentWidth = 480;

  static ThemeData light() => _build(Brightness.light);

  static ThemeData dark() => _build(Brightness.dark);

  static ColorScheme _scheme(Brightness brightness) {
    final base = ColorScheme.fromSeed(seedColor: BrandConfig.primary, brightness: brightness);
    if (brightness == Brightness.light) {
      return base.copyWith(
        primary: BrandConfig.primary,
        onPrimary: Colors.white,
        primaryContainer: const Color(0xFFE3E8F4),
        onPrimaryContainer: const Color(0xFF1E3A8A),
        secondary: BrandConfig.accent,
        onSecondary: BrandConfig.onAccent,
        secondaryContainer: const Color(0xFFF8EDD3),
        onSecondaryContainer: const Color(0xFF6B4A0E),
        tertiary: const Color(0xFF0EA5E9),
        error: BrandConfig.danger,
        onError: Colors.white,
        surface: BrandConfig.background, // pages: warm ivory; cards and inputs stay white
        onSurface: BrandConfig.text,
        onSurfaceVariant: BrandConfig.textMuted,
        surfaceContainerLowest: BrandConfig.card,
        surfaceContainerLow: const Color(0xFFF7F3EA),
        surfaceContainer: const Color(0xFFF2EDE2),
        surfaceContainerHigh: const Color(0xFFEAE3D4),
        surfaceContainerHighest: const Color(0xFFE2DACA),
        outline: const Color(0xFFA39C8E),
        outlineVariant: BrandConfig.border,
      );
    }
    return base.copyWith(
      primary: const Color(0xFF93B4F5),
      onPrimary: const Color(0xFF0B1220),
      primaryContainer: const Color(0xFF1E3A8A),
      onPrimaryContainer: const Color(0xFFDBEAFE),
      secondary: BrandConfig.accent,
      onSecondary: BrandConfig.onAccent,
      secondaryContainer: const Color(0xFF4A3812),
      onSecondaryContainer: const Color(0xFFFBEFD3),
      error: const Color(0xFFF87171),
      surface: const Color(0xFF0B1220),
      onSurface: const Color(0xFFE2E8F0),
      onSurfaceVariant: const Color(0xFF94A3B8),
      surfaceContainerLowest: const Color(0xFF111A2E),
      surfaceContainerLow: const Color(0xFF16213A),
      surfaceContainer: const Color(0xFF1A2642),
      surfaceContainerHigh: const Color(0xFF223050),
      surfaceContainerHighest: const Color(0xFF2A3A5E),
      outline: const Color(0xFF64748B),
      outlineVariant: const Color(0xFF243250),
    );
  }

  static ThemeData _build(Brightness brightness) {
    final scheme = _scheme(brightness);
    final base = ThemeData(
      useMaterial3: true,
      colorScheme: scheme,
      brightness: brightness,
      fontFamily: BrandConfig.fontFamily,
    );
    final t = base.textTheme;
    final text = t.copyWith(
      headlineMedium: t.headlineMedium?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.6),
      headlineSmall: t.headlineSmall?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.4),
      // Bold, dark titles that stand out on the white page.
      titleLarge: t.titleLarge?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.3),
      titleMedium: t.titleMedium?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.1),
      titleSmall: t.titleSmall?.copyWith(fontWeight: FontWeight.w700),
      bodyLarge: t.bodyLarge?.copyWith(height: 1.4),
      bodyMedium: t.bodyMedium?.copyWith(height: 1.4),
      labelLarge: t.labelLarge?.copyWith(fontWeight: FontWeight.w700, letterSpacing: 0.1),
    );
    const pill = StadiumBorder();
    final inputRadius = BorderRadius.circular(radius);
    final buttonShape = RoundedRectangleBorder(borderRadius: BorderRadius.circular(radius));
    final pageBg = scheme.surface;
    final shadow = brightness == Brightness.light ? const Color(0x290F172A) : Colors.black54;
    final hairline = BorderSide(color: scheme.outlineVariant);

    return base.copyWith(
      textTheme: text,
      scaffoldBackgroundColor: pageBg,
      appBarTheme: AppBarTheme(
        centerTitle: false,
        backgroundColor: pageBg,
        surfaceTintColor: Colors.transparent,
        foregroundColor: scheme.onSurface,
        elevation: 0,
        scrolledUnderElevation: 0.5,
        shadowColor: shadow,
        titleTextStyle: text.titleLarge?.copyWith(color: scheme.onSurface, fontSize: 20),
      ),
      // Flat white cards on the white page, separated by a thin border.
      cardTheme: CardThemeData(
        elevation: 0,
        margin: EdgeInsets.zero,
        color: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(cardRadius), side: hairline),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: scheme.surfaceContainerLowest,
        isDense: true,
        contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
        border: OutlineInputBorder(borderRadius: inputRadius, borderSide: BorderSide(color: scheme.outlineVariant)),
        enabledBorder: OutlineInputBorder(borderRadius: inputRadius, borderSide: BorderSide(color: scheme.outlineVariant)),
        focusedBorder: OutlineInputBorder(borderRadius: inputRadius, borderSide: BorderSide(color: scheme.primary, width: 1.5)),
        errorBorder: OutlineInputBorder(borderRadius: inputRadius, borderSide: BorderSide(color: scheme.error)),
        focusedErrorBorder: OutlineInputBorder(borderRadius: inputRadius, borderSide: BorderSide(color: scheme.error, width: 2)),
        labelStyle: TextStyle(color: scheme.onSurfaceVariant),
        prefixIconColor: scheme.onSurfaceVariant,
      ),
      // Big, bold main buttons (52px, 16px bold text) that are easy to tap.
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          minimumSize: const Size.fromHeight(52),
          padding: const EdgeInsets.symmetric(horizontal: 20),
          shape: buttonShape,
          textStyle: text.labelLarge?.copyWith(fontSize: 16, fontWeight: FontWeight.w800),
          elevation: 0,
        ),
      ),
      elevatedButtonTheme: ElevatedButtonThemeData(
        style: ElevatedButton.styleFrom(
            minimumSize: const Size.fromHeight(52),
            shape: buttonShape,
            textStyle: text.labelLarge?.copyWith(fontSize: 16, fontWeight: FontWeight.w800),
            elevation: 0),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          minimumSize: const Size.fromHeight(48),
          padding: const EdgeInsets.symmetric(horizontal: 20),
          shape: buttonShape,
          textStyle: text.labelLarge?.copyWith(fontSize: 15),
          foregroundColor: scheme.primary,
          side: BorderSide(color: scheme.primary.withValues(alpha: 0.45), width: 1.2),
        ),
      ),
      textButtonTheme: TextButtonThemeData(
        style: TextButton.styleFrom(textStyle: text.labelLarge, shape: buttonShape, foregroundColor: scheme.primary),
      ),
      iconButtonTheme: IconButtonThemeData(style: IconButton.styleFrom(shape: const CircleBorder())),
      // Small, light floating button: white with blue text and a faint shadow.
      floatingActionButtonTheme: FloatingActionButtonThemeData(
        backgroundColor: scheme.surfaceContainerLowest,
        foregroundColor: scheme.primary,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(cardRadius), side: hairline),
        elevation: 1,
        focusElevation: 2,
        hoverElevation: 2,
        highlightElevation: 2,
        extendedSizeConstraints: const BoxConstraints.tightFor(height: 44),
        extendedPadding: const EdgeInsets.symmetric(horizontal: 16),
        extendedIconLabelSpacing: 8,
        extendedTextStyle: text.labelLarge?.copyWith(fontSize: 14),
      ),
      // Simple bottom bar: icon above label, the active tab shown only by blue colour and bold text.
      navigationBarTheme: NavigationBarThemeData(
        height: 64,
        backgroundColor: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        elevation: 0,
        indicatorColor: Colors.transparent,
        indicatorShape: pill,
        labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
        iconTheme: WidgetStateProperty.resolveWith((s) =>
            IconThemeData(color: s.contains(WidgetState.selected) ? scheme.primary : scheme.onSurfaceVariant)),
        labelTextStyle: WidgetStateProperty.resolveWith((s) => text.labelSmall?.copyWith(
            color: s.contains(WidgetState.selected) ? scheme.primary : scheme.onSurfaceVariant,
            fontWeight: s.contains(WidgetState.selected) ? FontWeight.w700 : FontWeight.w500)),
      ),
      chipTheme: ChipThemeData(
        shape: pill,
        side: BorderSide(color: scheme.outlineVariant),
        backgroundColor: scheme.surfaceContainerLowest,
        selectedColor: scheme.primary,
        secondarySelectedColor: scheme.primary,
        labelStyle: text.labelMedium,
        secondaryLabelStyle: text.labelMedium?.copyWith(color: scheme.onPrimary),
        checkmarkColor: scheme.onPrimary,
      ),
      switchTheme: SwitchThemeData(
        thumbColor: WidgetStateProperty.resolveWith((s) => s.contains(WidgetState.selected) ? Colors.white : null),
        trackColor: WidgetStateProperty.resolveWith((s) => s.contains(WidgetState.selected) ? scheme.primary : null),
      ),
      checkboxTheme: CheckboxThemeData(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(6)),
        fillColor: WidgetStateProperty.resolveWith((s) => s.contains(WidgetState.selected) ? scheme.primary : null),
      ),
      progressIndicatorTheme: ProgressIndicatorThemeData(color: scheme.primary),
      badgeTheme: const BadgeThemeData(backgroundColor: BrandConfig.danger, textColor: Colors.white),
      dividerTheme: DividerThemeData(color: scheme.outlineVariant.withValues(alpha: 0.8), space: 1, thickness: 1),
      listTileTheme: ListTileThemeData(
        contentPadding: const EdgeInsets.symmetric(horizontal: space4),
        minVerticalPadding: 10,
        iconColor: scheme.onSurfaceVariant,
        titleTextStyle: text.titleSmall?.copyWith(color: scheme.onSurface),
      ),
      snackBarTheme: SnackBarThemeData(
        behavior: SnackBarBehavior.floating,
        backgroundColor: BrandConfig.text,
        contentTextStyle: text.bodyMedium?.copyWith(color: Colors.white),
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(radius)),
      ),
      dialogTheme: DialogThemeData(
        backgroundColor: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(cardRadius)),
        titleTextStyle: text.titleLarge?.copyWith(color: scheme.onSurface),
      ),
      bottomSheetTheme: BottomSheetThemeData(
        backgroundColor: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        shape: const RoundedRectangleBorder(borderRadius: BorderRadius.vertical(top: Radius.circular(20))),
      ),
      popupMenuTheme: PopupMenuThemeData(
        color: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(radius)),
      ),
      datePickerTheme: DatePickerThemeData(
        backgroundColor: scheme.surfaceContainerLowest,
        surfaceTintColor: Colors.transparent,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(cardRadius)),
      ),
      timePickerTheme: TimePickerThemeData(
        backgroundColor: scheme.surfaceContainerLowest,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(cardRadius)),
      ),
      tabBarTheme: TabBarThemeData(
        labelStyle: text.labelLarge,
        indicatorSize: TabBarIndicatorSize.tab,
        dividerColor: Colors.transparent,
      ),
    );
  }
}
