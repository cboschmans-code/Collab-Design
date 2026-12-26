package com.schippernaasttilde.collab.messaging;

import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/**
 * Writes STOMP frames itself, to see exactly what a browser would: ERROR frames and close codes.
 */
class StompClient implements WebSocket.Listener, AutoCloseable {

  record Frame(String command, String destination, String message, String body) {

    String type() {
      return JsonPath.read(body, "$.type");
    }

    <T> T read(String path) {
      return JsonPath.read(body, path);
    }
  }

  private final List<Frame> frames = new CopyOnWriteArrayList<>();
  private final StringBuilder partial = new StringBuilder();
  private volatile int closeCode;
  private WebSocket socket;
  private int subscriptions;

  static StompClient open(int port) throws Exception {
    return open(port, null);
  }

  static StompClient open(int port, String origin) throws Exception {
    var client = new StompClient();
    var builder = HttpClient.newHttpClient().newWebSocketBuilder();
    if (origin != null) {
      builder.header("Origin", origin);
    }
    client.socket =
        builder
            .buildAsync(URI.create("ws://localhost:" + port + "/ws/chat"), client)
            .get(10, TimeUnit.SECONDS);
    return client;
  }

  static StompClient connect(int port, String token) throws Exception {
    var client = open(port);
    client.frame("CONNECT", "", "Authorization:Bearer " + token);
    await().until(() -> client.frames.stream().anyMatch(it -> it.command().equals("CONNECTED")));
    client.subscribe("/user/queue/acks");
    client.subscribe("/user/queue/events");
    return client;
  }

  void frame(String command, String body, String... headers) throws Exception {
    var frame = command + "\naccept-version:1.2\nheart-beat:0,0\n";
    for (var it : headers) {
      frame += it + "\n";
    }
    socket.sendText(frame + "\n" + body + "\0", true).get(10, TimeUnit.SECONDS);
  }

  String subscribe(String destination) throws Exception {
    var id = "s" + subscriptions++;
    frame("SUBSCRIBE", "", "id:" + id, "destination:" + destination);
    return id;
  }

  void send(String destination, String body) throws Exception {
    frame("SEND", body, "destination:" + destination, "content-type:application/json");
  }

  /** Every event of this type so far, from the topics or from the user's own queue. */
  List<Frame> events(String type) {
    return frames.stream()
        .filter(it -> it.command().equals("MESSAGE") && !it.destination().endsWith("/acks"))
        .filter(it -> it.type().equals(type))
        .toList();
  }

  Frame event(String type) {
    return events(type, 1).getLast();
  }

  List<Frame> events(String type, int count) {
    await("event " + type).atMost(Duration.ofSeconds(5)).until(() -> events(type).size() >= count);
    return events(type);
  }

  List<Frame> acks(int count) {
    await("acks").atMost(Duration.ofSeconds(10)).until(() -> acks().size() >= count);
    return acks();
  }

  private List<Frame> acks() {
    return frames.stream()
        .filter(it -> it.command().equals("MESSAGE") && it.destination().endsWith("/acks"))
        .toList();
  }

  /** The message of the ERROR frame that ended the connection. */
  String error() {
    closeCode();
    return frames.stream()
        .filter(it -> it.command().equals("ERROR"))
        .map(Frame::message)
        .findFirst()
        .orElse(null);
  }

  int closeCode() {
    await("close").atMost(Duration.ofSeconds(10)).until(() -> closeCode != 0);
    return closeCode;
  }

  boolean isOpen() {
    return closeCode == 0;
  }

  @Override
  public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
    partial.append(data);
    if (last) {
      for (var it : partial.toString().split("\0")) {
        if (!it.isBlank()) {
          frames.add(parse(it.stripLeading()));
        }
      }
      partial.setLength(0);
    }
    socket.request(1);
    return null;
  }

  private static Frame parse(String text) {
    var end = text.indexOf("\n\n");
    var lines = text.substring(0, end).split("\n");
    return new Frame(
        lines[0], header(lines, "destination"), header(lines, "message"), text.substring(end + 2));
  }

  private static String header(String[] lines, String name) {
    for (var it : lines) {
      if (it.startsWith(name + ":")) {
        return it.substring(name.length() + 1).strip();
      }
    }
    return "";
  }

  @Override
  public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
    closeCode = code;
    return null;
  }

  @Override
  public void onError(WebSocket socket, Throwable error) {
    closeCode = 1006;
  }

  @Override
  public void close() {
    socket.abort();
  }
}
