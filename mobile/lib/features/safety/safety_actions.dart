import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';
import 'package:share_plus/share_plus.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/widgets.dart';

/// SOS: records the alert on the server (admins are notified immediately), then offers to call
/// the emergency number and to send the user's location to their emergency contacts by SMS.
/// The server does not send SMS itself (no SMS provider is configured).
Future<void> triggerSos(BuildContext context, WidgetRef ref, {String? tripId}) async {
  final ok = await confirm(context, 'Send SOS alert?',
      'Our safety team will be alerted with your location. You can then call emergency services and message your emergency contacts.',
      action: 'Send SOS', danger: true);
  if (!ok || !context.mounted) return;
  double? lat;
  double? lng;
  try {
    final pos = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 8)));
    lat = pos.latitude;
    lng = pos.longitude;
  } catch (_) {
    // Send without location rather than not at all.
  }
  SosResult result;
  try {
    result = await ref.read(apiProvider).sos(tripId: tripId, lat: lat, lng: lng);
  } catch (e) {
    if (context.mounted) showError(context, e);
    // Even if the server is unreachable, still let the user call for help.
    result = SosResult('112', const [], 'SOS: I need help.');
  }
  if (!context.mounted) return;
  await showModalBottomSheet<void>(
    context: context,
    showDragHandle: true,
    builder: (ctx) => SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space4),
        child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Text('SOS alert sent', style: Theme.of(ctx).textTheme.titleLarge),
          const SizedBox(height: AppTheme.space2),
          const Text('Stay where it is safe. Use the options below to get help now.'),
          const SizedBox(height: AppTheme.space4),
          FilledButton.icon(
            style: FilledButton.styleFrom(backgroundColor: BrandConfig.danger),
            onPressed: () => launchUrl(Uri(scheme: 'tel', path: result.emergencyNumber)),
            icon: const Icon(Icons.call),
            label: Text('Call ${result.emergencyNumber}'),
          ),
          const SizedBox(height: AppTheme.space3),
          for (final c in result.contacts)
            ListTile(
              leading: const Icon(Icons.sms_outlined),
              title: Text('Message ${c.name}'),
              subtitle: Text(c.phone),
              onTap: () => launchUrl(Uri(scheme: 'sms', path: c.phone, queryParameters: {'body': result.shareText})),
            ),
          if (result.contacts.isEmpty)
            const Padding(
              padding: EdgeInsets.only(bottom: AppTheme.space2),
              child: Text('Tip: add emergency contacts in your profile so you can alert them in one tap.'),
            ),
          OutlinedButton.icon(
            onPressed: () => SharePlus.instance.share(ShareParams(text: result.shareText)),
            icon: const Icon(Icons.share_location),
            label: const Text('Share my location'),
          ),
        ]),
      ),
    ),
  );
}

/// Report a user to the moderation team.
Future<void> reportUser(BuildContext context, WidgetRef ref, String userId, {String? tripId}) async {
  const categories = {
    'UNSAFE_DRIVING': 'Unsafe driving',
    'HARASSMENT': 'Harassment',
    'FRAUD': 'Fraud or scam',
    'NO_SHOW': 'Did not show up',
    'FAKE_PROFILE': 'Fake profile',
    'INAPPROPRIATE_CONTENT': 'Inappropriate content',
    'OTHER': 'Something else',
  };
  String category = 'OTHER';
  final text = TextEditingController();
  final submitted = await showDialog<bool>(
    context: context,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, setState) => AlertDialog(
        title: const Text('Report user'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          DropdownButtonFormField<String>(
            initialValue: category,
            items: categories.entries.map((e) => DropdownMenuItem(value: e.key, child: Text(e.value))).toList(),
            onChanged: (v) => setState(() => category = v ?? 'OTHER'),
            decoration: const InputDecoration(labelText: 'Reason'),
          ),
          const SizedBox(height: AppTheme.space3),
          TextField(
            controller: text,
            maxLines: 4,
            maxLength: 2000,
            decoration: const InputDecoration(labelText: 'What happened? (at least 10 characters)'),
          ),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(
              onPressed: () {
                if (text.text.trim().length >= 10) Navigator.pop(ctx, true);
              },
              child: const Text('Submit')),
        ],
      ),
    ),
  );
  if (submitted != true || !context.mounted) return;
  try {
    await ref.read(apiProvider).report(userId, category, text.text.trim(), tripId: tripId);
    if (context.mounted) showMessage(context, 'Thank you. Our team will review this report.');
  } catch (e) {
    if (context.mounted) showError(context, e);
  }
}

Future<void> blockUser(BuildContext context, WidgetRef ref, String userId, String name) async {
  final ok = await confirm(context, 'Block $name?',
      'You will not see each other\'s trips and cannot chat. You can unblock later in Settings.',
      action: 'Block', danger: true);
  if (!ok || !context.mounted) return;
  try {
    await ref.read(apiProvider).block(userId);
    if (context.mounted) showMessage(context, '$name is blocked');
  } catch (e) {
    if (context.mounted) showError(context, e);
  }
}
