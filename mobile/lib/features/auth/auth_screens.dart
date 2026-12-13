import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/config/app_config.dart';
import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../shared/widgets.dart';
import 'phone_otp.dart';

class LoginScreen extends ConsumerStatefulWidget {
  const LoginScreen({super.key});

  @override
  ConsumerState<LoginScreen> createState() => _LoginScreenState();
}

class _LoginScreenState extends ConsumerState<LoginScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;

  @override
  void dispose() {
    _phone.dispose();
    _password.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      final id = _phone.text.trim();
      final res = await ref.read(apiProvider).login(id.contains('@') ? id : normalizePhone(id), _password.text);
      await ref.read(sessionProvider.notifier).signedIn(res);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(),
      body: SafeArea(
        child: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
            const BrandHeader(title: 'Welcome back', subtitle: 'Log in to ${BrandConfig.appName}'),
            const SizedBox(height: AppTheme.space6),
            TextFormField(
              controller: _phone,
              keyboardType: TextInputType.emailAddress,
              autofillHints: const [AutofillHints.telephoneNumber, AutofillHints.email],
              decoration: const InputDecoration(
                labelText: 'Mobile number or email',
                helperText: 'Email works once you have verified it in your profile',
                prefixIcon: Icon(Icons.person_outline_rounded),
              ),
              validator: validatePhoneOrEmail,
            ),
            const SizedBox(height: AppTheme.space4),
            PasswordField(
              controller: _password,
              autofillHints: const [AutofillHints.password],
              validator: (v) => (v == null || v.isEmpty) ? 'Enter your password' : null,
              onFieldSubmitted: (_) => _submit(),
            ),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(onPressed: () => context.push('/forgot-password'), child: const Text('Forgot password?')),
            ),
            const SizedBox(height: AppTheme.space3),
            BusyButton(label: 'Log in', busy: _busy, onPressed: _submit),
            const SizedBox(height: AppTheme.space5),
            Row(mainAxisAlignment: MainAxisAlignment.center, children: [
              Text('New here?', style: theme.textTheme.bodyMedium),
              TextButton(onPressed: () => context.go('/register'), child: const Text('Create an account')),
            ]),
          ]),
        ),
      ),
    );
  }
}

class RegisterScreen extends ConsumerStatefulWidget {
  const RegisterScreen({super.key});

  @override
  ConsumerState<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends ConsumerState<RegisterScreen> {
  final _form = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _phone = TextEditingController();
  final _email = TextEditingController();
  final _password = TextEditingController();
  final _code = TextEditingController();
  final _referral = TextEditingController();
  bool _busy = false;
  bool _codeSent = false;
  bool _accepted = false;
  String? _gender;
  PhoneOtp? _otp;
  int _cooldown = 0;
  Timer? _timer;

  @override
  void dispose() {
    _timer?.cancel();
    for (final c in [_name, _phone, _email, _password, _code, _referral]) {
      c.dispose();
    }
    super.dispose();
  }

  void _startCooldown(int seconds) {
    _timer?.cancel();
    setState(() => _cooldown = seconds);
    _timer = Timer.periodic(const Duration(seconds: 1), (t) {
      if (!mounted || _cooldown <= 1) {
        t.cancel();
        if (mounted) setState(() => _cooldown = 0);
      } else {
        setState(() => _cooldown--);
      }
    });
  }

  Future<void> _sendCode() async {
    if (!_form.currentState!.validate()) return;
    if (_gender == null) {
      showMessage(context, 'Please choose your gender', error: true);
      return;
    }
    if (!_accepted) {
      showMessage(context, 'Please accept the terms to continue', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      final settings = await ref.read(appSettingsProvider.future);
      _otp = PhoneOtp(ref.read(apiProvider), settings.otpProvider);
      final wait = await _otp!.send(normalizePhone(_phone.text), 'REGISTER');
      setState(() => _codeSent = true);
      _startCooldown(wait);
      if (mounted) showMessage(context, 'We sent a 6-digit code to your phone');
    } catch (e) {
      // Forget a failed settings load so the next tap really tries the server again.
      ref.invalidate(appSettingsProvider);
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _register() async {
    if (_code.text.trim().length != 6) {
      showMessage(context, 'Enter the 6-digit code', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      final (code, firebaseToken) = await _otp!.proof(_code.text.trim());
      final res = await ref.read(apiProvider).register(
            phone: normalizePhone(_phone.text),
            fullName: _name.text.trim(),
            email: _email.text.trim(),
            password: _password.text,
            otpCode: code,
            firebaseIdToken: firebaseToken,
            gender: _gender,
            referralCode: _referral.text,
          );
      await ref.read(sessionProvider.notifier).signedIn(res);
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(),
      body: SafeArea(
        child: Form(
          key: _form,
          child: ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
            BrandHeader(
              title: _codeSent ? 'Verify your number' : 'Create your account',
              subtitle: _codeSent
                  ? 'One last step: enter the code we sent you.'
                  : 'Find rides or offer your empty seats.',
            ),
            const SizedBox(height: AppTheme.space5),
            TextFormField(
              controller: _name,
              enabled: !_codeSent,
              textCapitalization: TextCapitalization.words,
              decoration: const InputDecoration(labelText: 'Full name', prefixIcon: Icon(Icons.person_outline)),
              validator: (v) => (v == null || v.trim().length < 2) ? 'Enter your name' : null,
            ),
            const SizedBox(height: AppTheme.space4),
            Padding(
              padding: const EdgeInsets.only(left: 4, bottom: AppTheme.space2),
              child: Text('Gender',
                  style: theme.textTheme.labelLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
            ),
            Row(children: [
              for (final (value, label, icon) in const [
                ('FEMALE', 'Female', Icons.female_rounded),
                ('MALE', 'Male', Icons.male_rounded),
                ('OTHER', 'Other', Icons.person_outline_rounded),
              ]) ...[
                if (value != 'FEMALE') const SizedBox(width: AppTheme.space2),
                Expanded(
                  child: _GenderOption(
                    label: label,
                    icon: icon,
                    selected: _gender == value,
                    onTap: _codeSent ? null : () => setState(() => _gender = value),
                  ),
                ),
              ],
            ]),
            if (_gender == 'FEMALE')
              Padding(
                padding: const EdgeInsets.only(top: AppTheme.space2),
                child: Text('Women can also join the women-only section: rides with women only.',
                    style: theme.textTheme.bodySmall?.copyWith(color: theme.colorScheme.onSurfaceVariant)),
              ),
            const SizedBox(height: AppTheme.space4),
            TextFormField(
              controller: _phone,
              enabled: !_codeSent,
              keyboardType: TextInputType.phone,
              decoration: const InputDecoration(
                  labelText: 'Mobile number', helperText: 'Include country code, or a 10-digit Indian number',
                  prefixIcon: Icon(Icons.phone_outlined)),
              validator: validatePhone,
            ),
            const SizedBox(height: AppTheme.space4),
            TextFormField(
              controller: _email,
              enabled: !_codeSent,
              keyboardType: TextInputType.emailAddress,
              decoration: const InputDecoration(labelText: 'Email (optional)', prefixIcon: Icon(Icons.email_outlined)),
              validator: (v) =>
                  (v == null || v.isEmpty || RegExp(r'^[^@\s]+@[^@\s]+\.[^@\s]+$').hasMatch(v)) ? null : 'Enter a valid email',
            ),
            const SizedBox(height: AppTheme.space4),
            PasswordField(
              controller: _password,
              enabled: !_codeSent,
              helperText: 'At least 8 characters with letters and a digit',
              autofillHints: const [AutofillHints.newPassword],
              validator: validatePassword,
            ),
            const SizedBox(height: AppTheme.space4),
            TextFormField(
              controller: _referral,
              enabled: !_codeSent,
              textCapitalization: TextCapitalization.characters,
              maxLength: 16,
              decoration: const InputDecoration(
                  labelText: "Friend's referral code (optional)",
                  counterText: '',
                  prefixIcon: Icon(Icons.card_giftcard_rounded)),
            ),
            if (!_codeSent) ...[
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                value: _accepted,
                onChanged: (v) => setState(() => _accepted = v ?? false),
                title: const Text('I accept the Terms of Service and Privacy Policy'),
                subtitle: Wrap(spacing: AppTheme.space3, children: [
                  InkWell(
                    onTap: () => launchUrl(Uri.parse(AppConfig.termsUrl), mode: LaunchMode.externalApplication),
                    child: Text('Read Terms', style: TextStyle(color: theme.colorScheme.primary, decoration: TextDecoration.underline)),
                  ),
                  InkWell(
                    onTap: () => launchUrl(Uri.parse(AppConfig.privacyUrl), mode: LaunchMode.externalApplication),
                    child: Text('Read Privacy Policy', style: TextStyle(color: theme.colorScheme.primary, decoration: TextDecoration.underline)),
                  ),
                ]),
                controlAffinity: ListTileControlAffinity.leading,
              ),
              const SizedBox(height: AppTheme.space3),
              BusyButton(label: 'Verify mobile number', busy: _busy, onPressed: _sendCode),
            ] else ...[
              const SizedBox(height: AppTheme.space5),
              Text('Enter the code sent to ${normalizePhone(_phone.text)}', style: theme.textTheme.titleSmall),
              const SizedBox(height: AppTheme.space3),
              TextField(
                controller: _code,
                keyboardType: TextInputType.number,
                maxLength: 6,
                autofillHints: const [AutofillHints.oneTimeCode],
                inputFormatters: [FilteringTextInputFormatter.digitsOnly],
                decoration: const InputDecoration(labelText: '6-digit code', counterText: ''),
              ),
              const SizedBox(height: AppTheme.space3),
              BusyButton(label: 'Create account', busy: _busy, onPressed: _register),
              Row(mainAxisAlignment: MainAxisAlignment.spaceBetween, children: [
                TextButton(onPressed: () => setState(() => _codeSent = false), child: const Text('Change details')),
                TextButton(
                  onPressed: _cooldown > 0 || _busy ? null : _sendCode,
                  child: Text(_cooldown > 0 ? 'Resend in ${_cooldown}s' : 'Resend code'),
                ),
              ]),
            ],
            const SizedBox(height: AppTheme.space4),
            TextButton(onPressed: () => context.go('/login'), child: const Text('Already have an account? Log in')),
          ]),
        ),
      ),
    );
  }
}

class ForgotPasswordScreen extends ConsumerStatefulWidget {
  const ForgotPasswordScreen({super.key});

  @override
  ConsumerState<ForgotPasswordScreen> createState() => _ForgotPasswordScreenState();
}

class _ForgotPasswordScreenState extends ConsumerState<ForgotPasswordScreen> {
  final _form = GlobalKey<FormState>();
  final _phone = TextEditingController();
  final _code = TextEditingController();
  final _password = TextEditingController();
  bool _busy = false;
  bool _codeSent = false;
  PhoneOtp? _otp;

  @override
  void dispose() {
    _phone.dispose();
    _code.dispose();
    _password.dispose();
    super.dispose();
  }

  /// The reset code goes to an email when one is typed (it must be verified), otherwise by SMS.
  bool get _byEmail => _phone.text.contains('@');

  Future<void> _send() async {
    if (validatePhoneOrEmail(_phone.text) != null) {
      showMessage(context, 'Enter a valid mobile number or email', error: true);
      return;
    }
    setState(() => _busy = true);
    try {
      if (_byEmail) {
        await ref.read(apiProvider).sendEmailResetCode(_phone.text);
        setState(() => _codeSent = true);
        if (mounted) showMessage(context, 'If this email is registered and verified, a code has been sent');
        return;
      }
      final settings = await ref.read(appSettingsProvider.future);
      _otp = PhoneOtp(ref.read(apiProvider), settings.otpProvider);
      await _otp!.send(normalizePhone(_phone.text), 'RESET_PASSWORD');
      setState(() => _codeSent = true);
      if (mounted) showMessage(context, 'If this number is registered, a code has been sent');
    } catch (e) {
      ref.invalidate(appSettingsProvider);
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _reset() async {
    if (!_form.currentState!.validate()) return;
    setState(() => _busy = true);
    try {
      if (_byEmail) {
        await ref.read(apiProvider).resetPasswordByEmail(_phone.text, _code.text.trim(), _password.text);
      } else {
        final (code, token) = await _otp!.proof(_code.text.trim());
        await ref.read(apiProvider).resetPassword(normalizePhone(_phone.text), _password.text,
            otpCode: code, firebaseIdToken: token);
      }
      if (!mounted) return;
      showMessage(context, 'Password updated. Please log in.');
      context.go('/login');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(),
      body: Form(
        key: _form,
        child: ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
          const BrandHeader(
              title: 'Reset password', subtitle: 'We will send a code to your mobile number or verified email.'),
          const SizedBox(height: AppTheme.space5),
          TextFormField(
            controller: _phone,
            enabled: !_codeSent,
            keyboardType: TextInputType.emailAddress,
            decoration: const InputDecoration(
                labelText: 'Mobile number or email', prefixIcon: Icon(Icons.person_outline_rounded)),
          ),
          const SizedBox(height: AppTheme.space4),
          if (!_codeSent)
            BusyButton(label: 'Send code', busy: _busy, onPressed: _send)
          else ...[
            TextFormField(
              controller: _code,
              keyboardType: TextInputType.number,
              maxLength: 6,
              inputFormatters: [FilteringTextInputFormatter.digitsOnly],
              decoration: const InputDecoration(labelText: '6-digit code', counterText: ''),
              validator: (v) => (v ?? '').length == 6 ? null : 'Enter the 6-digit code',
            ),
            const SizedBox(height: AppTheme.space4),
            PasswordField(
              controller: _password,
              label: 'New password',
              helperText: 'At least 8 characters with letters and a digit',
              autofillHints: const [AutofillHints.newPassword],
              validator: validatePassword,
            ),
            const SizedBox(height: AppTheme.space5),
            BusyButton(label: 'Set new password', busy: _busy, onPressed: _reset),
          ],
        ]),
      ),
    );
  }
}

/// One gender choice on the sign-up form, styled like the text fields around it.
class _GenderOption extends StatelessWidget {
  const _GenderOption({required this.label, required this.icon, required this.selected, required this.onTap});

  final String label;
  final IconData icon;
  final bool selected;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final fg = selected ? scheme.primary : scheme.onSurfaceVariant;
    return Material(
      color: selected ? scheme.primary.withValues(alpha: 0.08) : scheme.surfaceContainerLowest,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppTheme.radius),
        side: BorderSide(color: selected ? scheme.primary : scheme.outlineVariant, width: selected ? 1.5 : 1),
      ),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(AppTheme.radius),
        child: SizedBox(
          height: 52,
          child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            Icon(selected ? Icons.check_circle_rounded : icon, size: 19, color: fg),
            const SizedBox(width: 6),
            Flexible(
              child: Text(label,
                  overflow: TextOverflow.ellipsis,
                  style: theme.textTheme.titleSmall
                      ?.copyWith(color: selected ? scheme.primary : scheme.onSurface, fontWeight: selected ? FontWeight.w700 : FontWeight.w500)),
            ),
          ]),
        ),
      ),
    );
  }
}
