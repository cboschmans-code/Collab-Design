package com.schippernaasttilde.collab.canvas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.canvas.application.port.in.CleanUpExports;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.events.ExportCompleted;
import com.schippernaasttilde.collab.events.ExportFormat;
import com.schippernaasttilde.collab.events.ExportRequested;
import com.schippernaasttilde.collab.events.ExportStatus;
import com.schippernaasttilde.collab.events.ThumbnailCreated;
import com.schippernaasttilde.collab.shared.storage.S3Clients;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/** The test plays the part of the worker. */
@SpringBootTest(properties = "namastack.outbox.polling.fixed.interval=100ms")
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
@SuppressWarnings("unchecked") // JsonPath
class CommentsAndExportsTests {

  private static final String EXPORTS = "collab-exports";
  private static final List<String> TOLD = new CopyOnWriteArrayList<>();

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  @Container
  static final GenericContainer<?> storage =
      new GenericContainer<>("chrislusf/seaweedfs:4.59")
          .withCommand(
              "server",
              "-dir=/data",
              "-s3",
              "-s3.port=8333",
              "-ip.bind=0.0.0.0",
              "-master.volumeSizeLimitMB=64")
          .withEnv("AWS_ACCESS_KEY_ID", "test")
          .withEnv("AWS_SECRET_ACCESS_KEY", "test-secret")
          .withExposedPorts(8333, 9333)
          .waitingFor(Wait.forHttp("/cluster/healthz").forPort(9333));

  private static RedisMessageListenerContainer listener;
  private static S3Client s3;

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://canvas-exports");
    registry.add("S3_ENDPOINT", () -> "http://localhost:" + storage.getMappedPort(8333));
    registry.add("S3_ACCESS_KEY", () -> "test");
    registry.add("S3_SECRET_KEY", () -> "test-secret");
  }

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired StringRedisTemplate redisClient;
  @Autowired KafkaTemplate<Object, Object> records;
  @Autowired CleanUpExports exports;
  @Autowired CanvasRetention retention;

  private UUID workspace;
  private UUID ada;
  private UUID grace;
  private UUID linus;
  private UUID document;

  @BeforeEach
  void prepare() throws Exception {
    if (s3 == null) {
      s3 =
          S3Clients.create(
              URI.create("http://localhost:" + storage.getMappedPort(8333)),
              "us-east-1",
              "test",
              "test-secret",
              Duration.ofSeconds(30));
      s3.createBucket(it -> it.bucket(EXPORTS));
      s3.createBucket(it -> it.bucket("collab-thumbnails"));
      listener = new RedisMessageListenerContainer();
      listener.setConnectionFactory(redisClient.getConnectionFactory());
      listener.addMessageListener(
          (message, pattern) -> TOLD.add(message.toString()),
          new PatternTopic("collab:canvas:document-events"));
      listener.afterPropertiesSet();
      listener.start();
    }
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
    linus = member();
    document =
        id(
            json(
                post(ada, "/workspaces/" + workspace + "/documents", "{\"title\": \"Q1/Q2 é\"}"),
                201));
    share(grace, "VIEWER");
  }

  @AfterAll
  static void stop() throws Exception {
    listener.destroy();
    listener = null;
    s3.close();
    s3 = null;
  }

  @Test
  void viewersDiscussADocument() throws Exception {
    var created = json(comment(grace, " Why blue? "), 201);
    var thread = id(created);
    UUID first = UUID.fromString(JsonPath.read(created, "$.comments[0].id"));
    assertThat(JsonPath.<String>read(created, "$.comments[0].body")).isEqualTo("Why blue?");
    assertThat(JsonPath.<String>read(created, "$.anchor.nodeId")).isEqualTo("node-1");
    awaitTold("comment.changed", thread);

    var reply = id(json(reply(ada, thread, "Because"), 201));
    assertThat(edit(ada, thread, reply, "Because of the logo")).hasStatus(204);
    problem(edit(grace, thread, reply, "No"), 403, "NOT_PERMITTED");
    problem(delete(grace, thread, reply), 403, "NOT_PERMITTED");
    problem(edit(ada, thread, UUID.randomUUID(), "x"), 404, "COMMENT_NOT_FOUND");

    var list = json(get(grace, comments()), 200);
    assertThat(JsonPath.<List<String>>read(list, "$.items[0].comments[*].body"))
        .containsExactly("Why blue?", "Because of the logo");
    assertThat(JsonPath.<String>read(list, "$.items[0].comments[1].editedAt")).isNotNull();
    assertThat(JsonPath.<Double>read(list, "$.items[0].anchor.y")).isEqualTo(-2.5);

    problem(get(linus, comments()), 404, "DOCUMENT_NOT_FOUND");
    problem(comment(linus, "Hi"), 404, "DOCUMENT_NOT_FOUND");
    problem(reply(linus, thread, "Hi"), 404, "COMMENT_NOT_FOUND");
    problem(reply(ada, UUID.randomUUID(), "Hi"), 404, "COMMENT_NOT_FOUND");

    assertThat(delete(grace, thread, first)).hasStatus(204);
    problem(delete(grace, thread, first), 404, "COMMENT_NOT_FOUND");
    assertThat(bodies(ada)).containsExactly("Because of the logo");
    assertThat(delete(ada, thread, reply)).hasStatus(204);
    assertThat(bodies(ada)).isEmpty();
    problem(reply(ada, thread, "Hi"), 404, "COMMENT_NOT_FOUND");
  }

  @Test
  void refusesBadComments() {
    var bad =
        post(
            ada,
            comments(),
            "{\"pageId\": \" \", \"anchor\": {\"x\": 1, \"y\": 1}, \"body\": \" \"}");
    assertThat(bad)
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].code")
        .asArray()
        .containsExactlyInAnyOrder("INVALID_PAGE", "INVALID_COMMENT");
    problem(comment(ada, "\\u0000"), 400, "INVALID_REQUEST");
  }

  @Test
  void resolvesThreads() throws Exception {
    var byAda = id(json(comment(ada, "one"), 201));
    var byGrace = id(json(comment(grace, "two"), 201));

    problem(resolve(grace, byAda, true), 403, "NOT_PERMITTED");
    assertThat(resolve(grace, byGrace, true)).as("started it").hasStatus(204);
    problem(reply(ada, byGrace, "Hi"), 409, "THREAD_RESOLVED");
    var resolved = json(get(ada, comments() + "?resolved=true"), 200);
    assertThat(JsonPath.<List<String>>read(resolved, "$.items[*].resolvedBy"))
        .containsExactly(grace.toString());
    assertThat(
            JsonPath.<List<String>>read(
                json(get(ada, comments() + "?resolved=false"), 200), "$.items[*].id"))
        .containsExactly(byAda.toString());
    assertThat(resolve(ada, byGrace, false)).as("an editor").hasStatus(204);
    assertThat(reply(ada, byGrace, "Hi")).hasStatus(201);

    var page = json(get(ada, comments() + "?limit=1"), 200);
    assertThat(
            JsonPath.<List<String>>read(
                json(
                    get(ada, comments() + "?limit=1&cursor=" + JsonPath.read(page, "$.nextCursor")),
                    200),
                "$.items[*].id"))
        .containsExactly(byGrace.toString());
  }

  @Test
  void keepsRepliesOfTheSameMoment() throws Exception {
    var thread = id(json(comment(ada, "one"), 201));
    Callable<MvcTestResult> reply = () -> reply(grace, thread, "me too");
    try (var threads = Executors.newFixedThreadPool(4)) {
      for (var it : threads.invokeAll(List.of(reply, reply, reply, reply))) {
        assertThat(it.get()).hasStatus(201);
      }
    }
    assertThat(bodies(ada)).hasSize(5);
  }

  @Test
  void erasesDeletedComments() throws Exception {
    var created = json(comment(ada, "secret"), 201);
    var thread = id(created);
    UUID first = UUID.fromString(JsonPath.read(created, "$.comments[0].id"));
    reply(grace, thread, "stays");
    delete(ada, thread, first);
    var gone = json(comment(ada, "alone"), 201);
    delete(ada, id(gone), UUID.fromString(JsonPath.read(gone, "$.comments[0].id")));
    var soon = Instant.now().plusSeconds(60);

    retention.purgeDeletedBefore(soon, Set.of(workspace), it -> {});
    assertThat(stored("comments where thread_id = ?", thread)).isEqualTo(2);
    retention.purgeDeletedBefore(soon, Set.of(), it -> {});
    assertThat(stored("comments where thread_id = ?", thread)).isEqualTo(1);
    assertThat(stored("comment_threads where id = ?", id(gone))).isZero();
    assertThat(bodies(ada)).containsExactly("stays");
    assertThat(resolve(ada, thread, true)).as("still knows who started it").hasStatus(204);
  }

  @Test
  void exportsTheLatestVersion() throws Exception {
    problem(export(grace, "{\"format\": \"png\"}"), 404, "VERSION_NOT_FOUND");
    snapshot();
    problem(export(linus, "{\"format\": \"png\"}"), 404, "DOCUMENT_NOT_FOUND");
    assertThat(export(grace, "{\"format\": \"svg\"}")).hasStatus(400);
    assertThat(export(grace, "{\"format\": \"png\", \"scale\": 9}")).hasStatus(400);

    var id = requested(export(grace, "{\"format\": \"pdf\", \"pageId\": \"p1\", \"scale\": 2}"));
    var asked = event(id);
    assertThat(asked.getFormat()).isEqualTo(ExportFormat.pdf);
    assertThat(asked.getPageId().toString()).isEqualTo("p1");
    assertThat(asked.getScale()).isEqualTo(2);
    assertThat(asked.getSnapshotVersion()).isEqualTo(1);
    var waiting = json(get(grace, "/exports/" + id), 200);
    assertThat(JsonPath.<String>read(waiting, "$.status")).isEqualTo("REQUESTED");
    assertThat(JsonPath.<Object>read(waiting, "$.download")).isNull();
    problem(get(ada, "/exports/" + id), 404, "EXPORT_NOT_FOUND");

    var key = workspace + "/" + id + ".pdf";
    s3.putObject(it -> it.bucket(EXPORTS).key(key), RequestBody.fromString("a file"));
    result(new ExportCompleted(header(), id, document, ExportStatus.COMPLETED, key, null));
    awaitStatus(id, "COMPLETED");
    String url = JsonPath.read(json(get(grace, "/exports/" + id), 200), "$.download.url");
    var file = download(url);
    assertThat(file.body()).isEqualTo("a file");
    assertThat(file.headers().firstValue("Content-Disposition").orElseThrow())
        .startsWith("attachment")
        .contains(".pdf");

    result(new ExportCompleted(header(), id, document, ExportStatus.FAILED, null, "again"));
    unshare();
    problem(get(grace, "/exports/" + id), 404, "EXPORT_NOT_FOUND");
    share(grace, "VIEWER");

    jdbc.sql("update canvas.exports set created_at = now() - interval '8 days' where id = ?")
        .param(id)
        .update();
    problem(get(grace, "/exports/" + id), 404, "EXPORT_NOT_FOUND");
    exports.deleteExpired();
    assertThat(stored("exports where id = ?", id)).isZero();
    assertThat(s3.listObjectsV2(it -> it.bucket(EXPORTS).prefix(key)).contents()).isEmpty();
  }

  @Test
  void exportsFail() throws Exception {
    snapshot();
    var broken = requested(export(ada, "{\"format\": \"png\"}"));
    result(new ExportCompleted(header(), broken, document, ExportStatus.FAILED, null, "boom"));
    awaitStatus(broken, "FAILED", ada);

    // One without a file cannot be completed, and does not stop those behind it.
    var silent = requested(export(ada, "{\"format\": \"png\"}"));
    result(new ExportCompleted(header(), silent, document, ExportStatus.COMPLETED, " ", null));
    result(new ExportCompleted(header(), silent, document, ExportStatus.FAILED, null, null));
    awaitStatus(silent, "FAILED", ada);

    var stuck = requested(export(ada, "{\"format\": \"png\"}"));
    var recent = requested(export(ada, "{\"format\": \"png\"}"));
    jdbc.sql("update canvas.exports set created_at = now() - interval '16 minutes' where id = ?")
        .param(stuck)
        .update();
    exports.failStuck();
    awaitStatus(stuck, "FAILED", ada);
    awaitStatus(recent, "REQUESTED", ada);
  }

  @Test
  void showsThumbnails() throws Exception {
    var path = "/documents/" + document + "/thumbnail";
    problem(get(grace, path), 404, "THUMBNAIL_NOT_FOUND");
    var key = workspace + "/" + document + "/1024.webp";
    s3.putObject(it -> it.bucket("collab-thumbnails").key(key), RequestBody.fromString("small"));
    result(new ThumbnailCreated(header(), document, 1L, key));
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(get(grace, path + "?redirect=false")).hasStatus(200));
    awaitTold("thumbnail.updated", document);

    String url = JsonPath.read(json(get(grace, path + "?redirect=false"), 200), "$.url");
    assertThat(download(url).body()).isEqualTo("small");
    assertThat(get(grace, path)).hasStatus(302);
    problem(get(linus, path), 404, "DOCUMENT_NOT_FOUND");
    var list = json(get(grace, "/workspaces/" + workspace + "/documents"), 200);
    assertThat(JsonPath.<Boolean>read(list, "$.items[0].hasThumbnail")).isTrue();

    // One that comes after the document was deleted still has to be cleaned up.
    call(HttpMethod.DELETE, ada, "/documents/" + document, null);
    result(new ThumbnailCreated(header(), document, 2L, key + "x"));
    var deleted = new ArrayList<String>();
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() -> assertThat(thumbnailKey()).isEqualTo(key + "x"));
    retention.purgeDeletedBefore(Instant.now().plusSeconds(60), Set.of(), deleted::addAll);
    assertThat(deleted).contains(key + "x");
  }

  // Requests

  private String comments() {
    return "/documents/" + document + "/comments";
  }

  private MvcTestResult comment(UUID user, String body) {
    return post(
        user,
        comments(),
        """
        {"pageId": "p1", "anchor": {"nodeId": "node-1", "x": 10, "y": -2.5}, "body": "%s"}
        """
            .formatted(body));
  }

  private MvcTestResult reply(UUID user, UUID thread, String body) {
    return post(user, "/comments/" + thread + "/replies", "{\"body\": \"" + body + "\"}");
  }

  private MvcTestResult edit(UUID user, UUID thread, UUID comment, String body) {
    return call(
        HttpMethod.PATCH,
        user,
        "/comments/" + thread + "/replies/" + comment,
        "{\"body\": \"" + body + "\"}");
  }

  private MvcTestResult delete(UUID user, UUID thread, UUID comment) {
    return call(HttpMethod.DELETE, user, "/comments/" + thread + "/replies/" + comment, null);
  }

  private MvcTestResult resolve(UUID user, UUID thread, boolean resolved) {
    return call(HttpMethod.PATCH, user, "/comments/" + thread, "{\"resolved\": " + resolved + "}");
  }

  private List<String> bodies(UUID user) throws Exception {
    return JsonPath.read(json(get(user, comments()), 200), "$.items[*].comments[*].body");
  }

  private MvcTestResult export(UUID user, String body) {
    return post(user, "/documents/" + document + "/exports", body);
  }

  private static UUID requested(MvcTestResult result) throws Exception {
    return UUID.fromString(JsonPath.read(json(result, 202), "$.exportId"));
  }

  private void share(UUID user, String role) {
    grants(
        "{\"subjectType\": \"USER\", \"subjectId\": \"%s\", \"role\": \"%s\"}"
            .formatted(user, role));
  }

  private void unshare() {
    grants("");
  }

  private void grants(String items) {
    assertThat(
            call(
                HttpMethod.PUT,
                ada,
                "/documents/" + document + "/grants",
                "{\"items\": [" + items + "]}"))
        .hasStatus(204);
  }

  private MvcTestResult get(UUID user, String path) {
    return call(HttpMethod.GET, user, path, null);
  }

  private MvcTestResult post(UUID user, String path, String body) {
    return call(HttpMethod.POST, user, path, body);
  }

  private MvcTestResult call(HttpMethod method, UUID user, String path, String body) {
    var token = signer.accessToken(user, UUID.randomUUID(), "Test", Map.of());
    var request =
        mvc.method(method)
            .uri("/api/v1" + path)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.value());
    return body == null
        ? request.exchange()
        : request.contentType(MediaType.APPLICATION_JSON).content(body).exchange();
  }

  private static HttpResponse<String> download(String url) throws Exception {
    try (var browser = HttpClient.newHttpClient()) {
      return browser.send(
          HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
    }
  }

  private static String json(MvcTestResult result, int status) throws Exception {
    assertThat(result).hasStatus(status);
    return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  private static UUID id(String json) {
    return UUID.fromString(JsonPath.read(json, "$.id"));
  }

  private static void problem(MvcTestResult result, int status, String code) {
    assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
  }

  // The world around it

  private EventHeader header() {
    return new EventHeader(UUID.randomUUID(), Instant.now(), workspace, null);
  }

  private void result(SpecificRecord record) {
    records.send("collab.jobs-results.v1", document.toString(), record);
  }

  private void awaitStatus(UUID export, String status) {
    awaitStatus(export, status, grace);
  }

  private void awaitStatus(UUID export, String status, UUID user) {
    await()
        .atMost(Duration.ofSeconds(20))
        .untilAsserted(() ->
            assertThat(
                    JsonPath.<String>read(json(get(user, "/exports/" + export), 200), "$.status"))
                .isEqualTo(status));
  }

  private static void awaitTold(String type, UUID id) {
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(
            () -> assertThat(TOLD).anyMatch(it -> it.contains(type) && it.contains(id.toString())));
  }

  private ExportRequested event(UUID export) {
    var config =
        Map.<String, Object>of(
            "bootstrap.servers",
            kafka.getBootstrapServers(),
            "group.id",
            UUID.randomUUID().toString(),
            "auto.offset.reset",
            "earliest",
            "schema.registry.url",
            "mock://canvas-exports",
            "specific.avro.reader",
            true,
            "key.deserializer",
            StringDeserializer.class,
            "value.deserializer",
            KafkaAvroDeserializer.class);
    var found = new ArrayList<ExportRequested>();
    try (var consumer = new KafkaConsumer<String, SpecificRecord>(config)) {
      consumer.subscribe(List.of("collab.canvas.v1"));
      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> {
            for (var it : consumer.poll(Duration.ofMillis(200))) {
              if (it.value() instanceof ExportRequested asked
                  && asked.getExportId().equals(export)) {
                found.add(asked);
              }
            }
            return !found.isEmpty();
          });
    }
    return found.getFirst();
  }

  private void snapshot() {
    jdbc.sql(
            """
            insert into canvas.snapshots
              (document_id, version, state, schema_version, state_bytes, kind, yjs_version)
            values (?, 1, '\\x0000', 0, 2, 'AUTO', '13.6')
            """)
        .param(document)
        .update();
    jdbc.sql("update canvas.documents set current_snapshot_version = 1 where id = ?")
        .param(document)
        .update();
  }

  private String thumbnailKey() {
    return jdbc.sql("select thumbnail_key from canvas.documents where id = ?")
        .param(document)
        .query(String.class)
        .single();
  }

  private int stored(String what, UUID id) {
    return jdbc.sql("select count(*) from canvas." + what).param(id).query(Integer.class).single();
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
    jdbc.sql(
            "insert into auth.workspace_members (workspace_id, user_id, role)"
                + " values (?, ?, 'MEMBER')")
        .params(workspace, id)
        .update();
    return id;
  }
}
