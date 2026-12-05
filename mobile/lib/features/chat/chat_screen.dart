import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

/// One conversation (= one booking) between a driver and a passenger.
class ChatScreen extends ConsumerStatefulWidget {
  const ChatScreen({super.key, required this.bookingId, this.title});

  final String bookingId;
  final String? title;

  @override
  ConsumerState<ChatScreen> createState() => _ChatScreenState();
}

class _ChatScreenState extends ConsumerState<ChatScreen> {
  final _input = TextEditingController();
  final List<ChatMessage> _messages = []; // newest first
  final List<StreamSubscription<dynamic>> _subs = [];
  MyBooking? _booking;
  bool _loading = true;
  bool _sending = false;
  Object? _error;

  static const _quickReplies = [
    'Hi! Where exactly should I wait?',
    'I am on my way.',
    'Running 5 minutes late, sorry!',
    'I have reached the pickup point.',
  ];

  @override
  void initState() {
    super.initState();
    _load();
    final realtime = ref.read(realtimeProvider);
    _subs.add(realtime.chatMessages.listen((json) {
      final m = ChatMessage.fromJson(json);
      if (m.bookingId != widget.bookingId || _messages.any((x) => x.id == m.id)) return;
      setState(() => _messages.insert(0, m));
      ref.read(apiProvider).markChatRead(widget.bookingId).catchError((_) {});
    }));
    _subs.add(realtime.errors.listen((msg) {
      if (mounted) showMessage(context, msg, error: true);
    }));
    _input.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    for (final s in _subs) {
      s.cancel();
    }
    _input.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final api = ref.read(apiProvider);
      final results = await Future.wait([api.messages(widget.bookingId), api.booking(widget.bookingId)]);
      await api.markChatRead(widget.bookingId);
      setState(() {
        _messages
          ..clear()
          ..addAll(results[0] as List<ChatMessage>);
        _booking = results[1] as MyBooking;
        _error = null;
      });
    } catch (e) {
      setState(() => _error = e);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _send([String? preset]) async {
    final text = (preset ?? _input.text).trim();
    if (text.isEmpty) return;
    setState(() => _sending = true);
    try {
      // REST returns the stored message immediately; the socket delivers it to the other person.
      final m = await ref.read(apiProvider).sendMessage(widget.bookingId, text);
      if (preset == null) _input.clear();
      if (!_messages.any((x) => x.id == m.id)) setState(() => _messages.insert(0, m));
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final myId = ref.watch(sessionProvider).me?.id;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final b = _booking;
    final iAmDriver = b != null && b.trip.driver.id == myId;
    final other = b == null ? null : (iAmDriver ? b.booking.passenger : b.trip.driver);
    final name = other?.fullName ?? widget.title ?? 'Chat';
    final open = b == null || b.booking.isActive;

    return Scaffold(
      backgroundColor: Color.alphaBlend(scheme.primary.withValues(alpha: 0.04), scheme.surface),
      appBar: AppBar(
        titleSpacing: 0,
        backgroundColor: scheme.surfaceContainerLowest,
        scrolledUnderElevation: 0,
        shape: Border(bottom: BorderSide(color: scheme.outlineVariant.withValues(alpha: 0.5))),
        title: Row(children: [
          UserAvatar(name: name, photoUrl: other?.photoUrl, radius: 19),
          const SizedBox(width: AppTheme.space3),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                Flexible(
                    child: Text(name, style: theme.textTheme.titleMedium, maxLines: 1, overflow: TextOverflow.ellipsis)),
                if (b != null) ...[const SizedBox(width: AppTheme.space2), RoleChip(driver: !iAmDriver)],
              ]),
              if (b != null)
                Text(b.trip.title,
                    style: theme.textTheme.labelSmall?.copyWith(color: scheme.onSurfaceVariant),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis),
            ]),
          ),
        ]),
        actions: [
          if (b != null)
            IconButton(
                tooltip: 'View trip',
                icon: const Icon(Icons.route_outlined),
                onPressed: () => context.push('/trips/${b.trip.id}')),
        ],
      ),
      body: Column(children: [
        if (b != null) _TripStrip(booking: b),
        Expanded(child: _body(myId)),
        if (open) _composer(scheme) else _closedBar(theme),
      ]),
    );
  }

  Widget _body(String? myId) {
    if (_loading) return const LoadingView();
    if (_error != null) return ErrorView(error: _error!, onRetry: _load);
    if (_messages.isEmpty) {
      return ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
        const SizedBox(height: AppTheme.space5),
        const EmptyView(
            icon: Icons.waving_hand_outlined,
            title: 'Say hello',
            message: 'Agree on the exact pickup point and time. Tap a suggestion to send it.'),
        const SizedBox(height: AppTheme.space3),
        Wrap(alignment: WrapAlignment.center, spacing: AppTheme.space2, runSpacing: AppTheme.space2, children: [
          for (final q in _quickReplies) ActionChip(label: Text(q), onPressed: _sending ? null : () => _send(q)),
        ]),
      ]);
    }
    return ListView.builder(
      reverse: true,
      padding: const EdgeInsets.fromLTRB(AppTheme.space3, AppTheme.space3, AppTheme.space3, AppTheme.space2),
      itemCount: _messages.length,
      itemBuilder: (context, i) {
        final m = _messages[i];
        final older = i + 1 < _messages.length ? _messages[i + 1] : null;
        final newer = i > 0 ? _messages[i - 1] : null;
        final mine = m.senderId == myId;
        final newDay = older == null || !_sameDay(older.createdAt, m.createdAt);
        // Tighter spacing when the same person sends several messages in a row.
        final groupedWithNewer =
            newer != null && newer.senderId == m.senderId && _sameDay(newer.createdAt, m.createdAt);
        return Column(children: [
          if (newDay) _DayDivider(date: m.createdAt),
          _Bubble(message: m, mine: mine, tail: !groupedWithNewer),
          SizedBox(height: groupedWithNewer ? 2 : AppTheme.space2),
        ]);
      },
    );
  }

  Widget _composer(ColorScheme scheme) {
    final canSend = _input.text.trim().isNotEmpty && !_sending;
    return Container(
      color: scheme.surfaceContainerLowest,
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space3, AppTheme.space2, AppTheme.space2, AppTheme.space2),
          child: Row(crossAxisAlignment: CrossAxisAlignment.end, children: [
            Expanded(
              child: TextField(
                controller: _input,
                minLines: 1,
                maxLines: 5,
                maxLength: 2000,
                textCapitalization: TextCapitalization.sentences,
                onSubmitted: (_) => _send(),
                decoration: InputDecoration(
                  hintText: 'Type a message',
                  counterText: '',
                  filled: true,
                  fillColor: scheme.surfaceContainerLow,
                  contentPadding: const EdgeInsets.symmetric(horizontal: 18, vertical: 12),
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(24), borderSide: BorderSide.none),
                  enabledBorder: OutlineInputBorder(borderRadius: BorderRadius.circular(24), borderSide: BorderSide.none),
                  focusedBorder: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(24), borderSide: BorderSide(color: scheme.primary)),
                ),
              ),
            ),
            const SizedBox(width: AppTheme.space2),
            AnimatedContainer(
              duration: const Duration(milliseconds: 150),
              decoration: BoxDecoration(
                color: canSend ? scheme.primary : scheme.surfaceContainerHigh,
                shape: BoxShape.circle,
              ),
              child: IconButton(
                tooltip: 'Send',
                onPressed: canSend ? _send : null,
                icon: _sending
                    ? SizedBox(
                        width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2, color: scheme.onPrimary))
                    : Icon(Icons.send_rounded, color: canSend ? scheme.onPrimary : scheme.outline),
              ),
            ),
          ]),
        ),
      ),
    );
  }

  Widget _closedBar(ThemeData theme) => Container(
        width: double.infinity,
        color: theme.colorScheme.surfaceContainerLow,
        padding: const EdgeInsets.all(AppTheme.space4),
        child: SafeArea(
          top: false,
          child: Row(children: [
            Icon(Icons.lock_outline, size: 18, color: theme.colorScheme.onSurfaceVariant),
            const SizedBox(width: AppTheme.space2),
            Expanded(
              child: Text('This chat is closed because the booking is no longer active.',
                  style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ),
          ]),
        ),
      );

  static bool _sameDay(DateTime a, DateTime b) => a.year == b.year && a.month == b.month && a.day == b.day;
}

/// Small summary of the trip under the chat header.
class _TripStrip extends StatelessWidget {
  const _TripStrip({required this.booking});

  final MyBooking booking;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final t = booking.trip;
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: AppTheme.space2),
      color: theme.colorScheme.primaryContainer.withValues(alpha: 0.4),
      child: Row(children: [
        Icon(Icons.schedule_rounded, size: 16, color: theme.colorScheme.onPrimaryContainer),
        const SizedBox(width: 6),
        Expanded(
          child: Text(
              '${Fmt.dateTime(t.departureAt)} · ${booking.booking.seats} seat(s) · pickup ${booking.booking.pickup.short}',
              style: theme.textTheme.labelMedium?.copyWith(color: theme.colorScheme.onPrimaryContainer),
              maxLines: 1,
              overflow: TextOverflow.ellipsis),
        ),
        const SizedBox(width: AppTheme.space2),
        StatusChip(booking.booking.status),
      ]),
    );
  }
}

class _DayDivider extends StatelessWidget {
  const _DayDivider({required this.date});

  final DateTime date;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final now = DateTime.now();
    final today = DateTime(now.year, now.month, now.day);
    final day = DateTime(date.year, date.month, date.day);
    final label = day == today
        ? 'Today'
        : day == today.subtract(const Duration(days: 1))
            ? 'Yesterday'
            : Fmt.date(date);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: AppTheme.space3),
      child: Center(
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 4),
          decoration: BoxDecoration(
            color: theme.colorScheme.surfaceContainerHigh,
            borderRadius: BorderRadius.circular(999),
          ),
          child: Text(label, style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
        ),
      ),
    );
  }
}

class _Bubble extends StatelessWidget {
  const _Bubble({required this.message, required this.mine, required this.tail});

  final ChatMessage message;
  final bool mine;
  final bool tail;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final bg = mine ? scheme.primary : scheme.surfaceContainerLowest;
    final fg = mine ? scheme.onPrimary : scheme.onSurface;
    const r = Radius.circular(18);
    const small = Radius.circular(4);
    return Align(
      alignment: mine ? Alignment.centerRight : Alignment.centerLeft,
      child: ConstrainedBox(
        constraints: BoxConstraints(maxWidth: MediaQuery.sizeOf(context).width * 0.78),
        child: Container(
          padding: const EdgeInsets.fromLTRB(14, 9, 10, 7),
          decoration: BoxDecoration(
            color: bg,
            borderRadius: BorderRadius.only(
              topLeft: r,
              topRight: r,
              bottomLeft: mine || !tail ? r : small,
              bottomRight: !mine || !tail ? r : small,
            ),
            border: mine ? null : Border.all(color: scheme.outlineVariant.withValues(alpha: 0.6)),
            boxShadow: const [BoxShadow(color: Color(0x0F000000), blurRadius: 3, offset: Offset(0, 1))],
          ),
          child: Wrap(
            alignment: WrapAlignment.end,
            crossAxisAlignment: WrapCrossAlignment.end,
            spacing: 8,
            children: [
              Text(message.body, style: theme.textTheme.bodyLarge?.copyWith(color: fg, height: 1.3)),
              Row(mainAxisSize: MainAxisSize.min, children: [
                Text(Fmt.time(message.createdAt), style: TextStyle(fontSize: 11, color: fg.withValues(alpha: 0.7))),
                if (mine) ...[
                  const SizedBox(width: 3),
                  Icon(message.readAt != null ? Icons.done_all_rounded : Icons.done_rounded,
                      size: 15, color: message.readAt != null ? BrandConfig.accent : fg.withValues(alpha: 0.7)),
                ],
              ]),
            ],
          ),
        ),
      ),
    );
  }
}
