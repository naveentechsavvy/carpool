/// Compares the number plate text read from a vehicle photo with the typed registration number.
///
/// Spaces, dashes and symbols are ignored, and characters OCR commonly confuses
/// (O/D/Q and 0, I/L and 1, Z and 2, S and 5, G and 6, B and 8) count as equal.
/// The backend uses the same rules (PlateMatcher.java) and re-checks what the app sends.
class PlateMatch {
  PlateMatch._();

  /// Upper-case letters and digits only.
  static String compact(String raw) => raw.toUpperCase().replaceAll(RegExp('[^A-Z0-9]'), '');

  static const _lookAlike = {'O': '0', 'D': '0', 'Q': '0', 'I': '1', 'L': '1', 'Z': '2', 'S': '5', 'G': '6', 'B': '8'};

  static String _canonical(String compact) => compact.split('').map((c) => _lookAlike[c] ?? c).join();

  /// Looks for [registration] in the photo's text pieces (whole text, then each block).
  /// Returns the plate text as read from the photo when found, otherwise null.
  static String? find(String registration, List<String> photoTexts) {
    final reg = _canonical(compact(registration));
    if (reg.length < 4) return null;
    for (final text in photoTexts) {
      final raw = compact(text);
      // compact() keeps one character per character, so an index in the canonical form is
      // also an index in the raw form: return what was actually printed on the plate.
      final i = _canonical(raw).indexOf(reg);
      if (i >= 0) return raw.substring(i, i + reg.length);
    }
    return null;
  }
}
