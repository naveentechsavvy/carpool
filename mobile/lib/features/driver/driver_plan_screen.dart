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

/// The driver's "Earnings & plan": free rides left, subscription, money earned and where it is paid.
/// Passengers never pay a plan; this is only about the money drivers receive.
class DriverPlanScreen extends ConsumerStatefulWidget {
  const DriverPlanScreen({super.key});

  @override
  ConsumerState<DriverPlanScreen> createState() => _DriverPlanScreenState();
}

class _DriverPlanScreenState extends ConsumerState<DriverPlanScreen> {
  late Future<(DriverPlan, PageResult<DriverEarning>)> _future;
  Razorpay? _razorpay;
  String? _orderId;
  bool _busy = false;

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
    final api = ref.read(apiProvider);
    // Block body: an arrow would return the Future, which setState() rejects.
    setState(() {
      _future = (api.driverPlan(), api.driverEarnings()).wait;
    });
  }

  // ---- subscribe (prepaid, Razorpay; the backend verifies the signature)

  Future<void> _subscribe(String plan) async {
    if (kIsWeb) {
      showMessage(context, 'Subscribing is available in the Android/iOS app.', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      final order = await ref.read(apiProvider).subscriptionOrder(plan);
      _orderId = order.razorpayOrderId;
      _razorpay ??= Razorpay()
        ..on(Razorpay.EVENT_PAYMENT_SUCCESS, _onSuccess)
        ..on(Razorpay.EVENT_PAYMENT_ERROR, _onError)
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
      if (mounted) {
        showError(context, e);
        setState(() => _busy = false);
      }
    }
  }

  Future<void> _onSuccess(PaymentSuccessResponse r) async {
    try {
      await ref.read(apiProvider).verifySubscription(r.orderId ?? _orderId!, r.paymentId!, r.signature!);
      if (mounted) showMessage(context, 'Subscribed. You now keep 100% of your ride money.');
    } catch (e) {
      if (mounted) {
        showMessage(context, 'Payment received; confirmation is pending. Check again in a minute.', error: true);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
      _load();
    }
  }

  void _onError(PaymentFailureResponse r) {
    if (!mounted) return;
    showMessage(context, r.message ?? 'Payment was not completed', error: true);
    setState(() => _busy = false);
  }

  Future<void> _editPayout(DriverPlan p) async {
    final saved = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => _PayoutSheet(plan: p),
    );
    if (saved == true) _load();
  }

  /// The plan picked on the screen (yearly is the better deal, so it is pre-selected).
  String _selected = 'YEARLY';

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Earnings & plan')),
      body: FutureBuilder(
        future: _future,
        builder: (context, snap) {
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          if (!snap.hasData) return const LoadingView();
          final (plan, earnings) = snap.data!;
          return RefreshIndicator(
            onRefresh: () async {
              _load();
              await _future;
            },
            child: ListView(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, AppTheme.space6),
              children: [
                _Hero(plan: plan),
                const SizedBox(height: AppTheme.space5),
                _plans(plan),
                const SizedBox(height: AppTheme.space5),
                _sectionLabel('Where we send your money'),
                _payoutCard(plan),
                const SizedBox(height: AppTheme.space5),
                _sectionLabel('Ride earnings'),
                _earningsCard(earnings.items),
                const SizedBox(height: AppTheme.space4),
                const _HowItWorks(),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _sectionLabel(String text) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.only(left: AppTheme.space1, bottom: AppTheme.space2),
      child: Text(text,
          style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w800, letterSpacing: -0.2)),
    );
  }

  Widget _plans(DriverPlan p) {
    final theme = Theme.of(context);
    final save = p.priceMonthly * 12 - p.priceYearly;
    final yearly = _selected == 'YEARLY';
    final price = yearly ? p.priceYearly : p.priceMonthly;
    return Card(
      margin: EdgeInsets.zero,
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Text(p.subscribed ? 'Extend your plan' : 'Keep 100% of your ride money',
              style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w800)),
          const SizedBox(height: 4),
          Text(
            p.subscribed
                ? 'Extra time is added after your current plan ends.'
                : 'Without a plan, ${DriverPlan.pct(p.commissionPercent)}% of each online booking is kept as commission '
                    'once your free rides are used.',
            style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.4),
          ),
          const SizedBox(height: AppTheme.space4),
          _PlanOption(
            selected: yearly,
            title: 'Yearly',
            price: Fmt.money(p.priceYearly),
            per: 'per year',
            note: 'Just ${Fmt.money((p.priceYearly / 12).roundToDouble())} a month',
            badge: save > 0 ? 'Save ${Fmt.money(save)}' : null,
            onTap: () => setState(() => _selected = 'YEARLY'),
          ),
          const SizedBox(height: AppTheme.space2),
          _PlanOption(
            selected: !yearly,
            title: 'Monthly',
            price: Fmt.money(p.priceMonthly),
            per: 'per month',
            note: 'Try it for a month',
            onTap: () => setState(() => _selected = 'MONTHLY'),
          ),
          const SizedBox(height: AppTheme.space4),
          const _Benefit('Keep 100% of what passengers pay'),
          const _Benefit('Pay once. It never renews by itself'),
          const _Benefit('Reminder 3 days before it ends'),
          const SizedBox(height: AppTheme.space4),
          if (!p.paymentsEnabled)
            Container(
              margin: const EdgeInsets.only(bottom: AppTheme.space3),
              padding: const EdgeInsets.all(AppTheme.space3),
              decoration: BoxDecoration(
                color: theme.colorScheme.primary.withValues(alpha: 0.07),
                borderRadius: BorderRadius.circular(12),
              ),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Icon(Icons.schedule_rounded, size: 18, color: theme.colorScheme.primary),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: Text('Subscriptions open soon. Until then, drive as usual: your free rides still count.',
                      style: theme.textTheme.bodySmall?.copyWith(height: 1.4)),
                ),
              ]),
            ),
          SizedBox(
            height: 52,
            child: FilledButton(
              onPressed: !p.paymentsEnabled || _busy ? null : () => _subscribe(_selected),
              child: _busy
                  ? const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2.5))
                  : Text(p.paymentsEnabled
                      ? 'Subscribe · ${Fmt.money(price)} ${yearly ? '/ year' : '/ month'}'
                      : 'Coming soon'),
            ),
          ),
        ]),
      ),
    );
  }

  Widget _payoutCard(DriverPlan p) {
    final theme = Theme.of(context);
    final missing = p.payoutUpiId == null;
    return Card(
      margin: EdgeInsets.zero,
      clipBehavior: Clip.antiAlias,
      child: ListTile(
        contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space1),
        onTap: () => _editPayout(p),
        leading: IconChip(Icons.account_balance_wallet_outlined, color: missing ? BrandConfig.warning : null),
        title: Text(p.payoutUpiId ?? 'Add your UPI ID', style: theme.textTheme.titleSmall),
        subtitle: Text(
          missing ? 'Needed to receive your ride money' : '${p.payoutAccountName ?? ''} · paid every week',
          style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant),
        ),
        trailing: missing
            ? FilledButton.tonal(
                style: FilledButton.styleFrom(minimumSize: const Size(0, 36)),
                onPressed: () => _editPayout(p),
                child: const Text('Add'))
            : Icon(Icons.edit_outlined, size: 20, color: theme.colorScheme.outline),
      ),
    );
  }

  Widget _earningsCard(List<DriverEarning> items) {
    final theme = Theme.of(context);
    if (items.isEmpty) {
      return Card(
        margin: EdgeInsets.zero,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space5),
          child: Column(children: [
            Icon(Icons.receipt_long_outlined, size: 36, color: theme.colorScheme.outline),
            const SizedBox(height: AppTheme.space2),
            Text('No earnings yet', style: theme.textTheme.titleSmall),
            const SizedBox(height: 4),
            Text('When passengers pay in the app, your money shows here after each completed trip.',
                textAlign: TextAlign.center,
                style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.4)),
          ]),
        ),
      );
    }
    final rows = <Widget>[];
    for (var i = 0; i < items.length; i++) {
      final e = items[i];
      final paid = e.status == 'PAID_OUT';
      if (i > 0) rows.add(const Divider(height: 1, indent: 16, endIndent: 16));
      rows.add(ListTile(
        onTap: () => context.push('/trips/${e.tripId}'),
        title: Text(e.route, maxLines: 1, overflow: TextOverflow.ellipsis, style: theme.textTheme.titleSmall),
        subtitle: Text(
          '${Fmt.date(e.departureAt)} · ${switch (e.reason) {
            'FREE_RIDE' => 'Free ride',
            'SUBSCRIBED' => 'Plan',
            _ => '${DriverPlan.pct(e.commissionPercent)}% fee ${Fmt.money(e.commission)}',
          }}',
          style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant),
        ),
        trailing: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.end, children: [
          Text(Fmt.money(e.net), style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w800)),
          const SizedBox(height: 2),
          Text(paid ? 'Paid' : 'Due',
              style: theme.textTheme.labelSmall?.copyWith(
                  color: paid ? BrandConfig.success : theme.colorScheme.primary, fontWeight: FontWeight.w700)),
        ]),
      ));
    }
    return Card(margin: EdgeInsets.zero, clipBehavior: Clip.antiAlias, child: Column(children: rows));
  }
}

/// Blue header card: plan status, free-ride progress and the money totals.
class _Hero extends StatelessWidget {
  const _Hero({required this.plan});

  final DriverPlan plan;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final p = plan;
    final (String chip, String title, String body) = p.subscribed
        ? ('PLAN ACTIVE', 'You keep 100%', 'Until ${Fmt.date(p.subscriptionEndsAt)}')
        : p.onFreeRides
            ? (
                'FREE RIDES',
                '${p.freeRidesLeft} free ${p.freeRidesLeft == 1 ? 'ride' : 'rides'} left',
                'You keep 100% on each one${p.bonusRides > 0 ? ' · ${p.bonusRides} from referrals' : ''}'
              )
            : (
                'COMMISSION',
                '${DriverPlan.pct(p.commissionPercent)}% per booking',
                'Your free rides are used. Get a plan to keep 100%.'
              );
    final progress = p.freeRides == 0 ? 1.0 : (p.completedRides / p.freeRides).clamp(0.0, 1.0);
    const white = Colors.white;
    final soft = white.withValues(alpha: 0.78);

    Widget money(String label, double v) => Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(label, style: theme.textTheme.labelMedium?.copyWith(color: soft)),
            const SizedBox(height: 2),
            FittedBox(
              fit: BoxFit.scaleDown,
              alignment: Alignment.centerLeft,
              child: Text(Fmt.money(v),
                  style: theme.textTheme.titleLarge?.copyWith(color: white, fontWeight: FontWeight.w800)),
            ),
          ]),
        );

    return Container(
      padding: const EdgeInsets.all(AppTheme.space5),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(24),
        gradient: const LinearGradient(
          colors: [BrandConfig.primary, BrandConfig.primaryDark],
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
        ),
      ),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
          decoration: BoxDecoration(
            color: p.subscribed || p.onFreeRides ? white.withValues(alpha: 0.18) : BrandConfig.accent,
            borderRadius: BorderRadius.circular(20),
          ),
          child: Text(chip,
              style: theme.textTheme.labelSmall?.copyWith(
                  color: p.subscribed || p.onFreeRides ? white : BrandConfig.onAccent,
                  fontWeight: FontWeight.w800,
                  letterSpacing: 0.8)),
        ),
        const SizedBox(height: AppTheme.space3),
        Text(title, style: theme.textTheme.headlineSmall?.copyWith(color: white, fontWeight: FontWeight.w800)),
        const SizedBox(height: 4),
        Text(body, style: theme.textTheme.bodyMedium?.copyWith(color: soft)),
        if (!p.subscribed && p.freeRides > 0) ...[
          const SizedBox(height: AppTheme.space4),
          ClipRRect(
            borderRadius: BorderRadius.circular(8),
            child: LinearProgressIndicator(
              value: progress,
              minHeight: 8,
              color: BrandConfig.accent,
              backgroundColor: white.withValues(alpha: 0.22),
            ),
          ),
          const SizedBox(height: 6),
          Text('${p.completedRides.clamp(0, p.freeRides)} of ${p.freeRides} free rides used',
              style: theme.textTheme.labelMedium?.copyWith(color: soft)),
        ],
        const SizedBox(height: AppTheme.space4),
        Divider(color: white.withValues(alpha: 0.2), height: 1),
        const SizedBox(height: AppTheme.space4),
        Row(children: [
          money('Due to you', p.pendingAmount),
          money('Paid to you', p.paidOutAmount),
          money('Total earned', p.totalEarned),
        ]),
      ]),
    );
  }
}

/// A selectable plan row (radio style).
class _PlanOption extends StatelessWidget {
  const _PlanOption({
    required this.selected,
    required this.title,
    required this.price,
    required this.per,
    required this.note,
    required this.onTap,
    this.badge,
  });

  final bool selected;
  final String title;
  final String price;
  final String per;
  final String note;
  final String? badge;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final primary = theme.colorScheme.primary;
    return Material(
      color: selected ? primary.withValues(alpha: 0.06) : Colors.transparent,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: BorderSide(color: selected ? primary : theme.colorScheme.outlineVariant, width: selected ? 2 : 1),
      ),
      child: InkWell(
        borderRadius: BorderRadius.circular(16),
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: AppTheme.space3 + 2),
          child: Row(children: [
            Icon(selected ? Icons.radio_button_checked_rounded : Icons.radio_button_off_rounded,
                color: selected ? primary : theme.colorScheme.outline),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Wrap(spacing: 8, runSpacing: 4, crossAxisAlignment: WrapCrossAlignment.center, children: [
                  Text(title, style: theme.textTheme.titleSmall?.copyWith(fontWeight: FontWeight.w800)),
                  if (badge != null)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                      decoration: BoxDecoration(color: BrandConfig.accent, borderRadius: BorderRadius.circular(20)),
                      child: Text(badge!,
                          style: theme.textTheme.labelSmall
                              ?.copyWith(color: BrandConfig.onAccent, fontWeight: FontWeight.w800)),
                    ),
                ]),
                const SizedBox(height: 2),
                Text(note, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
              ]),
            ),
            const SizedBox(width: AppTheme.space2),
            Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
              Text(price, style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800)),
              Text(per, style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ]),
          ]),
        ),
      ),
    );
  }
}

class _Benefit extends StatelessWidget {
  const _Benefit(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.only(bottom: 6),
      child: Row(children: [
        const Icon(Icons.check_circle_rounded, size: 18, color: BrandConfig.success),
        const SizedBox(width: AppTheme.space2),
        Expanded(child: Text(text, style: theme.textTheme.bodyMedium)),
      ]),
    );
  }
}

/// "How it works", folded away so it doesn't crowd the screen.
class _HowItWorks extends StatelessWidget {
  const _HowItWorks();

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final style = theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.5);
    return Card(
      margin: EdgeInsets.zero,
      clipBehavior: Clip.antiAlias,
      child: Theme(
        data: theme.copyWith(dividerColor: Colors.transparent),
        child: ExpansionTile(
          leading: Icon(Icons.help_outline_rounded, color: theme.colorScheme.primary),
          title: Text('How it works', style: theme.textTheme.titleSmall),
          childrenPadding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space4),
          expandedCrossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              '• Passengers pay in the app. We keep the money safe and send it to your UPI every week.\n'
              '• Your first free rides: you keep 100%. After that, a small commission applies unless you have a plan.\n'
              '• With a plan you keep 100% for the whole period. Plans are prepaid and never auto-renew.\n'
              '• Refer friends to get more free rides.\n'
              '• Passengers never pay a plan. Cash rides are between you and the passenger.',
              style: style,
            ),
          ],
        ),
      ),
    );
  }
}

class _PayoutSheet extends ConsumerStatefulWidget {
  const _PayoutSheet({required this.plan});

  final DriverPlan plan;

  @override
  ConsumerState<_PayoutSheet> createState() => _PayoutSheetState();
}

class _PayoutSheetState extends ConsumerState<_PayoutSheet> {
  final _form = GlobalKey<FormState>();
  late final _upi = TextEditingController(text: widget.plan.payoutUpiId ?? '');
  late final _name = TextEditingController(text: widget.plan.payoutAccountName ?? '');
  bool _busy = false;

  static final _upiPattern = RegExp(r'^[A-Za-z0-9._-]{2,256}@[A-Za-z]{2,64}$');

  @override
  void dispose() {
    _upi.dispose();
    _name.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).savePayoutDetails(_upi.text.trim(), _name.text.trim());
      if (mounted) Navigator.of(context).pop(true);
    } catch (e) {
      if (mounted) {
        showError(context, e);
        setState(() => _busy = false);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: EdgeInsets.fromLTRB(
          AppTheme.space5, 0, AppTheme.space5, MediaQuery.of(context).viewInsets.bottom + AppTheme.space5),
      child: Form(
        key: _form,
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Your UPI ID', style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800)),
          const SizedBox(height: 4),
          Text('We send your ride money here every week. We never ask for your bank PIN or card details.',
              style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
            controller: _upi,
            keyboardType: TextInputType.emailAddress,
            autocorrect: false,
            decoration: const InputDecoration(labelText: 'UPI ID', hintText: 'name@okaxis'),
            validator: (v) => _upiPattern.hasMatch((v ?? '').trim()) ? null : 'Enter a valid UPI ID, e.g. name@okaxis',
          ),
          const SizedBox(height: AppTheme.space3),
          TextFormField(
            controller: _name,
            textCapitalization: TextCapitalization.words,
            decoration: const InputDecoration(labelText: 'Name on the account'),
            validator: (v) => (v ?? '').trim().length < 2 ? 'Enter the account holder name' : null,
          ),
          const SizedBox(height: AppTheme.space5),
          BusyButton(busy: _busy, onPressed: _save, label: 'Save'),
        ]),
      ),
    );
  }
}

/// A one-line hint in the Offer-a-ride form: free rides left, commission, or subscribed.
class DriverPlanHint extends ConsumerStatefulWidget {
  const DriverPlanHint({super.key});

  @override
  ConsumerState<DriverPlanHint> createState() => _DriverPlanHintState();
}

class _DriverPlanHintState extends ConsumerState<DriverPlanHint> {
  late final Future<DriverPlan> _future = ref.read(apiProvider).driverPlan();

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return FutureBuilder<DriverPlan>(
      future: _future,
      builder: (context, snap) {
        final p = snap.data;
        if (p == null) return const SizedBox.shrink();
        final (String text, Color color) = p.subscribed
            ? ('Subscribed: you keep 100% of what passengers pay', BrandConfig.success)
            : p.onFreeRides
                ? ('${p.freeRidesLeft} free ${p.freeRidesLeft == 1 ? 'ride' : 'rides'} left: you keep 100%',
                    theme.colorScheme.primary)
                : ('${DriverPlan.pct(p.commissionPercent)}% commission on online payments. Subscribe to keep 100%',
                    BrandConfig.warning);
        return Material(
          color: color.withValues(alpha: 0.10),
          borderRadius: BorderRadius.circular(12),
          child: InkWell(
            borderRadius: BorderRadius.circular(12),
            onTap: () => context.push('/driver/plan'),
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: AppTheme.space2 + 2),
              child: Row(children: [
                Icon(p.subscribed ? Icons.workspace_premium_rounded : Icons.card_giftcard_rounded, size: 18, color: color),
                const SizedBox(width: AppTheme.space2),
                Expanded(child: Text(text, style: theme.textTheme.bodySmall?.copyWith(fontWeight: FontWeight.w600))),
                Icon(Icons.chevron_right, size: 18, color: color),
              ]),
            ),
          ),
        );
      },
    );
  }
}
