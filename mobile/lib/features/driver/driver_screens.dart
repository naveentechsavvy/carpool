import 'package:flutter/foundation.dart' show Uint8List;
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:image_picker/image_picker.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../data/models.dart';
import '../../shared/format.dart';
import '../../shared/plate_match.dart';
import '../../shared/plate_reader.dart';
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
            if (v?.status == 'PENDING')
              const UnderReviewNote(
                what: 'driving licence',
                footnote: 'Need to fix something? Submitting again below replaces the current licence.',
              ),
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
                      'PENDING' => 'Under review: our team is checking that your licence covers two-wheelers. '
                          'We\'ll notify you when it\'s done.',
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
    // The vehicle photo is added on the vehicle's form, where its number plate is checked.
    const types = {'REGISTRATION': 'Registration certificate (RC)', 'INSURANCE': 'Insurance', 'POLLUTION': 'Pollution certificate'};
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
              final photo = v.photo;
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
                        ? '${v.registrationNumber} · Two-wheeler · ${v.isElectric ? 'Electric' : 'Fuel'} · 1 passenger'
                        : '${v.registrationNumber} · Four-wheeler (${Fmt.status(v.vehicleType)}) · '
                            '${v.isElectric ? 'Electric' : 'Fuel'} · ${v.seatCapacity} seats'),
                    if (v.rejectionReason != null) Text('Reason: ${v.rejectionReason}'),
                    const SizedBox(height: AppTheme.space2),
                    Text(
                      v.documents.isEmpty
                          ? 'No documents uploaded'
                          : 'Documents: ${v.documents.map((d) => Fmt.status(d.documentType)).toSet().join(', ')}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    if (photo == null)
                      Text('Add a photo of the vehicle with its number plate (tap Edit).',
                          style: TextStyle(color: Theme.of(context).colorScheme.error))
                    else if (photo.plateCheck == 'MISMATCH')
                      Text('The number plate in the photo does not match ${v.registrationNumber}. Add a new photo (tap Edit).',
                          style: TextStyle(color: Theme.of(context).colorScheme.error)),
                    if (!hasRc)
                      Text('Upload the registration certificate so it can be verified.',
                          style: TextStyle(color: Theme.of(context).colorScheme.error)),
                    // Everything needed is uploaded and now waits for our team.
                    if (v.verificationStatus == 'PENDING' && hasRc && photo != null && photo.plateCheck != 'MISMATCH')
                      const Padding(
                        padding: EdgeInsets.only(top: AppTheme.space3),
                        child: UnderReviewNote(what: 'vehicle documents'),
                      ),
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

/// Four-wheeler body types; a two-wheeler is always 'BIKE' on the server.
const _carTypes = ['HATCHBACK', 'SEDAN', 'SUV', 'MUV', 'VAN', 'OTHER'];

class _VehicleFormScreenState extends ConsumerState<VehicleFormScreen> {
  final _form = GlobalKey<FormState>();
  late final TextEditingController _make;
  late final TextEditingController _model;
  late final TextEditingController _color;
  late final TextEditingController _year;
  late final TextEditingController _reg;
  bool _twoWheeler = false;
  String _carType = 'HATCHBACK';
  String _power = 'FUEL';
  int _capacity = 5;
  bool _busy = false;

  // Vehicle photo with the number plate, and what ML Kit read from it.
  XFile? _photo;
  Uint8List? _photoBytes;
  List<String>? _photoText; // null = not read (browser, or no photo yet)
  bool _reading = false;

  @override
  void initState() {
    super.initState();
    final v = widget.existing;
    _make = TextEditingController(text: v?.make);
    _model = TextEditingController(text: v?.model);
    _color = TextEditingController(text: v?.color);
    _year = TextEditingController(text: v?.manufactureYear?.toString());
    _reg = TextEditingController(text: v?.registrationNumber);
    _reg.addListener(() => setState(() {})); // the plate check follows the typed number
    if (v != null) {
      _twoWheeler = v.isBike;
      if (!v.isBike) _carType = v.vehicleType;
      _power = v.powerType;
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

  /// A new photo is needed for a new vehicle, when none was uploaded yet, or when the number changed.
  bool get _photoRequired {
    final v = widget.existing;
    if (v == null || v.photo == null) return true;
    return PlateMatch.compact(_reg.text) != PlateMatch.compact(v.registrationNumber);
  }

  /// Plate text found in the photo that matches the typed number, or null.
  String? get _plateMatch => _photoText == null ? null : PlateMatch.find(_reg.text, _photoText!);

  Future<void> _pickPhoto(ImageSource source) async {
    final f = await ImagePicker().pickImage(source: source, maxWidth: 2000, imageQuality: 85);
    if (f == null) return;
    final bytes = await f.readAsBytes();
    setState(() {
      _photo = f;
      _photoBytes = bytes;
      _photoText = null;
      _reading = PlateReader.available;
    });
    if (!PlateReader.available) return;
    try {
      final text = await PlateReader.readText(f);
      if (mounted) setState(() => _photoText = text);
    } catch (_) {
      if (mounted) setState(() => _photoText = const []); // treated as "plate not found"
    } finally {
      if (mounted) setState(() => _reading = false);
    }
  }

  Future<void> _save() async {
    if (!_form.currentState!.validate()) return;
    if (_photoRequired && _photo == null) {
      showMessage(context, 'Add a photo of the vehicle with its number plate clearly visible');
      return;
    }
    if (_photo != null && PlateReader.available) {
      if (_reading) return;
      if (_plateMatch == null) {
        showMessage(context, 'The number plate in the photo does not match ${_reg.text.trim().toUpperCase()}. '
            'Check the number you typed, or retake the photo with the plate clearly visible.');
        return;
      }
    }
    setState(() => _busy = true);
    final api = ref.read(apiProvider);
    try {
      final saved = await api.saveVehicle({
        'vehicleType': _twoWheeler ? 'BIKE' : _carType,
        'powerType': _power,
        'make': _make.text.trim(),
        'model': _model.text.trim(),
        'color': _color.text.trim(),
        'manufactureYear': int.tryParse(_year.text.trim()),
        'registrationNumber': _reg.text.trim(),
        'seatCapacity': _twoWheeler ? 2 : _capacity,
      }, id: widget.existing?.id);
      if (_photo != null) {
        try {
          await api.uploadVehicleDocument(saved.id, 'PHOTO', _photo!, plateRead: _plateMatch);
        } catch (e) {
          if (!mounted) return;
          showError(context, e);
          showMessage(context, 'Vehicle saved, but the photo did not upload. Add it again from My vehicles.');
          context.pop();
          return;
        }
      }
      if (!mounted) return;
      showMessage(context, widget.existing == null
          ? 'Vehicle added. Now upload its registration certificate (RC).'
          : 'Vehicle updated');
      context.pop();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    String? required(String? v) => (v ?? '').trim().isEmpty ? 'Required' : null;
    return Scaffold(
      appBar: AppBar(title: Text(widget.existing == null ? 'Add vehicle' : 'Edit vehicle')),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(AppTheme.space4), children: [
          Text('Vehicle', style: theme.textTheme.titleSmall),
          const SizedBox(height: AppTheme.space2),
          SegmentedButton<bool>(
            segments: const [
              ButtonSegment(value: false, icon: Icon(Icons.directions_car_outlined), label: Text('Four-wheeler')),
              ButtonSegment(value: true, icon: Icon(Icons.two_wheeler_rounded), label: Text('Two-wheeler')),
            ],
            selected: {_twoWheeler},
            onSelectionChanged: (s) => setState(() {
              _twoWheeler = s.first;
              if (_twoWheeler) _capacity = 2; // rider + one passenger
              if (!_twoWheeler && _capacity < 4) _capacity = 5;
            }),
          ),
          const SizedBox(height: AppTheme.space4),
          Text('Runs on', style: theme.textTheme.titleSmall),
          const SizedBox(height: AppTheme.space2),
          SegmentedButton<String>(
            segments: const [
              ButtonSegment(value: 'FUEL', icon: Icon(Icons.local_gas_station_outlined), label: Text('Fuel')),
              ButtonSegment(value: 'ELECTRIC', icon: Icon(Icons.electric_bolt_rounded), label: Text('Electric')),
            ],
            selected: {_power},
            onSelectionChanged: (s) => setState(() => _power = s.first),
          ),
          Padding(
            padding: const EdgeInsets.only(top: 4),
            child: Text(_power == 'FUEL' ? 'Petrol, diesel or CNG' : 'Battery electric (EV)',
                style: theme.textTheme.bodySmall),
          ),
          const SizedBox(height: AppTheme.space4),
          if (!_twoWheeler) ...[
            DropdownButtonFormField<String>(
              initialValue: _carType,
              decoration: const InputDecoration(labelText: 'Body type'),
              items: _carTypes.map((t) => DropdownMenuItem(value: t, child: Text(Fmt.status(t)))).toList(),
              onChanged: (v) => setState(() => _carType = v ?? 'OTHER'),
            ),
            const SizedBox(height: AppTheme.space4),
          ],
          // Examples follow the vehicle type, so two-wheeler owners don't see car names.
          TextFormField(
              controller: _make,
              decoration: InputDecoration(
                  labelText: _twoWheeler
                      ? (_power == 'ELECTRIC' ? 'Make (e.g. Ather, Ola, TVS)' : 'Make (e.g. Honda, TVS, Bajaj)')
                      : (_power == 'ELECTRIC' ? 'Make (e.g. Tata, MG, Mahindra)' : 'Make (e.g. Maruti Suzuki, Hyundai)')),
              validator: required),
          const SizedBox(height: AppTheme.space4),
          TextFormField(
              controller: _model,
              decoration: InputDecoration(
                  labelText: _twoWheeler
                      ? (_power == 'ELECTRIC' ? 'Model (e.g. 450X, S1 Pro, iQube)' : 'Model (e.g. Activa, Jupiter, Splendor)')
                      : (_power == 'ELECTRIC' ? 'Model (e.g. Nexon EV, ZS EV)' : 'Model (e.g. Swift, Creta)')),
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
          if (_twoWheeler)
            const ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(Icons.two_wheeler_rounded),
              title: Text('Rider + 1 passenger'),
              subtitle: Text('Two-wheeler rides always offer one seat. Your licence must cover two-wheelers.'),
            )
          else
            Row(children: [
              const Expanded(child: Text('Seating capacity (including driver)')),
              IconButton(
                  tooltip: 'Fewer',
                  onPressed: _capacity > 2 ? () => setState(() => _capacity--) : null,
                  icon: const Icon(Icons.remove_circle_outline)),
              Text('$_capacity', style: theme.textTheme.titleMedium),
              IconButton(
                  tooltip: 'More',
                  onPressed: _capacity < 12 ? () => setState(() => _capacity++) : null,
                  icon: const Icon(Icons.add_circle_outline)),
            ]),
          const SizedBox(height: AppTheme.space4),
          _photoSection(theme),
          if (widget.existing?.verified == true)
            const Padding(
              padding: EdgeInsets.only(top: AppTheme.space2),
              child: Text('Changing registration, make, model, type or seats sends the vehicle for review again.'),
            ),
          const SizedBox(height: AppTheme.space5),
          BusyButton(label: 'Save vehicle', busy: _busy, onPressed: _reading ? null : _save),
        ]),
      ),
    );
  }

  Widget _photoSection(ThemeData theme) {
    final existingPhoto = widget.existing?.photo;
    final cs = theme.colorScheme;
    final reg = _reg.text.trim().toUpperCase();

    Widget status;
    if (_photo == null) {
      status = Text(
        _photoRequired
            ? 'Required. Take the photo from the front or back so the number plate is clearly readable.'
            : 'Photo already uploaded${existingPhoto?.plateRead != null ? ' (plate read: ${existingPhoto!.plateRead})' : ''}. '
                'Add a new one only if needed.',
        style: theme.textTheme.bodySmall,
      );
    } else if (!PlateReader.available) {
      status = Text('The number plate will be checked by our team before the vehicle is verified.',
          style: theme.textTheme.bodySmall);
    } else if (_reading) {
      status = const Row(children: [
        SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2)),
        SizedBox(width: AppTheme.space2),
        Text('Reading the number plate…'),
      ]);
    } else if (_plateMatch != null) {
      status = Row(children: [
        Icon(Icons.verified_rounded, color: BrandConfig.success, size: 20),
        const SizedBox(width: AppTheme.space2),
        Expanded(child: Text('Number plate matches $reg', style: const TextStyle(color: BrandConfig.success))),
      ]);
    } else {
      status = Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Icon(Icons.error_outline_rounded, color: cs.error, size: 20),
        const SizedBox(width: AppTheme.space2),
        Expanded(
          child: Text(
            reg.isEmpty
                ? 'Enter the registration number to check it against the photo.'
                : 'Could not find $reg on the number plate. Check the number you typed, or retake the photo '
                    'closer, in good light, with the whole plate in view.',
            style: TextStyle(color: cs.error),
          ),
        ),
      ]);
    }

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(AppTheme.space3),
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text('Vehicle photo with number plate', style: theme.textTheme.titleSmall),
          const SizedBox(height: AppTheme.space2),
          if (_photoBytes != null) ...[
            ClipRRect(
              borderRadius: BorderRadius.circular(12),
              child: AspectRatio(aspectRatio: 4 / 3, child: Image.memory(_photoBytes!, fit: BoxFit.cover)),
            ),
            const SizedBox(height: AppTheme.space2),
          ],
          status,
          const SizedBox(height: AppTheme.space2),
          Wrap(spacing: AppTheme.space2, children: [
            OutlinedButton.icon(
              onPressed: _busy ? null : () => _pickPhoto(ImageSource.camera),
              icon: const Icon(Icons.photo_camera_outlined),
              label: Text(_photo == null ? 'Take photo' : 'Retake'),
            ),
            TextButton.icon(
              onPressed: _busy ? null : () => _pickPhoto(ImageSource.gallery),
              icon: const Icon(Icons.photo_library_outlined),
              label: const Text('Choose from gallery'),
            ),
          ]),
        ]),
      ),
    );
  }
}
