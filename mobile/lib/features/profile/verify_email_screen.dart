import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../shared/widgets.dart';

/// Confirms the user's email with a 6-digit code. Once verified, the email can be used to log in
/// and to reset the password.
class VerifyEmailScreen extends ConsumerStatefulWidget {
  const VerifyEmailScreen({super.key});

  @override
  ConsumerState<VerifyEmailScreen> createState() => _VerifyEmailScreenState();
}

class _VerifyEmailScreenState extends ConsumerState<VerifyEmailScreen> {
  final _code = TextEditingController();
  bool _sending = false;
  bool _verifying = false;
  bool _sent = false;
  int _cooldown = 0;
  Timer? _timer;

  @override
  void dispose() {
    _timer?.cancel();
    _code.dispose();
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

  Future<void> _send() async {
    setState(() => _sending = true);
    try {
      final wait = await ref.read(apiProvider).sendEmailCode();
      if (!mounted) return;
      setState(() => _sent = true);
      _startCooldown(wait);
      showMessage(context, 'We sent a 6-digit code to your email');
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _verify() async {
    if (_code.text.trim().length != 6) {
      showMessage(context, 'Enter the 6-digit code', error: true);
      return;
    }
    setState(() => _verifying = true);
    try {
      await ref.read(apiProvider).verifyEmail(_code.text.trim());
      await ref.read(sessionProvider.notifier).refreshMe();
      if (!mounted) return;
      showMessage(context, 'Email verified. You can now log in with it.');
      context.pop();
    } catch (e) {
      if (mounted) showError(context, e);
    } finally {
      if (mounted) setState(() => _verifying = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final me = ref.watch(sessionProvider).me;
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final email = me?.email;
    return Scaffold(
      appBar: AppBar(title: const Text('Verify email')),
      body: ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
        if (email == null)
          EmptyView(
            icon: Icons.alternate_email_rounded,
            title: 'No email yet',
            message: 'Add an email in Edit profile, then come back to verify it.',
            action: FilledButton(onPressed: () => context.push('/edit-profile'), child: const Text('Edit profile')),
          )
        else if (me!.emailVerified)
          EmptyView(
            icon: Icons.mark_email_read_outlined,
            title: 'Email verified',
            message: '$email is verified. You can log in with it and reset your password by email.',
          )
        else ...[
          const IconChip(Icons.mark_email_unread_outlined, size: 52),
          const SizedBox(height: AppTheme.space4),
          Text('Confirm your email', style: theme.textTheme.headlineSmall),
          const SizedBox(height: AppTheme.space2),
          Text.rich(
            TextSpan(style: theme.textTheme.bodyMedium?.copyWith(color: scheme.onSurfaceVariant), children: [
              const TextSpan(text: 'We\'ll send a 6-digit code to '),
              TextSpan(text: email, style: TextStyle(fontWeight: FontWeight.w700, color: scheme.onSurface)),
              const TextSpan(text: '. After that you can log in with this email too.'),
            ]),
          ),
          const SizedBox(height: AppTheme.space5),
          if (!_sent)
            BusyButton(label: 'Send code', icon: Icons.send_rounded, busy: _sending, onPressed: _send)
          else ...[
            TextField(
              controller: _code,
              autofocus: true,
              keyboardType: TextInputType.number,
              maxLength: 6,
              inputFormatters: [FilteringTextInputFormatter.digitsOnly],
              decoration: const InputDecoration(labelText: '6-digit code from the email', counterText: ''),
              onSubmitted: (_) => _verify(),
            ),
            const SizedBox(height: AppTheme.space4),
            BusyButton(label: 'Verify', busy: _verifying, onPressed: _verify),
            const SizedBox(height: AppTheme.space2),
            Center(
              child: TextButton(
                onPressed: _cooldown > 0 || _sending ? null : _send,
                child: Text(_cooldown > 0 ? 'Resend code in $_cooldown s' : 'Resend code'),
              ),
            ),
          ],
          const SizedBox(height: AppTheme.space4),
          Row(children: [
            const Icon(Icons.info_outline_rounded, size: 16, color: BrandConfig.warning),
            const SizedBox(width: AppTheme.space2),
            Expanded(
              child: Text('Wrong email? Change it in Edit profile first.',
                  style: theme.textTheme.bodySmall?.copyWith(color: scheme.onSurfaceVariant)),
            ),
          ]),
        ],
      ]),
    );
  }
}
