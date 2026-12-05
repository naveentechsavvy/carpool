import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

/// Offers & rewards: money-off ride passes (promo codes) plus the rewards a person already has
/// (free rides as a driver, referral bonuses). Codes are applied on the booking screen before paying.
class OffersScreen extends ConsumerStatefulWidget {
  const OffersScreen({super.key});

  @override
  ConsumerState<OffersScreen> createState() => _OffersScreenState();
}

class _OffersData {
  _OffersData(this.offers, this.plan, this.referrals);

  final OffersSummary offers;
  final DriverPlan? plan;
  final ReferralSummary? referrals;
}

class _OffersScreenState extends ConsumerState<OffersScreen> {
  late Future<_OffersData> _future;
  final _code = TextEditingController();
  bool _checking = false;
  Offer? _found;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  void _load() {
    final api = ref.read(apiProvider);
    final isDriver = ref.read(sessionProvider).me?.driver.canPublishTrips == true;
    setState(() {
      _future = () async {
        // Rewards are extras: if one of them fails, the offers still show.
        final results = await Future.wait<Object?>([
          api.offers(),
          isDriver ? api.driverPlan().then<Object?>((v) => v, onError: (_) => null) : Future.value(null),
          api.referrals().then<Object?>((v) => v, onError: (_) => null),
        ]);
        return _OffersData(results[0] as OffersSummary, results[1] as DriverPlan?, results[2] as ReferralSummary?);
      }();
    });
  }

  Future<void> _check() async {
    final code = _code.text.trim();
    if (code.isEmpty) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _checking = true;
      _found = null;
    });
    try {
      final o = await ref.read(apiProvider).checkOffer(code);
      if (mounted) setState(() => _found = o);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _checking = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Offers & rewards')),
      body: FutureBuilder<_OffersData>(
        future: _future,
        builder: (context, snap) {
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          if (!snap.hasData) return const LoadingView();
          final d = snap.data!;
          final theme = Theme.of(context);
          return RefreshIndicator(
            onRefresh: () async {
              _load();
              await _future;
            },
            child: ListView(
              padding: const EdgeInsets.only(bottom: AppTheme.space6),
              children: [
                _SavingsMeter(data: d),
                _codeBox(context),
                if (_found != null)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, 0),
                    child: RidePass(offer: _found!),
                  ),
                _sectionTitle(context, 'Ride passes', d.offers.offers.isEmpty ? null : '${d.offers.offers.length}'),
                if (d.offers.offers.isEmpty)
                  const _NoPasses()
                else
                  for (final o in d.offers.offers)
                    Padding(
                      padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space3),
                      child: RidePass(offer: o),
                    ),
                _sectionTitle(context, 'Earn more', null),
                _EarnTile(
                  icon: Icons.card_giftcard_rounded,
                  color: const Color(0xFF7C3AED),
                  title: d.referrals == null
                      ? 'Invite friends'
                      : 'Give ${d.referrals!.bonusRidesPerFriend}, get ${d.referrals!.bonusRidesPerFriend}',
                  subtitle: 'You both get free rides after your friend\'s first trip',
                  onTap: () => context.push('/refer'),
                ),
                if (d.plan != null)
                  _EarnTile(
                    icon: Icons.account_balance_wallet_outlined,
                    color: BrandConfig.success,
                    title: 'Earnings & plan',
                    subtitle: d.plan!.subscribed
                        ? 'Subscribed: you keep 100% of your ride money'
                        : d.plan!.freeRidesLeft > 0
                            ? '${d.plan!.freeRidesLeft} commission-free rides left'
                            : 'Subscribe to keep 100% of your ride money',
                    onTap: () => context.push('/driver/plan'),
                  ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(AppTheme.space5, AppTheme.space4, AppTheme.space5, 0),
                  child: Text(
                    'How to use a ride pass\n'
                    '1. Book a seat and wait for the driver to accept.\n'
                    '2. On the booking, tap "Have an offer code?" and enter the code.\n'
                    '3. Pay the lower price. Your driver still gets the full fare; we cover the difference.',
                    style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.5),
                  ),
                ),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _codeBox(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      margin: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, 0),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space3, AppTheme.space3),
        child: Row(children: [
          const Icon(Icons.confirmation_number_outlined),
          const SizedBox(width: AppTheme.space3),
          Expanded(
            child: TextField(
              controller: _code,
              textCapitalization: TextCapitalization.characters,
              inputFormatters: [
                FilteringTextInputFormatter.allow(RegExp('[A-Za-z0-9]')),
                LengthLimitingTextInputFormatter(20),
              ],
              textInputAction: TextInputAction.search,
              onSubmitted: (_) => _check(),
              style: theme.textTheme.titleSmall?.copyWith(letterSpacing: 1.5, fontWeight: FontWeight.w700),
              decoration: const InputDecoration(
                hintText: 'Have a code? Check it here',
                border: InputBorder.none,
                enabledBorder: InputBorder.none,
                focusedBorder: InputBorder.none,
                filled: false,
                isDense: true,
              ),
            ),
          ),
          FilledButton.tonal(
            // The theme makes buttons full width; inside a row it must size to its label.
            style: FilledButton.styleFrom(minimumSize: const Size(0, 40)),
            onPressed: _checking ? null : _check,
            child: _checking
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Text('Check'),
          ),
        ]),
      ),
    );
  }

  Widget _sectionTitle(BuildContext context, String text, String? count) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppTheme.space5, AppTheme.space5, AppTheme.space5, AppTheme.space3),
      child: Row(children: [
        Text(text.toUpperCase(),
            style: theme.textTheme.labelLarge
                ?.copyWith(letterSpacing: 1.1, fontWeight: FontWeight.w800, color: theme.colorScheme.onSurfaceVariant)),
        if (count != null) ...[
          const SizedBox(width: AppTheme.space2),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 1),
            decoration: BoxDecoration(color: BrandConfig.accent, borderRadius: BorderRadius.circular(999)),
            child: Text(count,
                style: theme.textTheme.labelSmall?.copyWith(color: BrandConfig.onAccent, fontWeight: FontWeight.w800)),
          ),
        ],
      ]),
    );
  }
}

// ---------------------------------------------------------------- savings meter

/// The top card: what offers have saved so far, plus the free rides the person has as rewards.
class _SavingsMeter extends StatelessWidget {
  const _SavingsMeter({required this.data});

  final _OffersData data;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final saved = data.offers.totalSaved;
    final freeRides = data.plan?.freeRidesLeft;
    final bonus = data.referrals?.bonusRidesEarned ?? 0;
    return Container(
      margin: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, 0),
      padding: const EdgeInsets.all(AppTheme.space5),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(AppTheme.cardRadius + 4),
        gradient: const LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [BrandConfig.primary, BrandConfig.primaryDark],
        ),
      ),
      child: Stack(clipBehavior: Clip.none, children: [
        // A faint road line across the card: a nod to the journey.
        Positioned(
          right: -8,
          top: -6,
          child: Icon(Icons.route_rounded, size: 92, color: Colors.white.withValues(alpha: 0.10)),
        ),
        Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(saved > 0 ? 'YOU HAVE SAVED' : 'YOUR SAVINGS START HERE',
              style: theme.textTheme.labelMedium?.copyWith(color: Colors.white70, letterSpacing: 1.2)),
          const SizedBox(height: 4),
          Text(Fmt.money(saved),
              style: theme.textTheme.displaySmall?.copyWith(color: Colors.white, fontWeight: FontWeight.w800)),
          Text(
              saved > 0
                  ? 'with ${data.offers.offersUsed} ride pass${data.offers.offersUsed == 1 ? '' : 'es'}'
                  : 'Use a ride pass on your next booking',
              style: theme.textTheme.bodySmall?.copyWith(color: Colors.white70)),
          const SizedBox(height: AppTheme.space4),
          Row(children: [
            _pill(context, Icons.local_activity_outlined, '${data.offers.offers.length}', 'passes ready'),
            if (freeRides != null) ...[
              const SizedBox(width: AppTheme.space2),
              _pill(context, Icons.directions_car_outlined, '$freeRides', 'free rides left'),
            ] else if (bonus > 0) ...[
              const SizedBox(width: AppTheme.space2),
              _pill(context, Icons.card_giftcard_rounded, '+$bonus', 'bonus rides'),
            ],
          ]),
        ]),
      ]),
    );
  }

  Widget _pill(BuildContext context, IconData icon, String value, String label) {
    final theme = Theme.of(context);
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: AppTheme.space2),
        decoration: BoxDecoration(
            color: Colors.white.withValues(alpha: 0.14), borderRadius: BorderRadius.circular(AppTheme.radius)),
        child: Row(children: [
          Icon(icon, size: 18, color: BrandConfig.accent),
          const SizedBox(width: AppTheme.space2),
          Flexible(
            child: Text.rich(
              TextSpan(children: [
                TextSpan(text: '$value ', style: const TextStyle(fontWeight: FontWeight.w800)),
                TextSpan(text: label),
              ]),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.labelMedium?.copyWith(color: Colors.white),
            ),
          ),
        ]),
      ),
    );
  }
}

// ---------------------------------------------------------------- ride pass (ticket card)

/// One offer drawn as a ride pass: a coloured stub with the saving, a perforated tear line,
/// and the details with the code to copy.
class RidePass extends StatelessWidget {
  const RidePass({super.key, required this.offer});

  final Offer offer;

  static const double _stubWidth = 104;
  static const double _notch = 10;

  String get _headline => offer.isPercent ? '${offer.value.round()}%' : Fmt.money(offer.value);

  Color get _stubColor => switch (offer.vehicleKind) {
        'BIKE' => const Color(0xFF0F766E),
        _ when offer.firstRideOnly => const Color(0xFF7C3AED),
        _ => BrandConfig.primary,
      };

  List<String> _rules() => [
        if (offer.firstRideOnly) 'First ride',
        if (offer.vehicleKind == 'BIKE') 'Bike rides',
        if (offer.vehicleKind == 'CAR') 'Car rides',
        if (offer.isPercent && offer.maxDiscount != null) 'Up to ${Fmt.money(offer.maxDiscount!)}',
        if (offer.minFare > 0) 'Fare ${Fmt.money(offer.minFare)}+',
        if (offer.usesLeftForMe > 1) 'Use ${offer.usesLeftForMe}×',
        if (offer.endsAt != null) _endsText(offer.endsAt!),
      ];

  static String _endsText(DateTime end) {
    final days = end.difference(DateTime.now()).inDays;
    if (days < 1) return 'Ends today';
    if (days < 7) return 'Ends in $days day${days == 1 ? '' : 's'}';
    return 'Until ${Fmt.date(end).replaceFirst(RegExp(r'^\w+ '), '')}';
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final muted = !offer.available;
    final stub = muted ? scheme.outline : _stubColor;
    return Opacity(
      opacity: muted ? 0.7 : 1,
      child: PhysicalShape(
        clipper: _PassClipper(stubWidth: _stubWidth, notch: _notch),
        color: theme.cardColor,
        elevation: 1.5,
        shadowColor: Colors.black26,
        child: IntrinsicHeight(
          child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            // ---- stub: the saving
            Container(
              width: _stubWidth,
              color: stub,
              padding: const EdgeInsets.symmetric(horizontal: AppTheme.space2, vertical: AppTheme.space4),
              child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                Icon(offer.vehicleKind == 'BIKE' ? Icons.two_wheeler_rounded : Icons.local_activity_rounded,
                    color: Colors.white70, size: 20),
                const SizedBox(height: 4),
                FittedBox(
                  child: Text(_headline,
                      style: theme.textTheme.headlineMedium?.copyWith(color: Colors.white, fontWeight: FontWeight.w800)),
                ),
                Text('OFF',
                    style: theme.textTheme.labelMedium
                        ?.copyWith(color: BrandConfig.accent, fontWeight: FontWeight.w800, letterSpacing: 2)),
              ]),
            ),
            // ---- perforation
            CustomPaint(size: const Size(1, double.infinity), painter: _DashPainter(color: scheme.outlineVariant)),
            // ---- details
            Expanded(
              child: Padding(
                padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space3, AppTheme.space3),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(offer.title,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w800)),
                  if (offer.description != null && offer.description!.isNotEmpty) ...[
                    const SizedBox(height: 2),
                    Text(offer.description!,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
                  ],
                  if (_rules().isNotEmpty) ...[
                    const SizedBox(height: AppTheme.space2),
                    Wrap(spacing: 6, runSpacing: 4, children: [
                      for (final r in _rules())
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                          decoration: BoxDecoration(
                              color: scheme.surfaceContainerHighest, borderRadius: BorderRadius.circular(6)),
                          child: Text(r, style: theme.textTheme.labelSmall),
                        ),
                    ]),
                  ],
                  const SizedBox(height: AppTheme.space2),
                  if (muted)
                    Text(offer.unavailableReason ?? 'Not available',
                        style: theme.textTheme.labelMedium?.copyWith(color: BrandConfig.danger))
                  else
                    _CodeChip(code: offer.code, color: stub),
                ]),
              ),
            ),
          ]),
        ),
      ),
    );
  }
}

class _CodeChip extends StatelessWidget {
  const _CodeChip({required this.code, required this.color});

  final String code;
  final Color color;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return InkWell(
      borderRadius: BorderRadius.circular(8),
      onTap: () async {
        await Clipboard.setData(ClipboardData(text: code));
        if (context.mounted) showMessage(context, 'Code $code copied. Use it when you pay for a booking.');
      },
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(8),
          border: Border.all(color: color.withValues(alpha: 0.5), width: 1.2),
          color: color.withValues(alpha: 0.06),
        ),
        child: Row(mainAxisSize: MainAxisSize.min, children: [
          Text(code,
              style: theme.textTheme.labelLarge?.copyWith(color: color, fontWeight: FontWeight.w800, letterSpacing: 1.6)),
          const SizedBox(width: 6),
          Icon(Icons.copy_rounded, size: 15, color: color),
        ]),
      ),
    );
  }
}

/// Rounded ticket with half-circle notches cut out at the top and bottom of the tear line.
class _PassClipper extends CustomClipper<Path> {
  const _PassClipper({required this.stubWidth, required this.notch});

  final double stubWidth;
  final double notch;

  @override
  Path getClip(Size size) {
    final card = Path()
      ..addRRect(RRect.fromRectAndRadius(Offset.zero & size, const Radius.circular(AppTheme.cardRadius)));
    final holes = Path()
      ..addOval(Rect.fromCircle(center: Offset(stubWidth, 0), radius: notch))
      ..addOval(Rect.fromCircle(center: Offset(stubWidth, size.height), radius: notch));
    return Path.combine(PathOperation.difference, card, holes);
  }

  @override
  bool shouldReclip(covariant _PassClipper old) => old.stubWidth != stubWidth || old.notch != notch;
}

class _DashPainter extends CustomPainter {
  const _DashPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..strokeWidth = 1.4;
    const dash = 5.0, gap = 4.0;
    for (double y = 14; y < size.height - 14; y += dash + gap) {
      canvas.drawLine(Offset(0, y), Offset(0, (y + dash).clamp(0, size.height - 14)), paint);
    }
  }

  @override
  bool shouldRepaint(covariant _DashPainter old) => old.color != color;
}

// ---------------------------------------------------------------- empty state and earn tiles

class _NoPasses extends StatelessWidget {
  const _NoPasses();

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      margin: const EdgeInsets.symmetric(horizontal: AppTheme.space4),
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space5),
        child: Row(children: [
          const IconChip(Icons.local_activity_outlined, size: 48),
          const SizedBox(width: AppTheme.space4),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text('No ride passes right now', style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w800)),
              const SizedBox(height: 2),
              Text('New offers appear here. Got a code from us or a friend? Check it above.',
                  style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ]),
          ),
        ]),
      ),
    );
  }
}

class _EarnTile extends StatelessWidget {
  const _EarnTile({required this.icon, required this.color, required this.title, required this.subtitle, required this.onTap});

  final IconData icon;
  final Color color;
  final String title;
  final String subtitle;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Card(
      margin: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space2),
      child: ListTile(
        onTap: onTap,
        leading: IconChip(icon, color: color),
        title: Text(title, style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w700)),
        subtitle: Text(subtitle, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
        trailing: const Icon(Icons.chevron_right_rounded),
      ),
    );
  }
}
