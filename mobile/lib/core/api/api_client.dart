import 'dart:async';

import 'package:dio/dio.dart';

import '../config/app_config.dart';
import 'api_exception.dart';
import 'token_storage.dart';

/// HTTP client for the backend. Adds the access token to every request and, when the server
/// answers 401, refreshes the token once (shared by concurrent requests) and retries.
class ApiClient {
  ApiClient(this.tokens, {required this.onSessionExpired}) {
    dio = Dio(BaseOptions(
      baseUrl: AppConfig.apiBaseUrl,
      connectTimeout: const Duration(seconds: 10),
      receiveTimeout: const Duration(seconds: 30),
      headers: {'Accept': 'application/json'},
    ));
    dio.interceptors.add(InterceptorsWrapper(
      onRequest: (options, handler) {
        final token = tokens.accessToken;
        if (token != null && options.extra['noAuth'] != true) {
          options.headers['Authorization'] = 'Bearer $token';
        }
        handler.next(options);
      },
      onError: (error, handler) async {
        final req = error.requestOptions;
        final isAuthCall = req.path.startsWith('/api/v1/auth/');
        if (error.response?.statusCode == 401 && !isAuthCall && req.extra['retried'] != true && tokens.hasSession) {
          final ok = await _refresh();
          if (ok) {
            req.extra['retried'] = true;
            req.headers['Authorization'] = 'Bearer ${tokens.accessToken}';
            try {
              return handler.resolve(await dio.fetch(req));
            } on DioException catch (e) {
              return handler.next(e);
            }
          }
          onSessionExpired();
        }
        handler.next(error);
      },
    ));
  }

  final TokenStorage tokens;
  final void Function() onSessionExpired;
  late final Dio dio;
  Completer<bool>? _refreshing;

  Future<bool> _refresh() async {
    if (_refreshing != null) return _refreshing!.future;
    final completer = Completer<bool>();
    _refreshing = completer;
    try {
      final res = await Dio(BaseOptions(baseUrl: AppConfig.apiBaseUrl))
          .post('/api/v1/auth/refresh', data: {'refreshToken': tokens.refreshToken});
      await tokens.save(res.data['accessToken'] as String, res.data['refreshToken'] as String);
      completer.complete(true);
    } catch (_) {
      await tokens.clear();
      completer.complete(false);
    } finally {
      _refreshing = null;
    }
    return completer.future;
  }

  Future<dynamic> get(String path, {Map<String, dynamic>? query}) =>
      _wrap(() => dio.get(path, queryParameters: _clean(query)));

  Future<dynamic> post(String path, {Object? body, bool auth = true}) =>
      _wrap(() => dio.post(path, data: body, options: Options(extra: {'noAuth': !auth})));

  Future<dynamic> put(String path, {Object? body}) => _wrap(() => dio.put(path, data: body));

  Future<dynamic> patch(String path, {Object? body}) => _wrap(() => dio.patch(path, data: body));

  Future<dynamic> delete(String path, {Object? body}) => _wrap(() => dio.delete(path, data: body));

  Future<dynamic> _wrap(Future<Response<dynamic>> Function() call) async {
    try {
      final res = await call();
      return res.data;
    } catch (e) {
      throw ApiException.from(e);
    }
  }

  static Map<String, dynamic>? _clean(Map<String, dynamic>? q) {
    if (q == null) return null;
    return Map.fromEntries(q.entries.where((e) => e.value != null));
  }

  /// Authorization headers for widgets that load images from the API.
  Map<String, String> get authHeaders =>
      tokens.accessToken == null ? {} : {'Authorization': 'Bearer ${tokens.accessToken}'};
}
