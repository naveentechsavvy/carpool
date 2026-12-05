import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';

import '../config/app_config.dart';

/// Map tiles used everywhere in the app: OpenStreetMap standard tiles (free, no API key).
class AppTileLayer extends StatelessWidget {
  const AppTileLayer({super.key});

  @override
  Widget build(BuildContext context) {
    return TileLayer(
      urlTemplate: AppConfig.tileUrl,
      userAgentPackageName: AppConfig.userAgentPackage,
      // Retina simulation would download 4x the tiles; normal tiles keep the map fast.
      retinaMode: false,
      maxNativeZoom: 19,
      // Keep nearby tiles loaded so panning feels instant.
      panBuffer: 1,
      keepBuffer: 3,
    );
  }
}

/// Required credit line for the map data.
class AppMapAttribution extends StatelessWidget {
  const AppMapAttribution({super.key});

  @override
  Widget build(BuildContext context) {
    return const RichAttributionWidget(
      showFlutterMapAttribution: false,
      attributions: [TextSourceAttribution('OpenStreetMap contributors')],
    );
  }
}
