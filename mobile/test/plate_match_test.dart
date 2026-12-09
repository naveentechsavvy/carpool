import 'package:carpooling_app/shared/plate_match.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('finds the typed number in the photo text, ignoring spacing and OCR look-alikes', () {
    expect(PlateMatch.find('KA01AB1234', ['IND', 'KA 01 AB 1234']), 'KA01AB1234');
    expect(PlateMatch.find('KA01AB1234', ['IND KA-01-AB-1234 HONDA']), 'KA01AB1234');
    // ML Kit read O for 0 and 8 for B: still a match, and we report what was printed.
    expect(PlateMatch.find('ka01ab1234', ['KAO1A81234']), 'KAO1A81234');
    // Plate split over two lines: the joined text (first entry) still contains it.
    expect(PlateMatch.find('KA01AB1234', ['KA01 AB1234', 'KA01', 'AB1234']), 'KA01AB1234');
  });

  test('no match for a different number or no text', () {
    expect(PlateMatch.find('KA01AB1234', ['KA01AB1235']), isNull);
    expect(PlateMatch.find('KA01AB1234', ['MH12XY9876']), isNull);
    expect(PlateMatch.find('KA01AB1234', const []), isNull);
    expect(PlateMatch.find('', ['KA01AB1234']), isNull);
  });
}
