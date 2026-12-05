import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'app.dart';
import 'core/api/token_storage.dart';
import 'core/providers.dart';
import 'core/push/push_service.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await FirebaseSetup.init();
  final tokens = TokenStorage();
  await tokens.load();
  runApp(ProviderScope(
    // Riverpod 3 retries failed providers automatically, which made screens spin forever when the
    // server was unreachable. Fail fast instead: every screen shows the error and a "Try again" button.
    retry: (retryCount, error) => null,
    overrides: [tokenStorageProvider.overrideWithValue(tokens)],
    child: const CarpoolingApp(),
  ));
}
