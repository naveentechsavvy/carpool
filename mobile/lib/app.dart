import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import 'core/providers.dart';
import 'core/theme/app_theme.dart';
import 'core/theme/brand_config.dart';
import 'data/models.dart';
import 'features/auth/auth_screens.dart';
import 'features/bookings/booking_screens.dart';
import 'features/about/about_screen.dart';
import 'features/chat/chat_screen.dart';
import 'features/chat/chat_screens.dart';
import 'features/driver/driver_plan_screen.dart';
import 'features/driver/driver_screens.dart';
import 'features/home/home_shell.dart';
import 'features/location/location_picker_screen.dart';
import 'features/notifications/notifications_screen.dart';
import 'features/onboarding/onboarding_screens.dart';
import 'features/profile/profile_screens.dart';
import 'features/profile/offers_screen.dart';
import 'features/profile/refer_screen.dart';
import 'features/profile/verify_email_screen.dart';
import 'features/rides/ride_request_screens.dart';
import 'features/rides/saved_routes_screen.dart';
import 'features/search/search_screens.dart';
import 'features/trips/trip_screens.dart';
import 'features/women/women_screen.dart';
import 'shared/widgets.dart';

class CarpoolingApp extends ConsumerWidget {
  const CarpoolingApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return MaterialApp.router(
      title: BrandConfig.appName,
      theme: AppTheme.light(),
      darkTheme: AppTheme.dark(),
      themeMode: ref.watch(themeModeProvider),
      routerConfig: ref.watch(routerProvider),
      debugShowCheckedModeBanner: false,
      builder: (context, child) => _PhoneFrame(child: child ?? const SizedBox.shrink()),
    );
  }
}

/// Loads a trip by id, then shows [builder]'s screen (used when a screen is opened by URL or refresh).
class _TripLoader extends ConsumerWidget {
  const _TripLoader({required this.tripId, required this.builder});

  final String tripId;
  final Widget Function(Trip trip) builder;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return FutureBuilder<Trip>(
      future: ref.read(apiProvider).trip(tripId),
      builder: (context, snap) {
        if (snap.hasData) return builder(snap.data!);
        return Scaffold(
          appBar: AppBar(),
          body: snap.hasError ? ErrorView(error: snap.error!) : const LoadingView(),
        );
      },
    );
  }
}

/// On wide screens (tablet, desktop browser) shows the app as a centred phone-width column
/// instead of stretching every screen across the whole window. Phones are unaffected.
class _PhoneFrame extends StatelessWidget {
  const _PhoneFrame({required this.child});

  final Widget child;

  @override
  Widget build(BuildContext context) {
    final width = MediaQuery.sizeOf(context).width;
    if (width <= AppTheme.maxContentWidth + 40) return child;
    final scheme = Theme.of(context).colorScheme;
    return ColoredBox(
      color: Color.alphaBlend(scheme.primary.withValues(alpha: 0.06), scheme.surfaceContainerHighest),
      child: Center(
        child: Container(
          width: AppTheme.maxContentWidth,
          decoration: BoxDecoration(
            boxShadow: [BoxShadow(color: Colors.black.withValues(alpha: 0.12), blurRadius: 32, offset: const Offset(0, 8))],
          ),
          child: MediaQuery(
            data: MediaQuery.of(context).copyWith(size: Size(AppTheme.maxContentWidth, MediaQuery.sizeOf(context).height)),
            child: ClipRect(child: child),
          ),
        ),
      ),
    );
  }
}

const _publicRoutes ={'/onboarding', '/login', '/register', '/forgot-password'};

/// Where to send the user for a given login state (null = stay on [path]).
/// * still checking the stored session -> splash
/// * splash once the check is done      -> home (logged in) or onboarding (logged out)
/// * logged out on a private screen     -> onboarding
/// * logged in on a login/sign-up screen -> home
String? sessionRedirect(SessionStatus status, String path) {
  if (status == SessionStatus.unknown) return path == '/splash' ? null : '/splash';
  if (path == '/splash') return status == SessionStatus.loggedIn ? '/home' : '/onboarding';
  if (status == SessionStatus.loggedOut && !_publicRoutes.contains(path)) return '/onboarding';
  if (status == SessionStatus.loggedIn && _publicRoutes.contains(path)) return '/home';
  return null;
}

/// Bridges the session state to GoRouter so redirects run when the user logs in or out.
class _SessionListenable extends ChangeNotifier {
  void notify() => notifyListeners();
}

final routerProvider = Provider<GoRouter>((ref) {
  final listenable = _SessionListenable();
  ref.listen(sessionProvider, (_, _) => listenable.notify());
  ref.onDispose(listenable.dispose);

  return GoRouter(
    initialLocation: '/splash',
    refreshListenable: listenable,
    redirect: (context, state) => sessionRedirect(ref.read(sessionProvider).status, state.matchedLocation),
    routes: [
      GoRoute(path: '/splash', builder: (_, _) => const SplashScreen()),
      GoRoute(path: '/onboarding', builder: (_, _) => const OnboardingScreen()),
      GoRoute(path: '/login', builder: (_, _) => const LoginScreen()),
      GoRoute(path: '/register', builder: (_, _) => const RegisterScreen()),
      GoRoute(path: '/forgot-password', builder: (_, _) => const ForgotPasswordScreen()),
      StatefulShellRoute.indexedStack(
        builder: (_, _, shell) => HomeShell(shell: shell),
        branches: [
          StatefulShellBranch(routes: [GoRoute(path: '/home', builder: (_, _) => const HomeScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/my-trips', builder: (_, _) => const MyTripsScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/chats', builder: (_, _) => const ChatListScreen())]),
          StatefulShellBranch(routes: [GoRoute(path: '/profile', builder: (_, _) => const ProfileScreen())]),
        ],
      ),
      // Screens that receive data from the previous screen: after a browser refresh that data is gone,
      // so either go back to a safe screen or reload what is needed from the server.
      GoRoute(
        path: '/search',
        redirect: (_, s) => s.extra is SearchQuery ? null : '/home',
        builder: (_, s) => SearchResultsScreen(query: s.extra! as SearchQuery),
      ),
      GoRoute(path: '/pick-location', builder: (_, s) => LocationPickerScreen(title: (s.extra as String?) ?? 'Choose location')),
      GoRoute(path: '/trips/new', builder: (_, _) => const TripFormScreen()),
      GoRoute(path: '/trips/:id', builder: (_, s) => TripDetailsScreen(tripId: s.pathParameters['id']!, match: s.extra as TripMatch?)),
      GoRoute(
        path: '/trips/:id/edit',
        builder: (_, s) => s.extra is Trip
            ? TripFormScreen(existing: s.extra as Trip)
            : _TripLoader(tripId: s.pathParameters['id']!, builder: (t) => TripFormScreen(existing: t)),
      ),
      GoRoute(
        path: '/trips/:id/book',
        builder: (_, s) => s.extra is Trip
            ? BookingRequestScreen(trip: s.extra as Trip)
            : _TripLoader(tripId: s.pathParameters['id']!, builder: (t) => BookingRequestScreen(trip: t)),
      ),
      GoRoute(path: '/about', builder: (_, _) => const AboutScreen()),
      GoRoute(path: '/ride-requests', builder: (_, _) => const MyRideRequestsScreen()),
      GoRoute(path: '/saved-routes', builder: (_, _) => const SavedRoutesScreen()),
      GoRoute(path: '/saved-routes/new', builder: (_, s) => SavedRouteFormScreen(draft: s.extra as RideRequestDraft?)),
      GoRoute(path: '/ride-requests/new', builder: (_, s) => PostRideRequestScreen(draft: s.extra as RideRequestDraft?)),
      GoRoute(path: '/ride-requests/:id/matches', builder: (_, s) => RideRequestMatchesScreen(requestId: s.pathParameters['id']!)),
      GoRoute(path: '/trips/:id/passengers', builder: (_, s) => MatchingPassengersScreen(tripId: s.pathParameters['id']!)),
      GoRoute(path: '/trips/:id/requests', builder: (_, s) => TripRequestsScreen(tripId: s.pathParameters['id']!)),
      GoRoute(path: '/bookings/:id', builder: (_, s) => BookingDetailsScreen(bookingId: s.pathParameters['id']!)),
      GoRoute(path: '/chat/:bookingId', builder: (_, s) => ChatScreen(bookingId: s.pathParameters['bookingId']!, title: s.extra as String?)),
      GoRoute(path: '/notifications', builder: (_, _) => const NotificationsScreen()),
      GoRoute(path: '/users/:id', builder: (_, s) => PublicProfileScreen(userId: s.pathParameters['id']!)),
      GoRoute(path: '/edit-profile', builder: (_, _) => const EditProfileScreen()),
      GoRoute(path: '/emergency-contacts', builder: (_, _) => const EmergencyContactsScreen()),
      GoRoute(path: '/settings', builder: (_, _) => const SettingsScreen()),
      GoRoute(path: '/driver/verification', builder: (_, _) => const DriverVerificationScreen()),
      GoRoute(path: '/driver/plan', builder: (_, _) => const DriverPlanScreen()),
      GoRoute(path: '/refer', builder: (_, _) => const ReferScreen()),
      GoRoute(path: '/offers', builder: (_, _) => const OffersScreen()),
      GoRoute(path: '/women-verification', builder: (_, _) => const WomenVerificationScreen()),
      GoRoute(path: '/verify-email', builder: (_, _) => const VerifyEmailScreen()),
      GoRoute(path: '/vehicles', builder: (_, _) => const VehiclesScreen()),
      GoRoute(path: '/vehicles/form', builder: (_, s) => VehicleFormScreen(existing: s.extra as Vehicle?)),
      GoRoute(path: '/payments', builder: (_, _) => const PaymentHistoryScreen()),
    ],
  );
});
