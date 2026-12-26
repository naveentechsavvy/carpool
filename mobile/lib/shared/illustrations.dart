import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../core/theme/brand_config.dart';

// Artwork taken from the drivind.com website: dashed saffron routes, roads with a car and a bike,
// and the live trip map. Drawn in code so it stays sharp at every size and follows the brand colours.
// With "remove animations" turned on in the phone's settings, every picture shows a still frame.

const _saffron = Color(0xFFF59E0B);
const _gold = Color(0xFFFCD34D);
const _sand = Color(0xFFFDE68A);
const _mint = Color(0xFF96CFC6);
const _deepTeal = Color(0xFF115E59);
const _night = Color(0xFF0B3B37);
const _coral = Color(0xFFF28B82);
const _sos = Color(0xFFEF4444);
const _startDot = Color(0xFF2DD4BF);

/// Rebuilds [builder] with a value that runs from 0 to 1 and starts again, or a fixed [still] value
/// when animations are turned off.
class _Looping extends StatefulWidget {
  const _Looping({required this.duration, required this.still, required this.builder});

  final Duration duration;
  final double still;
  final Widget Function(BuildContext context, double t) builder;

  @override
  State<_Looping> createState() => _LoopingState();
}

class _LoopingState extends State<_Looping> with SingleTickerProviderStateMixin {
  late final AnimationController _c = AnimationController(vsync: this, duration: widget.duration);

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (MediaQuery.disableAnimationsOf(context)) {
      _c.stop();
    } else if (!_c.isAnimating) {
      _c.repeat();
    }
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    if (MediaQuery.disableAnimationsOf(context)) return widget.builder(context, widget.still);
    return AnimatedBuilder(animation: _c, builder: (context, _) => widget.builder(context, _c.value));
  }
}

/// Draws [path] as dashes.
void _dashed(Canvas canvas, Path path, Paint paint, double dash, double gap) {
  for (final m in path.computeMetrics()) {
    var d = 0.0;
    while (d < m.length) {
      canvas.drawPath(m.extractPath(d, math.min(d + dash, m.length)), paint);
      d += dash + gap;
    }
  }
}

Paint _stroke(Color c, double w, {StrokeCap cap = StrokeCap.round}) => Paint()
  ..color = c
  ..style = PaintingStyle.stroke
  ..strokeWidth = w
  ..strokeCap = cap;

Paint _fill(Color c) => Paint()..color = c;

void _label(Canvas canvas, String text, Offset at, double size, {Color color = Colors.white}) {
  final tp = TextPainter(
    text: TextSpan(
      text: text,
      style: TextStyle(color: color, fontSize: size, fontWeight: FontWeight.w800, fontFamily: BrandConfig.fontFamily),
    ),
    textDirection: TextDirection.ltr,
  )..layout();
  tp.paint(canvas, at);
}

/// A pulsing ring that grows and fades, [t] from 0 to 1.
void _pulse(Canvas canvas, Offset c, Color color, double r, double t) {
  canvas.drawCircle(c, r * (1.2 + 1.3 * t), _fill(color.withValues(alpha: 0.4 * (1 - t))));
  canvas.drawCircle(c, r, _fill(color));
}

/// Rounded picture frame with a fixed shape (400 x 230), used on the welcome slides.
class _ArtFrame extends StatelessWidget {
  const _ArtFrame({required this.color, required this.child});

  final Color color;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 420),
        child: AspectRatio(
          aspectRatio: 400 / 230,
          child: ClipRRect(
            borderRadius: BorderRadius.circular(24),
            child: ColoredBox(color: color, child: child),
          ),
        ),
      ),
    );
  }
}

// ---------------------------------------------------------------- welcome slide 1: matched by route

/// The website's "matched by route" map: a driver's road with your pickup and drop on it.
class RouteMatchArt extends StatelessWidget {
  const RouteMatchArt({super.key});

  @override
  Widget build(BuildContext context) {
    return _ArtFrame(
      color: BrandConfig.primary,
      child: _Looping(
        duration: const Duration(seconds: 7),
        still: 0.55,
        builder: (_, t) => CustomPaint(painter: _RouteMatchPainter(t), size: Size.infinite),
      ),
    );
  }
}

class _RouteMatchPainter extends CustomPainter {
  _RouteMatchPainter(this.t);

  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 400, size.height / 230);
    final grid = _stroke(Colors.white.withValues(alpha: 0.07), 1, cap: StrokeCap.butt);
    for (double x = 20; x < 400; x += 20) {
      canvas.drawLine(Offset(x, 0), Offset(x, 230), grid);
    }
    for (double y = 20; y < 230; y += 20) {
      canvas.drawLine(Offset(0, y), Offset(400, y), grid);
    }

    final road = Path()
      ..moveTo(24, 190)
      ..cubicTo(90, 190, 110, 90, 190, 100)
      ..cubicTo(270, 110, 310, 170, 376, 52);
    canvas.drawPath(road, _stroke(_deepTeal, 22));
    _dashed(canvas, road, _stroke(_saffron, 4), 12, 9);
    canvas.drawCircle(const Offset(24, 190), 10, _fill(_mint));
    canvas.drawCircle(const Offset(376, 52), 10, _fill(_mint));

    final m = road.computeMetrics().first;
    final pickup = m.getTangentForOffset(m.length * 0.36)!.position;
    final drop = m.getTangentForOffset(m.length * 0.74)!.position;
    _pulse(canvas, pickup, _saffron, 9, (t * 2) % 1);
    _pulse(canvas, drop, _coral, 9, (t * 2 + 0.5) % 1);
    _label(canvas, 'Your pickup', pickup + const Offset(-52, -44), 17);
    _label(canvas, 'Your drop', drop + const Offset(-40, 22), 17);

    final rider = m.getTangentForOffset(m.length * t)!.position;
    canvas.drawCircle(rider, 12, _fill(_gold.withValues(alpha: 0.35)));
    canvas.drawCircle(rider, 7, _fill(Colors.white));
    canvas.drawCircle(rider, 7, _stroke(_saffron, 3));
  }

  @override
  bool shouldRepaint(_RouteMatchPainter old) => old.t != t;
}

// ---------------------------------------------------------------- welcome slide 2: road with car and bike

/// The website's dashed road with a car driving past a two-wheeler, and a "seats free" tag.
class SharedRoadArt extends StatelessWidget {
  const SharedRoadArt({super.key});

  @override
  Widget build(BuildContext context) {
    return _ArtFrame(
      color: BrandConfig.primary,
      child: LayoutBuilder(
        builder: (context, box) {
          final s = box.maxWidth / 400;
          return _Looping(
            duration: const Duration(seconds: 6),
            still: 0.45,
            builder: (context, t) => Stack(
              clipBehavior: Clip.hardEdge,
              children: [
                Positioned.fill(child: CustomPaint(painter: _SharedRoadPainter())),
                Positioned(
                  left: 54 * s,
                  top: 28 * s,
                  child: Container(
                    padding: EdgeInsets.symmetric(horizontal: 12 * s, vertical: 7 * s),
                    decoration: BoxDecoration(color: Colors.white, borderRadius: BorderRadius.circular(12 * s)),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          '2 seats free',
                          style: TextStyle(
                            fontSize: 14 * s,
                            fontWeight: FontWeight.w800,
                            color: BrandConfig.primaryDark,
                          ),
                        ),
                        Text(
                          '₹90 / seat',
                          style: TextStyle(fontSize: 14 * s, fontWeight: FontWeight.w800, color: BrandConfig.warning),
                        ),
                      ],
                    ),
                  ),
                ),
                // The bike and the car drive along the road half a loop apart, so they never overlap.
                Positioned(
                  left: (-90 + ((t + 0.5) % 1) * 490) * s,
                  bottom: 30 * s,
                  child: Icon(Icons.two_wheeler_rounded, size: 58 * s, color: _sand),
                ),
                Positioned(
                  left: (-90 + t * 490) * s,
                  bottom: 26 * s,
                  child: Icon(Icons.directions_car_filled_rounded, size: 74 * s, color: _saffron),
                ),
              ],
            ),
          );
        },
      ),
    );
  }
}

class _SharedRoadPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 400, size.height / 230);
    final sky = Path()
      ..moveTo(-20, 130)
      ..cubicTo(80, 70, 160, 130, 250, 86)
      ..cubicTo(330, 48, 380, 50, 420, 66);
    _dashed(canvas, sky, _stroke(_saffron.withValues(alpha: 0.55), 3), 14, 12);
    canvas.drawCircle(const Offset(250, 86), 16, _fill(_saffron.withValues(alpha: 0.2)));
    canvas.drawCircle(const Offset(250, 86), 7, _fill(_saffron));

    canvas.drawRect(const Rect.fromLTWH(0, 176, 400, 38), _fill(_night));
    _dashed(
      canvas,
      Path()
        ..moveTo(0, 195)
        ..lineTo(400, 195),
      _stroke(_saffron, 3, cap: StrokeCap.butt),
      16,
      12,
    );
  }

  @override
  bool shouldRepaint(_SharedRoadPainter old) => false;
}

// ---------------------------------------------------------------- welcome slide 3: live trip map

/// The website's live trip map: a car moving along the route, the destination and the SOS button.
class SafetyMapArt extends StatelessWidget {
  const SafetyMapArt({super.key});

  @override
  Widget build(BuildContext context) {
    return _ArtFrame(
      color: _night,
      child: _Looping(
        duration: const Duration(seconds: 9),
        still: 0.6,
        builder: (_, t) => CustomPaint(painter: _SafetyMapPainter(t), size: Size.infinite),
      ),
    );
  }
}

class _SafetyMapPainter extends CustomPainter {
  _SafetyMapPainter(this.t);

  final double t;

  @override
  void paint(Canvas canvas, Size size) {
    canvas.scale(size.width / 360, size.height / 207);
    final streets = _stroke(Colors.white.withValues(alpha: 0.07), 10);
    for (final y in [44.0, 126.0]) {
      canvas.drawLine(Offset(-10, y), Offset(370, y), streets);
    }
    for (final x in [60.0, 180.0, 300.0]) {
      canvas.drawLine(Offset(x, -10), Offset(x, 220), streets);
    }
    canvas.drawPath(
      Path()
        ..moveTo(-10, 185)
        ..lineTo(120, 90)
        ..lineTo(260, 72)
        ..lineTo(370, 28),
      streets,
    );

    final route = Path()
      ..moveTo(40, 170)
      ..cubicTo(90, 170, 100, 118, 150, 112)
      ..cubicTo(200, 106, 230, 128, 260, 90)
      ..cubicTo(290, 52, 300, 48, 324, 42);
    final m = route.computeMetrics().first;
    final p = math.min(t / 0.85, 1.0);
    _dashed(canvas, route, _stroke(_saffron, 5), 0.1, 12);
    canvas.drawPath(m.extractPath(0, m.length * p), _stroke(_saffron, 5));

    canvas.drawCircle(const Offset(40, 170), 8, _fill(_startDot));
    canvas.drawCircle(const Offset(40, 170), 8, _stroke(Colors.white, 3));
    canvas.drawCircle(const Offset(324, 42), 16, _fill(_saffron.withValues(alpha: 0.25)));
    canvas.drawCircle(const Offset(324, 42), 8, _fill(_saffron));
    canvas.drawCircle(const Offset(324, 42), 8, _stroke(Colors.white, 3));

    final car = m.getTangentForOffset(m.length * p)!;
    canvas.save();
    canvas.translate(car.position.dx, car.position.dy);
    canvas.rotate(-car.angle);
    canvas.drawRRect(
      RRect.fromRectAndRadius(const Rect.fromLTWH(-11, -6, 22, 12), const Radius.circular(4)),
      _fill(Colors.white),
    );
    canvas.drawRRect(
      RRect.fromRectAndRadius(const Rect.fromLTWH(2, -4.5, 5, 9), const Radius.circular(1.5)),
      _fill(_deepTeal),
    );
    canvas.restore();

    canvas.drawRRect(
      RRect.fromRectAndRadius(const Rect.fromLTWH(16, 14, 70, 24), const Radius.circular(12)),
      _fill(Colors.white.withValues(alpha: 0.1)),
    );
    canvas.drawCircle(const Offset(30, 26), 4, _fill(const Color(0xFFF87171)));
    _label(canvas, 'LIVE', const Offset(40, 18), 12, color: const Color(0xFFF87171));

    const sos = Offset(312, 166);
    final beat = (t * 3) % 1;
    canvas.drawCircle(sos, 20 + 10 * beat, _fill(_sos.withValues(alpha: 0.35 * (1 - beat))));
    canvas.drawCircle(sos, 20, _fill(_sos));
    _label(canvas, 'SOS', sos + const Offset(-14, -9), 13);
  }

  @override
  bool shouldRepaint(_SafetyMapPainter old) => old.t != t;
}

// ---------------------------------------------------------------- home header decoration

/// Faint dashed routes with two stop pins, drawn behind the home screen greeting.
class HeaderRoutePainter extends CustomPainter {
  const HeaderRoutePainter();

  @override
  void paint(Canvas canvas, Size size) {
    // Kept low and to the right, clear of the greeting text and the notification bell.
    final w = size.width, h = size.height;
    final main = Path()
      ..moveTo(-20, h * 1.0)
      ..cubicTo(w * 0.2, h * 0.9, w * 0.38, h * 1.0, w * 0.55, h * 0.93)
      ..cubicTo(w * 0.66, h * 0.88, w * 0.7, h * 0.64, w * 0.78, h * 0.62)
      ..cubicTo(w * 0.86, h * 0.6, w * 0.92, h * 0.8, w + 20, h * 0.8);
    _dashed(canvas, main, _stroke(_saffron.withValues(alpha: 0.5), 2.5), 10, 9);
    final faint = Path()
      ..moveTo(w * 0.35, h + 6)
      ..cubicTo(w * 0.55, h * 0.97, w * 0.75, h * 0.95, w + 20, h * 0.82);
    _dashed(canvas, faint, _stroke(_mint.withValues(alpha: 0.28), 2), 5, 8);
    for (final c in [Offset(w * 0.55, h * 0.93), Offset(w * 0.78, h * 0.62)]) {
      canvas.drawCircle(c, 11, _fill(_saffron.withValues(alpha: 0.2)));
      canvas.drawCircle(c, 4.5, _fill(_saffron));
    }
  }

  @override
  bool shouldRepaint(HeaderRoutePainter old) => false;
}

// ---------------------------------------------------------------- empty screens

/// A small road scene with [icon] in a tile on top, used when a list has nothing to show yet.
class EmptyRoadArt extends StatelessWidget {
  const EmptyRoadArt({super.key, required this.icon});

  final IconData icon;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return ExcludeSemantics(
      child: SizedBox(
        width: 200,
        height: 116,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(22),
          child: Stack(
            children: [
              Positioned.fill(
                child: CustomPaint(painter: _EmptyRoadPainter(scheme.primaryContainer.withValues(alpha: 0.5))),
              ),
              Align(
                alignment: const Alignment(0, -0.05),
                child: Container(
                  width: 52,
                  height: 46,
                  decoration: BoxDecoration(color: scheme.primary, borderRadius: BorderRadius.circular(14)),
                  child: Icon(icon, size: 27, color: scheme.onPrimary),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _EmptyRoadPainter extends CustomPainter {
  _EmptyRoadPainter(this.background);

  final Color background;

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width, h = size.height;
    canvas.drawRect(Offset.zero & size, _fill(background));
    final sky = Path()
      ..moveTo(-10, h * 0.48)
      ..cubicTo(w * 0.25, h * 0.22, w * 0.5, h * 0.58, w * 0.74, h * 0.3)
      ..cubicTo(w * 0.85, h * 0.18, w * 0.95, h * 0.24, w + 10, h * 0.3);
    _dashed(canvas, sky, _stroke(_saffron.withValues(alpha: 0.6), 2.5), 9, 8);
    final pin = Offset(w * 0.74, h * 0.3);
    canvas.drawCircle(pin, 10, _fill(_saffron.withValues(alpha: 0.2)));
    canvas.drawCircle(pin, 4.5, _fill(_saffron));

    final roadTop = h - 42;
    canvas.drawRect(Rect.fromLTWH(0, roadTop, w, 26), _fill(_night));
    _dashed(
      canvas,
      Path()
        ..moveTo(0, roadTop + 13)
        ..lineTo(w, roadTop + 13),
      _stroke(_saffron, 2.5, cap: StrokeCap.butt),
      12,
      9,
    );
  }

  @override
  bool shouldRepaint(_EmptyRoadPainter old) => old.background != background;
}

// ---------------------------------------------------------------- Ashoka Chakra

/// The navy 24-spoke wheel from the national flag, used in the "N" of DriVIND.
class AshokaChakraPainter extends CustomPainter {
  const AshokaChakraPainter();

  static const navy = Color(0xFF000080);

  @override
  void paint(Canvas canvas, Size size) {
    final r = size.shortestSide / 2;
    final c = size.center(Offset.zero);
    canvas.drawCircle(c, r * 0.88, _stroke(navy, r * 0.18));
    final spoke = _stroke(navy, r * 0.08, cap: StrokeCap.butt);
    for (var i = 0; i < 24; i++) {
      final a = i * math.pi / 12;
      canvas.drawLine(c, c + Offset(math.cos(a), math.sin(a)) * r * 0.8, spoke);
    }
    canvas.drawCircle(c, r * 0.18, _fill(navy));
  }

  @override
  bool shouldRepaint(AshokaChakraPainter old) => false;
}
