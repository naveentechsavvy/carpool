import 'package:dio/dio.dart';

/// An error from the API, carrying the server's stable error code and readable message.
class ApiException implements Exception {
  ApiException(this.message, {this.code, this.status, this.fieldErrors = const {}});

  final String message;
  final String? code;
  final int? status;
  final Map<String, String> fieldErrors;

  factory ApiException.from(Object error) {
    if (error is ApiException) return error;
    if (error is DioException) {
      final data = error.response?.data;
      if (data is Map) {
        final fields = <String, String>{};
        final raw = data['fieldErrors'];
        if (raw is Map) {
          raw.forEach((k, v) => fields['$k'] = '$v');
        }
        final first = fields.isNotEmpty ? ' (${fields.entries.first.key}: ${fields.entries.first.value})' : '';
        return ApiException('${data['message'] ?? 'Request failed'}$first',
            code: data['code'] as String?, status: error.response?.statusCode, fieldErrors: fields);
      }
      switch (error.type) {
        case DioExceptionType.connectionError:
        case DioExceptionType.connectionTimeout:
        case DioExceptionType.receiveTimeout:
        case DioExceptionType.sendTimeout:
          return ApiException('Cannot reach the server. Check your internet connection.', code: 'NETWORK');
        default:
          return ApiException('Something went wrong (${error.response?.statusCode ?? 'no response'}).',
              status: error.response?.statusCode);
      }
    }
    return ApiException('Something went wrong. Please try again.');
  }

  @override
  String toString() => message;
}
