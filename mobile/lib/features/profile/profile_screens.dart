import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/config/app_config.dart';
import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';
import '../about/about_screen.dart';
import '../auth/phone_otp.dart';
import '../safety/safety_actions.dart';

class ProfileScreen extends ConsumerStatefulWidget {
  const ProfileScreen({super.key});

  @override
  ConsumerState<ProfileScreen> createState() => _ProfileScreenState();
}

class _ProfileScreenState extends ConsumerState<ProfileScreen> {
  @override
  void initState() {
    super.initState();
    Future.microtask(() => ref.read(sessionProvider.notifier).refreshMe().catchError((_) {}));
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    if (me == null) return const Scaffold(body: LoadingView());
    final d = me.driver;
    final theme = Theme.of(context);
    String licenceText() => switch (d.licenceStatus) {
          null => 'Not submitted',
          'PENDING' => 'Under review',
          'APPROVED' => d.licenceVerified ? 'Verified' : 'Expired',
          'REJECTED' => 'Rejected${d.licenceRejectionReason == null ? '' : ': ${d.licenceRejectionReason}'}',
          _ => d.licenceStatus!,
        };
    final licenceColor = switch (d.licenceStatus) {
      'APPROVED' when d.licenceVerified => BrandConfig.success,
      'PENDING' => BrandConfig.warning,
      'REJECTED' => BrandConfig.danger,
      _ => null,
    };
    return Scaffold(
      appBar: AppBar(title: const Text('Profile'), actions: [
        IconButton(tooltip: 'Settings', onPressed: () => context.push('/settings'), icon: const Icon(Icons.settings_outlined)),
      ]),
      body: RefreshIndicator(
        onRefresh: () => ref.read(sessionProvider.notifier).refreshMe(),
        child: ListView(padding: const EdgeInsets.only(bottom: AppTheme.space6), children: [
          // ---- header card
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: AppTheme.space4),
            child: Card(
              child: Padding(
                padding: const EdgeInsets.all(AppTheme.space5),
                child: Column(children: [
                  Row(children: [
                    UserAvatar(name: me.fullName, photoUrl: me.photoUrl, radius: 34),
                    const SizedBox(width: AppTheme.space4),
                    Expanded(
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        Text(me.fullName, style: theme.textTheme.titleLarge, maxLines: 1, overflow: TextOverflow.ellipsis),
                        const SizedBox(height: 2),
                        Text(me.phone, style: theme.textTheme.bodyMedium?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                        if (d.licenceVerified) ...[const SizedBox(height: 4), const VerifiedBadge(label: 'Verified driver')],
                      ]),
                    ),
                  ]),
                  const SizedBox(height: AppTheme.space4),
                  Row(children: [
                    _Stat(
                        value: me.ratingCount == 0 ? '—' : me.ratingAvg.toStringAsFixed(1),
                        label: me.ratingCount == 0 ? 'No ratings yet' : '${me.ratingCount} ratings',
                        icon: Icons.star_rounded),
                    _Stat(value: Fmt.monthYear(me.memberSince), label: 'Member since', icon: Icons.event_outlined),
                  ]),
                  const SizedBox(height: AppTheme.space4),
                  OutlinedButton.icon(
                    onPressed: () => context.push('/edit-profile'),
                    icon: const Icon(Icons.edit_outlined, size: 18),
                    label: const Text('Edit profile'),
                  ),
                ]),
              ),
            ),
          ),

          // ---- driving
          InfoGroup(title: 'Driving', children: [
            GroupTile(
              icon: Icons.badge_outlined,
              title: 'Driving licence',
              subtitle: licenceText(),
              subtitleColor: licenceColor,
              onTap: () => context.push('/driver/verification'),
            ),
            GroupTile(
              icon: Icons.directions_car_outlined,
              title: 'My vehicles',
              subtitle: d.hasApprovedVehicle ? 'At least one verified vehicle' : 'No verified vehicle yet',
              subtitleColor: d.hasApprovedVehicle ? BrandConfig.success : null,
              onTap: () => context.push('/vehicles'),
            ),
            GroupTile(
              icon: Icons.account_balance_wallet_outlined,
              title: 'Earnings & plan',
              subtitle: 'Free rides left, subscription and ride money',
              onTap: () => context.push('/driver/plan'),
            ),
          ]),
          if (!d.canPublishTrips)
            Padding(
              padding: const EdgeInsets.fromLTRB(AppTheme.space5, AppTheme.space2, AppTheme.space5, 0),
              child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Icon(Icons.info_outline, size: 16, color: theme.colorScheme.onSurfaceVariant),
                const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: Text('To offer rides, our team must verify your driving licence and a vehicle.',
                      style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
                ),
              ]),
            ),

          // ---- women-only section (women only)
          if (me.isFemale)
            InfoGroup(title: 'Women-only section', children: [
              GroupTile(
                icon: Icons.female_rounded,
                color: const Color(0xFFB0306A),
                title: 'Women-only rides',
                subtitle: switch (me.women.status) {
                  _ when me.women.verified => me.women.femalePassengersOnly
                      ? 'Verified · accepting only female passengers'
                      : 'Verified',
                  'PENDING' => 'ID under review',
                  'REJECTED' => 'Not approved: ${me.women.rejectionReason ?? 'please upload again'}',
                  _ => 'Verify your ID to unlock',
                },
                subtitleColor: me.women.verified
                    ? BrandConfig.success
                    : switch (me.women.status) {
                        'PENDING' => BrandConfig.warning,
                        'REJECTED' => BrandConfig.danger,
                        _ => null,
                      },
                onTap: () => context.push('/women-verification'),
              ),
            ]),

          // ---- safety
          InfoGroup(title: 'Safety', children: [
            GroupTile(
              icon: Icons.contact_emergency_outlined,
              title: 'Emergency contacts',
              subtitle: 'People to alert in an emergency',
              onTap: () => context.push('/emergency-contacts'),
            ),
            GroupTile(
              icon: Icons.sos_rounded,
              color: BrandConfig.danger,
              title: 'SOS',
              subtitle: 'Alert our safety team and call for help',
              onTap: () => triggerSos(context, ref),
            ),
          ]),

          // ---- account
          InfoGroup(title: 'Account', children: [
            GroupTile(
              icon: me.email == null
                  ? Icons.alternate_email_rounded
                  : (me.emailVerified ? Icons.mark_email_read_outlined : Icons.mark_email_unread_outlined),
              title: me.email ?? 'Email',
              subtitle: me.email == null
                  ? 'Add an email to log in with it too'
                  : (me.emailVerified ? 'Verified · you can log in with this email' : 'Not verified · tap to verify'),
              subtitleColor: me.email == null ? null : (me.emailVerified ? BrandConfig.success : BrandConfig.warning),
              onTap: () => context.push(me.email == null ? '/edit-profile' : '/verify-email'),
            ),
            GroupTile(
              icon: Icons.repeat_rounded,
              title: 'Saved routes',
              subtitle: 'Regular journeys: we request seats for you automatically',
              onTap: () => context.push('/saved-routes'),
            ),
            GroupTile(
              icon: Icons.local_activity_outlined,
              color: const Color(0xFF7C3AED),
              title: 'Offers & rewards',
              subtitle: 'Ride passes, savings and free rides',
              onTap: () => context.push('/offers'),
            ),
            GroupTile(
              icon: Icons.card_giftcard_rounded,
              title: 'Refer friends',
              subtitle: 'You both get free rides after their first trip',
              onTap: () => context.push('/refer'),
            ),
            GroupTile(icon: Icons.receipt_long_outlined, title: 'Payments', onTap: () => context.push('/payments')),
            GroupTile(icon: Icons.star_outline_rounded, title: 'Reviews about me', onTap: () => context.push('/users/${me.id}')),
            GroupTile(icon: Icons.settings_outlined, title: 'Settings', onTap: () => context.push('/settings')),
            GroupTile(icon: Icons.info_outline, title: 'About the app', onTap: () => context.push('/about')),
          ]),

          InfoGroup(margin: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space5, AppTheme.space4, 0), children: [
            GroupTile(
              icon: Icons.logout_rounded,
              color: BrandConfig.danger,
              title: 'Log out',
              trailing: const SizedBox.shrink(),
              onTap: () async {
                if (await confirm(context, 'Log out?', 'You will need to log in again on this device.', action: 'Log out')) {
                  await ref.read(sessionProvider.notifier).logout();
                }
              },
            ),
          ]),
        ]),
      ),
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.value, required this.label, required this.icon});

  final String value;
  final String label;
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Expanded(
      child: Container(
        margin: const EdgeInsets.symmetric(horizontal: 4),
        padding: const EdgeInsets.symmetric(vertical: AppTheme.space3, horizontal: AppTheme.space3),
        decoration: BoxDecoration(
          color: theme.colorScheme.surfaceContainerLow,
          borderRadius: BorderRadius.circular(AppTheme.radius),
        ),
        child: Row(children: [
          Icon(icon, size: 20, color: icon == Icons.star_rounded ? BrandConfig.star : theme.colorScheme.primary),
          const SizedBox(width: AppTheme.space2),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(value, style: theme.textTheme.titleMedium, maxLines: 1, overflow: TextOverflow.ellipsis),
              Text(label, style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant),
                  maxLines: 1, overflow: TextOverflow.ellipsis),
            ]),
          ),
        ]),
      ),
    );
  }
}

class EditProfileScreen extends ConsumerStatefulWidget {
  const EditProfileScreen({super.key});

  @override
  ConsumerState<EditProfileScreen> createState() => _EditProfileScreenState();
}

class _EditProfileScreenState extends ConsumerState<EditProfileScreen> {
  final _form = GlobalKey<FormState>();
  late final TextEditingController _name;
  late final TextEditingController _email;
  late final TextEditingController _bio;
  String? _gender;
  DateTime? _dob;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    final me = ref.read(sessionProvider).me!;
    _name = TextEditingController(text: me.fullName);
    _email = TextEditingController(text: me.email ?? '');
    _bio = TextEditingController(text: me.bio ?? '');
    _gender = me.gender;
    _dob = me.dateOfBirth;
  }

  @override
  void dispose() {
    _name.dispose();
    _email.dispose();
    _bio.dispose();
    super.dispose();
  }

  Future<void> _changePhoto() async {
    final file = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 1024, imageQuality: 85);
    if (file == null) return;
    setState(() => _busy = true);
    try {
      final me = await ref.read(apiProvider).uploadPhoto(file);
      ref.read(sessionProvider.notifier).updateMe(me);
      if (mounted) showMessage(context, 'Photo updated');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  /// Choose a new photo, or remove the current one (the initials are shown instead).
  Future<void> _photoOptions(bool hasPhoto) async {
    final choice = await showModalBottomSheet<String>(
      context: context,
      showDragHandle: true,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          ListTile(
            leading: const Icon(Icons.photo_library_outlined),
            title: Text(hasPhoto ? 'Choose a new photo' : 'Choose a photo'),
            onTap: () => Navigator.pop(ctx, 'change'),
          ),
          if (hasPhoto)
            ListTile(
              leading: const Icon(Icons.delete_outline_rounded, color: BrandConfig.danger),
              title: const Text('Remove photo', style: TextStyle(color: BrandConfig.danger)),
              onTap: () => Navigator.pop(ctx, 'remove'),
            ),
          const SizedBox(height: AppTheme.space2),
        ]),
      ),
    );
    if (choice == 'change') {
      await _changePhoto();
    } else if (choice == 'remove') {
      await _removePhoto();
    }
  }

  Future<void> _removePhoto() async {
    if (!await confirm(context, 'Remove your photo?', 'Your initials will be shown instead.',
        action: 'Remove', danger: true)) {
      return;
    }
    setState(() => _busy = true);
    try {
      final me = await ref.read(apiProvider).removePhoto();
      ref.read(sessionProvider.notifier).updateMe(me);
      if (mounted) showMessage(context, 'Photo removed');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      final me = await ref.read(apiProvider).updateProfile({
        'fullName': _name.text.trim(),
        'email': _email.text.trim().isEmpty ? null : _email.text.trim(),
        'gender': _gender,
        'dateOfBirth': _dob?.toIso8601String().substring(0, 10),
        'bio': _bio.text.trim(),
      });
      ref.read(sessionProvider.notifier).updateMe(me);
      if (mounted) {
        showMessage(context, 'Profile saved');
        context.pop();
      }
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pickDob() async {
    final now = DateTime.now();
    final d = await showDatePicker(
        context: context,
        initialDate: _dob ?? DateTime(now.year - 25),
        firstDate: DateTime(1920),
        lastDate: DateTime(now.year - 18, now.month, now.day));
    if (d != null) setState(() => _dob = d);
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me!;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final hasPhoto = me.photoUrl != null;
    return Scaffold(
      appBar: AppBar(title: const Text('Edit profile')),
      // Save stays visible above the phone's navigation bar instead of scrolling under it.
      bottomNavigationBar: SafeArea(
        minimum: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space3),
        child: BusyButton(label: 'Save changes', busy: _busy, onPressed: _save, icon: Icons.check_rounded),
      ),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space4, AppTheme.space5), children: [
          // ---- photo
          Card(
            margin: EdgeInsets.zero,
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: AppTheme.space5, horizontal: AppTheme.space4),
              child: Column(children: [
                GestureDetector(
                  onTap: _busy ? null : () => _photoOptions(hasPhoto),
                  child: Stack(clipBehavior: Clip.none, children: [
                    Container(
                      padding: const EdgeInsets.all(3),
                      decoration: BoxDecoration(shape: BoxShape.circle, border: Border.all(color: scheme.primary, width: 2)),
                      child: UserAvatar(name: me.fullName, photoUrl: me.photoUrl, radius: 46),
                    ),
                    Positioned(
                      right: -2,
                      bottom: -2,
                      child: Container(
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: scheme.primary,
                          border: Border.all(color: theme.cardColor, width: 3),
                        ),
                        padding: const EdgeInsets.all(7),
                        child: const Icon(Icons.camera_alt_rounded, size: 16, color: Colors.white),
                      ),
                    ),
                  ]),
                ),
                const SizedBox(height: AppTheme.space3),
                Text(me.fullName, style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.w800)),
                const SizedBox(height: 2),
                TextButton(
                  style: TextButton.styleFrom(minimumSize: const Size(0, 36), visualDensity: VisualDensity.compact),
                  onPressed: _busy ? null : () => _photoOptions(hasPhoto),
                  child: Text(hasPhoto ? 'Change or remove photo' : 'Add a profile photo'),
                ),
                Text('A clear face photo helps people recognise you at pickup.',
                    textAlign: TextAlign.center,
                    style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
              ]),
            ),
          ),

          // ---- personal details
          const _FormSection('Personal details'),
          TextFormField(
            controller: _name,
            textCapitalization: TextCapitalization.words,
            decoration: const InputDecoration(labelText: 'Full name', prefixIcon: Icon(Icons.person_outline_rounded)),
            validator: (v) => (v ?? '').trim().length < 2 ? 'Enter your name' : null,
          ),
          const SizedBox(height: AppTheme.space4),
          InkWell(
            borderRadius: BorderRadius.circular(AppTheme.radius),
            onTap: _pickDob,
            child: InputDecorator(
              decoration: const InputDecoration(
                labelText: 'Date of birth',
                helperText: 'You must be 18 or older',
                prefixIcon: Icon(Icons.cake_outlined),
                suffixIcon: Icon(Icons.calendar_month_outlined),
              ),
              isEmpty: _dob == null,
              child: Text(_dob == null ? '' : Fmt.date(_dob), style: theme.textTheme.bodyLarge),
            ),
          ),
          const SizedBox(height: AppTheme.space4),
          Text('Gender', style: theme.textTheme.labelLarge?.copyWith(color: scheme.onSurfaceVariant)),
          const SizedBox(height: AppTheme.space2),
          Wrap(spacing: AppTheme.space2, runSpacing: AppTheme.space2, children: [
            for (final (value, label) in const [
              ('FEMALE', 'Female'),
              ('MALE', 'Male'),
              ('OTHER', 'Other'),
              (null, 'Prefer not to say'),
            ])
              ChoiceChip(
                label: Text(label),
                selected: _gender == value,
                onSelected: (_) => setState(() => _gender = value),
              ),
          ]),

          // ---- contact
          const _FormSection('Contact'),
          TextFormField(
            initialValue: me.phone,
            enabled: false,
            decoration: InputDecoration(
              labelText: 'Mobile number',
              prefixIcon: const Icon(Icons.phone_iphone_rounded),
              suffixIcon: const Padding(
                padding: EdgeInsets.only(right: AppTheme.space3),
                child: Icon(Icons.verified_rounded, color: BrandConfig.success),
              ),
              suffixIconConstraints: const BoxConstraints(minWidth: 24, minHeight: 24),
              helperText: 'Verified · can\'t be changed here',
            ),
          ),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
            controller: _email,
            keyboardType: TextInputType.emailAddress,
            decoration: const InputDecoration(labelText: 'Email (optional)', prefixIcon: Icon(Icons.mail_outline_rounded)),
          ),

          // ---- about
          const _FormSection('About you'),
          TextFormField(
            controller: _bio,
            maxLines: 4,
            maxLength: 500,
            decoration: const InputDecoration(
              hintText: 'e.g. Daily commuter to Hinjawadi. Friendly, punctual, enjoy quiet rides.',
              alignLabelWithHint: true,
            ),
          ),
        ]),
      ),
    );
  }
}

/// A small section heading inside a form.
class _FormSection extends StatelessWidget {
  const _FormSection(this.title);

  final String title;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Padding(
      padding: const EdgeInsets.fromLTRB(AppTheme.space1, AppTheme.space5, AppTheme.space1, AppTheme.space3),
      child: Text(title.toUpperCase(),
          style: theme.textTheme.labelMedium
              ?.copyWith(color: theme.colorScheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
    );
  }
}

/// A driver's or passenger's public profile with ratings and reviews.
class PublicProfileScreen extends ConsumerWidget {
  const PublicProfileScreen({super.key, required this.userId});

  final String userId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final api = ref.read(apiProvider);
    final isMe = ref.watch(sessionProvider).me?.id == userId;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Profile'), actions: [
        if (!isMe)
          PopupMenuButton<String>(
            onSelected: (v) async {
              final p = await api.publicProfile(userId);
              if (!context.mounted) return;
              if (v == 'report') reportUser(context, ref, userId);
              if (v == 'block') blockUser(context, ref, userId, p.fullName);
            },
            itemBuilder: (_) => const [
              PopupMenuItem(value: 'report', child: Text('Report')),
              PopupMenuItem(value: 'block', child: Text('Block')),
            ],
          ),
      ]),
      body: FutureBuilder(
        future: Future.wait([api.publicProfile(userId), api.reviews(userId)]),
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!);
          final p = snap.data![0] as PublicProfile;
          final reviews = (snap.data![1] as PageResult<Review>).items;
          return ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
            Center(child: UserAvatar(name: p.fullName, photoUrl: p.photoUrl, radius: 44)),
            const SizedBox(height: AppTheme.space3),
            Center(child: Text(p.fullName, style: theme.textTheme.titleLarge)),
            Center(child: RatingBadge(rating: p.ratingAvg, count: p.ratingCount)),
            if (p.verifiedDriver) const Center(child: VerifiedBadge(label: 'Driving licence verified')),
            const SizedBox(height: AppTheme.space3),
            Center(
              child: Text('${p.completedTripsAsDriver} trips driven · ${p.completedTripsAsPassenger} rides taken · '
                  'member since ${Fmt.date(p.memberSince)}'),
            ),
            if (p.bio != null) ...[const SectionTitle('About'), Text(p.bio!)],
            const SectionTitle('Reviews'),
            if (reviews.isEmpty) const Text('No reviews yet.'),
            for (final r in reviews)
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: UserAvatar(name: r.reviewer?.fullName ?? 'User', photoUrl: r.reviewer?.photoUrl, radius: 18),
                title: Row(children: [
                  Expanded(child: Text(r.reviewer?.fullName ?? 'User')),
                  ...List.generate(
                      5, (i) => Icon(i < r.rating ? Icons.star_rounded : Icons.star_outline_rounded, size: 16, color: BrandConfig.star)),
                ]),
                subtitle: Text(r.comment ?? Fmt.date(r.createdAt)),
              ),
          ]);
        },
      ),
    );
  }
}

class EmergencyContactsScreen extends ConsumerStatefulWidget {
  const EmergencyContactsScreen({super.key});

  @override
  ConsumerState<EmergencyContactsScreen> createState() => _EmergencyContactsScreenState();
}

class _EmergencyContactsScreenState extends ConsumerState<EmergencyContactsScreen> {
  late Future<List<EmergencyContact>> _future;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).emergencyContacts(); });

  Future<void> _add() async {
    final name = TextEditingController();
    final phone = TextEditingController();
    final relation = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Add emergency contact'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          TextField(controller: name, decoration: const InputDecoration(labelText: 'Name')),
          const SizedBox(height: AppTheme.space3),
          TextField(controller: phone, keyboardType: TextInputType.phone, decoration: const InputDecoration(labelText: 'Mobile number')),
          const SizedBox(height: AppTheme.space3),
          TextField(controller: relation, decoration: const InputDecoration(labelText: 'Relationship (optional)')),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Add')),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await ref.read(apiProvider).addEmergencyContact(name.text.trim(), normalizePhone(phone.text), relation.text.trim());
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Emergency contacts')),
      floatingActionButton: FloatingActionButton(tooltip: 'Add contact', onPressed: _add, child: const Icon(Icons.add)),
      body: FutureBuilder<List<EmergencyContact>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return const EmptyView(
              icon: Icons.contact_emergency_outlined,
              title: 'No emergency contacts',
              message: 'Add up to 5 people you trust. With SOS you can message them your location in one tap.',
            );
          }
          return ListView(children: [
            for (final c in items)
              ListTile(
                leading: const Icon(Icons.person_outline),
                title: Text(c.name),
                subtitle: Text('${c.phone}${c.relationship == null ? '' : ' · ${c.relationship}'}'),
                trailing: IconButton(
                  tooltip: 'Remove',
                  icon: const Icon(Icons.delete_outline),
                  onPressed: () async {
                    if (!await confirm(context, 'Remove ${c.name}?', 'They will no longer be listed for SOS.', danger: true)) return;
                    try {
                      await ref.read(apiProvider).deleteEmergencyContact(c.id);
                      _load();
                    } catch (e) {
                      if (context.mounted) showError(context, e);
                    }
                  },
                ),
              ),
          ]);
        },
      ),
    );
  }
}

class SettingsScreen extends ConsumerWidget {
  const SettingsScreen({super.key});

  Future<void> _changePassword(BuildContext context, WidgetRef ref) async {
    final current = TextEditingController();
    final next = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Change password'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          PasswordField(controller: current, label: 'Current password', showPrefixIcon: false),
          const SizedBox(height: AppTheme.space3),
          PasswordField(
              controller: next,
              label: 'New password',
              showPrefixIcon: false,
              helperText: 'At least 8 characters with letters and a digit'),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(onPressed: () => Navigator.pop(ctx, true), child: const Text('Change')),
        ],
      ),
    );
    if (ok != true) return;
    final problem = validatePassword(next.text);
    if (problem != null) {
      if (context.mounted) showMessage(context, problem, error: true);
      return;
    }
    try {
      await ref.read(apiProvider).changePassword(current.text, next.text);
      if (context.mounted) showMessage(context, 'Password changed');
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }

  Future<void> _deactivate(BuildContext context, WidgetRef ref) async {
    final password = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Deactivate account'),
        content: Column(mainAxisSize: MainAxisSize.min, children: [
          const Text('Your profile will be hidden and you will be logged out everywhere. Log in again any time to reactivate.'),
          const SizedBox(height: AppTheme.space3),
          PasswordField(controller: password, showPrefixIcon: false),
        ]),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
          FilledButton(
              style: FilledButton.styleFrom(backgroundColor: BrandConfig.danger),
              onPressed: () => Navigator.pop(ctx, true),
              child: const Text('Deactivate')),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await ref.read(apiProvider).deactivate(password.text);
      await ref.read(sessionProvider.notifier).logout();
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }

  Future<void> _deleteAccount(BuildContext context, WidgetRef ref) async {
    final password = TextEditingController();
    final confirm = TextEditingController();
    final ok = await showDialog<bool>(
      context: context,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setState) {
          final typed = confirm.text.trim().toUpperCase() == 'DELETE';
          return AlertDialog(
            title: const Text('Delete account permanently?'),
            content: SingleChildScrollView(
              child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('This cannot be undone. We will erase your name, phone number, email, photo, '
                    'licence, ID and vehicle documents, emergency contacts, saved routes and payout details.'),
                const SizedBox(height: AppTheme.space2),
                Text('Past rides stay in other members\' history as "Deleted user". '
                    'You can sign up again later with the same number as a new account.',
                    style: Theme.of(ctx).textTheme.bodySmall),
                const SizedBox(height: AppTheme.space3),
                PasswordField(controller: password, showPrefixIcon: false),
                const SizedBox(height: AppTheme.space3),
                TextField(
                  controller: confirm,
                  textCapitalization: TextCapitalization.characters,
                  decoration: const InputDecoration(labelText: 'Type DELETE to confirm'),
                  onChanged: (_) => setState(() {}),
                ),
              ]),
            ),
            actions: [
              TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Cancel')),
              FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: BrandConfig.danger),
                  onPressed: typed ? () => Navigator.pop(ctx, true) : null,
                  child: const Text('Delete forever')),
            ],
          );
        },
      ),
    );
    if (ok != true) return;
    try {
      await ref.read(apiProvider).deleteAccount(password.text, confirm.text.trim());
      if (context.mounted) showMessage(context, 'Your account has been deleted');
      await ref.read(sessionProvider.notifier).logout();
    } catch (e) {
      if (context.mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: ListView(
          // Room for the phone's navigation bar so the last card is never hidden under it.
          padding: EdgeInsets.only(bottom: AppTheme.space6 + MediaQuery.paddingOf(context).bottom),
          children: [
        const _AppearancePicker(),
        InfoGroup(title: 'Security', children: [
          GroupTile(
            icon: Icons.lock_outline,
            title: 'Change password',
            subtitle: 'Other devices will be logged out',
            onTap: () => _changePassword(context, ref),
          ),
          GroupTile(
            icon: Icons.block,
            title: 'Blocked users',
            subtitle: 'People who cannot see your trips or message you',
            onTap: () => showModalBottomSheet<void>(
              context: context,
              showDragHandle: true,
              builder: (ctx) => _BlockedUsers(),
            ),
          ),
        ]),
        InfoGroup(title: 'About', children: [
          GroupTile(
            icon: Icons.info_outline,
            title: 'About ${BrandConfig.appName}',
            subtitle: 'How it works, safety, payments, version',
            onTap: () => context.push('/about'),
          ),
          GroupTile(
            icon: Icons.privacy_tip_outlined,
            title: 'Privacy Policy',
            subtitle: 'What we collect and how we use it',
            onTap: () => launchUrl(Uri.parse(AppConfig.privacyUrl), mode: LaunchMode.externalApplication),
          ),
          GroupTile(
            icon: Icons.description_outlined,
            title: 'Terms of Service',
            subtitle: 'The rules for using ${BrandConfig.appName}',
            onTap: () => launchUrl(Uri.parse(AppConfig.termsUrl), mode: LaunchMode.externalApplication),
          ),
        ]),
        InfoGroup(title: 'Danger zone', children: [
          GroupTile(
            icon: Icons.person_off_outlined,
            color: BrandConfig.danger,
            title: 'Deactivate account',
            subtitle: 'Hide your profile. Log in again any time to reactivate.',
            onTap: () => _deactivate(context, ref),
          ),
          GroupTile(
            icon: Icons.delete_forever_outlined,
            color: BrandConfig.danger,
            title: 'Delete account',
            subtitle: 'Permanently erase your account and personal data',
            onTap: () => _deleteAccount(context, ref),
          ),
        ]),
        Padding(
          padding: const EdgeInsets.only(top: AppTheme.space5),
          child: Text('${BrandConfig.appName} · version ${AboutScreen.version}',
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(color: Theme.of(context).colorScheme.outline)),
        ),
      ]),
    );
  }
}

class _BlockedUsers extends ConsumerStatefulWidget {
  @override
  ConsumerState<_BlockedUsers> createState() => _BlockedUsersState();
}

class _BlockedUsersState extends ConsumerState<_BlockedUsers> {
  late Future<List<UserSummary>> _future;

  @override
  void initState() {
    super.initState();
    _future = ref.read(apiProvider).blockedUsers();
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: FutureBuilder<List<UserSummary>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const SizedBox(height: 160, child: LoadingView());
          if (snap.hasError) return ErrorView(error: snap.error!);
          if (snap.data!.isEmpty) return const SizedBox(height: 160, child: Center(child: Text('No blocked users')));
          return ListView(shrinkWrap: true, children: [
            for (final u in snap.data!)
              ListTile(
                leading: UserAvatar(name: u.fullName, photoUrl: u.photoUrl),
                title: Text(u.fullName),
                trailing: TextButton(
                  onPressed: () async {
                    await ref.read(apiProvider).unblock(u.id);
                    setState(() { _future = ref.read(apiProvider).blockedUsers(); });
                  },
                  child: const Text('Unblock'),
                ),
              ),
          ]);
        },
      ),
    );
  }
}

/// Settings → Appearance: the app's own Light / Dark / Same-as-phone choice.
class _AppearancePicker extends ConsumerWidget {
  const _AppearancePicker();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final mode = ref.watch(themeModeProvider);
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;

    /// A tiny picture of the screen in that mode (the "Same as phone" one is half light, half dark).
    Widget preview(ThemeMode m) {
      const light = BrandConfig.background, dark = Color(0xFF0F172A);
      Widget half(Color bg, Color bar) => Expanded(
            child: Container(
              color: bg,
              padding: const EdgeInsets.all(5),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Container(height: 5, width: 22, decoration: BoxDecoration(color: BrandConfig.primary, borderRadius: BorderRadius.circular(3))),
                const SizedBox(height: 4),
                Container(height: 4, decoration: BoxDecoration(color: bar, borderRadius: BorderRadius.circular(2))),
                const SizedBox(height: 3),
                Container(height: 4, width: 18, decoration: BoxDecoration(color: bar, borderRadius: BorderRadius.circular(2))),
              ]),
            ),
          );
      return ClipRRect(
        borderRadius: BorderRadius.circular(8),
        child: Container(
          height: 44,
          decoration: BoxDecoration(border: Border.all(color: scheme.outlineVariant), borderRadius: BorderRadius.circular(8)),
          child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            if (m != ThemeMode.dark) half(light, BrandConfig.border),
            if (m != ThemeMode.light) half(dark, const Color(0xFF334155)),
          ]),
        ),
      );
    }

    Widget option(ThemeMode m, IconData icon, String label) {
      final selected = mode == m;
      return Expanded(
        child: Material(
          color: selected ? scheme.primary.withValues(alpha: 0.08) : theme.cardColor,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(AppTheme.radius),
            side: BorderSide(color: selected ? scheme.primary : scheme.outlineVariant, width: selected ? 2 : 1),
          ),
          child: InkWell(
            borderRadius: BorderRadius.circular(AppTheme.radius),
            onTap: () => ref.read(themeModeProvider.notifier).set(m),
            child: Padding(
              padding: const EdgeInsets.all(AppTheme.space2),
              child: Column(children: [
                preview(m),
                const SizedBox(height: AppTheme.space2),
                Row(mainAxisAlignment: MainAxisAlignment.center, children: [
                  Icon(selected ? Icons.check_circle_rounded : icon,
                      size: 16, color: selected ? scheme.primary : scheme.onSurfaceVariant),
                  const SizedBox(width: 4),
                  Flexible(
                    child: Text(label,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: theme.textTheme.labelMedium?.copyWith(
                            color: selected ? scheme.primary : scheme.onSurface,
                            fontWeight: selected ? FontWeight.w800 : FontWeight.w600)),
                  ),
                ]),
              ]),
            ),
          ),
        ),
      );
    }

    return Padding(
      padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, 0),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space1, AppTheme.space5, AppTheme.space1, AppTheme.space2),
          child: Text('APPEARANCE',
              style: theme.textTheme.labelMedium
                  ?.copyWith(color: scheme.onSurfaceVariant, fontWeight: FontWeight.w700, letterSpacing: 0.8)),
        ),
        // Equal-sized cards, whatever the label length.
        IntrinsicHeight(
          child: Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            option(ThemeMode.light, Icons.light_mode_outlined, 'Light'),
            const SizedBox(width: AppTheme.space2),
            option(ThemeMode.dark, Icons.dark_mode_outlined, 'Dark'),
            const SizedBox(width: AppTheme.space2),
            option(ThemeMode.system, Icons.phone_android_rounded, 'Auto'),
          ]),
        ),
        Padding(
          padding: const EdgeInsets.fromLTRB(AppTheme.space1, AppTheme.space2, AppTheme.space1, 0),
          child: Text('Auto follows your phone\'s light or dark setting.',
              style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
        ),
      ]),
    );
  }
}
