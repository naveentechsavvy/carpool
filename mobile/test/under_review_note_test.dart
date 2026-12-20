import 'package:carpooling_app/shared/widgets.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets('under-review note says we will notify, and promises no waiting time', (tester) async {
    await tester.pumpWidget(const MaterialApp(
      home: Scaffold(body: UnderReviewNote(what: 'driving licence', footnote: 'Submitting again replaces it.')),
    ));

    expect(find.text('Under review'), findsOneWidget);
    expect(find.textContaining('checking your driving licence'), findsOneWidget);
    expect(find.textContaining('notification'), findsOneWidget);
    expect(find.textContaining('book rides as a passenger'), findsOneWidget);
    expect(find.text('Submitting again replaces it.'), findsOneWidget);
    // A person reviews it, so no time is promised.
    expect(find.textContaining(RegExp(r'\d+\s*(h|hour|day|min)', caseSensitive: false)), findsNothing);
  });
}
