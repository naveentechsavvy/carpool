import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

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
          final theme = Theme.of(context);
          return RefreshIndicator(
            onRefresh: () async => _load(),
            child: ListView(padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space5), children: [
              Card(
                clipBehavior: Clip.antiAlias,
                child: Column(children: [
                  for (var i = 0; i < items.length; i++) ...[
                    if (i > 0) const Divider(indent: 76),
                    Builder(builder: (context) {
                      final c = items[i];
                      final name = c.otherUser?.fullName ?? 'User';
                      final unread = c.unreadCount > 0;
                      return ListTile(
                        contentPadding: const EdgeInsets.symmetric(horizontal: AppTheme.space4, vertical: 4),
                        leading: UserAvatar(name: name, photoUrl: c.otherUser?.photoUrl, radius: 24),
                        title: Row(children: [
                          Flexible(child: Text(name, style: theme.textTheme.titleSmall, overflow: TextOverflow.ellipsis)),
                          const SizedBox(width: AppTheme.space2),
                          RoleChip(driver: c.myRole != 'DRIVER'),
                          const Spacer(),
                          Text(Fmt.relative(c.lastMessageAt),
                              style: theme.textTheme.labelSmall?.copyWith(
                                  color: unread ? theme.colorScheme.primary : theme.colorScheme.onSurfaceVariant)),
                        ]),
                        subtitle: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          const SizedBox(height: 2),
                          Text(c.lastMessage ?? 'No messages yet',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: theme.textTheme.bodyMedium?.copyWith(
                                  fontWeight: unread ? FontWeight.w600 : FontWeight.normal,
                                  color: unread ? theme.colorScheme.onSurface : theme.colorScheme.onSurfaceVariant)),
                          const SizedBox(height: 2),
                          Row(children: [
                            Icon(Icons.route_rounded, size: 13, color: theme.colorScheme.outline),
                            const SizedBox(width: 4),
                            Expanded(
                              child: Text(c.tripTitle,
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.outline)),
                            ),
                          ]),
                        ]),
                        trailing: unread ? Badge(label: Text('${c.unreadCount}')) : null,
                        onTap: () => context.push('/chat/${c.bookingId}', extra: name).then((_) => _load()),
                      );
                    }),
                  ],
                ]),
              ),
            ]),
          );
        },
      ),
    );
  }
}

