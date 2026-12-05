import 'dart:async';
import 'dart:convert';

import 'package:stomp_dart_client/stomp_dart_client.dart';

import '../api/token_storage.dart';
import '../config/app_config.dart';

/// One STOMP connection per logged-in session. Chat messages and notifications arrive here
/// in real time; screens listen to the broadcast streams.
class RealtimeService {
  RealtimeService(this.tokens);

  final TokenStorage tokens;
  StompClient? _client;

  final _chat = StreamController<Map<String, dynamic>>.broadcast();
  final _notifications = StreamController<Map<String, dynamic>>.broadcast();
  final _errors = StreamController<String>.broadcast();

  Stream<Map<String, dynamic>> get chatMessages => _chat.stream;

  Stream<Map<String, dynamic>> get notifications => _notifications.stream;

  Stream<String> get errors => _errors.stream;

  bool get connected => _client?.connected ?? false;

  void connect() {
    if (_client != null || tokens.accessToken == null) return;
    _client = StompClient(
      config: StompConfig(
        url: AppConfig.webSocketUrl,
        reconnectDelay: const Duration(seconds: 5),
        heartbeatIncoming: const Duration(seconds: 10),
        heartbeatOutgoing: const Duration(seconds: 10),
        stompConnectHeaders: {'Authorization': 'Bearer ${tokens.accessToken}'},
        onConnect: _onConnect,
        onWebSocketError: (_) {},
        // The server refuses CONNECT with an expired token: rebuild the client with the
        // current (refreshed) token instead of retrying with the old one forever.
        onStompError: (_) => _scheduleRebuild(),
      ),
    );
    _client!.activate();
  }

  Timer? _rebuild;

  void _scheduleRebuild() {
    _rebuild?.cancel();
    _rebuild = Timer(const Duration(seconds: 5), reconnect);
  }

  void _onConnect(StompFrame frame) {
    _client?.subscribe(destination: '/user/queue/chat', callback: (f) => _emit(_chat, f));
    _client?.subscribe(destination: '/user/queue/notifications', callback: (f) => _emit(_notifications, f));
    _client?.subscribe(
        destination: '/user/queue/errors',
        callback: (f) {
          final body = f.body == null ? null : jsonDecode(f.body!);
          _errors.add(body is Map ? '${body['message']}' : 'Message could not be sent');
        });
  }

  void _emit(StreamController<Map<String, dynamic>> sink, StompFrame f) {
    if (f.body == null) return;
    final decoded = jsonDecode(f.body!);
    if (decoded is Map<String, dynamic>) sink.add(decoded);
  }

  /// Sends a chat message over the socket. Returns false when not connected (caller uses REST instead).
  bool sendChat(String bookingId, String body) {
    if (!connected) return false;
    _client!.send(destination: '/app/chat/$bookingId', body: jsonEncode({'body': body}));
    return true;
  }

  /// Reconnects with the current token (after login or token refresh).
  void reconnect() {
    disconnect();
    connect();
  }

  void disconnect() {
    _rebuild?.cancel();
    _client?.deactivate();
    _client = null;
  }
}
