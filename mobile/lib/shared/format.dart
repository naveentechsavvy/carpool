import 'package:intl/intl.dart';

/// Consistent formatting of money, distances, durations and dates across the app.
class Fmt {
  Fmt._();

  static final _money = NumberFormat.currency(locale: 'en_IN', symbol: '₹', decimalDigits: 0);
  static final _money2 = NumberFormat.currency(locale: 'en_IN', symbol: '₹', decimalDigits: 2);

  static String money(double v) => v == v.roundToDouble() ? _money.format(v) : _money2.format(v);

  static String distance(num? metres) {
    if (metres == null) return '—';
    if (metres < 1000) return '${metres.round()} m';
    return '${(metres / 1000).toStringAsFixed(metres < 10000 ? 1 : 0)} km';
  }

  static String duration(int? seconds) {
    if (seconds == null) return '—';
    final m = (seconds / 60).round();
    if (m < 60) return '$m min';
    return '${m ~/ 60} h ${m % 60} min';
  }

  static String dateTime(DateTime? d) => d == null ? '—' : DateFormat('EEE d MMM, h:mm a').format(d);

  static String date(DateTime? d) => d == null ? '—' : DateFormat('EEE d MMM yyyy').format(d);

  static String monthYear(DateTime? d) => d == null ? '—' : DateFormat('MMM yyyy').format(d);

  static String time(DateTime? d) => d == null ? '—' : DateFormat('h:mm a').format(d);

  static String relative(DateTime? d) {
    if (d == null) return '';
    final diff = DateTime.now().difference(d);
    if (diff.inMinutes < 1) return 'now';
    if (diff.inMinutes < 60) return '${diff.inMinutes}m';
    if (diff.inHours < 24) return '${diff.inHours}h';
    if (diff.inDays < 7) return '${diff.inDays}d';
    return DateFormat('d MMM').format(d);
  }

  static String status(String s) => s.isEmpty ? s : s[0] + s.substring(1).toLowerCase().replaceAll('_', ' ');
}
