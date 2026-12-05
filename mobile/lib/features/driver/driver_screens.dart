import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets.dart';

/// "Register as a driver": submit the driving licence for admin review.
class DriverVerificationScreen extends ConsumerStatefulWidget {
  const DriverVerificationScreen({super.key});

  @override
  ConsumerState<DriverVerificationScreen> createState() => _DriverVerificationScreenState();
}

class _DriverVerificationScreenState extends ConsumerState<DriverVerificationScreen> {
  late Future<DriverVerification?> _future;
  final _number = TextEditingController();
  DateTime? _expiry;
  XFile? _document;
  String _covers = 'CAR';
  bool _busy = false;

  Future<void> _requestBike() async {
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).requestBikeLicence();
      await ref.read(sessionProvider.notifier).refreshMe();
      if (mounted) showMessage(context, 'Sent. Our team will check that your licence covers two-wheelers.');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _number.dispose();
    super.dispose();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).driverVerification(); });

  Future<void> _submit() async {
    if (_number.text.trim().length < 5 || _expiry == null || _document == null) {
      showMessage(context, 'Enter the licence number, expiry date and a photo of the licence', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).submitLicence(_number.text.trim(), _expiry!, _document!, covers: _covers);
      await ref.read(sessionProvider.notifier).refreshMe();
      if (mounted) showMessage(context, 'Submitted. Our team will review it shortly.');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Driving licence')),
      body: FutureBuilder<DriverVerification?>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final v = snap.data;
          final canSubmit = v == null || v.status == 'REJECTED' || v.licenceExpiry.isBefore(DateTime.now()) || v.status == 'PENDING';
          return ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
            if (v != null)
              Card(
                child: ListTile(
                  leading: const Icon(Icons.badge_outlined),
                  title: Text(v.licenceNumber),
                  subtitle: Text('Expires ${Fmt.date(v.licenceExpiry)}'
                      '${v.rejectionReason == null ? '' : '\nReason: ${v.rejectionReason}'}'),
                  trailing: StatusChip(v.status),
                ),
              ),
            if (v?.status == 'APPROVED')
              const Padding(
                padding: EdgeInsets.all(AppTheme.space3),
                child: Text('Your licence is verified. Add a vehicle and get it verified to publish trips.'),
              ),
            // Two-wheeler (bike) approval, separate from cars.
            if (v != null)
              Card(
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  ListTile(
                    leading: const Icon(Icons.two_wheeler_rounded),
                    title: const Text('Bike / scooter rides'),
                    subtitle: Text(switch (v.bikeStatus) {
                      'APPROVED' => 'Approved: you can offer bike rides with a verified bike',
                      'PENDING' => 'Under review: our team is checking your licence covers two-wheelers',
                      'REJECTED' => 'Not approved: ${v.bikeRejectionReason ?? 'please check your licence'}',
                      _ => 'Does your licence also cover two-wheelers? Ask us to approve bike rides',
                    }),
                    // The theme makes buttons full width, so the button sits below the text, not beside it.
                    trailing: v.bikeStatus == 'NONE' || v.bikeStatus == 'REJECTED' ? null : StatusChip(v.bikeStatus),
                  ),
                  if (v.bikeStatus == 'NONE' || v.bikeStatus == 'REJECTED')
                    Padding(
                      padding: const EdgeInsets.fromLTRB(AppTheme.space4, 0, AppTheme.space4, AppTheme.space4),
                      child: FilledButton.tonalIcon(
                        onPressed: _busy ? null : _requestBike,
                        icon: const Icon(Icons.add_rounded),
                        label: Text(v.bikeStatus == 'REJECTED' ? 'Ask again for bike approval' : 'Add bike to my licence'),
                      ),
                    ),
                ]),
              ),
            if (canSubmit) ...[
              const SectionTitle('Submit your driving licence'),
              if (v?.status == 'PENDING')
                const Padding(
                  padding: EdgeInsets.only(bottom: AppTheme.space3),
                  child: Text('Your licence is under review. Submitting again replaces the current submission.'),
                ),
              TextField(
                controller: _number,
                textCapitalization: TextCapitalization.characters,
                decoration: const InputDecoration(labelText: 'Licence number'),
              ),
              const SizedBox(height: AppTheme.space3),
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.event),
                title: Text(_expiry == null ? 'Expiry date' : Fmt.date(_expiry)),
                onTap: () async {
                  final now = DateTime.now();
                  final d = await showDatePicker(
                      context: context, initialDate: now.add(const Duration(days: 365)), firstDate: now, lastDate: DateTime(now.year + 30));
                  if (d != null) setState(() => _expiry = d);
                },
              ),
              ListTile(
                contentPadding: EdgeInsets.zero,
                leading: const Icon(Icons.upload_file),
                title: Text(_document == null ? 'Photo of your licence (JPG/PNG, max 5 MB)' : _document!.name),
                onTap: () async {
                  final f = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 2000, imageQuality: 85);
                  if (f != null) setState(() => _document = f);
                },
              ),
              const SizedBox(height: AppTheme.space3),
              Text('Your licence covers', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: AppTheme.space2),
              SegmentedButton<String>(
                segments: const [
                  ButtonSegment(value: 'CAR', icon: Icon(Icons.directions_car_outlined), label: Text('Car')),
                  ButtonSegment(value: 'BIKE', icon: Icon(Icons.two_wheeler_rounded), label: Text('Bike')),
                  ButtonSegment(value: 'BOTH', label: Text('Both')),
                ],
                selected: {_covers},
                onSelectionChanged: (s) => setState(() => _covers = s.first),
              ),
              const SizedBox(height: AppTheme.space4),
              BusyButton(label: 'Submit for verification', busy: _busy, onPressed: _submit),
            ],
          ]);
        },
      ),
    );
  }
}

class VehiclesScreen extends ConsumerStatefulWidget {
  const VehiclesScreen({super.key});

  @override
  ConsumerState<VehiclesScreen> createState() => _VehiclesScreenState();
}

class _VehiclesScreenState extends ConsumerState<VehiclesScreen> {
  late Future<List<Vehicle>> _future;

  @override
  void initState() {
    super.initState();
    _load();
  }

  void _load() => setState(() { _future = ref.read(apiProvider).vehicles(); });

  Future<void> _upload(Vehicle v) async {
    const types = {'REGISTRATION': 'Registration certificate (RC)', 'INSURANCE': 'Insurance', 'POLLUTION': 'Pollution certificate', 'PHOTO': 'Vehicle photo'};
    final type = await showModalBottomSheet<String>(
      context: context,
      showDragHandle: true,
      builder: (ctx) => SafeArea(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          for (final e in types.entries) ListTile(title: Text(e.value), onTap: () => Navigator.pop(ctx, e.key)),
        ]),
      ),
    );
    if (type == null) return;
    final f = await ImagePicker().pickImage(source: ImageSource.gallery, maxWidth: 2000, imageQuality: 85);
    if (f == null) return;
    try {
      await ref.read(apiProvider).uploadVehicleDocument(v.id, type, f);
      if (mounted) showMessage(context, 'Document uploaded');
      _load();
    } catch (e) {
      if (mounted) showError(context, e);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('My vehicles')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => context.push('/vehicles/form').then((_) => _load()),
        icon: const Icon(Icons.add),
        label: const Text('Add vehicle'),
      ),
      body: FutureBuilder<List<Vehicle>>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) return const LoadingView();
          if (snap.hasError) return ErrorView(error: snap.error!, onRetry: _load);
          final items = snap.data!;
          if (items.isEmpty) {
            return const EmptyView(
                icon: Icons.directions_car_outlined,
                title: 'No vehicles yet',
                message: 'Add your vehicle and upload its registration certificate for verification.');
          }
          return ListView.separated(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space4, AppTheme.space4, 96),
            itemCount: items.length,
            separatorBuilder: (_, _) => const SizedBox(height: AppTheme.space3),
            itemBuilder: (context, i) {
              final v = items[i];
              final hasRc = v.documents.any((d) => d.documentType == 'REGISTRATION');
              return Card(
                child: Padding(
                  padding: const EdgeInsets.all(AppTheme.space3),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      Icon(v.isBike ? Icons.two_wheeler_rounded : Icons.directions_car_outlined),
                      const SizedBox(width: AppTheme.space2),
                      Expanded(child: Text('${v.color} ${v.title}', style: Theme.of(context).textTheme.titleSmall)),
                      StatusChip(v.verificationStatus),
                    ]),
                    const SizedBox(height: AppTheme.space2),
                    Text(v.isBike
                        ? '${v.registrationNumber} · Bike / scooter · 1 passenger'
                        : '${v.registrationNumber} · ${Fmt.status(v.vehicleType)} · ${v.seatCapacity} seats'),
                    if (v.rejectionReason != null) Text('Reason: ${v.rejectionReason}'),
                    const SizedBox(height: AppTheme.space2),
                    Text(
                      v.documents.isEmpty
                          ? 'No documents uploaded'
                          : 'Documents: ${v.documents.map((d) => Fmt.status(d.documentType)).toSet().join(', ')}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    if (!hasRc)
                      Text('Upload the registration certificate so it can be verified.',
                          style: TextStyle(color: Theme.of(context).colorScheme.error)),
                    Wrap(spacing: AppTheme.space2, children: [
                      TextButton.icon(onPressed: () => _upload(v), icon: const Icon(Icons.upload_file), label: const Text('Upload document')),
                      TextButton(
                          onPressed: () => context.push('/vehicles/form', extra: v).then((_) => _load()), child: const Text('Edit')),
                      TextButton(
                        onPressed: () async {
                          if (!await confirm(context, 'Remove vehicle?', 'It can no longer be used for new trips.', danger: true)) return;
                          try {
                            await ref.read(apiProvider).removeVehicle(v.id);
                            _load();
                          } catch (e) {
                            if (context.mounted) showError(context, e);
                          }
                        },
                        child: const Text('Remove'),
                      ),
                    ]),
                  ]),
                ),
              );
            },
          );
        },
      ),
    );
  }
}

class VehicleFormScreen extends ConsumerStatefulWidget {
  const VehicleFormScreen({super.key, this.existing});

  final Vehicle? existing;

  @override
  ConsumerState<VehicleFormScreen> createState() => _VehicleFormScreenState();
}

class _VehicleFormScreenState extends ConsumerState<VehicleFormScreen> {
  final _form = GlobalKey<FormState>();
  late final TextEditingController _make;
  late final TextEditingController _model;
  late final TextEditingController _color;
  late final TextEditingController _year;
  late final TextEditingController _reg;
  String _type = 'HATCHBACK';
  int _capacity = 5;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    final v = widget.existing;
    _make = TextEditingController(text: v?.make);
    _model = TextEditingController(text: v?.model);
    _color = TextEditingController(text: v?.color);
    _year = TextEditingController(text: v?.manufactureYear?.toString());
    _reg = TextEditingController(text: v?.registrationNumber);
    if (v != null) {
      _type = v.vehicleType;
      _capacity = v.seatCapacity;
    }
  }

  @override
  void dispose() {
    for (final c in [_make, _model, _color, _year, _reg]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      await ref.read(apiProvider).saveVehicle({
        'vehicleType': _type,
        'make': _make.text.trim(),
        'model': _model.text.trim(),
        'color': _color.text.trim(),
        'manufactureYear': int.tryParse(_year.text.trim()),
        'registrationNumber': _reg.text.trim(),
        'seatCapacity': _capacity,
      }, id: widget.existing?.id);
      if (!mounted) return;
      showMessage(context, widget.existing == null ? 'Vehicle added. Now upload its documents.' : 'Vehicle updated');
      context.pop();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    String? required(String? v) => (v ?? '').trim().isEmpty ? 'Required' : null;
    return Scaffold(
      appBar: AppBar(title: Text(widget.existing == null ? 'Add vehicle' : 'Edit vehicle')),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
          DropdownButtonFormField<String>(
            initialValue: _type,
            decoration: const InputDecoration(labelText: 'Vehicle type'),
            items: const ['HATCHBACK', 'SEDAN', 'SUV', 'MUV', 'VAN', 'OTHER', 'BIKE']
                .map((t) => DropdownMenuItem(
                    value: t,
                    child: Row(children: [
                      Icon(t == 'BIKE' ? Icons.two_wheeler_rounded : Icons.directions_car_outlined, size: 20),
                      const SizedBox(width: AppTheme.space2),
                      Text(t == 'BIKE' ? 'Bike / scooter' : Fmt.status(t)),
                    ])))
                .toList(),
            onChanged: (v) => setState(() {
              _type = v ?? 'OTHER';
              // A bike carries the rider and exactly one passenger.
              if (_type == 'BIKE') _capacity = 2;
            }),
          ),
          const SizedBox(height: AppTheme.space4),
          // Examples follow the vehicle type, so bike owners don't see car names.
          TextFormField(
              controller: _make,
              decoration: InputDecoration(
                  labelText: _type == 'BIKE' ? 'Make (e.g. Honda, TVS, Bajaj)' : 'Make (e.g. Maruti Suzuki, Hyundai)'),
              validator: required),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
              controller: _model,
              decoration: InputDecoration(
                  labelText: _type == 'BIKE' ? 'Model (e.g. Activa, Jupiter, Splendor)' : 'Model (e.g. Swift, Creta)'),
              validator: required),
          const SizedBox(height: AppTheme.space4),
          TextFormField(controller: _color, decoration: const InputDecoration(labelText: 'Colour'), validator: required),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
            controller: _year,
            keyboardType: TextInputType.number,
            decoration: const InputDecoration(labelText: 'Year of manufacture (optional)'),
            validator: (v) {
              if ((v ?? '').isEmpty) return null;
              final y = int.tryParse(v!);
              return (y == null || y < 1980 || y > DateTime.now().year + 1) ? 'Enter a valid year' : null;
            },
          ),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
            controller: _reg,
            textCapitalization: TextCapitalization.characters,
            decoration: const InputDecoration(labelText: 'Registration number (e.g. KA01AB1234)'),
            validator: (v) => RegExp(r'^[A-Za-z0-9 -]{4,16}$').hasMatch((v ?? '').trim()) ? null : 'Enter a valid registration number',
          ),
          const SizedBox(height: AppTheme.space4),
          if (_type == 'BIKE')
            const ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(Icons.two_wheeler_rounded),
              title: Text('Rider + 1 passenger'),
              subtitle: Text('Bike rides always offer one seat. Your licence must cover two-wheelers.'),
            )
          else
          Row(children: [
            const Expanded(child: Text('Seating capacity (including driver)')),
            IconButton(
                tooltip: 'Fewer',
                onPressed: _capacity > 2 ? () => setState(() => _capacity--) : null,
                icon: const Icon(Icons.remove_circle_outline)),
            Text('$_capacity', style: Theme.of(context).textTheme.titleMedium),
            IconButton(
                tooltip: 'More',
                onPressed: _capacity < 12 ? () => setState(() => _capacity++) : null,
                icon: const Icon(Icons.add_circle_outline)),
          ]),
          if (widget.existing?.verified == true)
            const Padding(
              padding: EdgeInsets.only(top: AppTheme.space2),
              child: Text('Changing registration, make, model, type or seats sends the vehicle for review again.'),
            ),
          const SizedBox(height: AppTheme.space5),
          BusyButton(label: 'Save vehicle', busy: _busy, onPressed: _save),
        ]),
      ),
    );
  }
}
