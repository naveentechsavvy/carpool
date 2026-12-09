import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

/// Refer friends: share your code; when a friend joins with it and completes a first ride,
/// you both get extra free rides (no commission on those rides when driving).
class ReferScreen extends ConsumerStatefulWidget {
  const ReferScreen({super.key});

  @override
  ConsumerState<ReferScreen> createState() => _ReferScreenState();
}

class _ReferScreenState extends ConsumerState<ReferScreen> {
  late Future<ReferralSummary> _future;

  @override
  void initState() {
    super.initState();
    _load();
  }

  // Block body: an arrow would return the Future, which setState() rejects.
  void _load() => setState(() {
        _future = ref.read(apiProvider).referrals();
      });

  String _message(ReferralSummary s) =>
      'Join me on ${BrandConfig.appName}: share rides and split the cost. '
      'Sign up with my code ${s.code} and we both get ${s.bonusRidesPerFriend} free rides after your first trip.';

  Future<void> _enterCode() async {
    final code = await askText(context, "Friend's code", hint: 'e.g. K7M2QX', required: true);
    if (code == null || code.trim().isEmpty || !mounted) return;
    try {
      await ref.read(apiProvider).applyReferralCode(code);
      if (mounted) showMessage(context, 'Code added. Complete your first ride to get your free rides.');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Refer friends')),
      body: FutureBuilder<ReferralSummary>(
        future: _future,
        builder: (context, snap) {
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          if (!snap.hasData) return const LoadingView();
          final s = snap.data!;
          final theme = Theme.of(context);
          return RefreshIndicator(
            onRefresh: () async {
              _load();
              await _future;
            },
            child: ListView(
              padding: const EdgeInsets.only(bottom: AppTheme.space6),
              children: [
                _codeCard(context, s),
                Padding(
                  padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space3, AppTheme.space4, 0),
                  child: Row(children: [
                    _stat(context, 'Friends invited', '${s.invited}'),
                    const SizedBox(width: AppTheme.space2),
                    _stat(context, 'Completed a ride', '${s.rewarded}'),
                    const SizedBox(width: AppTheme.space2),
                    _stat(context, 'Free rides earned', '${s.bonusRidesEarned}', color: BrandConfig.success),
                  ]),
                ),
                if (s.referredBy != null || s.canApplyCode)
                  InfoGroup(title: 'Invited by', children: [
                    if (s.referredBy != null)
                      GroupTile(
                        icon: Icons.favorite_outline_rounded,
                        title: s.referredBy!.fullName,
                        subtitle: s.referredByStatus == 'REWARDED'
                            ? 'You both got ${s.bonusRidesPerFriend} free rides'
                            : 'Complete your first ride to get ${s.bonusRidesPerFriend} free rides each',
                        subtitleColor: s.referredByStatus == 'REWARDED' ? BrandConfig.success : null,
                      )
                    else
                      GroupTile(
                        icon: Icons.card_giftcard_rounded,
                        title: "Have a friend's code?",
                        subtitle: 'Add it before your first completed ride',
                        onTap: _enterCode,
                      ),
                  ]),
                InfoGroup(
                  title: 'Your friends',
                  children: s.friends.isEmpty
                      ? [
                          const GroupTile(
                            icon: Icons.group_add_outlined,
                            title: 'No friends yet',
                            subtitle: 'Share your code. Friends who join with it appear here.',
                          ),
                        ]
                      : [
                          for (final f in s.friends)
                            ListTile(
                              leading: UserAvatar(name: userSummaryName(f.friend), photoUrl: f.friend?.photoUrl),
                              title: Text(userSummaryName(f.friend), style: theme.textTheme.titleSmall),
                              subtitle: Text('Joined ${Fmt.date(f.joinedAt)}',
                                  style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                              trailing: f.status == 'REWARDED'
                                  ? Text('+${f.ridesEarned} rides',
                                      style: theme.textTheme.labelLarge
                                          ?.copyWith(color: BrandConfig.success, fontWeight: FontWeight.w800))
                                  : Text('Waiting for\nfirst ride',
                                      textAlign: TextAlign.end,
                                      style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                            ),
                        ],
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(AppTheme.space5, AppTheme.space5, AppTheme.space5, 0),
                  child: Text(
                    'How it works\n'
                    '1. Share your code with friends.\n'
                    '2. They enter it when signing up.\n'
                    '3. When they complete their first ride (as driver or passenger), you both get '
                    '${s.bonusRidesPerFriend} extra free rides: no commission on those rides when you drive.',
                    style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.45),
                  ),
                ),
              ],
            ),
          );
        },
      ),
    );
  }

  Widget _codeCard(BuildContext context, ReferralSummary s) {
    final theme = Theme.of(context);
    final primary = theme.colorScheme.primary;
    return Card(
      margin: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, 0),
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Row(children: [
            const IconChip(Icons.card_giftcard_rounded, size: 48),
            const SizedBox(width: AppTheme.space3),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text('Give ${s.bonusRidesPerFriend}, get ${s.bonusRidesPerFriend}',
                    style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800)),
                const SizedBox(height: 2),
                Text('You and your friend each get ${s.bonusRidesPerFriend} free rides after their first trip.',
                    style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
              ]),
            ),
          ]),
          const SizedBox(height: AppTheme.space4),
          Material(
            color: primary.withValues(alpha: 0.08),
            borderRadius: BorderRadius.circular(14),
            child: InkWell(
              borderRadius: BorderRadius.circular(14),
              onTap: () async {
                await Clipboard.setData(ClipboardData(text: s.code));
                if (context.mounted) showMessage(context, 'Code copied');
              },
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: AppTheme.space3, horizontal: AppTheme.space4),
                child: Row(children: [
                  Expanded(
                    child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                      Text('YOUR CODE',
                          style: theme.textTheme.labelSmall
                              ?.copyWith(color: theme.colorScheme.onSurfaceVariant, letterSpacing: 0.8)),
                      Text(s.code,
                          style: theme.textTheme.headlineSmall
                              ?.copyWith(fontWeight: FontWeight.w800, letterSpacing: 4, color: primary)),
                    ]),
                  ),
                  Icon(Icons.copy_rounded, color: primary),
                ]),
              ),
            ),
          ),
          const SizedBox(height: AppTheme.space3),
          FilledButton.icon(
            onPressed: () => launchUrl(Uri.parse('https://wa.me/?text=${Uri.encodeComponent(_message(s))}'),
                mode: LaunchMode.externalApplication),
            icon: const Icon(Icons.chat_rounded, size: 18),
            label: const Text('Invite on WhatsApp'),
          ),
          const SizedBox(height: AppTheme.space2),
          OutlinedButton.icon(
            onPressed: () async {
              await Clipboard.setData(ClipboardData(text: _message(s)));
              if (context.mounted) showMessage(context, 'Invite message copied');
            },
            icon: const Icon(Icons.copy_all_rounded, size: 18),
            label: const Text('Copy invite message'),
          ),
        ]),
      ),
    );
  }

  Widget _stat(BuildContext context, String label, String value, {Color? color}) {
    final theme = Theme.of(context);
    return Expanded(
      child: Card(
        margin: EdgeInsets.zero,
        child: Padding(
          padding: const EdgeInsets.all(AppTheme.space3),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(value, style: theme.textTheme.titleLarge?.copyWith(fontWeight: FontWeight.w800, color: color)),
            const SizedBox(height: 2),
            Text(label,
                maxLines: 2,
                style: theme.textTheme.labelSmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
          ]),
        ),
      ),
    );
  }
}
