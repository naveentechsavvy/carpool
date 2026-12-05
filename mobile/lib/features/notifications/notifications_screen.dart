import 'dart:convert';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

class NotificationsScreen extends ConsumerStatefulWidget {
  const NotificationsScreen({super.key});

  @override
  ConsumerState<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends ConsumerState<NotificationsScreen> {
  late Future<PageResult<AppNotification>> _future;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).notifications(); });

  IconData _icon(String type) => switch (type) {
        'BOOKING_REQUESTED' => Icons.person_add_alt,
        'BOOKING_ACCEPTED' => Icons.check_circle_outline,
        'BOOKING_REJECTED' || 'BOOKING_CANCELLED' || 'BOOKING_EXPIRED' || 'TRIP_CANCELLED' => Icons.cancel_outlined,
        'TRIP_REMINDER' => Icons.alarm,
        'TRIP_STARTED' || 'TRIP_COMPLETED' || 'TRIP_UPDATED' => Icons.directions_car_outlined,
        'PAYMENT_RECEIVED' || 'PAYMENT_REFUNDED' => Icons.payments_outlined,
        'VERIFICATION_UPDATE' => Icons.verified_outlined,
        'RIDE_INVITE' => Icons.mail_outline_rounded,
        'RIDE_MATCH' => Icons.directions_car_filled_outlined,
        'AUTO_REQUESTED' => Icons.auto_mode_rounded,
        'INVITE_ACCEPTED' => Icons.how_to_reg_outlined,
        'INVITE_DECLINED' => Icons.person_remove_outlined,
        _ => Icons.notifications_outlined,
      };

  Color? _color(String type) => switch (type) {
        'BOOKING_ACCEPTED' || 'TRIP_COMPLETED' || 'PAYMENT_RECEIVED' || 'PAYMENT_REFUNDED' || 'INVITE_ACCEPTED' =>
          BrandConfig.success,
        'BOOKING_REJECTED' || 'BOOKING_CANCELLED' || 'BOOKING_EXPIRED' || 'TRIP_CANCELLED' || 'SOS_ALERT' => BrandConfig.danger,
        'TRIP_REMINDER' => BrandConfig.warning,
        _ => null,
      };

  Future<void> _open(AppNotification n) async {
    if (!n.read) ref.read(apiProvider).markNotificationRead(n.id).catchError((_) {});
    Map<String, dynamic> data = {};
    try {
      if (n.data != null) data = jsonDecode(n.data!) as Map<String, dynamic>;
    } catch (_) {}
    if (!mounted) return;
    if (data['kind'] == 'PLAN') {
      await context.push('/driver/plan');
    } else if (data['kind'] == 'REFERRAL') {
      await context.push('/refer');
    } else if (n.type == 'RIDE_INVITE') {
      await context.push('/ride-requests');
    } else if (data['bookingId'] != null) {
      await context.push('/bookings/${data['bookingId']}');
    } else if (data['tripId'] != null) {
      await context.push('/trips/${data['tripId']}');
    } else if (n.type == 'VERIFICATION_UPDATE') {
      await context.push(data['kind'] == 'VEHICLE' ? '/vehicles' : '/driver/verification');
    }
    _load();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Notifications'), actions: [
        TextButton(
          onPressed: () async {
            await ref.read(apiProvider).markAllNotificationsRead();
            ref.invalidate(unreadCountProvider);
            _load();
          },
          child: const Text('Mark all read'),
        ),
      ]),
      body: FutureBuilder<PageResult<AppNotification>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!.items;
          if (items.isEmpty) return const EmptyView(icon: Icons.notifications_none, title: 'No notifications yet');
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView.separated(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space5),
              itemCount: items.length,
              separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space2),
              itemBuilder: (context, i) {
                final n = items[i];
                final theme = Theme.of(context);
                return Card(
                  color: n.read ? null : theme.colorScheme.primaryContainer.withValues(alpha: 0.35),
                  clipBehavior: Clip.antiAlias,
                  child: ListTile(
                    contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space3, vertical: 6),
                    leading: IconChip(_icon(n.type), color: _color(n.type)),
                    title: Text(n.title,
                        style: theme.textTheme.titleSmall?.copyWith(fontWeight: n.read ? FontWeight.w500 : FontWeight.w700)),
                    subtitle: Padding(
                      padding: const EdgeInsets.only(top: 2),
                      child: Text(n.body, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                    ),
                    trailing: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                      Text(Fmt.relative(n.createdAt), style: theme.textTheme.labelSmall),
                      if (!n.read) ...[
                        const SizedBox(height: 6),
                        Container(width: 8, height: 8,
                            decoration: BoxDecoration(color: theme.colorScheme.primary, shape: BoxShape.circle)),
                      ],
                    ]),
                    onTap: () => _open(n),
                  ),
                );
              },
            ),
          );
        },
      ),
    );
  }
}
