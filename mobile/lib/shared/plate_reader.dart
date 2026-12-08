/// Reads the text (number plate) in a vehicle photo on the device with Google ML Kit.
/// ML Kit runs on Android and iOS only; in the browser [PlateReader.available] is false
/// and the photo is checked by an admin only.
library;

export 'plate_reader_stub.dart' if (dart.library.io) 'plate_reader_mlkit.dart';
