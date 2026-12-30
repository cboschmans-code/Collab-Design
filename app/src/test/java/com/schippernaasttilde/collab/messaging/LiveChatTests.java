package com.schippernaasttilde.collab.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.CollabApplication;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackPresence;
import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Two instances of the app that share PostgreSQL and Redis, with a client on each. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "management.server.port=0",
      "CHAT_SEND_RATE=1000",
      "CHAT_WS_MAX_SESSIONS_PER_USER=3"
    })
@PostgresTest
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LiveChatTests {

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  static final class AdjustableClock extends Clock {
    volatile Duration ahead = Duration.ZERO;

    @Override
    public Instant instant() {
      return Instant.now().plus(ahead);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Time {
    @Bean
    @Primary
    AdjustableClock adjustableClock() {
      return new AdjustableClock();
    }
  }

  private static ConfigurableApplicationContext second;

  @LocalServerPort int port;
  @Autowired ApplicationContext first;
  @Autowired AdjustableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired TrackPresence presence;

  private final HttpClient http = HttpClient.newHttpClient();
  private int otherPort;
  private UUID workspace;
  private UUID ada;
  private UUID grace;
  private UUID channel;

  @BeforeEach
  void prepare() throws Exception {
    if (second == null) {
      second = startSecond();
    }
    otherPort = second.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
    workspace = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', :slug, :id, now())
            """)
        .param("id", workspace)
        .param("slug", "w-" + workspace)
        .update();
    ada = member();
    grace = member();
    channel = channel("team", "PRIVATE", grace);
  }

  private ConfigurableApplicationContext startSecond() {
    var environment = first.getEnvironment();
    var names =
        List.of(
            "REDIS_SENTINELS",
            "REDIS_MASTER",
            "KAFKA_BOOTSTRAP",
            "SCHEMA_REGISTRY_URL",
            "S3_ENDPOINT",
            "S3_REGION",
            "S3_ACCESS_KEY",
            "S3_SECRET_KEY",
            "COLLAB_PUBLIC_URL",
            "JWT_SIGNING_KEYS",
            "SESSION_ENCRYPTION_KEY",
            "OIDC_ISSUER",
            "OIDC_CLIENT_ID",
            "OIDC_CLIENT_SECRET",
            "SYNC_CLIENT_ID",
            "SYNC_CLIENT_SECRET_HASH",
            "CHAT_SEND_RATE");
    var arguments =
        new java.util.ArrayList<>(List.of("--server.port=0", "--management.server.port=0"));
    names.forEach(it -> arguments.add("--" + it + "=" + environment.getProperty(it)));
    return new SpringApplicationBuilder(CollabApplication.class)
        .initializers(context -> {
          var beans = (GenericApplicationContext) context;
          beans.registerBean(
              JdbcConnectionDetails.class, () -> first.getBean(JdbcConnectionDetails.class));
          beans.registerBean(
              DataRedisConnectionDetails.class,
              () -> first.getBean(DataRedisConnectionDetails.class));
        })
        .run(arguments.toArray(String[]::new));
  }

  @AfterEach
  void resetClock() {
    clock.ahead = Duration.ZERO;
  }

  @AfterAll
  static void stopSecond() {
    if (second != null) {
      second.close();
    }
  }

  @Test
  void bringsAMessageToTheOtherInstance() throws Exception {
    try (var from = connect(port, ada);
        var to = connect(otherPort, grace)) {
      to.subscribe("/topic/channels/" + channel);
      warmUp(from, to);
      var client = UUID.randomUUID();
      var before = System.nanoTime();
      from.send(messages(), message(client, "hi <@" + grace + ">"));
      await()
          .pollInterval(Duration.ofMillis(5))
          .until(() -> to.events("message.created").stream().anyMatch(it -> has(it, client)));
      assertThat(Duration.ofNanos(System.nanoTime() - before)).isLessThan(Duration.ofSeconds(1));

      var ack = ack(from, client);
      var created =
          to.events("message.created").stream()
              .filter(it -> has(it, client))
              .findFirst()
              .orElseThrow();
      assertThat(created.<String>read("$.data.id")).isEqualTo(ack.read("$.messageId"));
      var stored = rest("GET", grace, "/channels/" + channel + "/messages?limit=1", null);
      assertThat(created.<String>read("$.data.text"))
          .isEqualTo(JsonPath.read(stored, "$.items[0].text"));
      assertThat(created.<String>read("$.data.createdAt"))
          .isEqualTo(JsonPath.read(stored, "$.items[0].createdAt"));

      await("the mention")
          .until(() -> to.events("channel.activity").stream().anyMatch(LiveChatTests::mentionsYou));
      var activity =
          to.events("channel.activity").stream()
              .filter(LiveChatTests::mentionsYou)
              .findFirst()
              .orElseThrow();
      assertThat(activity.<String>read("$.id")).isNotEqualTo(created.read("$.id"));
      assertThat(from.events("channel.activity")).as("their own message").isEmpty();

      var here = first.getBean(MeterRegistry.class);
      var there = second.getBean(MeterRegistry.class);
      assertThat(here.get("chat.messages.sent").counter().count()).isGreaterThanOrEqualTo(2);
      assertThat(here.get("chat.send.latency").timer().count()).isGreaterThanOrEqualTo(2);
      assertThat(there.get("chat.fanout.latency").timer().count()).isGreaterThanOrEqualTo(2);
      assertThat(there.get("chat.ws.sessions").gauge().value()).isGreaterThanOrEqualTo(1);
      assertThat(there.get("chat.redis.subscriptions").gauge().value()).isGreaterThan(2);
    }
  }

  @Test
  void tellsAboutEveryChange() throws Exception {
    var topic = "/channels/" + channel;
    try (var client = connect(otherPort, grace)) {
      client.subscribe("/topic" + topic);
      waitUntilHandled(client);
      var root = send(ada, "root", null);
      client.event("message.created");
      send(ada, "reply", root);
      assertThat(client.event("thread.updated").<Integer>read("$.data.replyCount")).isEqualTo(1);
      rest("PATCH", ada, "/messages/" + root, "{\"text\": \"better\"}");
      assertThat(client.event("message.edited").<String>read("$.data.text")).isEqualTo("better");
      rest("PUT", ada, "/messages/" + root + "/reactions/:tada:", null);
      rest("DELETE", ada, "/messages/" + root + "/reactions/:tada:", null);
      var reactions = client.events("reaction.changed", 2);
      assertThat(reactions.getFirst().<Integer>read("$.data.count")).isEqualTo(1);
      assertThat(reactions.getLast().<Integer>read("$.data.count")).isZero();
      rest("DELETE", ada, "/messages/" + root, null);
      client.event("message.deleted");
      rest("PATCH", ada, topic, "{\"topic\": \"new\"}");
      var updated = client.event("channel.updated");
      assertThat(updated.<String>read("$.data.topic")).isEqualTo("new");
      assertThat(updated.<String>read("$.data.kind")).isEqualTo("CHANNEL");
      rest("PUT", grace, topic + "/mute", "{\"muted\": true}");
      assertThat(client.event("channel.mute-changed").<Boolean>read("$.data.muted")).isTrue();
      rest("PUT", grace, topic + "/read", "{\"lastReadMessageId\": \"" + root + "\"}");
      assertThat(client.event("unread.changed").<Integer>read("$.data.unreadCount")).isZero();
    }
  }

  @Test
  void hearsAboutChannelsJoinedWhileConnected() throws Exception {
    try (var client = connect(otherPort, grace)) {
      waitUntilHandled(client);
      var added = channel("later", "PRIVATE", grace);
      assertThat(client.event("channel.member-joined").<String>read("$.data.channelId"))
          .isEqualTo(added.toString());
      send(added, ada, "welcome", null);
      assertThat(client.event("channel.activity").<String>read("$.data.channelId"))
          .isEqualTo(added.toString());
    }
  }

  /** Someone with several tabs or devices, on the same instance. */
  @Test
  void bringsPersonalEventsToEveryConnection() throws Exception {
    try (var one = connect(otherPort, grace);
        var two = connect(otherPort, grace);
        var three = connect(otherPort, grace)) {
      for (var tab : List.of(one, two, three)) {
        waitUntilHandled(tab);
      }
      var texts = new java.util.ArrayList<String>();
      for (int i = 0; i < 8; i++) {
        texts.add(send(ada, "text " + i, null).toString());
      }
      for (var tab : List.of(one, two, three)) {
        assertThat(tab.events("channel.activity", 8))
            .extracting(it -> it.<String>read("$.data.messageId"))
            .containsExactlyElementsOf(texts);
      }
    }
  }

  @Test
  void acksWhatItRefuses() throws Exception {
    try (var client = connect(port, ada)) {
      var twice = message(UUID.randomUUID(), "once");
      client.send(messages(), twice);
      client.send(messages(), twice);
      client.send(messages(), message(UUID.randomUUID(), " "));
      client.send("/app/channels/" + UUID.randomUUID() + "/messages", message(ada, "lost"));
      client.send(messages(), "{\"text\": \"no client id\"}");
      client.send(
          messages(),
          "{\"clientId\": \"%s\", \"text\": \"hi\", \"assetIds\": [null]}"
              .formatted(UUID.randomUUID()));
      client.send(messages(), "not json");
      client.send(messages(), message(UUID.randomUUID(), "\\u20ac".repeat(40_000)));

      var acks = client.acks(8);
      assertThat(acks.stream().filter(it -> !it.body().contains("error"))).hasSize(3);
      assertThat(
              acks.stream()
                  .filter(it -> it.body().contains("error"))
                  .map(it -> it.<String>read("$.error")))
          .containsExactlyInAnyOrder(
              "INVALID_REQUEST",
              "CHANNEL_NOT_FOUND",
              "INVALID_REQUEST",
              "INVALID_REQUEST",
              "INVALID_REQUEST");
      assertThat(count("select count(*) from messaging.messages where channel_id = ?", channel))
          .isEqualTo(2);
      assertThat(client.isOpen()).isTrue();
      var errors = first.getBean(MeterRegistry.class).get("chat.send.errors");
      assertThat(errors.tag("code", "CHANNEL_NOT_FOUND").counter().count()).isEqualTo(1);
    }
  }

  /** It arrives in parts, and no character may be cut in two. */
  @Test
  void takesLongMessages() throws Exception {
    try (var client = connect(port, ada)) {
      var text = "a" + "\uD83D\uDE00".repeat(19_999);
      client.send(messages(), message(UUID.randomUUID(), text));
      assertThat(client.acks(1).getFirst().body()).doesNotContain("error");
      assertThat(
              jdbc.sql("select text from messaging.messages where channel_id = ?")
                  .param(channel)
                  .query(String.class)
                  .single())
          .isEqualTo(text);
    }
    try (var client = connect(port, ada)) {
      client.send(messages(), message(UUID.randomUUID(), "x".repeat(300_000)));
      assertThat(client.closeCode()).isNotZero();
    }
  }

  @Test
  void letsNobodyInWithoutAToken() throws Exception {
    for (var header : List.of("x:y", "Authorization:Bearer nope", "Authorization:Basic x")) {
      try (var client = StompClient.open(port)) {
        client.frame("CONNECT", "", header);
        assertThat(client.error()).isEqualTo("UNAUTHENTICATED");
      }
    }
    try (var client = StompClient.open(port)) {
      client.subscribe("/user/queue/events"); // Spring wants a CONNECT first
      assertThat(client.error()).isEqualTo("INVALID_REQUEST");
    }
    clock.ahead = Duration.ofMinutes(-20);
    var expired = token(ada);
    clock.ahead = Duration.ZERO;
    try (var client = StompClient.open(port)) {
      client.frame("CONNECT", "", "Authorization:Bearer " + expired);
      assertThat(client.error()).isEqualTo("TOKEN_EXPIRED");
    }
    assertThatThrownBy(() -> StompClient.open(port, "https://evil.example"));
    StompClient.open(port, "http://localhost:8000").close();
  }

  @Test
  void onlyShowsWhatTheCallerMaySee() throws Exception {
    var stranger = member();
    for (var destination :
        List.of(
            "/topic/channels/" + channel,
            "/topic/channels/*",
            "/topic/channels/" + UUID.randomUUID(),
            "/topic/workspaces/" + UUID.randomUUID() + "/presence",
            "/user/" + ada + "/queue/events",
            "/queue/events",
            "/topic/**")) {
      try (var client = connect(port, stranger)) {
        client.subscribe(destination);
        assertThat(client.error()).as(destination).isEqualTo("NOT_FOUND");
      }
    }
  }

  @Test
  void clientsCannotSpeakToEachOtherDirectly() throws Exception {
    try (var victim = connect(port, ada)) {
      victim.subscribe("/topic/channels/" + channel);
      for (var destination :
          List.of("/topic/channels/" + channel, "/user/" + ada + "/queue/events", "/queue/x")) {
        try (var client = connect(port, grace)) {
          client.send(destination, "{\"type\": \"forged\"}");
          assertThat(client.error()).as(destination).isEqualTo("NOT_FOUND");
        }
      }
      send(ada, "real", null);
      victim.event("message.created");
      assertThat(victim.events("forged")).isEmpty();
    }
  }

  @Test
  void whoIsRemovedHearsNothingMore() throws Exception {
    try (var removed = connect(otherPort, grace);
        var stays = connect(otherPort, ada)) {
      removed.subscribe("/topic/channels/" + channel);
      stays.subscribe("/topic/channels/" + channel);
      warmUp(stays, removed);

      rest("DELETE", ada, "/channels/" + channel + "/members/" + grace, null);
      assertThat(removed.event("access.revoked").<String>read("$.data.channelId"))
          .isEqualTo(channel.toString());
      Thread.sleep(500);
      var heard = removed.events("message.created").size();
      var activity = removed.events("channel.activity").size();
      send(ada, "secret", null);
      await("the secret")
          .until(() ->
              stays.events("message.created").stream()
                  .anyMatch(it -> it.<String>read("$.data.text").equals("secret")));
      Thread.sleep(300);
      assertThat(removed.events("message.created")).hasSize(heard);
      assertThat(removed.events("channel.activity")).hasSize(activity);
      assertThat(removed.isOpen()).isTrue();
    }
  }

  @Test
  void whoLeavesTheWorkspaceLosesItsChannels() throws Exception {
    var open = channel("general", "PUBLIC");
    var admin = member();
    jdbc.sql("update auth.workspace_members set role = 'ADMIN' where user_id = ?")
        .param(admin)
        .update();
    try (var client = connect(otherPort, grace)) {
      client.subscribe("/topic/channels/" + open);
      client.subscribe("/topic/workspaces/" + workspace + "/presence");
      await()
          .untilAsserted(() -> {
            send(open, ada, "hi", null);
            assertThat(client.events("message.created")).isNotEmpty();
          });

      rest("DELETE", admin, "/workspaces/" + workspace + "/members/" + grace, null);
      client.event("access.revoked");
      Thread.sleep(1000);
      var heard = client.events("message.created").size();
      send(open, ada, "bye", null);
      Thread.sleep(500);
      assertThat(client.events("message.created")).hasSize(heard);
    }
  }

  @Test
  void aDeletedWorkspaceIsQuietUntilItIsRestored() throws Exception {
    var open = channel("general", "PUBLIC", grace);
    jdbc.sql("update auth.workspace_members set role = 'OWNER' where user_id = ?")
        .param(ada)
        .update();
    try (var client = connect(otherPort, grace)) {
      client.subscribe("/topic/channels/" + open);
      waitUntilHandled(client);
      send(open, ada, "hi", null);
      client.event("message.created");
      client.event("channel.activity");

      rest("DELETE", ada, "/workspaces/" + workspace, null);
      assertThat(client.event("workspace.deleted").<String>read("$.data.workspaceId"))
          .isEqualTo(workspace.toString());
      client.event("access.revoked"); // the subscription has ended
      try (var late = connect(otherPort, grace)) {
        late.subscribe("/topic/channels/" + open);
        assertThat(late.error()).isEqualTo("NOT_FOUND");
      }

      rest("POST", ada, "/workspaces/" + workspace + "/restore", null);
      client.event("workspace.restored");
      await()
          .untilAsserted(() -> {
            send(open, ada, "back", null);
            assertThat(client.events("channel.activity")).hasSizeGreaterThan(1);
          });
      assertThat(client.events("message.created")).hasSize(1);
    }
  }

  /** Their token does not list the workspace yet, and their status stays the same. */
  @Test
  void showsWhoJoinedAWorkspaceWhileOnline() throws Exception {
    try (var watcher = connect(otherPort, grace);
        var client = connect(port, ada)) {
      watcher.subscribe("/topic/workspaces/" + workspace + "/presence");
      waitUntilHandled(watcher);
      client.send("/app/presence", "{\"status\": \"online\"}");
      watcher.event("presence.changed");

      var other = UUID.randomUUID();
      jdbc.sql(
              """
              insert into auth.workspaces (id, name, slug, created_by, updated_at)
              values (:id, 'Later', :slug, :id, now())
              """)
          .param("id", other)
          .param("slug", "w-" + other)
          .update();
      join(other, grace);
      watcher.subscribe("/topic/workspaces/" + other + "/presence");
      waitUntilHandled(watcher);
      join(other, ada);
      client.send("/app/presence", "{\"status\": \"online\"}");
      assertThat(
              watcher
                  .events("presence.changed", 2)
                  .getLast()
                  .<String>read("$.data.changes[0].userId"))
          .isEqualTo(ada.toString());
      var list = rest("GET", grace, "/workspaces/" + other + "/presence", null);
      assertThat((List<String>) JsonPath.read(list, "$.items[*].status")).containsExactly("online");
    }
  }

  @Test
  void showsWhoIsThereAndTyping() throws Exception {
    var list = "/workspaces/" + workspace + "/presence";
    try (var watcher = connect(otherPort, grace);
        var client = connect(port, ada)) {
      watcher.subscribe("/topic" + list);
      watcher.subscribe("/topic/channels/" + channel);
      warmUp(client, watcher);

      client.send("/app/presence", "{\"status\": \"online\"}");
      assertThat(watcher.event("presence.changed").<String>read("$.data.changes[0].status"))
          .isEqualTo("online");
      client.send("/app/presence", "{\"status\": \"online\"}");
      client.send("/app/presence", "{\"status\": \"away\"}");
      assertThat(
              watcher
                  .events("presence.changed", 2)
                  .getLast()
                  .<String>read("$.data.changes[0].status"))
          .isEqualTo("away");
      assertThat((List<String>) JsonPath.read(rest("GET", grace, list, null), "$.items[*].status"))
          .containsExactly("away");

      client.send("/app/channels/" + channel + "/typing", "{}");
      client.send("/app/channels/" + channel + "/typing", "{}");
      assertThat(watcher.event("typing").<String>read("$.data.userId")).isEqualTo(ada.toString());

      clock.ahead = Duration.ofSeconds(61);
      presence.expireStale();
      assertThat(
              watcher
                  .events("presence.changed", 3)
                  .getLast()
                  .<String>read("$.data.changes[0].status"))
          .isEqualTo("offline");
      assertThat((List<String>) JsonPath.read(rest("GET", grace, list, null), "$.items")).isEmpty();
      assertThat(watcher.events("typing")).as("once per 3 seconds").hasSize(1);
      assertThat(watcher.events("presence.changed")).hasSize(3);
    }
  }

  @Test
  void tellsInOneEventWhoCameTogether() throws Exception {
    try (var watcher = connect(otherPort, grace)) {
      watcher.subscribe("/topic/workspaces/" + workspace + "/presence");
      waitUntilHandled(watcher);
      var colleagues = Stream.generate(this::member).limit(50).toList();
      colleagues.forEach(it -> presence.heartbeat(it, PresenceView.Status.ONLINE));

      await()
          .untilAsserted(() ->
              assertThat(
                      watcher.events("presence.changed").stream()
                          .flatMap(
                              it -> it.<List<String>>read("$.data.changes[*].userId").stream()))
                  .containsExactlyInAnyOrderElementsOf(
                      colleagues.stream().map(UUID::toString).toList()));
      assertThat(watcher.events("presence.changed")).hasSizeLessThan(10);
    }
  }

  @Test
  void endsAConnectionWithItsToken() throws Exception {
    try (var renewed = connect(port, ada);
        var forgotten = connect(port, grace)) {
      clock.ahead = Duration.ofMinutes(9);
      renewed.send("/app/auth", "{\"token\": \"" + token(ada) + "\"}");
      forgotten.send("/app/auth", "{\"token\": \"" + token(ada) + "\"}");
      renewed.send(messages(), message(UUID.randomUUID(), "still here"));
      renewed.acks(1);
      Thread.sleep(200);

      clock.ahead = Duration.ofSeconds(10 * 60 + 90); // the check runs every 5 seconds
      assertThat(forgotten.error()).isEqualTo("TOKEN_EXPIRED");
      assertThat(renewed.isOpen()).isTrue();
    }
  }

  @Test
  void closesTheOldestOfTooManySessions() throws Exception {
    try (var one = connect(port, ada);
        var two = connect(port, ada);
        var three = connect(port, ada);
        var four = connect(port, ada)) {
      assertThat(one.closeCode()).isEqualTo(1008);
      four.send(messages(), message(UUID.randomUUID(), "hi"));
      four.acks(1);
      assertThat(two.isOpen() && three.isOpen()).isTrue();
    }
  }

  @Test
  @Order(Integer.MAX_VALUE - 1)
  void survivesWithoutRedis() throws Exception {
    try (var from = connect(port, ada);
        var to = connect(otherPort, grace)) {
      to.subscribe("/topic/channels/" + channel);
      warmUp(from, to);
      var client = UUID.randomUUID();
      redis.getDockerClient().pauseContainerCmd(redis.getContainerId()).exec();
      try {
        from.send(messages(), message(client, "without redis"));
        assertThat(ack(from, client).body()).contains("messageId");
        // Long enough for both to notice.
        Thread.sleep(9_000);
      } finally {
        redis.getDockerClient().unpauseContainerCmd(redis.getContainerId()).exec();
      }
      await().atMost(Duration.ofSeconds(20)).until(() -> !to.events("resync").isEmpty());
      var stored = rest("GET", grace, "/channels/" + channel + "/messages?limit=1", null);
      assertThat((String) JsonPath.read(stored, "$.items[0].text")).isEqualTo("without redis");

      var heard = to.events("message.created").size();
      from.send(messages(), message(UUID.randomUUID(), "back"));
      to.events("message.created", heard + 1);
    }
  }

  @Test
  @Order(Integer.MAX_VALUE)
  void asksClientsToComeBackWhenItStops() throws Exception {
    try (var client = connect(otherPort, grace)) {
      second.close();
      assertThat(client.closeCode()).isEqualTo(1012);
    }
  }

  // The clients

  private StompClient connect(int port, UUID user) throws Exception {
    return StompClient.connect(port, token(user));
  }

  /** A subscription has no answer, so send until something arrives. That can take several. */
  private void warmUp(StompClient from, StompClient to) throws Exception {
    for (int i = 0; i < 20 && to.events("message.created").isEmpty(); i++) {
      from.send(messages(), message(UUID.randomUUID(), "first"));
      for (int j = 0; j < 25 && to.events("message.created").isEmpty(); j++) {
        Thread.sleep(20);
      }
    }
    to.event("message.created");
    from.acks(1);
  }

  private static StompClient.Frame ack(StompClient from, UUID client) {
    await("ack")
        .atMost(Duration.ofSeconds(10))
        .until(() -> from.acks(1).stream().anyMatch(it -> isAckOf(it, client)));
    return from.acks(1).stream().filter(it -> isAckOf(it, client)).findFirst().orElseThrow();
  }

  private static boolean isAckOf(StompClient.Frame ack, UUID client) {
    return ack.<String>read("$.clientId").equals(client.toString());
  }

  private String messages() {
    return "/app/channels/" + channel + "/messages";
  }

  private static String message(UUID client, String text) {
    return "{\"clientId\": \"%s\", \"text\": \"%s\"}".formatted(client, text);
  }

  private static boolean mentionsYou(StompClient.Frame activity) {
    return activity.<Boolean>read("$.data.mentionsYou");
  }

  private static boolean has(StompClient.Frame event, UUID client) {
    return event.<String>read("$.data.clientId").equals(client.toString());
  }

  private String token(UUID user) {
    return signer
        .accessToken(
            user,
            UUID.randomUUID(),
            "Test",
            java.util.Map.of(workspace, com.schippernaasttilde.collab.auth.WorkspaceRole.MEMBER))
        .value();
  }

  private UUID send(UUID user, String text, UUID root) throws Exception {
    return send(channel, user, text, root);
  }

  private UUID send(UUID to, UUID user, String text, UUID root) throws Exception {
    var body =
        "{\"clientId\": \"%s\", \"text\": \"%s\"%s}"
            .formatted(
                UUID.randomUUID(),
                text,
                root == null ? "" : ", \"threadRootId\": \"" + root + "\"");
    return UUID.fromString(
        JsonPath.read(rest("POST", user, "/channels/" + to + "/messages", body), "$.id"));
  }

  private UUID channel(String name, String visibility, UUID... members) throws Exception {
    var ids = java.util.Arrays.stream(members).map(it -> "\"" + it + "\"").toList();
    var body =
        "{\"name\": \"%s\", \"visibility\": \"%s\", \"memberIds\": %s}"
            .formatted(name, visibility, ids);
    return UUID.fromString(
        JsonPath.read(rest("POST", ada, "/workspaces/" + workspace + "/channels", body), "$.id"));
  }

  private String rest(String method, UUID user, String path, String body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1" + path))
            .header("Authorization", "Bearer " + token(user))
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build();
    var answer = http.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(answer.statusCode()).as(method + " " + path + answer.body()).isBetween(200, 299);
    return answer.body();
  }

  private int count(String sql, UUID id) {
    return jdbc.sql(sql).param(id).query(Integer.class).single();
  }

  private UUID member() {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
            values (:id, 'test', :name, :name || '@example.com', 'Test', now())
            """)
        .param("id", id)
        .param("name", id.toString())
        .update();
    join(workspace, id);
    return id;
  }

  private void join(UUID workspaceId, UUID user) {
    jdbc.sql(
            "insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, 'MEMBER')")
        .params(workspaceId, user)
        .update();
  }

  /**
   * A subscription has no answer. But the frames of a client are handled in order, so when this
   * message is refused, the subscriptions before it are there.
   */
  private void waitUntilHandled(StompClient client) throws Exception {
    var id = UUID.randomUUID();
    client.send("/app/channels/" + UUID.randomUUID() + "/messages", message(id, "?"));
    ack(client, id);
  }
}
