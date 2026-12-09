import 'package:image_picker/image_picker.dart';

/// Browser version: no on-device text recognition.
class PlateReader {
  PlateReader._();

  static bool get available => false;

  static Future<List<String>> readText(XFile photo) async => const [];
}
