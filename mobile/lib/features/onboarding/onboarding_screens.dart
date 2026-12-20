import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';

import '../../core/providers.dart';
import '../../core/theme/app_theme.dart';
import '../../core/theme/brand_config.dart';
import '../../shared/widgets.dart';

/// Start screen with a short opening animation: the logo pops in, the name and tagline slide up,
/// and a little car drives along a road while the saved login is checked. White, like the phone's
/// own splash, so the logo continues smoothly. With "reduce animations" on, it shows a still version.
class SplashScreen extends ConsumerStatefulWidget {
  const SplashScreen({super.key});

  @override
  ConsumerState<SplashScreen> createState() => _SplashScreenState();
}

class _SplashScreenState extends ConsumerState<SplashScreen> with TickerProviderStateMixin {
  late final AnimationController _intro =
      AnimationController(vsync: this, duration: const Duration(milliseconds: 1100));
  late final AnimationController _drive =
      AnimationController(vsync: this, duration: const Duration(milliseconds: 900));
  bool _started = false;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    final still = MediaQuery.of(context).disableAnimations;
    if (still) {
      _intro.value = 1;
    } else {
      _intro.forward();
      _drive.repeat();
    }
    final minimum = still ? Duration.zero : const Duration(milliseconds: 1300);
    Future.microtask(() => ref.read(sessionProvider.notifier).restore(minimum: minimum));
  }

  @override
  void dispose() {
    _intro.dispose();
    _drive.dispose();
    super.dispose();
  }

  Animation<double> _part(double begin, double end, [Curve curve = Curves.easeOutCubic]) =>
      CurvedAnimation(parent: _intro, curve: Interval(begin, end, curve: curve));

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final logoScale = Tween(begin: 0.55, end: 1.0).animate(_part(0, 0.6, Curves.easeOutBack));
    final logoFade = _part(0, 0.3);
    final title = _part(0.3, 0.65);
    final tagline = _part(0.45, 0.8);
    final road = _part(0.65, 1);

    Widget rise(Animation<double> a, Widget child) => FadeTransition(
          opacity: a,
          child: SlideTransition(
            position: Tween(begin: const Offset(0, 0.4), end: Offset.zero).animate(a),
            child: child,
          ),
        );

    return Scaffold(
      backgroundColor: BrandConfig.background,
      body: Center(
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          FadeTransition(
            opacity: logoFade,
            child: ScaleTransition(
              scale: logoScale,
              child: ClipRRect(
                borderRadius: BorderRadius.circular(32),
                child: Image.asset('assets/branding/logo.png', width: 140, height: 140, fit: BoxFit.cover),
              ),
            ),
          ),
          const SizedBox(height: AppTheme.space5),
          rise(
            title,
            // Three-colour wordmark: Dri (teal) · V (maroon) · IND (saffron).
            Text.rich(
              const TextSpan(children: [
                TextSpan(text: BrandConfig.namePrimary, style: TextStyle(color: BrandConfig.primary)),
                TextSpan(text: BrandConfig.nameV, style: TextStyle(color: BrandConfig.wordmarkV)),
                TextSpan(text: BrandConfig.nameAccent, style: TextStyle(color: BrandConfig.accent)),
              ]),
              semanticsLabel: BrandConfig.appName,
              style: theme.textTheme.headlineMedium?.copyWith(fontWeight: FontWeight.w800),
            ),
          ),
          const SizedBox(height: AppTheme.space2),
          rise(tagline, const Text(BrandConfig.tagline, style: TextStyle(color: BrandConfig.textMuted))),
          const SizedBox(height: AppTheme.space6),
          FadeTransition(opacity: road, child: _Road(drive: _drive)),
        ]),
      ),
    );
  }
}

/// A short road whose dashes scroll past while a small car gently bobs: reads as "driving".
class _Road extends StatelessWidget {
  const _Road({required this.drive});

  final Animation<double> drive;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 180,
      height: 40,
      child: AnimatedBuilder(
        animation: drive,
        builder: (context, _) {
          final t = drive.value;
          // A small bump twice per loop, like a car on a road.
          final bob = -1.5 * (1 - (2 * ((t * 2) % 1) - 1).abs());
          return Stack(clipBehavior: Clip.none, children: [
            Positioned(
              left: 0,
              right: 0,
              bottom: 4,
              child: CustomPaint(size: const Size(180, 10), painter: _RoadPainter(t)),
            ),
            Positioned(
              left: 66,
              bottom: 10 + bob,
              child: const Icon(Icons.directions_car_filled_rounded, size: 30, color: BrandConfig.primary),
            ),
            const Positioned(
              right: 4,
              bottom: 12,
              child: Icon(Icons.location_on_rounded, size: 22, color: BrandConfig.accent),
            ),
          ]);
        },
      ),
    );
  }
}

class _RoadPainter extends CustomPainter {
  _RoadPainter(this.t);

  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    final road = RRect.fromRectAndRadius(Offset.zero & size, Radius.circular(size.height / 2));
    canvas.drawRRect(road, Paint()..color = BrandConfig.primary.withValues(alpha: 0.12));
    canvas.save();
    canvas.clipRRect(road);
    final dash = Paint()
      ..color = BrandConfig.primary.withValues(alpha: 0.45)
      ..strokeWidth = 2.5
      ..strokeCap = StrokeCap.round;
    const len = 12.0, gap = 10.0, step = len + gap;
    // Dashes move right-to-left, so the car seems to drive forward.
    for (var x = -step + (1 - t) * step; x < size.width; x += step) {
      canvas.drawLine(Offset(x, size.height / 2), Offset(x + len, size.height / 2), dash);
    }
    canvas.restore();
  }

  @override
  bool shouldRepaint(_RoadPainter old) => old.t != t;
}

class OnboardingScreen extends StatefulWidget {
  const OnboardingScreen({super.key});

  @override
  State<OnboardingScreen> createState() => _OnboardingScreenState();
}

class _OnboardingScreenState extends State<OnboardingScreen> {
  final _controller = PageController();
  int _page = 0;

  static const _pages = [
    (Icons.search_rounded, 'Find a ride', 'Search drivers going your way and request a seat in a few taps.'),
    (Icons.directions_car_rounded, 'Offer your empty seats',
        'Publish your trip, choose your passengers and share the travel cost.'),
    (Icons.verified_user_rounded, 'Travel safely',
        'Admin-verified drivers and vehicles, ratings, in-app chat, emergency contacts and an SOS button.'),
  ];

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final last = _page == _pages.length - 1;
    return Scaffold(
      body: SafeArea(
        child: Column(children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(AppTheme.space4, AppTheme.space2, AppTheme.space2, 0),
            child: Row(children: [
              const Expanded(child: BrandMark()),
              TextButton(onPressed: () => context.go('/login'), child: const Text('Skip')),
            ]),
          ),
          Expanded(
            child: PageView.builder(
              controller: _controller,
              itemCount: _pages.length,
              onPageChanged: (i) => setState(() => _page = i),
              itemBuilder: (_, i) {
                final (icon, title, text) = _pages[i];
                return Padding(
                  padding: const EdgeInsets.all(AppTheme.space6),
                  child: Column(mainAxisAlignment: MainAxisAlignment.center, children: [
                    Container(
                      width: 220,
                      height: 220,
                      decoration: BoxDecoration(
                          color: theme.colorScheme.secondaryContainer, shape: BoxShape.circle),
                      child: Center(
                        child: Container(
                          width: 150,
                          height: 150,
                          decoration: BoxDecoration(
                            shape: BoxShape.circle,
                            gradient: LinearGradient(
                              colors: [theme.colorScheme.primary, Color.lerp(theme.colorScheme.primary, Colors.black, 0.3)!],
                              begin: Alignment.topLeft,
                              end: Alignment.bottomRight,
                            ),
                          ),
                          child: Icon(icon, size: 72, color: theme.colorScheme.onPrimary),
                        ),
                      ),
                    ),
                    const SizedBox(height: AppTheme.space6),
                    Text(title, style: theme.textTheme.headlineMedium, textAlign: TextAlign.center),
                    const SizedBox(height: AppTheme.space3),
                    Text(text,
                        style: theme.textTheme.bodyLarge?.copyWith(color: theme.colorScheme.onSurfaceVariant, height: 1.5),
                        textAlign: TextAlign.center),
                  ]),
                );
              },
            ),
          ),
          Row(mainAxisAlignment: MainAxisAlignment.center, children: [
            for (var i = 0; i < _pages.length; i++)
              AnimatedContainer(
                duration: const Duration(milliseconds: 200),
                margin: const EdgeInsets.all(4),
                width: i == _page ? 20 : 8,
                height: 8,
                decoration: BoxDecoration(
                  color: i == _page ? theme.colorScheme.primary : theme.colorScheme.outlineVariant,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
          ]),
          Padding(
            padding: const EdgeInsets.all(AppTheme.space5),
            child: Column(children: [
              FilledButton(
                onPressed: last
                    ? () => context.go('/register')
                    : () => _controller.nextPage(duration: const Duration(milliseconds: 250), curve: Curves.easeOut),
                child: Text(last ? 'Create an account' : 'Next'),
              ),
              const SizedBox(height: AppTheme.space2),
              TextButton(onPressed: () => context.go('/login'), child: const Text('I already have an account')),
            ]),
          ),
        ]),
      ),
    );
  }
}
