import 'package:flutter/material.dart';

import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../trips/trip_widgets.dart';

/// "All rides | Women only" as two cards on the blue header. The selected card is solid white;
/// the other is a translucent "glass" card. Women only turns rose when selected.
class RideTypeCards extends StatelessWidget {
  const RideTypeCards({super.key, required this.womenOnly, required this.locked, required this.onChanged});

  final bool womenOnly;
  final bool locked;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Row(children: [
      Expanded(
        child: _RideTypeCard(
          title: 'All rides',
          subtitle: 'Everyone',
          icon: Icons.groups_rounded,
          selected: !womenOnly,
          color: scheme.primary,
          onTap: () => onChanged(false),
        ),
      ),
      const SizedBox(width: AppTheme.space3),
      Expanded(
        child: _RideTypeCard(
          title: 'Women only',
          subtitle: locked ? 'Verify to unlock' : 'Women drivers',
          icon: Icons.female_rounded,
          locked: locked,
          selected: womenOnly,
          color: WomenOnlyBadge.color,
          onTap: () => onChanged(true),
        ),
      ),
    ]);
  }
}

class _RideTypeCard extends StatelessWidget {
  const _RideTypeCard({
    required this.title,
    required this.subtitle,
    required this.icon,
    required this.selected,
    required this.color,
    required this.onTap,
    this.locked = false,
  });

  final String title;
  final String subtitle;
  final IconData icon;
  final bool selected;
  final bool locked;
  final Color color;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final onCard = selected ? scheme.onSurface : Colors.white;
    final sub = selected ? scheme.onSurfaceVariant : Colors.white.withValues(alpha: 0.75);
    return Semantics(
      button: true,
      selected: selected,
      child: GestureDetector(
        onTap: onTap,
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 220),
          curve: Curves.easeOut,
          height: 64,
          padding: const EdgeInsets.symmetric(horizontal: 12),
          decoration: BoxDecoration(
            color: selected ? scheme.surfaceContainerLowest : Colors.white.withValues(alpha: 0.14),
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: selected ? Colors.transparent : Colors.white.withValues(alpha: 0.28),
            ),
            boxShadow: selected
                ? const [BoxShadow(color: Color(0x290F172A), blurRadius: 12, offset: Offset(0, 4))]
                : const [],
          ),
          child: Row(children: [
            AnimatedContainer(
              duration: const Duration(milliseconds: 220),
              width: 36,
              height: 36,
              decoration: BoxDecoration(
                color: selected ? color.withValues(alpha: 0.12) : Colors.white.withValues(alpha: 0.18),
                borderRadius: BorderRadius.circular(10),
              ),
              child: Icon(icon, size: 20, color: selected ? color : Colors.white),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                Text(title,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.titleSmall
                        ?.copyWith(color: selected ? color : onCard, fontWeight: FontWeight.w700)),
                const SizedBox(height: 1),
                Text(subtitle,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.labelSmall?.copyWith(color: sub)),
              ]),
            ),
            if (locked) Icon(Icons.lock_rounded, size: 15, color: selected ? scheme.outline : Colors.white70),
          ]),
        ),
      ),
    );
  }
}

/// Explains the women-only section to a woman who is not verified yet.
class WomenIntroSheet extends StatelessWidget {
  const WomenIntroSheet({super.key, required this.status, required this.rejectionReason, required this.onVerify});

  final String? status;
  final String? rejectionReason;
  final VoidCallback onVerify;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    const rose = WomenOnlyBadge.color;
    final pending = status == 'PENDING';
    final rejected = status == 'REJECTED';

    Widget step(int n, IconData icon, String title, String text, {bool done = false, bool active = false}) => Padding(
          padding: const EdgeInsets.only(bottom: AppTheme.space3),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Container(
              width: 36,
              height: 36,
              decoration: BoxDecoration(
                color: done || active ? rose : rose.withValues(alpha: 0.1),
                shape: BoxShape.circle,
              ),
              child: Icon(done ? Icons.check_rounded : icon, size: 18, color: done || active ? Colors.white : rose),
            ),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text('$n. $title', style: theme.textTheme.titleSmall),
                const SizedBox(height: 2),
                Text(text, style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
              ]),
            ),
          ]),
        );

    return SafeArea(
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(AppTheme.space5, 0, AppTheme.space5, AppTheme.space4),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          // ---- header
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(AppTheme.space4),
            decoration: BoxDecoration(
              gradient: LinearGradient(
                colors: [rose.withValues(alpha: 0.14), rose.withValues(alpha: 0.04)],
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
              ),
              borderRadius: BorderRadius.circular(AppTheme.cardRadius),
            ),
            child: Row(children: [
              Container(
                width: 52,
                height: 52,
                decoration: const BoxDecoration(color: rose, shape: BoxShape.circle),
                child: const Icon(Icons.female_rounded, color: Colors.white, size: 28),
              ),
              const SizedBox(width: AppTheme.space3),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text('Women-only rides', style: theme.textTheme.titleLarge),
                  const SizedBox(height: 2),
                  Text('Women drivers · women passengers only',
                      style: theme.textTheme.bodySmall?.copyWith(color: rose, fontWeight: FontWeight.w600)),
                ]),
              ),
            ]),
          ),
          const SizedBox(height: AppTheme.space4),

          if (rejected)
            Container(
              margin: const EdgeInsets.only(bottom: AppTheme.space4),
              padding: const EdgeInsets.all(AppTheme.space3),
              decoration: BoxDecoration(
                color: BrandConfig.danger.withValues(alpha: 0.08),
                borderRadius: BorderRadius.circular(AppTheme.radius),
              ),
              child: Row(children: [
                const Icon(Icons.error_outline_rounded, size: 20, color: BrandConfig.danger),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: Text('Not approved: ${rejectionReason ?? 'please upload a clearer photo'}',
                      style: theme.textTheme.bodySmall),
                ),
              ]),
            ),

          // ---- steps
          step(1, Icons.badge_outlined, 'Upload a photo ID', 'Aadhaar, PAN, passport, voter ID or driving licence.',
              done: pending),
          step(2, Icons.verified_user_outlined, 'Our team checks it',
              pending ? 'In review now. We will notify you when it is done.' : 'We will notify you when it is done.',
              active: pending),
          step(3, Icons.lock_open_rounded, 'Ride with women only',
              'Find, book and offer rides that only verified women can see.'),

          // ---- privacy note
          Row(children: [
            Icon(Icons.lock_outline_rounded, size: 15, color: scheme.outline),
            const SizedBox(width: 6),
            Expanded(
              child: Text('Your ID is private. Only our safety team can see it.',
                  style: theme.textTheme.bodySmall?.copyWith(color: scheme.outline)),
            ),
          ]),
          const SizedBox(height: AppTheme.space4),

          SizedBox(
            width: double.infinity,
            child: FilledButton.icon(
              style: FilledButton.styleFrom(backgroundColor: rose, foregroundColor: Colors.white),
              onPressed: onVerify,
              icon: Icon(pending ? Icons.hourglass_top_rounded : Icons.verified_user_rounded, size: 18),
              label: Text(pending ? 'View status' : rejected ? 'Upload again' : 'Verify now'),
            ),
          ),
          const SizedBox(height: AppTheme.space1),
          SizedBox(
            width: double.infinity,
            child: TextButton(
              onPressed: () => Navigator.pop(context),
              child: Text('Not now', style: TextStyle(color: scheme.onSurfaceVariant)),
            ),
          ),
        ]),
      ),
    );
  }
}
