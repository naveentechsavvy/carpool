import 'dart:io' show Platform;

import 'package:google_mlkit_text_recognition/google_mlkit_text_recognition.dart';
import 'package:image_picker/image_picker.dart';

/// Android / iOS version: Google ML Kit text recognition, on the device (free, works offline).
class PlateReader {
  PlateReader._();

  static bool get available => Platform.isAndroid || Platform.isIOS;

  /// The photo's text: first everything joined (a plate can be split over two lines),
  /// then each text block on its own.
  static Future<List<String>> readText(XFile photo) async {
    if (!available) return const [];
    final recognizer = TextRecognizer(script: TextRecognitionScript.latin);
    try {
      final result = await recognizer.processImage(InputImage.fromFilePath(photo.path));
      return [
        result.blocks.expand((b) => b.lines).map((l) => l.text).join(' '),
        for (final b in result.blocks) b.lines.map((l) => l.text).join(' '),
      ];
    } finally {
      await recognizer.close();
    }
  }
}
