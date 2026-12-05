import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../shared/widgets.dart';
import '../trips/trip_widgets.dart';

/// Women-only section: upload an ID for admin review, then choose to accept only female passengers.
class WomenVerificationScreen extends ConsumerStatefulWidget {
  const WomenVerificationScreen({super.key});

  @override
  ConsumerState<WomenVerificationScreen> createState() => _WomenVerificationScreenState();
}

class _WomenVerificationScreenState extends ConsumerState<WomenVerificationScreen> {
  XFile? _document;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    Future.microtask(() => ref.read(sessionProvider.notifier).refreshMe().catchError((_) {}));
  }

  Future<void> _submit() async {
    if (_document == null) {
      showMessage(context, 'Choose a photo of your ID first', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).submitWomenVerification(_document!);
      await ref.read(sessionProvider.notifier).refreshMe();
      if (mounted) {
        setState(() => _document = null);
        showMessage(context, 'Submitted. Our team will review it shortly.');
      }
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _setFemaleOnly(bool on) async {
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).setFemalePassengersOnly(on);
      await ref.read(sessionProvider.notifier).refreshMe();
      if (mounted) {
        showMessage(context, on ? 'Your rides are now for women only' : 'Your rides are open to everyone again');
      }
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    if (me == null) return const Scaffold(body: LoadingView());
    final w = me.women;

    Widget point(IconData icon, String text) => Padding(
          padding: const EdgeInsets.only(bottom: AppTheme.space2),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Icon(icon, size: 18, color: WomenOnlyBadge.color),
            const SizedBox(width: AppTheme.space2),
            Expanded(child: Text(text, style: theme.textTheme.bodyMedium)),
          ]),
        );

    return Scaffold(
      appBar: AppBar(title: const Text('Women-only rides')),
      body: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(AppTheme.space4),
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Row(children: [
                const WomenOnlyBadge(),
                const Spacer(),
                if (w.verified)
                  const VerifiedBadge(label: 'Verified woman')
                else if (w.status != null)
                  StatusChip(w.status!),
              ]),
              const SizedBox(height: AppTheme.space3),
              Text('A safer way to travel', style: theme.textTheme.titleLarge),
              const SizedBox(height: AppTheme.space3),
              point(Icons.person_search_rounded, 'Find rides offered by women drivers, for women passengers only.'),
              point(Icons.directions_car_rounded, 'Offer rides that only verified women can see and book.'),
              point(Icons.verified_user_outlined,
                  'Every member of this section is checked by our team with a photo ID. Your ID is never shown to other users.'),
            ]),
          ),
        ),
        const SizedBox(height: AppTheme.space3),

        if (!me.isFemale)
          _Note(
            icon: Icons.info_outline,
            text: 'This section is for women. If you are a woman, set your gender to Female in Edit profile first.',
            action: TextButton(onPressed: () => context.push('/edit-profile'), child: const Text('Edit profile')),
          )
        else if (w.verified) ...[
          const SectionTitle('When I offer a ride'),
          Card(
            child: SwitchListTile(
              secondary: const Icon(Icons.female_rounded, color: WomenOnlyBadge.color),
              title: const Text('Accept only female passengers'),
              subtitle: const Text('All your rides become women-only. Men will not see them.'),
              value: w.femalePassengersOnly,
              onChanged: _busy ? null : _setFemaleOnly,
            ),
          ),
          const SizedBox(height: AppTheme.space2),
          Text(
            'You can also mark a single ride as women-only when you offer it. To find women-only rides, '
            'choose the "Women only" tab on the Find screen.',
            style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant),
          ),
        ] else ...[
          if (w.status == 'PENDING')
            const _Note(
              icon: Icons.hourglass_top_rounded,
              color: BrandConfig.warning,
              text: 'Your ID is under review. You\'ll get a notification when it\'s approved. '
                  'Uploading again replaces the current photo.',
            ),
          if (w.status == 'REJECTED')
            _Note(
              icon: Icons.error_outline,
              color: BrandConfig.danger,
              text: 'Not approved: ${w.rejectionReason ?? 'please upload a clearer photo'}. You can upload again.',
            ),
          const SectionTitle('Verify your ID'),
          Text(
            'Upload a clear photo of a government ID (Aadhaar, PAN, passport, voter ID or driving licence) '
            'that shows your name and photo.',
            style: theme.textTheme.bodyMedium?.copyWith(color: scheme.onSurfaceVariant),
          ),
          const SizedBox(height: AppTheme.space3),
          Card(
            child: ListTile(
              leading: const Icon(Icons.upload_file_rounded),
              title: Text(_document == null ? 'Choose photo (JPG/PNG, max 5 MB)' : _document!.name,
                  maxLines: 1, overflow: TextOverflow.ellipsis),
              trailing: const Icon(Icons.chevron_right),
              onTap: () async {
                final f = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 2000, imageQuality: 85);
                if (f != null) setState(() => _document = f);
              },
            ),
          ),
          const SizedBox(height: AppTheme.space4),
          BusyButton(label: 'Submit for verification', busy: _busy, onPressed: _submit),
        ],
      ]),
    );
  }
}

class _Note extends StatelessWidget {
  const _Note({required this.icon, required this.text, this.color, this.action});

  final IconData icon;
  final String text;
  final Color? color;
  final Widget? action;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final c = color ?? theme.colorScheme.primary;
    return Container(
      margin: const EdgeInsets.only(bottom: AppTheme.space3),
      padding: const EdgeInsets.all(AppTheme.space3),
      decoration: BoxDecoration(
        color: c.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(AppTheme.radius),
      ),
      child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(icon, size: 20, color: c),
        const SizedBox(width: AppTheme.space2),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(text, style: theme.textTheme.bodyMedium),
            ?action,
          ]),
        ),
      ]),
    );
  }
}
