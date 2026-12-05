import 'package:carpooling_app/data/models.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test('DriverPlan reads the plan status from the API', () {
    final p = DriverPlan({
      'freeRides': 25, 'completedRides': 25, 'freeRidesLeft': 0, 'subscribed': false,
      'subscriptionEndsAt': null, 'commissionPercentNow': 10, 'commissionPercent': 10,
      'priceMonthly': 99, 'priceYearly': 999.00, 'paymentsEnabled': false,
      'pendingAmount': 270.5, 'paidOutAmount': 0, 'totalEarned': 270.5,
      'payoutUpiId': null, 'payoutAccountName': null,
    });
    expect(p.onFreeRides, isFalse);
    expect(p.commissionPercentNow, 10);
    expect(p.priceYearly, 999);
    expect(DriverPlan.pct(p.commissionPercent), '10');
    expect(DriverPlan.pct(12.5), '12.5');
    expect(p.pendingAmount, 270.5);
    expect(p.bonusRides, 0);
  });

  test('ReferralSummary reads the code, friends and earned rides', () {
    final s = ReferralSummary({
      'code': 'K7M2QX', 'bonusRidesPerFriend': 10, 'invited': 2, 'rewarded': 1, 'bonusRidesEarned': 10,
      'referredBy': null, 'referredByStatus': null, 'canApplyCode': true,
      'friends': [
        {'friend': {'id': 'a', 'fullName': 'Asha', 'photoUrl': null, 'ratingAvg': 0, 'ratingCount': 0, 'verifiedDriver': false},
         'status': 'REWARDED', 'ridesEarned': 10, 'joinedAt': '2026-12-01T10:00:00Z'},
      ],
    });
    expect(s.code, 'K7M2QX');
    expect(s.friends.single.friend!.fullName, 'Asha');
    expect(s.friends.single.ridesEarned, 10);
    expect(s.referredBy, isNull);
  });
}