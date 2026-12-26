package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.events.DocumentRole;
import com.schippernaasttilde.collab.events.DocumentShared;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.events.MessageCreated;
import com.schippernaasttilde.collab.events.WorkspaceDeleted;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** From a message in the app to search, the bell and a push, with a push service of our own. */
@SpringBootTest(properties = "namastack.outbox.polling.fixed.interval=100ms")
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
class NotificationFlowTests {

  private record Delivery(String path, String urgency) {}

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  private static final List<Delivery> DELIVERIES = new CopyOnWriteArrayList<>();
  private static final List<String> LIVE = new CopyOnWriteArrayList<>();
  private static volatile int answer = 201;
  private static ConfigurableApplicationContext worker;
  private static HttpServer pushService;

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://notification-flow");
  }

  @Autowired ApplicationContext app;
  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired StringRedisTemplate redisClient;
  @Autowired KafkaTemplate<String, SpecificRecord> records;

  private UUID workspace;
  private UUID ada;
  private UUID grace;
  private UUID channel;

  @BeforeEach
  void prepare() throws Exception {
    if (worker == null) {
      pushService = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
      pushService.createContext(
          "/",
          exchange -> {
            exchange.getRequestBody().readAllBytes();
            DELIVERIES.add(
                new Delivery(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Urgency")));
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
          });
      pushService.start();
      worker = WorkerInstance.start(app, List.of(), beans -> {});
      var live = new RedisMessageListenerContainer();
      live.setConnectionFactory(redisClient.getConnectionFactory());
      live.addMessageListener(
          (message, pattern) -> LIVE.add(new String(message.getChannel()) + message),
          new PatternTopic("collab:chat:user:*"));
      live.afterPropertiesSet();
      live.start();
    }
    answer = 201;
    workspace = UUID.randomUUID();
    ada = user("Ada");
    grace = user("Grace");
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', :slug, :id, now())
            """)
        .param("id", workspace)
        .param("slug", "w-" + workspace)
        .update();
    for (var it : List.of(ada, grace)) {
      jdbc.sql(
              "insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, 'MEMBER')")
          .params(workspace, it)
          .update();
    }
    channel =
        id(
            post(
                ada,
                "/workspaces/" + workspace + "/channels",
                """
                {"name": "design", "visibility": "PRIVATE", "memberIds": ["%s"]}
                """
                    .formatted(grace)));
  }

  @AfterAll
  static void stop() {
    if (worker != null) {
      worker.close();
      pushService.stop(0);
    }
  }

  @Test
  void bringsAMentionToSearchTheBellAndThePhone() {
    var browser = browser(grace);
    var message = say("the <@" + grace + "> Café plan");

    var notification = await().until(() -> notifications(grace), it -> it.size() == 1).getFirst();
    assertThat(notification)
        .containsEntry("kind", "MENTION")
        .containsEntry("title", "Ada in #design")
        .containsEntry("body", "the @Grace Café plan")
        .containsEntry("link", "/w/w-" + workspace + "/c/" + channel + "?m=" + message);
    await().until(() -> deliveries(browser).size() == 1);
    assertThat(deliveries(browser).getFirst().urgency()).isEqualTo("normal");
    assertThat(LIVE)
        .anyMatch(it ->
            it.startsWith("collab:chat:user:" + grace)
                && it.contains("notification.created")
                && it.contains(notification.get("id").toString()));
    assertThat(notifications(ada)).isEmpty();
    await().until(() -> found(grace, "grace cafe").equals(List.of(message.toString())));

    assertThat(
            mvc.patch()
                .uri("/api/v1/messages/" + message)
                .header(HttpHeaders.AUTHORIZATION, token(ada))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\": \"cancelled\"}"))
        .hasStatus(204);
    await().until(() -> found(grace, "cancelled").size() == 1);
    assertThat(found(grace, "cafe")).isEmpty();
    assertThat(
            mvc.delete()
                .uri("/api/v1/messages/" + message)
                .header(HttpHeaders.AUTHORIZATION, token(ada)))
        .hasStatus(204);
    await().until(() -> found(grace, "cancelled").isEmpty());
  }

  @Test
  void doesNotPushToWhoIsLookingOrWhoJustGotOne() {
    var browser = browser(grace);
    redisClient.opsForValue().set("collab:presence:user:" + grace, "online");
    say("one <@" + grace + ">");
    await().until(() -> notifications(grace).size() == 1);
    redisClient.opsForValue().set("collab:presence:user:" + grace, "away");
    say("two <@" + grace + ">");
    await().until(() -> deliveries(browser).size() == 1);
    say("three <@" + grace + ">");
    var dm =
        id(post(ada, "/workspaces/" + workspace + "/dms", "{\"userIds\": [\"" + grace + "\"]}"));
    say(dm, "four");
    await().until(() -> deliveries(browser).size() == 2);

    assertThat(notifications(grace)).hasSize(4);
    assertThat(deliveries(browser)).extracting(Delivery::urgency).containsExactly("normal", "high");
    assertThat(notifications(grace).getFirst())
        .containsEntry("kind", "DM")
        .containsEntry("title", "Ada");
  }

  @Test
  void triesAPushAgainAndForgetsABrowserThatIsGone() {
    var browser = browser(grace);
    answer = 503;
    say("hello <@" + grace + ">");
    await().until(() -> deliveries(browser).size() == 1);
    answer = 410;
    await().until(() -> deliveries(browser).size() == 2);
    await()
        .until(() ->
            jdbc.sql("select count(*) from worker.push_subscriptions where user_id = ?")
                    .param(grace)
                    .query(Integer.class)
                    .single()
                == 0);
  }

  @Test
  void tellsAboutThreadsAndSharedDocumentsOnce() {
    var root = say("a question");
    post(
        grace,
        "/channels/" + channel + "/messages",
        "{\"clientId\": \"%s\", \"text\": \"an answer\", \"threadRootId\": \"%s\"}"
            .formatted(UUID.randomUUID(), root));
    var reply = await().until(() -> notifications(ada), it -> it.size() == 1).getFirst();
    assertThat(reply).containsEntry("kind", "THREAD_REPLY");
    assertThat((String) reply.get("link")).contains("?thread=" + root + "&m=");

    var document = UUID.randomUUID();
    var shared =
        new DocumentShared(
            header(), document, "Roadmap", ada, List.of(ada, grace), DocumentRole.VIEWER);
    records.send("collab.canvas.v1", document.toString(), shared);
    records.send("collab.canvas.v1", document.toString(), shared);
    await().until(() -> notifications(grace).size() == 1);
    await().during(Duration.ofSeconds(1)).until(() -> notifications(grace).size() == 1);
    assertThat(notifications(grace).getFirst())
        .containsEntry("title", "Ada shared a canvas with you")
        .containsEntry("body", "Roadmap")
        .containsEntry("link", "/w/w-" + workspace + "/canvas/" + document);
    assertThat(notifications(ada)).as("not to who shared it").hasSize(1);
  }

  @Test
  void tellsAboutComments() {
    UUID document =
        id(post(ada, "/workspaces/" + workspace + "/documents", "{\"title\": \"Roadmap\"}"));
    var comments = "/documents/" + document + "/comments";
    var anchored = "{\"pageId\": \"p\", \"anchor\": {\"x\": 1, \"y\": 1}, \"body\": \"%s\"}";
    post(ada, comments, anchored.formatted("cannot open it <@" + grace + ">"));
    jdbc.sql(
            """
            insert into canvas.document_grants (document_id, subject_type, subject_id, role, granted_by)
            values (?, 'USER', ?, 'VIEWER', ?)
            """)
        .params(document, grace, ada)
        .update();

    UUID thread =
        id(post(ada, comments, anchored.formatted("What do you think, <@" + grace + ">?")));
    // Only one: Grace could not open the document when the first comment was made.
    await().until(() -> notifications(grace).size() == 1);
    assertThat(notifications(grace).getFirst())
        .containsEntry("kind", "MENTION")
        .containsEntry("title", "Ada commented in Roadmap")
        .containsEntry("body", "What do you think, @Grace?")
        .containsEntry("link", "/w/w-" + workspace + "/canvas/" + document + "?comment=" + thread);

    post(grace, "/comments/" + thread + "/replies", "{\"body\": \"Fine\"}");
    await().until(() -> notifications(ada).size() == 1);
    assertThat(notifications(ada).getFirst()).containsEntry("kind", "THREAD_REPLY");
    assertThat(notifications(grace)).as("not about their own reply").hasSize(1);
  }

  @Test
  void replaysDeadLettersOnce() throws Exception {
    var lost = UUID.randomUUID();
    var letter =
        new ProducerRecord<String, SpecificRecord>(
            "collab.messages.v1.dlt",
            channel.toString(),
            new MessageCreated(
                header(),
                lost,
                channel,
                null,
                ada,
                "found again",
                List.of(),
                List.of(),
                List.of()));
    letter.headers().add("kafka_dlt-exception-message", "x".getBytes());
    records.send(letter).get();

    assertThat(replay("collab.messages.v1").body()).isEqualTo("{\"replayed\":1}");
    await().until(() -> found(grace, "found again").equals(List.of(lost.toString())));
    assertThat(replay("collab.messages.v1").body()).isEqualTo("{\"replayed\":0}");
    assertThat(replay("collab.nothing.v1").statusCode()).isEqualTo(404);
    assertThat(replay("other").statusCode()).isEqualTo(404);
  }

  /** It can still be restored, and nothing can fill the index again. */
  @Test
  void keepsWhatCanBeFoundInADeletedWorkspace() {
    var message = say("last words");
    await().until(() -> found(grace, "last words").equals(List.of(message.toString())));
    records.send("collab.workspaces.v1", workspace.toString(), new WorkspaceDeleted(header()));
    jdbc.sql("update auth.workspaces set deleted_at = now() where id = ?")
        .param(workspace)
        .update();
    assertThat(
            mvc.get()
                .uri("/api/v1/workspaces/" + workspace + "/search?q=last")
                .header(HttpHeaders.AUTHORIZATION, token(grace)))
        .hasStatus(404);

    jdbc.sql("update auth.workspaces set deleted_at = null where id = ?").param(workspace).update();
    var later = say("later words"); // has been indexed after the event was handled, or beside it
    await().until(() -> found(grace, "later words").equals(List.of(later.toString())));
    assertThat(found(grace, "last words")).containsExactly(message.toString());
  }

  private static HttpResponse<String> replay(String topic) throws Exception {
    var port = worker.getEnvironment().getProperty("local.management.port");
    return HttpClient.newHttpClient()
        .send(
            HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/actuator/dlt/" + topic + "/replay"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofString());
  }

  private EventHeader header() {
    return new EventHeader(UUID.randomUUID(), Instant.now(), workspace, null);
  }

  private UUID say(String text) {
    return say(channel, text);
  }

  private UUID say(UUID to, String text) {
    return id(
        post(
            ada,
            "/channels/" + to + "/messages",
            "{\"clientId\": \"%s\", \"text\": \"%s\"}".formatted(UUID.randomUUID(), text)));
  }

  private static List<Delivery> deliveries(String browser) {
    return DELIVERIES.stream().filter(it -> it.path().equals(browser)).toList();
  }

  /** Straight into the table: the API only accepts the push services of real browsers. */
  private String browser(UUID user) {
    var path = "/push/" + UUID.randomUUID();
    jdbc.sql(
            """
            insert into worker.push_subscriptions (id, user_id, endpoint, p256dh, auth)
            values (gen_random_uuid(), ?, ?, ?, 'BTBZMqHH6r4Tts7J_aSIgg')
            """)
        .params(
            user,
            "http://localhost:" + pushService.getAddress().getPort() + path,
            app.getEnvironment().getProperty("VAPID_PUBLIC_KEY")) // any point of the curve
        .update();
    return path;
  }

  private List<Map<String, Object>> notifications(UUID user) {
    return JsonPath.read(get(user, "/notifications"), "$.items[*]");
  }

  private List<String> found(UUID user, String text) {
    return JsonPath.read(
        get(user, "/workspaces/" + workspace + "/search?q=" + text), "$.items[*].id");
  }

  private String get(UUID user, String path) {
    var result =
        mvc.get().uri("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, token(user)).exchange();
    assertThat(result).hasStatusOk();
    return text(result.getResponse());
  }

  private String post(UUID user, String path, String body) {
    var result =
        mvc.post()
            .uri("/api/v1" + path)
            .header(HttpHeaders.AUTHORIZATION, token(user))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .exchange();
    assertThat(result).hasStatus2xxSuccessful();
    return text(result.getResponse());
  }

  private static String text(org.springframework.mock.web.MockHttpServletResponse response) {
    return new String(response.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
  }

  private static UUID id(String json) {
    return UUID.fromString(JsonPath.read(json, "$.id"));
  }

  private String token(UUID user) {
    return "Bearer "
        + signer
            .accessToken(new UserId(user), new SessionId(UUID.randomUUID()), "Test", Map.of())
            .value();
  }

  private UUID user(String name) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
            values (?, 'test', ?, ?, ?, now())
            """)
        .params(id, id.toString(), id + "@example.com", name)
        .update();
    return id;
  }
}
