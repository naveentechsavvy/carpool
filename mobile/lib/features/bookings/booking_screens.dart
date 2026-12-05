import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:razorpay_flutter/razorpay_flutter.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';
import '../safety/safety_actions.dart';

// =====================================================================================
// Request a seat
// =====================================================================================

class BookingRequestScreen extends ConsumerStatefulWidget {
  const BookingRequestScreen({super.key, required this.trip});

  final Trip trip;

  @override
  ConsumerState<BookingRequestScreen> createState() => _BookingRequestScreenState();
}

class _BookingRequestScreenState extends ConsumerState<BookingRequestScreen> {
  int _seats = 1;
  GeoLocation? _pickup;
  GeoLocation? _dropoff;
  final _message = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _message.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    setState(() => _busy = true);
    try {
      final b = await ref
          .read(apiProvider)
          .requestBooking(widget.trip.id, _seats, pickup: _pickup, dropoff: _dropoff, message: _message.text.trim());
      if (!mounted) return;
      showMessage(context, 'Request sent. The driver will be notified.');
      context.pushReplacement('/bookings/${b.id}');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final trip = widget.trip;
    final total = trip.pricePerSeat * _seats;
    return Scaffold(
      appBar: AppBar(title: const Text('Request a seat')),
      body: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppTheme.space4),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(Fmt.dateTime(trip.departureAt), style: Theme.of(context).textTheme.titleSmall),
              const SizedBox(height: AppTheme.space3),
              RouteSummary(from: trip.origin.address, to: trip.destination.address),
              const SizedBox(height: AppTheme.space2),
              Text('Driver: ${trip.driver.fullName}'),
            ]),
          ),
        ),
        const SectionTitle('Seats'),
        Row(children: [
          const Expanded(child: Text('Number of passengers')),
          IconButton(
              tooltip: 'Fewer seats',
              onPressed: _seats > 1 ? () => setState(() => _seats--) : null,
              icon: const Icon(Icons.remove_circle_outline)),
          Text('$_seats', style: Theme.of(context).textTheme.titleMedium),
          IconButton(
              tooltip: 'More seats',
              onPressed: _seats < trip.seatsAvailable ? () => setState(() => _seats++) : null,
              icon: const Icon(Icons.add_circle_outline)),
        ]),
        const SectionTitle('Pickup and drop-off'),
        const Text('Leave these as the trip\'s start and end, or choose points near the driver\'s route.'),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.person_pin_circle_outlined),
          title: Text(_pickup?.address ?? trip.origin.address, maxLines: 2, overflow: TextOverflow.ellipsis),
          subtitle: const Text('Pickup'),
          trailing: const Icon(Icons.edit_location_alt_outlined),
          onTap: () async {
            final l = await context.push<GeoLocation>('/pick-location', extra: 'Your pickup point');
            if (l != null) setState(() => _pickup = l);
          },
        ),
        ListTile(
          contentPadding: EdgeInsets.zero,
          leading: const Icon(Icons.flag_outlined),
          title: Text(_dropoff?.address ?? trip.destination.address, maxLines: 2, overflow: TextOverflow.ellipsis),
          subtitle: const Text('Drop-off'),
          trailing: const Icon(Icons.edit_location_alt_outlined),
          onTap: () async {
            final l = await context.push<GeoLocation>('/pick-location', extra: 'Your drop-off point');
            if (l != null) setState(() => _dropoff = l);
          },
        ),
        const SizedBox(height: AppTheme.space3),
        TextField(
          controller: _message,
          maxLength: 500,
          maxLines: 2,
          decoration: const InputDecoration(labelText: 'Message to the driver (optional)'),
        ),
        const SizedBox(height: AppTheme.space3),
        Card(
          child: ListTile(
            title: const Text('Total'),
            subtitle: Text('${Fmt.money(trip.pricePerSeat)} × $_seats seat(s)'),
            trailing: Text(Fmt.money(total), style: Theme.of(context).textTheme.titleLarge),
          ),
        ),
        const SizedBox(height: AppTheme.space2),
        const Text('You pay after the driver accepts your request.'),
        const SizedBox(height: AppTheme.space4),
        BusyButton(label: 'Send request', busy: _busy, onPressed: _submit),
      ]),
    );
  }
}

// =====================================================================================
// Booking details: status, payment, cancel, chat, review
// =====================================================================================

class BookingDetailsScreen extends ConsumerStatefulWidget {
  const BookingDetailsScreen({super.key, required this.bookingId});

  final String bookingId;

  @override
  ConsumerState<BookingDetailsScreen> createState() => _BookingDetailsScreenState();
}

class _BookingDetailsScreenState extends ConsumerState<BookingDetailsScreen> {
  late Future<MyBooking> _future;
  bool _busy = false;
  Razorpay? _razorpay;
  String? _orderId;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _razorpay?.clear();
    super.dispose();
  }

  void _load() {
    setState(() { _future = ref.read(apiProvider).booking(widget.bookingId); });
    _loadOffer();
  }

  // ---- offer (promo code) applied before paying

  AppliedOffer? _offer;
  bool _offerBusy = false;

  Future<void> _loadOffer() async {
    AppliedOffer? o;
    try {
      o = await ref.read(apiProvider).bookingOffer(widget.bookingId);
    } catch (_) {
      o = null; // e.g. the driver viewing the booking: offers are the passenger's
    }
    if (mounted) setState(() => _offer = o);
  }

  Future<void> _applyOffer() async {
    final code = await askText(context, 'Offer code', hint: 'e.g. FIRST50', required: true);
    if (code == null || code.trim().isEmpty || !mounted) return;
    setState(() => _offerBusy = true);
    try {
      final o = await ref.read(apiProvider).applyOffer(widget.bookingId, code);
      if (mounted) {
        setState(() => _offer = o);
        showMessage(context, '${o.code} applied: you save ${Fmt.money(o.discount)}');
      }
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _offerBusy = false);
    }
  }

  Future<void> _removeOffer() async {
    setState(() => _offerBusy = true);
    try {
      await ref.read(apiProvider).removeOffer(widget.bookingId);
      if (mounted) setState(() => _offer = null);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _offerBusy = false);
    }
  }

  // ---- payment (Razorpay test mode; the backend verifies the signature)

  Future<void> _pay() async {
    if (kIsWeb) {
      // razorpay_flutter supports only Android and iOS.
      showMessage(context, 'Online payment is available in the Android/iOS app.', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      final order = await ref.read(apiProvider).paymentOrder(widget.bookingId);
      _orderId = order.razorpayOrderId;
      _razorpay ??= Razorpay()
        ..on(Razorpay.EVENT_PAYMENT_SUCCESS, _onPaymentSuccess)
        ..on(Razorpay.EVENT_PAYMENT_ERROR, _onPaymentError)
        ..on(Razorpay.EVENT_EXTERNAL_WALLET, (_) {});
      _razorpay!.open({
        'key': order.razorpayKeyId,
        'order_id': order.razorpayOrderId,
        'amount': order.amountPaise,
        'currency': order.currency,
        'name': order.name,
        'description': order.description,
        'prefill': {'contact': order.prefillPhone ?? '', 'email': order.prefillEmail ?? ''},
        'theme': {'color': '#${BrandConfig.seed.toARGB32().toRadixString(16).substring(2)}'},
      });
    } catch (e) {
      if (mounted) showError(context, e);
      setState(() => _busy = false);
      _loadOffer(); // the offer may have been removed (expired or fully claimed)
    }
  }

  Future<void> _onPaymentSuccess(PaymentSuccessResponse r) async {
    try {
      await ref.read(apiProvider).verifyPayment(r.orderId ?? _orderId!, r.paymentId!, r.signature!);
      if (mounted) showMessage(context, 'Payment successful');
    } catch (e) {
      if (mounted) {
        showMessage(context, 'Payment received by Razorpay; confirmation is pending. Pull to refresh in a minute.',
            error: true);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
      _load();
    }
  }

  Future<void> _onPaymentError(PaymentFailureResponse r) async {
    if (_orderId != null) {
      try {
        await ref.read(apiProvider).paymentFailed(_orderId!, r.message);
      } catch (_) {}
    }
    if (mounted) {
      showMessage(context, r.message ?? 'Payment was not completed', error: true);
      setState(() => _busy = false);
    }
  }

  Widget _priceLine(BuildContext context, String label, String value, {Color? color, bool bold = false}) {
    final theme = Theme.of(context);
    final style = (bold ? theme.textTheme.titleSmall : theme.textTheme.bodyMedium)
        ?.copyWith(color: color, fontWeight: bold ? FontWeight.w800 : null);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 2),
      child: Row(children: [Expanded(child: Text(label, style: style)), Text(value, style: style)]),
    );
  }

  // ---- other actions

  Future<void> _cancel(MyBooking b) async {
    final hoursLeft = b.trip.departureAt.difference(DateTime.now()).inHours;
    final policy = b.booking.isPaid
        ? (hoursLeft >= 24
            ? 'You will get a full refund.'
            : hoursLeft >= 2
                ? 'You will get a 50% refund (less than 24 hours before departure).'
                : 'No refund is given less than 2 hours before departure.')
        : '';
    if (!await confirm(context, 'Cancel booking?', 'The driver will be notified. $policy', action: 'Cancel booking', danger: true)) {
      return;
    }
    setState(() => _busy = true);
    try {
      final res = await ref.read(apiProvider).cancelBooking(widget.bookingId);
      final refund = (res['refundAmount'] as num?)?.toDouble() ?? 0;
      if (mounted) {
        showMessage(context, refund > 0 ? 'Cancelled. Refund of ${Fmt.money(refund)} is on its way.' : 'Booking cancelled');
      }
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _review(MyBooking b, bool asDriver) async {
    int rating = 5;
    final comment = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setState) => AlertDialog(
          title: Text(asDriver ? 'Rate your passenger' : 'Rate your driver'),
          content: Column(mainAxisSize: MainAxisSize.min, children: [
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              for (var i = 1; i <= 5; i++)
                IconButton(
                  tooltip: '$i star${i > 1 ? 's' : ''}',
                  onPressed: () => setState(() => rating = i),
                  icon: Icon(i <= rating ? Icons.star_rounded : Icons.star_outline_rounded,
                      color: BrandConfig.star, size: 32),
                ),
            ]),
            TextField(
                controller: comment,
                maxLines: 3,
                maxLength: 1000,
                decoration: const InputDecoration(labelText: 'Comment (optional)')),
          ]),
          actions: [
            TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Later')),
            FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Submit')),
          ],
        ),
      ),
    );
    if (ok != true) return;
    try {
      await ref.read(apiProvider).review(widget.bookingId, rating, comment.text.trim());
      if (mounted) showMessage(context, 'Thanks for your review');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    final settings = ref.watch(appSettingsProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Booking')),
      body: FutureBuilder<MyBooking>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final mb = snap.data!;
          final b = mb.booking;
          final trip = mb.trip;
          final iAmDriver = me?.id == trip.driver.id;
          final paymentsOn = settings?.paymentsEnabled ?? false;
          final theme = Theme.of(context);
          final scheme = theme.colorScheme;
          final otherName = iAmDriver ? userSummaryName(b.passenger) : trip.driver.fullName;
          final needsPayment = !iAmDriver && b.status == 'ACCEPTED' && !b.isPaid && b.totalAmount > 0;
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView(padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space6), children: [
              // ---- status hero: branded header with the route, then the progress timeline
              Card(
                clipBehavior: Clip.antiAlias,
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  Container(
                    padding: const EdgeInsets.all(AppTheme.space4),
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        colors: [scheme.primary, Color.lerp(scheme.primary, Colors.black, 0.3)!],
                        begin: Alignment.topLeft,
                        end: Alignment.bottomRight,
                      ),
                    ),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Row(children: [
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                          decoration: BoxDecoration(
                              color: Colors.white.withValues(alpha: 0.16), borderRadius: BorderRadius.circular(999)),
                          child: Row(mainAxisSize: MainAxisSize.min, children: [
                            const Icon(Icons.event_rounded, size: 14, color: Colors.white),
                            const SizedBox(width: 5),
                            Text(Fmt.dateTime(trip.departureAt),
                                style: theme.textTheme.labelMedium?.copyWith(color: Colors.white)),
                          ]),
                        ),
                        const Spacer(),
                        Container(
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                          decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(999)),
                          child: Text(Fmt.status(b.status),
                              style: theme.textTheme.labelMedium?.copyWith(color: scheme.primary, fontWeight: FontWeight.w700)),
                        ),
                      ]),
                      const SizedBox(height: AppTheme.space4),
                      _HeroStop(icon: Icons.trip_origin_rounded, text: trip.origin.short, time: Fmt.time(trip.departureAt)),
                      Padding(
                        padding: const EdgeInsets.only(left: 9),
                        child: Container(width: 2, height: 16, color: Colors.white38),
                      ),
                      _HeroStop(
                          icon: Icons.location_on_rounded,
                          text: trip.destination.short,
                          time: trip.estimatedArrivalAt == null ? null : '~${Fmt.time(trip.estimatedArrivalAt)}'),
                    ]),
                  ),
                  Padding(
                    padding: const EdgeInsets.all(AppTheme.space4),
                    child: Column(children: [
                      _Timeline(booking: b),
                      const SizedBox(height: AppTheme.space4),
                      _statusExplanation(b),
                    ]),
                  ),
                ]),
              ),

              // ---- payment needed
              if (needsPayment && paymentsOn) ...[
                const SizedBox(height: AppTheme.space3),
                Card(
                  child: Padding(
                    padding: const EdgeInsets.all(AppTheme.space4),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                      Text('Pay to secure your seat', style: theme.textTheme.titleMedium),
                      const SizedBox(height: 4),
                      Text('UPI, card or wallet through Razorpay.',
                          style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
                      const SizedBox(height: AppTheme.space3),
                      _OfferRow(offer: _offer, busy: _offerBusy || _busy, onApply: _applyOffer, onRemove: _removeOffer),
                      if (_offer != null) ...[
                        const SizedBox(height: AppTheme.space3),
                        _priceLine(context, 'Seat fare', Fmt.money(_offer!.fare)),
                        _priceLine(context, 'Offer ${_offer!.code}', '− ${Fmt.money(_offer!.discount)}',
                            color: BrandConfig.success),
                        const Divider(height: AppTheme.space4),
                        _priceLine(context, 'To pay', Fmt.money(_offer!.payable), bold: true),
                      ],
                      const SizedBox(height: AppTheme.space3),
                      BusyButton(
                          label: 'Pay ${Fmt.money(_offer?.payable ?? b.totalAmount)}',
                          busy: _busy,
                          onPressed: _pay,
                          icon: Icons.payment),
                    ]),
                  ),
                ),
              ],

              // ---- bike pickup: plate check + the code the rider enters to start
              if (!iAmDriver && mb.pickupCode != null && trip.status == 'PUBLISHED') ...[
                _BikePickupCard(
                  code: mb.pickupCode!,
                  plate: trip.vehicle?.registrationNumber ?? '',
                  bikeName: trip.vehicle == null ? '' : '${trip.vehicle!.color} ${trip.vehicle!.make} ${trip.vehicle!.model}',
                  plateConfirmed: mb.plateConfirmed,
                  helmet: trip.preferences.spareHelmet,
                  onPlateOk: () async {
                    try {
                      await ref.read(apiProvider).confirmPlate(b.id);
                      _load();
                    } catch (e) {
                      if (context.mounted) showError(context, e);
                    }
                  },
                ),
                const SizedBox(height: AppTheme.space3),
              ],

              // ---- journey
              InfoGroup(title: 'Your journey', margin: EdgeInsets.zero, children: [
                GroupTile(
                    icon: Icons.person_pin_circle_rounded,
                    color: BrandConfig.success,
                    tintTitle: false,
                    title: 'Pickup · ${b.pickup.short}',
                    subtitle: _area(b.pickup.address),
                    subtitleMaxLines: 1),
                GroupTile(
                    icon: Icons.flag_rounded,
                    color: BrandConfig.danger,
                    tintTitle: false,
                    title: 'Drop-off · ${b.dropoff.short}',
                    subtitle: _area(b.dropoff.address),
                    subtitleMaxLines: 1),
              ]),

              // ---- fare
              InfoGroup(title: 'Fare', margin: EdgeInsets.zero, children: [
                GroupTile(
                  icon: Icons.event_seat_rounded,
                  title: '${b.seats} seat${b.seats > 1 ? 's' : ''} × ${Fmt.money(b.pricePerSeat)}',
                  subtitle: b.paymentStatus != null
                      ? 'Payment: ${Fmt.status(b.paymentStatus!)}'
                      : (needsPayment && !paymentsOn ? 'Pay the driver directly (online payment not enabled yet)' : 'Not paid yet'),
                  trailing: Text(Fmt.money(b.totalAmount), style: theme.textTheme.titleLarge),
                ),
              ]),

              // ---- the other person
              InfoGroup(title: iAmDriver ? 'Passenger' : 'Driver', margin: EdgeInsets.zero, children: [
                ListTile(
                  leading: UserAvatar(
                      name: otherName, photoUrl: iAmDriver ? b.passenger?.photoUrl : trip.driver.photoUrl, radius: 22),
                  title: Text(otherName, style: theme.textTheme.titleSmall),
                  subtitle: Text('View profile and reviews', style: theme.textTheme.bodySmall),
                  trailing: const Icon(Icons.chevron_right),
                  onTap: () => context.push('/users/${iAmDriver ? b.passenger?.id : trip.driver.id}'),
                ),
                if (b.isActive)
                  GroupTile(
                    icon: Icons.chat_bubble_outline_rounded,
                    title: iAmDriver ? 'Message passenger' : 'Message driver',
                    onTap: () => context.push('/chat/${b.id}', extra: otherName),
                  ),
                GroupTile(icon: Icons.route_outlined, title: 'View trip', onTap: () => context.push('/trips/${trip.id}')),
              ]),

              if (mb.canReview) ...[
                const SizedBox(height: AppTheme.space4),
                FilledButton.icon(
                  onPressed: () => _review(mb, iAmDriver),
                  icon: const Icon(Icons.star_rounded),
                  label: Text(iAmDriver ? 'Rate your passenger' : 'Rate your driver'),
                ),
              ],
              const SizedBox(height: AppTheme.space4),
              if (b.isActive && (trip.status == 'PUBLISHED' || trip.status == 'DRAFT'))
                OutlinedButton(
                  style: OutlinedButton.styleFrom(
                      foregroundColor: BrandConfig.danger, side: BorderSide(color: BrandConfig.danger.withValues(alpha: 0.5))),
                  onPressed: _busy ? null : () => _cancel(mb),
                  child: const Text('Cancel booking'),
                ),
              if (!iAmDriver)
                TextButton.icon(
                  onPressed: () => reportUser(context, ref, trip.driver.id, tripId: trip.id),
                  icon: const Icon(Icons.flag_outlined, size: 18),
                  label: const Text('Report a problem with this driver'),
                ),
            ]),
          );
        },
      ),
    );
  }

  Widget _statusExplanation(Booking b) {
    final (icon, text) = switch (b.status) {
      'PENDING' => (Icons.hourglass_top, 'Waiting for the driver to accept your request.'),
      'ACCEPTED' => (Icons.check_circle_outline, 'Your seat is confirmed.'),
      'REJECTED' => (Icons.block, 'The driver declined this request${b.cancellationReason == null ? '' : ': ${b.cancellationReason}'}.'),
      'CANCELLED' => (
          Icons.cancel_outlined,
          'Cancelled${b.cancelledByDriver ? ' by the driver' : ''}${b.cancellationReason == null ? '' : ': ${b.cancellationReason}'}.'
        ),
      'COMPLETED' => (Icons.emoji_events_outlined, 'Trip completed. Thank you for riding together.'),
      _ => (Icons.info_outline, b.status),
    };
    return Row(children: [
      Icon(icon, size: 20, color: Theme.of(context).colorScheme.onSurfaceVariant),
      const SizedBox(width: AppTheme.space2),
      Expanded(
          child: Text(text,
              style: Theme.of(context).textTheme.bodyMedium?.copyWith(color: Theme.of(context).colorScheme.onSurfaceVariant))),
    ]);
  }
}

/// "Name, Area, City, District, State, PIN, Country" -> "Area, City" (short, readable).
String _area(String address) {
  final parts = address.split(',').map((p) => p.trim()).where((p) => p.isNotEmpty).toList();
  if (parts.length <= 1) return address;
  return parts.skip(1).take(2).join(', ');
}

/// One line of the route in the booking header (white on the brand colour).
class _HeroStop extends StatelessWidget {
  const _HeroStop({required this.icon, required this.text, this.time});

  final IconData icon;
  final String text;
  final String? time;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Row(children: [
      Icon(icon, size: 20, color: Colors.white),
      const SizedBox(width: AppTheme.space3),
      Expanded(
        child: Text(text,
            style: theme.textTheme.titleMedium?.copyWith(color: Colors.white),
            maxLines: 1,
            overflow: TextOverflow.ellipsis),
      ),
      if (time != null) Text(time!, style: theme.textTheme.labelLarge?.copyWith(color: Colors.white70)),
    ]);
  }
}

/// Booking progress: Requested → Confirmed → Paid → Completed (or a red end for rejected/cancelled).
class _Timeline extends StatelessWidget {
  const _Timeline({required this.booking});

  final Booking booking;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final s = booking.status;
    final failed = s == 'REJECTED' || s == 'CANCELLED';
    final steps = <(String, bool)>[
      ('Requested', true),
      ('Confirmed', s == 'ACCEPTED' || s == 'COMPLETED'),
      ('Paid', booking.isPaid),
      ('Completed', s == 'COMPLETED'),
    ];
    if (failed) steps.replaceRange(1, steps.length, [(s == 'REJECTED' ? 'Declined' : 'Cancelled', true)]);
    return Row(children: [
      for (var i = 0; i < steps.length; i++) ...[
        Expanded(
          child: Column(children: [
            Row(children: [
              Expanded(
                  child: Container(
                      height: 3,
                      color: i == 0 ? Colors.transparent : (steps[i].$2 ? scheme.primary : scheme.outlineVariant))),
              Container(
                width: 24,
                height: 24,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: failed && i == steps.length - 1
                      ? BrandConfig.danger
                      : steps[i].$2
                          ? scheme.primary
                          : scheme.surfaceContainerHigh,
                ),
                child: Icon(
                  failed && i == steps.length - 1 ? Icons.close_rounded : Icons.check_rounded,
                  size: 15,
                  color: steps[i].$2 ? Colors.white : scheme.outline,
                ),
              ),
              Expanded(
                  child: Container(
                      height: 3,
                      color: i == steps.length - 1
                          ? Colors.transparent
                          : (steps[i + 1].$2 ? scheme.primary : scheme.outlineVariant))),
            ]),
            const SizedBox(height: 6),
            Text(steps[i].$1,
                style: Theme.of(context).textTheme.labelSmall?.copyWith(
                    color: steps[i].$2 ? scheme.onSurface : scheme.onSurfaceVariant,
                    fontWeight: steps[i].$2 ? FontWeight.w700 : FontWeight.w500)),
          ]),
        ),
      ],
    ]);
  }
}

// =====================================================================================
// Payment history
// =====================================================================================

class PaymentHistoryScreen extends ConsumerWidget {
  const PaymentHistoryScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Payments')),
      body: FutureBuilder<PageResult<Payment>>(
        future: ref.read(apiProvider).payments(),
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!);
          final items = snap.data!.items;
          if (items.isEmpty) return const EmptyView(icon: Icons.receipt_long_outlined, title: 'No payments yet');
          return ListView.separated(
            itemCount: items.length,
            separatorBuilder: (_, _) => const Divider(height: 1),
            itemBuilder: (_, i) {
              final p = items[i];
              return ListTile(
                leading: const Icon(Icons.receipt_long_outlined),
                title: Text(Fmt.money(p.amount)),
                subtitle: Text('${Fmt.dateTime(p.createdAt)}'
                    '${p.refundAmount == null ? '' : ' · refund ${Fmt.money(p.refundAmount!)}'}'),
                trailing: StatusChip(p.status),
                onTap: () => context.push('/bookings/${p.bookingId}'),
              );
            },
          );
        },
      ),
    );
  }
}

/// "Have an offer code?" before paying, or the applied code with a way to remove it.
class _OfferRow extends StatelessWidget {
  const _OfferRow({required this.offer, required this.busy, required this.onApply, required this.onRemove});

  final AppliedOffer? offer;
  final bool busy;
  final VoidCallback onApply;
  final VoidCallback onRemove;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final o = offer;
    final color = o == null ? scheme.primary : BrandConfig.success;
    return Material(
      color: color.withValues(alpha: 0.07),
      borderRadius: BorderRadius.circular(AppTheme.radius),
      child: InkWell(
        borderRadius: BorderRadius.circular(AppTheme.radius),
        onTap: busy || o != null ? null : onApply,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space3, AppTheme.space2, AppTheme.space1, AppTheme.space2),
          child: Row(children: [
            Icon(o == null ? Icons.local_activity_outlined : Icons.check_circle_rounded, color: color, size: 20),
            const SizedBox(width: AppTheme.space2),
            Expanded(
              child: o == null
                  ? Text('Have an offer code?',
                      style: theme.textTheme.titleSmall?.copyWith(color: color, fontWeight: FontWeight.w700))
                  : Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('${o.code} applied',
                          style: theme.textTheme.titleSmall?.copyWith(color: color, fontWeight: FontWeight.w800)),
                      Text(o.title, maxLines: 1, overflow: TextOverflow.ellipsis, style: theme.textTheme.bodySmall),
                    ]),
            ),
            if (busy)
              const Padding(
                padding: EdgeInsets.all(AppTheme.space3),
                child: SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
              )
            else if (o == null)
              Padding(
                padding: const EdgeInsets.all(AppTheme.space2),
                child: Text('Apply', style: theme.textTheme.labelLarge?.copyWith(color: color)),
              )
            else
              IconButton(tooltip: 'Remove offer', onPressed: onRemove, icon: const Icon(Icons.close_rounded, size: 20)),
          ]),
        ),
      ),
    );
  }
}

/// Bike rides, shown to the passenger at pickup: check the number plate, then show the 4-digit code to the
/// rider, who enters it to start the ride. Helmet reminder included.
class _BikePickupCard extends StatelessWidget {
  const _BikePickupCard({
    required this.code,
    required this.plate,
    required this.bikeName,
    required this.plateConfirmed,
    required this.helmet,
    required this.onPlateOk,
  });

  final String code;
  final String plate;
  final String bikeName;
  final bool plateConfirmed;
  final bool helmet;
  final VoidCallback onPlateOk;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            Icon(Icons.two_wheeler_rounded, color: scheme.primary),
            const SizedBox(width: AppTheme.space2),
            Text('Bike pickup', style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w800)),
          ]),
          const SizedBox(height: AppTheme.space3),
          // 1. Plate check
          Text('1. Check the number plate', style: theme.textTheme.labelLarge),
          const SizedBox(height: AppTheme.space2),
          Row(children: [
            Expanded(
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: AppTheme.space2),
                decoration: BoxDecoration(
                  color: BrandConfig.accent.withValues(alpha: 0.25),
                  border: Border.all(color: BrandConfig.onAccent.withValues(alpha: 0.6), width: 1.5),
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(plate, style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800, letterSpacing: 1.5)),
                  if (bikeName.trim().isNotEmpty) Text(bikeName, style: theme.textTheme.bodySmall),
                ]),
              ),
            ),
            const SizedBox(width: AppTheme.space2),
            plateConfirmed
                ? const Chip(
                    avatar: Icon(Icons.check_circle_rounded, color: BrandConfig.success, size: 18),
                    label: Text('Matches'))
                : FilledButton.tonal(onPressed: onPlateOk, child: const Text('Plate matches')),
          ]),
          const SizedBox(height: AppTheme.space4),
          // 2. Pickup code
          Text('2. Show this code to your rider', style: theme.textTheme.labelLarge),
          const SizedBox(height: AppTheme.space2),
          Center(
            child: Text(code.split('').join('  '),
                style: theme.textTheme.displaySmall?.copyWith(fontWeight: FontWeight.w800, color: scheme.primary)),
          ),
          const SizedBox(height: 4),
          Text('The ride starts only with this code, so you know it\'s the right bike and rider.',
              textAlign: TextAlign.center,
              style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
          const SizedBox(height: AppTheme.space3),
          Row(children: [
            const Icon(Icons.sports_motorsports_rounded, size: 18),
            const SizedBox(width: AppTheme.space2),
            Expanded(
              child: Text(helmet ? 'Your rider carries a spare helmet. Please wear it.' : 'Please bring and wear a helmet.',
                  style: theme.textTheme.bodySmall),
            ),
          ]),
        ]),
      ),
    );
  }
}
