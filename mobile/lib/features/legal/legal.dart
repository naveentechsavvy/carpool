import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../core/config/app_config.dart';
import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../shared/widgets.dart';

/// The Terms of Service and Privacy Policy are web pages served by the backend (/legal/terms, /legal/privacy),
/// so the app, the website and the store listings always show the same text.
enum LegalPage {
  terms('Terms of Service', '/legal/terms'),
  privacy('Privacy Policy', '/legal/privacy');

  const LegalPage(this.title, this.path);

  final String title;
  final String path;

  Uri get url => Uri.parse(AppConfig.absolute(path));
}

/// Opens a legal page in an in-app browser view (a new tab on the web).
Future<void> openLegalPage(BuildContext context, LegalPage page) async {
  var opened = false;
  try {
    opened = await launchUrl(page.url, mode: LaunchMode.inAppBrowserView);
  } catch (_) {
    opened = false;
  }
  if (!opened && context.mounted) {
    showMessage(context, 'Could not open the ${page.title}. Please check your connection.', error: true);
  }
}

/// "I accept the Terms of Service and Privacy Policy" with both names as links.
class LegalConsentText extends StatefulWidget {
  const LegalConsentText({super.key, this.prefix = 'I am 18 or older and I accept the '});

  final String prefix;

  @override
  State<LegalConsentText> createState() => _LegalConsentTextState();
}

class _LegalConsentTextState extends State<LegalConsentText> {
  late final _terms = TapGestureRecognizer()..onTap = () => openLegalPage(context, LegalPage.terms);
  late final _privacy = TapGestureRecognizer()..onTap = () => openLegalPage(context, LegalPage.privacy);

  @override
  void dispose() {
    _terms.dispose();
    _privacy.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final link = TextStyle(
      color: theme.colorScheme.primary,
      fontWeight: FontWeight.w700,
      decoration: TextDecoration.underline,
      decorationColor: theme.colorScheme.primary,
    );
    return Text.rich(
      TextSpan(style: theme.textTheme.bodyMedium, children: [
        TextSpan(text: widget.prefix),
        TextSpan(text: LegalPage.terms.title, style: link, recognizer: _terms),
        const TextSpan(text: ' and '),
        TextSpan(text: LegalPage.privacy.title, style: link, recognizer: _privacy),
      ]),
    );
  }
}

/// Shown instead of the app to a logged-in user who has not accepted the current terms: accounts made before
/// acceptance was recorded, and everyone after the terms change. The user accepts or logs out.
class AcceptTermsScreen extends ConsumerStatefulWidget {
  const AcceptTermsScreen({super.key});

  @override
  ConsumerState<AcceptTermsScreen> createState() => _AcceptTermsScreenState();
}

class _AcceptTermsScreenState extends ConsumerState<AcceptTermsScreen> {
  bool _checked = false;
  bool _busy = false;

  Future<void> _accept() async {
    setState(() => _busy = true);
    try {
      final me = await ref.read(apiProvider).acceptTerms();
      ref.read(sessionProvider.notifier).updateMe(me);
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
      body: SafeArea(
        child: ListView(padding: const EdgeInsets.all(AppTheme.space5), children: [
          const BrandHeader(
            title: 'Our terms',
            subtitle: 'Please read and accept our Terms of Service and Privacy Policy to keep using the app.',
          ),
          const SizedBox(height: AppTheme.space5),
          InfoGroup(margin: EdgeInsets.zero, children: [
            for (final page in LegalPage.values)
              GroupTile(
                icon: page == LegalPage.terms ? Icons.description_outlined : Icons.privacy_tip_outlined,
                title: page.title,
                subtitle: 'Read it',
                onTap: () => openLegalPage(context, page),
              ),
          ]),
          const SizedBox(height: AppTheme.space4),
          CheckboxListTile(
            contentPadding: EdgeInsets.zero,
            value: _checked,
            onChanged: (v) => setState(() => _checked = v ?? false),
            title: const LegalConsentText(),
            controlAffinity: ListTileControlAffinity.leading,
          ),
          const SizedBox(height: AppTheme.space3),
          BusyButton(label: 'Accept and continue', busy: _busy, onPressed: _checked ? _accept : null),
          const SizedBox(height: AppTheme.space2),
          TextButton(
            onPressed: _busy ? null : () => ref.read(sessionProvider.notifier).logout(),
            child: Text('Not now, log out', style: TextStyle(color: theme.colorScheme.onSurfaceVariant)),
          ),
        ]),
      ),
    );
  }
}
