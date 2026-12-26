import 'package:flutter/material.dart';

import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../shared/widgets.dart';
import '../legal/legal.dart';

/// What the app is, how it works, how it keeps people safe, and version / legal information.
class AboutScreen extends StatelessWidget {
  const AboutScreen({super.key});

  static const version = '0.1.0';

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Scaffold(
      appBar: AppBar(title: const Text('About')),
      // Room for the phone's navigation bar so the last lines are never hidden under it.
      body: ListView(padding: EdgeInsets.only(bottom: AppTheme.space6 + MediaQuery.paddingOf(context).bottom), children: [
        // ---- hero
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4),
          child: Container(
            padding: const EdgeInsets.all(AppTheme.space5),
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(AppTheme.cardRadius + 4),
              gradient: LinearGradient(
                colors: [scheme.primary, Color.lerp(scheme.primary, Colors.black, 0.3)!],
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
              ),
            ),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                ClipRRect(
                  borderRadius: BorderRadius.circular(14),
                  child: Image.asset('assets/branding/logo.png', width: 56, height: 56, fit: BoxFit.cover),
                ),
                const Spacer(),
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                  decoration: BoxDecoration(
                      color: Colors.white.withValues(alpha: 0.16), borderRadius: BorderRadius.circular(999)),
                  child: Text('v$version', style: theme.textTheme.labelMedium?.copyWith(color: Colors.white)),
                ),
              ]),
              const SizedBox(height: AppTheme.space4),
              // On the teal banner: Dri in white, V in light maroon (true maroon cannot be read here),
              // IND in the flag's colours with the Ashoka wheel.
              Text.rich(
                TextSpan(children: [
                  const TextSpan(text: BrandConfig.namePrimary),
                  const TextSpan(text: BrandConfig.nameV, style: TextStyle(color: BrandConfig.wordmarkVDark)),
                  FlagInd.span(theme.textTheme.headlineSmall?.copyWith(color: Colors.white), onDark: true),
                ]),
                semanticsLabel: BrandConfig.appName,
                style: theme.textTheme.headlineSmall?.copyWith(color: Colors.white),
              ),
              Text(BrandConfig.category,
                  style: theme.textTheme.labelMedium?.copyWith(color: Colors.white.withValues(alpha: 0.8))),
              const SizedBox(height: 4),
              Text(BrandConfig.tagline,
                  style: theme.textTheme.titleSmall?.copyWith(color: BrandConfig.accent, fontWeight: FontWeight.w700)),
              const SizedBox(height: AppTheme.space3),
              Text(
                'We connect drivers who have empty seats with passengers travelling the same way.',
                style: theme.textTheme.bodyMedium?.copyWith(color: Colors.white, height: 1.5),
              ),
              const SizedBox(height: AppTheme.space4),
              // The three benefits, easier to scan than one long sentence.
              Wrap(spacing: AppTheme.space2, runSpacing: AppTheme.space2, children: [
                _HeroPill(icon: Icons.local_gas_station_outlined, text: 'Drivers share fuel & tolls'),
                _HeroPill(icon: Icons.savings_outlined, text: 'Passengers save money'),
                _HeroPill(icon: Icons.eco_outlined, text: 'Less traffic & pollution'),
              ]),
            ]),
          ),
        ),

        // ---- how it works
        InfoGroup(title: 'How it works', children: [
          _Step(n: 1, title: 'Search or offer a ride',
              text: 'Passengers search by pickup, destination and date. Drivers publish their trip, seats and price.'),
          _Step(n: 2, title: 'Request and confirm',
              text: 'Passengers request a seat; the driver accepts. Your seat is then confirmed and you can chat.'),
          _Step(n: 3, title: 'Travel and rate',
              text: 'Ride together, then rate each other. Ratings help everyone choose trusted people.'),
        ]),

        // ---- safety
        const InfoGroup(title: 'Your safety', children: [
          GroupTile(icon: Icons.verified_user_outlined, title: 'Verified drivers',
              subtitle: 'Driving licences and vehicles are checked by our team before a driver can publish trips.'),
          GroupTile(icon: Icons.star_outline_rounded, title: 'Ratings and reviews',
              subtitle: 'Every completed trip can be rated by both the driver and the passenger.'),
          GroupTile(icon: Icons.sos_rounded, color: BrandConfig.danger, title: 'SOS button',
              subtitle: 'Alerts our safety team with your location and lets you call 112 or message your emergency contacts.'),
          GroupTile(icon: Icons.block, title: 'Report and block',
              subtitle: 'Report anyone who behaves badly; blocked users cannot see your trips or message you.'),
          GroupTile(icon: Icons.lock_outline, title: 'Private by design',
              subtitle: 'Phone numbers are shared only with people on the same confirmed trip.'),
        ]),

        // ---- payments
        const InfoGroup(title: 'Payments', children: [
          GroupTile(icon: Icons.payments_outlined, title: 'Secure payments with Razorpay',
              subtitle: 'Pay by UPI, card or wallet after the driver accepts. We never store your card details.'),
          GroupTile(icon: Icons.currency_rupee_rounded, title: 'Fair refunds',
              subtitle: 'Full refund if you cancel 24 hours before departure, 50% within 24 hours, and always in full if the driver cancels.'),
        ]),

        // ---- app info
        InfoGroup(title: 'App information', children: [
          const GroupTile(icon: Icons.info_outline, title: 'Version', trailing: Text(version)),
          GroupTile(
            icon: Icons.gavel_rounded,
            title: LegalPage.terms.title,
            onTap: () => openLegalPage(context, LegalPage.terms),
          ),
          GroupTile(
            icon: Icons.privacy_tip_outlined,
            title: LegalPage.privacy.title,
            onTap: () => openLegalPage(context, LegalPage.privacy),
          ),
          GroupTile(
            icon: Icons.description_outlined,
            title: 'Open-source licences',
            onTap: () => showLicensePage(
              context: context,
              applicationName: BrandConfig.appName,
              applicationVersion: version,
              applicationLegalese: '© ${DateTime.now().year} ${BrandConfig.appName}',
            ),
          ),
          const GroupTile(icon: Icons.map_outlined, title: 'Map data',
              subtitle: '© OpenStreetMap contributors'),
        ]),

        Padding(
          padding: const EdgeInsets.all(AppTheme.space5),
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            Text('Made with ', style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
            const Icon(Icons.favorite_rounded, size: 14, color: BrandConfig.danger),
            Text(' in India', style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
          ]),
        ),
      ]),
    );
  }
}

class _Step extends StatelessWidget {
  const _Step({required this.n, required this.title, required this.text});

  final int n;
  final String title;
  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return ListTile(
      leading: Container(
        width: 40,
        height: 40,
        alignment: Alignment.center,
        decoration: BoxDecoration(color: theme.colorScheme.primary, borderRadius: BorderRadius.circular(12)),
        child: Text('$n',
            style: theme.textTheme.titleMedium?.copyWith(color: Colors.white, fontWeight: FontWeight.w800)),
      ),
      title: Text(title, style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w700)),
      subtitle: Text(text, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
    );
  }
}

class _HeroPill extends StatelessWidget {
  const _HeroPill({required this.icon, required this.text});

  final IconData icon;
  final String text;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(color: Colors.white.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(999)),
      child: Row(mainAxisSize: MainAxisSize.min, children: [
        Icon(icon, size: 15, color: BrandConfig.accent),
        const SizedBox(width: 6),
        Text(text, style: Theme.of(context).textTheme.labelMedium?.copyWith(color: Colors.white)),
      ]),
    );
  }
}
