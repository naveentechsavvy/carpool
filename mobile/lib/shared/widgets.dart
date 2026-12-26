import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/api/api_exception.dart';
import '../core/config/app_config.dart';
import '../core/providers.dart';
import '../core/theme/app_theme.dart';
import '../core/theme/brand_config.dart';
import '../data/models.dart';
import 'illustrations.dart';

/// Shared building blocks so every screen looks and behaves the same.

void showMessage(BuildContext context, String message,
    {bool error = false, String? actionLabel, VoidCallback? onAction}) {
  final scheme = Theme.of(context).colorScheme;
  ScaffoldMessenger.of(context)
    ..hideCurrentSnackBar()
    ..showSnackBar(SnackBar(
      content: Text(message),
      backgroundColor: error ? scheme.error : null,
      action: actionLabel != null && onAction != null ? SnackBarAction(label: actionLabel, onPressed: onAction) : null,
    ));
}

void showError(BuildContext context, Object error) => showMessage(context, ApiException.from(error).message, error: true);

Future<bool> confirm(BuildContext context, String title, String message, {String action = 'Confirm', bool danger = false}) async {
  final result = await showDialog<bool>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(title),
      content: Text(message),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Back')),
        FilledButton(
          style: danger ? FilledButton.styleFrom(backgroundColor: Theme.of(ctx).colorScheme.error) : null,
          onPressed: () => Navigator.pop(ctx, true),
          child: Text(action),
        ),
      ],
    ),
  );
  return result ?? false;
}

/// Asks for an optional or required text (e.g. a cancellation reason).
Future<String?> askText(BuildContext context, String title, {String hint = '', bool required = false}) async {
  final controller = TextEditingController();
  final result = await showDialog<String>(
    context: context,
    builder: (ctx) => AlertDialog(
      title: Text(title),
      content: TextField(
        controller: controller,
        autofocus: true,
        maxLength: 500,
        maxLines: 3,
        decoration: InputDecoration(hintText: hint),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Back')),
        FilledButton(
          onPressed: () {
            if (required && controller.text.trim().isEmpty) return;
            Navigator.pop(ctx, controller.text.trim());
          },
          child: const Text('Continue'),
        ),
      ],
    ),
  );
  return result;
}

class LoadingView extends StatelessWidget {
  const LoadingView({super.key});

  @override
  Widget build(BuildContext context) => const Center(child: CircularProgressIndicator());
}

class ErrorView extends StatelessWidget {
  const ErrorView({super.key, required this.error, this.onRetry});

  final Object error;
  final VoidCallback? onRetry;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space5),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          Icon(Icons.cloud_off_outlined, size: 48, color: Theme.of(context).colorScheme.outline),
          const SizedBox(height: AppTheme.space3),
          Text(ApiException.from(error).message, textAlign: TextAlign.center),
          if (onRetry != null) ...[
            const SizedBox(height: AppTheme.space4),
            OutlinedButton(onPressed: onRetry, child: const Text('Try again')),
          ],
        ]),
      ),
    );
  }
}

class EmptyView extends StatelessWidget {
  const EmptyView({super.key, required this.icon, required this.title, this.message, this.action});

  final IconData icon;
  final String title;
  final String? message;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space5),
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          EmptyRoadArt(icon: icon),
          const SizedBox(height: AppTheme.space4),
          Text(title, style: theme.textTheme.titleMedium, textAlign: TextAlign.center),
          if (message != null) ...[
            const SizedBox(height: AppTheme.space2),
            Text(message!,
                style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant),
                textAlign: TextAlign.center),
          ],
          if (action != null) ...[const SizedBox(height: AppTheme.space4), action!],
        ]),
      ),
    );
  }
}

/// Profile photo loaded through the authenticated API, with initials as fallback.
class UserAvatar extends ConsumerWidget {
  const UserAvatar({super.key, required this.name, this.photoUrl, this.radius = 22});

  final String name;
  final String? photoUrl;
  final double radius;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final initials = name.trim().isEmpty
        ? '?'
        : name.trim().split(RegExp(r'\s+')).take(2).map((p) => p[0].toUpperCase()).join();
    final scheme = Theme.of(context).colorScheme;
    return CircleAvatar(
      radius: radius,
      backgroundColor: scheme.primaryContainer,
      foregroundImage: photoUrl == null
          ? null
          : NetworkImage(AppConfig.absolute(photoUrl!), headers: ref.read(apiClientProvider).authHeaders),
      child: Text(initials, style: TextStyle(color: scheme.onPrimaryContainer, fontWeight: FontWeight.w600)),
    );
  }
}

class RatingBadge extends StatelessWidget {
  const RatingBadge({super.key, required this.rating, required this.count});

  final double rating;
  final int count;

  @override
  Widget build(BuildContext context) {
    if (count == 0) return Text('New', style: Theme.of(context).textTheme.bodySmall);
    return Row(mainAxisSize: MainAxisSize.min, children: [
      const Icon(Icons.star_rounded, size: 16, color: BrandConfig.star),
      const SizedBox(width: 2),
      Text('${rating.toStringAsFixed(1)} ($count)', style: Theme.of(context).textTheme.bodySmall),
    ]);
  }
}

/// "Verified" is shown ONLY when an admin approved the documents (server-side flag).
class VerifiedBadge extends StatelessWidget {
  const VerifiedBadge({super.key, this.label = 'Verified'});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(mainAxisSize: MainAxisSize.min, children: [
      const Icon(Icons.verified_rounded, size: 16, color: BrandConfig.success),
      const SizedBox(width: 2),
      Text(label, style: Theme.of(context).textTheme.labelSmall?.copyWith(color: BrandConfig.success)),
    ]);
  }
}

class StatusChip extends StatelessWidget {
  const StatusChip(this.status, {super.key});

  final String status;

  @override
  Widget build(BuildContext context) {
    final color = switch (status) {
      'ACCEPTED' || 'PUBLISHED' || 'PAID' || 'APPROVED' || 'COMPLETED' || 'ON_THE_WAY' => BrandConfig.success,
      'PENDING' || 'DRAFT' || 'IN_PROGRESS' || 'REFUND_PENDING' || 'CREATED' || 'NOT_STARTED' => BrandConfig.warning,
      'REJECTED' || 'CANCELLED' || 'FAILED' => BrandConfig.danger,
      _ => Theme.of(context).colorScheme.outline,
    };
    final label = status.isEmpty ? status : status[0] + status.substring(1).toLowerCase().replaceAll('_', ' ');
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(6)),
      child: Text(label, style: TextStyle(color: color, fontSize: 12, fontWeight: FontWeight.w600)),
    );
  }
}

/// Origin → destination with a vertical connector, used on trip cards and details.
class RouteSummary extends StatelessWidget {
  const RouteSummary({super.key, required this.from, required this.to, this.fromTime, this.toTime});

  final String from;
  final String to;
  final String? fromTime;
  final String? toTime;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    Widget row(IconData icon, String text, String? time) => Row(children: [
          Icon(icon, size: 18, color: scheme.primary),
          const SizedBox(width: AppTheme.space2),
          Expanded(child: Text(text, maxLines: 1, overflow: TextOverflow.ellipsis)),
          if (time != null) Text(time, style: Theme.of(context).textTheme.labelMedium),
        ]);
    return Column(children: [
      row(Icons.radio_button_checked, from, fromTime),
      Padding(
        padding: const EdgeInsets.only(left: 8),
        child: Align(
            alignment: Alignment.centerLeft,
            child: Container(width: 2, height: 14, color: scheme.outlineVariant)),
      ),
      row(Icons.location_on, to, toTime),
    ]);
  }
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key, this.trailing});

  final String text;
  final Widget? trailing;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space5, AppTheme.space4, AppTheme.space2),
      child: Row(children: [
        Expanded(
          child: Text(text.toUpperCase(),
              style: theme.textTheme.labelMedium?.copyWith(
                  color: theme.colorScheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
        ),
        ?trailing,
      ]),
    );
  }
}

/// Small rounded square holding an icon, tinted with [color] (defaults to the brand colour).
class IconChip extends StatelessWidget {
  const IconChip(this.icon, {super.key, this.color, this.size = 40});

  final IconData icon;
  final Color? color;
  final double size;

  @override
  Widget build(BuildContext context) {
    final c = color ?? Theme.of(context).colorScheme.primary;
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: c.withValues(alpha: 0.12), borderRadius: BorderRadius.circular(size * 0.3)),
      child: Icon(icon, color: c, size: size * 0.52),
    );
  }
}

/// A card that groups related rows (like the sections of a phone's Settings app).
class InfoGroup extends StatelessWidget {
  const InfoGroup({super.key, this.title, required this.children, this.margin});

  final String? title;
  final List<Widget> children;
  final EdgeInsets? margin;

  @override
  Widget build(BuildContext context) {
    final rows = <Widget>[];
    for (var i = 0; i < children.length; i++) {
      if (i > 0) rows.add(const Divider(indent: 68));
      rows.add(children[i]);
    }
    return Padding(
      padding: margin ?? const EdgeInsets.symmetric(horizontal: AppTheme.space4),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        if (title != null)
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space1, AppTheme.space5, AppTheme.space1, AppTheme.space2),
            child: Text(title!.toUpperCase(),
                style: Theme.of(context).textTheme.labelMedium?.copyWith(
                    color: Theme.of(context).colorScheme.onSurfaceVariant,
                    fontWeight: FontWeight.w700,
                    letterSpacing: 0.8)),
          ),
        Card(clipBehavior: Clip.antiAlias, child: Column(children: rows)),
      ]),
    );
  }
}

/// One row inside an [InfoGroup]: icon chip, title, optional subtitle and trailing widget.
class GroupTile extends StatelessWidget {
  const GroupTile({
    super.key,
    required this.icon,
    required this.title,
    this.subtitle,
    this.trailing,
    this.onTap,
    this.color,
    this.subtitleColor,
    this.tintTitle = true,
    this.subtitleMaxLines,
  });

  final IconData icon;
  final String title;
  final String? subtitle;
  final Widget? trailing;
  final VoidCallback? onTap;
  final Color? color;
  final Color? subtitleColor;

  /// When false, [color] tints only the icon, not the title.
  final bool tintTitle;
  final int? subtitleMaxLines;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return ListTile(
      onTap: onTap,
      leading: IconChip(icon, color: color),
      title: Text(title, style: theme.textTheme.titleSmall?.copyWith(color: tintTitle ? color : null)),
      subtitle: subtitle == null
          ? null
          : Text(subtitle!,
              maxLines: subtitleMaxLines,
              overflow: subtitleMaxLines == null ? null : TextOverflow.ellipsis,
              style: theme.textTheme.bodySmall?.copyWith(color: subtitleColor ?? theme.colorScheme.onSurfaceVariant)),
      trailing: trailing ?? (onTap == null ? null : Icon(Icons.chevron_right, color: theme.colorScheme.outline)),
    );
  }
}

/// Shown while our team checks something the user uploaded (licence, vehicle, women-only ID). No waiting time is
/// promised, because a person reviews it: we say what happens next and what the user can do meanwhile.
class UnderReviewNote extends StatelessWidget {
  const UnderReviewNote({
    super.key,
    required this.what,
    this.meanwhile = 'Meanwhile, you can still find and book rides as a passenger.',
    this.footnote,
  });

  /// What is being checked, e.g. "driving licence".
  final String what;
  final String? meanwhile;

  /// An extra line, e.g. that uploading again replaces the current file.
  final String? footnote;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    const c = BrandConfig.warning;
    return Container(
      margin: const EdgeInsets.only(bottom: AppTheme.space3),
      padding: const EdgeInsets.all(AppTheme.space3),
      decoration: BoxDecoration(
        color: c.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppTheme.radius),
        border: Border.all(color: c.withValues(alpha: 0.25)),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const Icon(Icons.hourglass_top_rounded, size: 20, color: c),
        const SizedBox(width: AppTheme.space2),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text('Under review', style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w700)),
            const SizedBox(height: 2),
            Text('Our team is checking your $what. We\'ll send you a notification as soon as it\'s done.',
                style: theme.textTheme.bodyMedium),
            if (meanwhile != null) ...[
              const SizedBox(height: AppTheme.space1),
              Text(meanwhile!, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ],
            if (footnote != null) ...[
              const SizedBox(height: AppTheme.space1),
              Text(footnote!, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ],
          ]),
        ),
      ]),
    );
  }
}

/// Logo, app name and tagline side by side: the brand line on the welcome and sign-in screens.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 40});

  final double size;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Row(children: [
      ClipRRect(
        borderRadius: BorderRadius.circular(size * 0.25),
        child: Image.asset('assets/branding/logo.png', width: size, height: size, fit: BoxFit.cover),
      ),
      SizedBox(width: size * 0.3),
      Flexible(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
          // The DriVIND name drawn like the website logo.
          Wordmark(
            fontSize: size >= 56 ? 26 : 21,
            onDark: theme.brightness == Brightness.dark,
            color: theme.colorScheme.primary,
          ),
          const SizedBox(height: 2),
          Text(BrandConfig.tagline,
              style: theme.textTheme.labelMedium?.copyWith(
                  color: theme.colorScheme.onSurfaceVariant, fontStyle: FontStyle.italic, letterSpacing: 0.3)),
        ]),
      ),
    ]);
  }
}

/// The DriVIND name drawn like the website logo: slanted Exo 2, "Dr" and a dotless i with a saffron dot,
/// a maroon V-shaped "V" with a white edge, and "IND" in the national flag's colours with the navy Ashoka
/// wheel in the N. On light backgrounds the white N gets a thin navy edge so it never disappears; on dark
/// ones the IND letters get a thin white edge, as on the website.
class Wordmark extends StatelessWidget {
  const Wordmark({super.key, required this.fontSize, this.onDark = false, this.color});

  final double fontSize;
  final bool onDark;

  /// Colour of "Dri". Defaults to the brand teal, or white on dark backgrounds.
  final Color? color;

  static const saffron = Color(0xFFFF9933);
  static const green = Color(0xFF138808);

  @override
  Widget build(BuildContext context) {
    final scale = MediaQuery.textScalerOf(context).clamp(maxScaleFactor: 1.3).scale(fontSize);
    final layout = _WordmarkLayout(scale, onDark, color ?? (onDark ? Colors.white : BrandConfig.primary));
    return Semantics(
      label: BrandConfig.appName,
      child: ExcludeSemantics(child: CustomPaint(size: layout.size, painter: _WordmarkPainter(layout))),
    );
  }
}

class _WordmarkLayout {
  _WordmarkLayout(this.fs, this.onDark, this.primary) {
    TextPainter tp(String s, Color c) => TextPainter(
          text: TextSpan(
            text: s,
            style: TextStyle(
              fontFamily: BrandConfig.wordmarkFontFamily,
              fontStyle: FontStyle.italic,
              fontWeight: FontWeight.w800,
              fontSize: fs,
              height: 1.15,
              color: c,
            ),
          ),
          textDirection: TextDirection.ltr,
        )..layout();
    dr = tp('Dr', primary);
    i = tp('\u0131', primary);
    letters = [tp('I', Wordmark.saffron), tp('N', Colors.white), tp('D', Wordmark.green)];
    baseline = dr.computeDistanceToActualBaseline(TextBaseline.alphabetic);
    pad = fs * 0.08;
    xDr = pad;
    xI = xDr + dr.width;
    xV = xI + i.width + fs * 0.02;
    vWidth = fs * 0.7;
    var x = xV + vWidth + fs * 0.01;
    for (final l in letters) {
      xLetters.add(x);
      x += l.width;
    }
    size = Size(x + pad, dr.height);
  }

  final double fs;
  final bool onDark;
  final Color primary;
  late final TextPainter dr, i;
  late final List<TextPainter> letters;
  late final double baseline, pad, xDr, xI, xV, vWidth;
  final List<double> xLetters = [];
  late final Size size;
}

class _WordmarkPainter extends CustomPainter {
  _WordmarkPainter(this.l);

  final _WordmarkLayout l;

  static const _skew = -0.194; // tan(-11 degrees), the website's slant for the V

  void _edged(Canvas canvas, TextPainter tp, Offset at, Color? edge, double width) {
    if (edge != null) {
      final span = tp.text! as TextSpan;
      final outline = TextPainter(
        text: TextSpan(
          text: span.text,
          style: span.style!.copyWith(
            color: null,
            foreground: Paint()
              ..style = PaintingStyle.stroke
              ..strokeWidth = width
              ..strokeJoin = StrokeJoin.round
              ..color = edge,
          ),
        ),
        textDirection: TextDirection.ltr,
      )..layout();
      outline.paint(canvas, at);
    }
    tp.paint(canvas, at);
  }

  @override
  void paint(Canvas canvas, Size size) {
    final fs = l.fs, b = l.baseline;
    l.dr.paint(canvas, Offset(l.xDr, 0));
    l.i.paint(canvas, Offset(l.xI, 0));
    // Saffron dot over the dotless i, nudged right to follow the slant.
    canvas.drawCircle(Offset(l.xI + l.i.width * 0.5 + fs * 0.07, b - fs * 0.66), fs * 0.095, Paint()..color = BrandConfig.accent);

    // V-shaped "V": maroon with a white edge, slanted like the letters, standing on the baseline.
    final h = fs * 0.79, w = l.vWidth;
    final v = Path()
      ..moveTo(0, 0)
      ..lineTo(w * 0.3, 0)
      ..lineTo(w * 0.5, h * 0.543)
      ..lineTo(w * 0.7, 0)
      ..lineTo(w, 0)
      ..lineTo(w * 0.5, h)
      ..close();
    canvas.save();
    canvas.translate(l.xV, b - h);
    canvas.transform(Float64List.fromList([1, 0, 0, 0, _skew, 1, 0, 0, 0, 0, 1, 0, -_skew * h, 0, 0, 1]));
    canvas.drawPath(
        v,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = w * 0.07
          ..strokeJoin = StrokeJoin.round
          ..color = Colors.white);
    canvas.drawPath(v, Paint()..color = BrandConfig.wordmarkV);
    canvas.restore();

    // IND in the flag's colours.
    final white = l.onDark ? Colors.white : null;
    for (var k = 0; k < 3; k++) {
      final at = Offset(l.xLetters[k], 0);
      if (k == 1) {
        _edged(canvas, l.letters[k], at, l.onDark ? Colors.white : AshokaChakraPainter.navy,
            l.onDark ? fs * 0.09 : fs * 0.06);
        // Ashoka wheel in the middle of the N.
        final d = fs * 0.36;
        final c = Offset(l.xLetters[k] + l.letters[k].width * 0.5 + fs * 0.03, b - fs * 0.36);
        canvas.save();
        canvas.translate(c.dx - d / 2, c.dy - d / 2);
        const AshokaChakraPainter().paint(canvas, Size.square(d));
        canvas.restore();
      } else {
        _edged(canvas, l.letters[k], at, white, fs * 0.09);
      }
    }
  }

  @override
  bool shouldRepaint(_WordmarkPainter old) =>
      old.l.fs != l.fs || old.l.onDark != l.onDark || old.l.primary != l.primary;
}

/// Branded header used on the auth screens: logo with the name and tagline, then title and subtitle.
class BrandHeader extends StatelessWidget {
  const BrandHeader({super.key, required this.title, this.subtitle});

  final String title;
  final String? subtitle;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      const BrandMark(size: 64),
      const SizedBox(height: AppTheme.space5),
      Text(title, style: theme.textTheme.headlineSmall),
      if (subtitle != null) ...[
        const SizedBox(height: AppTheme.space2),
        Text(subtitle!, style: theme.textTheme.bodyLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
      ],
    ]);
  }
}

/// A full-width primary button with a built-in busy state.
class BusyButton extends StatelessWidget {
  const BusyButton({super.key, required this.label, required this.onPressed, this.busy = false, this.icon});

  final String label;
  final VoidCallback? onPressed;
  final bool busy;
  final IconData? icon;

  @override
  Widget build(BuildContext context) {
    final child = busy
        ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5))
        : Text(label);
    return icon == null || busy
        ? FilledButton(onPressed: busy ? null : onPressed, child: child)
        : FilledButton.icon(onPressed: onPressed, icon: Icon(icon), label: child);
  }
}

String userSummaryName(UserSummary? u) => u?.fullName ?? 'User';

/// Password input with a show/hide (eye) button. Used for every password field in the app.
class PasswordField extends StatefulWidget {
  const PasswordField({
    super.key,
    required this.controller,
    this.label = 'Password',
    this.helperText,
    this.validator,
    this.enabled = true,
    this.showPrefixIcon = true,
    this.autofillHints,
    this.onFieldSubmitted,
  });

  final TextEditingController controller;
  final String label;
  final String? helperText;
  final String? Function(String?)? validator;
  final bool enabled;
  final bool showPrefixIcon;
  final Iterable<String>? autofillHints;
  final ValueChanged<String>? onFieldSubmitted;

  @override
  State<PasswordField> createState() => _PasswordFieldState();
}

class _PasswordFieldState extends State<PasswordField> {
  bool _obscure = true;

  @override
  Widget build(BuildContext context) {
    return TextFormField(
      controller: widget.controller,
      enabled: widget.enabled,
      obscureText: _obscure,
      autofillHints: widget.autofillHints,
      onFieldSubmitted: widget.onFieldSubmitted,
      validator: widget.validator,
      decoration: InputDecoration(
        labelText: widget.label,
        helperText: widget.helperText,
        prefixIcon: widget.showPrefixIcon ? const Icon(Icons.lock_outline) : null,
        suffixIcon: IconButton(
          tooltip: _obscure ? 'Show password' : 'Hide password',
          icon: Icon(_obscure ? Icons.visibility_outlined : Icons.visibility_off_outlined),
          onPressed: () => setState(() => _obscure = !_obscure),
        ),
      ),
    );
  }
}

/// Clear "Driver" / "Passenger" label, coloured differently so the role is visible at a glance.
class RoleChip extends StatelessWidget {
  const RoleChip({super.key, required this.driver});

  final bool driver;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final color = driver ? scheme.primary : const Color(0xFF7A4BC2);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.12),
        borderRadius: BorderRadius.circular(999),
        border: Border.all(color: color.withValues(alpha: 0.35)),
      ),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(driver ? Icons.directions_car_rounded : Icons.person_rounded, size: 13, color: color),
        const SizedBox(width: 4),
        Text(driver ? 'Driver' : 'Passenger',
            style: Theme.of(context).textTheme.labelSmall?.copyWith(color: color, fontWeight: FontWeight.w700)),
      ]),
    );
  }
}
