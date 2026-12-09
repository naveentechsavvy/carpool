import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

class ChatListScreen extends ConsumerStatefulWidget {
  const ChatListScreen({super.key});

  @override
  ConsumerState<ChatListScreen> createState() => _ChatListScreenState();
}

class _ChatListScreenState extends ConsumerState<ChatListScreen> {
  late Future<List<Conversation>> _future;
  StreamSubscription<Map<String, dynamic>>? _sub;

  @override
  void initState() {
    super.initState();
    _load();
    _sub = ref.read(realtimeProvider).chatMessages.listen((_) => _load());
  }

  @override
  void dispose() {
    _sub?.cancel();
    super.dispose();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).conversations(); });

  @override
  Widget build(BuildContext context) {
    ref.listen(tabVisitProvider, (_, _) => _load());
    return Scaffold(
      appBar: AppBar(title: const Text('Chats')),
      body: FutureBuilder<List<Conversation>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done && !snap.hasData) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return const EmptyView(
              icon: Icons.chat_bubble_outline,
              title: 'No conversations yet',
              message: 'You can chat with a driver or passenger once a seat has been requested.',
            );
          }
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView.separated(
              padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space1, AppTheme.space4, AppTheme.space5),
              itemCount: items.length,
              separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
              itemBuilder: (context, i) {
                final c = items[i];
                final name = c.otherUser?.fullName ?? 'User';
                return _ConversationCard(
                  conversation: c,
                  name: name,
                  onTap: () => context.push('/chat/${c.bookingId}', extra: name).then((_) => _load()),
                );
              },
            ),
          );
        },
      ),
    );
  }
}

/// One conversation: who (and whether they drive or ride), the last message, and which trip it's about.
class _ConversationCard extends StatelessWidget {
  const _ConversationCard({required this.conversation, required this.name, required this.onTap});

  final Conversation conversation;
  final String name;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final c = conversation;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final unread = c.unreadCount > 0;
    // The other person is the driver when I am the passenger.
    final otherIsDriver = c.myRole != 'DRIVER';
    final roleColor = otherIsDriver ? scheme.primary : const Color(0xFF7A4BC2);

    return Material(
      color: theme.cardColor,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppTheme.cardRadius),
        side: unread
            ? BorderSide(color: scheme.primary.withValues(alpha: 0.55), width: 1.5)
            : BorderSide(color: scheme.outlineVariant),
      ),
      clipBehavior: Clip.antiAlias,
      child: InkWell(
        onTap: onTap,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3 + 2, AppTheme.space3, AppTheme.space3 + 2),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            // Avatar with a small driver / passenger badge
            Stack(clipBehavior: Clip.none, children: [
              UserAvatar(name: name, photoUrl: c.otherUser?.photoUrl, radius: 26),
              Positioned(
                right: -2,
                bottom: -2,
                child: Container(
                  padding: const EdgeInsets.all(4),
                  decoration: BoxDecoration(
                    color: roleColor,
                    shape: BoxShape.circle,
                    border: Border.all(color: theme.cardColor, width: 2),
                  ),
                  child: Icon(otherIsDriver ? Icons.directions_car_rounded : Icons.person_rounded,
                      size: 11, color: Colors.white),
                ),
              ),
            ]),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                // Name and time
                Row(children: [
                  Expanded(
                    child: Text(name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: theme.textTheme.titleMedium
                            ?.copyWith(fontWeight: unread ? FontWeight.w800 : FontWeight.w700)),
                  ),
                  const SizedBox(width: AppTheme.space2),
                  Text(Fmt.relative(c.lastMessageAt),
                      style: theme.textTheme.labelSmall?.copyWith(
                          color: unread ? scheme.primary : scheme.onSurfaceVariant,
                          fontWeight: unread ? FontWeight.w700 : FontWeight.w500)),
                ]),
                const SizedBox(height: 2),
                Text(otherIsDriver ? 'Driver' : 'Passenger',
                    style: theme.textTheme.labelSmall?.copyWith(color: roleColor, fontWeight: FontWeight.w700)),
                const SizedBox(height: 6),
                // Last message and unread count
                Row(children: [
                  Expanded(
                    child: Text(
                      c.lastMessage ?? 'No messages yet. Say hello!',
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: theme.textTheme.bodyMedium?.copyWith(
                        fontWeight: unread ? FontWeight.w600 : FontWeight.normal,
                        fontStyle: c.lastMessage == null ? FontStyle.italic : FontStyle.normal,
                        color: unread ? scheme.onSurface : scheme.onSurfaceVariant,
                      ),
                    ),
                  ),
                  if (unread) ...[
                    const SizedBox(width: AppTheme.space2),
                    Container(
                      constraints: const BoxConstraints(minWidth: 22),
                      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
                      decoration: BoxDecoration(color: scheme.primary, borderRadius: BorderRadius.circular(999)),
                      child: Text(c.unreadCount > 99 ? '99+' : '${c.unreadCount}',
                          textAlign: TextAlign.center,
                          style: theme.textTheme.labelSmall?.copyWith(color: scheme.onPrimary, fontWeight: FontWeight.w800)),
                    ),
                  ],
                ]),
                const SizedBox(height: AppTheme.space2),
                // Which trip this chat is about
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: AppTheme.space2, vertical: 5),
                  decoration: BoxDecoration(
                    color: scheme.surfaceContainerHighest.withValues(alpha: 0.55),
                    borderRadius: BorderRadius.circular(AppTheme.radius - 4),
                  ),
                  child: Row(children: [
                    Icon(Icons.route_rounded, size: 14, color: scheme.onSurfaceVariant),
                    const SizedBox(width: 6),
                    Expanded(
                      child: Text(c.tripTitle,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: theme.textTheme.labelSmall?.copyWith(color: scheme.onSurfaceVariant)),
                    ),
                    if (c.departureAt != null) ...[
                      const SizedBox(width: AppTheme.space2),
                      Text(DateFormat('d MMM').format(c.departureAt!),
                          style: theme.textTheme.labelSmall
                              ?.copyWith(color: scheme.onSurfaceVariant, fontWeight: FontWeight.w700)),
                    ],
                  ]),
                ),
              ]),
            ),
          ]),
        ),
      ),
    );
  }
}

