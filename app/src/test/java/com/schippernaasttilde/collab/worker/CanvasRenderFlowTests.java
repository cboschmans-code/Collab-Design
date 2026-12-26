package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.events.CanvasUpdated;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.events.ExportFormat;
import com.schippernaasttilde.collab.events.ExportRequested;
import com.schippernaasttilde.collab.shared.storage.S3Clients;
import com.schippernaasttilde.collab.worker.adapter.out.imaging.Programs;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * From a change or a request to the file, with the app and the worker. The test plays the part of
 * canvas-render, whose own tests draw real canvases, and of libvips.
 */
@SpringBootTest(properties = "namastack.outbox.polling.fixed.interval=100ms")
@PostgresTest
@Testcontainers
class CanvasRenderFlowTests {

  private static final String DUE = "collab:canvas-thumbnails:due";

  @TempDir static Path scratch;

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

  /** What canvas-render was asked, as JSON. */
  private static final List<String> asked = new CopyOnWriteArrayList<>();

  /** The traces that it should go on with. */
  private static final List<String> traces = new CopyOnWriteArrayList<>();

  /** What it answers for a canvas with this state. 200 when there is nothing here. */
  private static final Map<String, Integer> answers = new ConcurrentHashMap<>();

  private static HttpServer renderer;
  private static ConfigurableApplicationContext worker;
  private static S3Client s3;

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://canvas-render-flow");
    registry.add("S3_ENDPOINT", () -> "http://localhost:" + storage.getMappedPort(8333));
    registry.add("S3_ACCESS_KEY", () -> "test");
    registry.add("S3_SECRET_KEY", () -> "test-secret");
  }

  @Autowired ApplicationContext app;
  @Autowired JdbcClient jdbc;
  @Autowired StringRedisTemplate keys;
  @Autowired KafkaTemplate<Object, Object> records;

  private UUID workspace;
  private UUID ada;
  private UUID document;

  @BeforeEach
  void prepare() throws Exception {
    if (worker == null) {
      s3 =
          S3Clients.create(
              URI.create("http://localhost:" + storage.getMappedPort(8333)),
              "us-east-1",
              "test",
              "test-secret",
              Duration.ofSeconds(30));
      for (var bucket : List.of("collab-uploads", "collab-thumbnails", "collab-exports")) {
        s3.createBucket(it -> it.bucket(bucket));
      }
      startRenderer();
      Programs copying = CanvasRenderFlowTests::copy;
      worker =
          WorkerInstance.start(
              app,
              List.of(
                  "--WORKER_TMP_DIR=" + scratch,
                  "--CANVAS_RENDER_URL=http://localhost:" + renderer.getAddress().getPort()),
              beans ->
                  beans.registerBean(
                      "copying", Programs.class, () -> copying, it -> it.setPrimary(true)));
    }
    workspace = UUID.randomUUID();
    ada = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', :slug, :id, now())
            """)
        .param("id", workspace)
        .param("slug", "w-" + workspace)
        .update();
    jdbc.sql(
            """
            insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
            values (:id, 'test', :name, :name || '@example.com', 'Ada', now())
            """)
        .param("id", ada)
        .param("name", ada.toString())
        .update();
    jdbc.sql(
            "insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, 'MEMBER')")
        .params(workspace, ada)
        .update();
    document = canvas(ada);
  }

  private static void startRenderer() throws Exception {
    renderer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    renderer.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    renderer.createContext(
        "/render",
        exchange -> {
          var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          asked.add(body);
          traces.add(String.valueOf(exchange.getRequestHeaders().getFirst("traceparent")));
          // The real one takes no fields that are null either.
          var status = body.contains("null") ? 400 : answers.getOrDefault(state(body), 200);
          var answer = (status == 200 ? "a picture" : "{\"code\": \"X\"}").getBytes();
          exchange.sendResponseHeaders(status, answer.length);
          try (var out = exchange.getResponseBody()) {
            out.write(answer);
          }
        });
    renderer.start();
  }

  private static String state(String body) {
    return new String(Base64.getDecoder().decode(JsonPath.<String>read(body, "$.snapshot")));
  }

  /** What libvips would make smaller. */
  private static Optional<String> copy(List<String> command) {
    assertThat(command.getFirst()).isEqualTo("vipsthumbnail");
    var to = command.getLast().replaceAll("^--path=|\\[.*]$", "");
    try {
      Files.copy(Path.of(command.get(1)), Path.of(to));
      return Optional.of("");
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  @AfterAll
  static void stop() {
    if (worker != null) {
      worker.close();
      renderer.stop(0);
    }
  }

  @Test
  void makesAThumbnailWithOnlyItsOwnPictures() throws Exception {
    var own = file(document, "image/png", 100, true);
    var hidden = file(canvas(UUID.randomUUID()), "image/png", 100, true);
    changed(document, 0); // when it was created
    version(document, 1, own, hidden, null);

    changed(document, 1);

    var key = workspace + "/" + document + "/1024.webp";
    await().until(() -> key.equals(thumbnailKey(document)));
    assertThat(s3.getObjectAsBytes(it -> it.bucket("collab-thumbnails").key(key)).asUtf8String())
        .isEqualTo("a picture");
    var request = asked(document, 1).getFirst();
    assertThat(JsonPath.<String>read(request, "$.format")).isEqualTo("png");
    assertThat(JsonPath.<Map<String, Object>>read(request, "$.frame"))
        .isEqualTo(Map.of("width", 2048, "height", 1280));
    var urls = JsonPath.<Map<String, String>>read(request, "$.assetUrls");
    assertThat(urls).containsOnlyKeys(own.toString());
    assertThat(read(urls.get(own.toString()))).as("the small one").isEqualTo("thumbnail");
    assertThat(scratch).as("temporary files are gone").isEmptyDirectory();
    assertThat(traces)
        .isNotEmpty()
        .allMatch(it -> it.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-0[0-3]"));
  }

  /** At most once a minute, and never without the last change. */
  @Test
  void waitsBeforeTheNextThumbnail() {
    version(document, 1);
    changed(document, 1);
    await().until(() -> thumbnailKey(document) != null);
    await().until(() -> due(document) == null);

    version(document, 2);
    changed(document, 2);
    changed(document, 2);
    await().until(() -> due(document) != null);
    assertThat(due(document) - System.currentTimeMillis()).isBetween(40_000d, 60_000d);
    assertThat(asked(document, 2)).isEmpty();

    keys.opsForZSet().add(DUE, workspace + ":" + document, 0);
    await().until(() -> asked(document, 2).size() == 1);
    await().until(() -> due(document) == null);
  }

  @Test
  void triesAThumbnailAgainLater() {
    version(document, 1);
    answers.put(document + " 1", 503);
    changed(document, 1);
    await().until(() -> asked(document, 1).size() == 1);
    await()
        .untilAsserted(() ->
            assertThat(due(document) - System.currentTimeMillis()).isBetween(30_000d, 60_000d));

    answers.remove(document + " 1");
    keys.opsForZSet().add(DUE, workspace + ":" + document, 0);
    await().until(() -> thumbnailKey(document) != null);

    // This never works, so it is not tried again.
    var broken = canvas(ada);
    version(broken, 1);
    answers.put(broken + " 1", 422);
    changed(broken, 1);
    await().until(() -> asked(broken, 1).size() == 1);
    await().until(() -> due(broken) == null);
    assertThat(thumbnailKey(broken)).isNull();
  }

  @Test
  void makesAnExportWithWhatThePersonMaySee() throws Exception {
    var other = canvas(ada); // pasted from another canvas
    var photo = file(other, "image/jpeg", 100, true);
    var huge = file(document, "image/png", 30_000_000, true);
    var damaged = file(document, "image/png", 100, false);
    var secret = file(canvas(UUID.randomUUID()), "image/png", 100, true);
    version(document, 1, photo, huge, damaged, secret);
    version(document, 2);

    var export = request(document, 1, ExportFormat.pdf, "page-7", 2.5);

    await().until(() -> !"REQUESTED".equals(export(export).get("status")));
    var key = workspace + "/" + export + ".pdf";
    assertThat(export(export))
        .containsEntry("status", "COMPLETED")
        .containsEntry("object_key", key);
    var stored = s3.getObjectAsBytes(it -> it.bucket("collab-exports").key(key));
    assertThat(stored.asUtf8String()).isEqualTo("a picture");
    assertThat(stored.response().contentType()).isEqualTo("application/pdf");
    var body = asked(document, 1).getFirst();
    assertThat(JsonPath.<String>read(body, "$.format")).isEqualTo("pdf");
    assertThat(JsonPath.<String>read(body, "$.pageId")).isEqualTo("page-7");
    assertThat(JsonPath.<Double>read(body, "$.scale")).isEqualTo(2.5);
    var urls = JsonPath.<Map<String, String>>read(body, "$.assetUrls");
    assertThat(urls).containsOnlyKeys(photo.toString(), huge.toString());
    assertThat(read(urls.get(photo.toString()))).isEqualTo("original");
    assertThat(read(urls.get(huge.toString()))).isEqualTo("thumbnail");
  }

  @Test
  void saysWhenThereIsNoExport() {
    version(document, 1);
    version(document, 2);
    answers.put(document + " 1", 422);
    var impossible = request(document, 1, ExportFormat.png, null, 1);
    var gone = request(document, 9, ExportFormat.png, null, 1);
    // Tried four times in 36 seconds, and then given up.
    answers.put(document + " 2", 504);
    var failing = request(document, 2, ExportFormat.png, null, 1);

    for (var it : List.of(impossible, gone, failing)) {
      await()
          .atMost(Duration.ofSeconds(70))
          .untilAsserted(() -> assertThat(export(it)).containsEntry("status", "FAILED"));
    }
    assertThat(asked(document, 1)).hasSize(1);
    assertThat(asked(document, 2)).hasSize(4);
    var failures =
        worker.getBean(MeterRegistry.class).get("worker.job.failures").tag("task", "exports");
    assertThat(failures.counter().count()).isEqualTo(4);
    for (var it : List.of(impossible, gone, failing)) {
      org.assertj.core.api.Assertions.assertThatThrownBy(() ->
              s3.headObject(
                  head -> head.bucket("collab-exports").key(workspace + "/" + it + ".png")))
          .isInstanceOf(NoSuchKeyException.class);
    }
  }

  // What the app would have done before

  private UUID canvas(UUID owner) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into canvas.documents
              (id, workspace_id, title, owner_id, current_snapshot_version, updated_at)
            values (:id, :workspace, 'Plan', :owner, 0, now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("owner", owner)
        .update();
    return id;
  }

  /** The state says which one it is. A picture that is null has an id that makes no sense. */
  private void version(UUID of, long version, UUID... pictures) {
    var layers = new java.util.ArrayList<String>();
    for (var it : pictures) {
      layers.add("{\"type\": \"image\", \"assetId\": \"" + (it == null ? "?" : it) + "\"}");
    }
    jdbc.sql(
            """
            insert into canvas.snapshots (document_id, version, state, projection, schema_version,
              state_bytes, kind, editor_ids, yjs_version, created_at)
            values (:document, :version, :state, cast(:projection as jsonb), 1, 1, 'AUTO', '{}',
              '13', now())
            """)
        .param("document", of)
        .param("version", version)
        .param("state", (of + " " + version).getBytes())
        .param("projection", "{\"pages\": [{\"layers\": [" + String.join(",", layers) + "]}]}")
        .update();
    jdbc.sql("update canvas.documents set current_snapshot_version = ? where id = ?")
        .params(version, of)
        .update();
  }

  private UUID file(UUID of, String type, long size, boolean hasThumbnail) {
    var id = UUID.randomUUID();
    var folder = workspace + "/" + id + "/";
    s3.putObject(
        it -> it.bucket("collab-uploads").key(folder + "file"), RequestBody.fromString("original"));
    s3.putObject(
        it -> it.bucket("collab-thumbnails").key(folder + "1024.webp"),
        RequestBody.fromString("thumbnail"));
    jdbc.sql(
            """
            insert into assets.assets (id, workspace_id, owner_type, owner_id, uploaded_by,
              file_name, content_type, size_bytes, object_key, status, thumbnail_keys, updated_at)
            values (:id, :workspace, 'DOCUMENT', :owner, :user, 'a.png', :type, :size, :key, 'READY',
              cast(:thumbnails as text[]), now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("owner", of)
        .param("user", ada)
        .param("type", type)
        .param("size", size)
        .param("key", folder + "file")
        .param("thumbnails", hasThumbnail ? "{" + folder + "1024.webp}" : "{}")
        .update();
    return id;
  }

  private void changed(UUID id, long version) {
    records.send(
        "collab.canvas.v1",
        id.toString(),
        new CanvasUpdated(
            new EventHeader(UUID.randomUUID(), Instant.now(), workspace, null),
            id,
            "Plan",
            version,
            "",
            List.of()));
  }

  private UUID request(UUID of, long version, ExportFormat format, String page, double scale) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into canvas.exports (id, workspace_id, document_id, snapshot_version, format,
              requested_by, status, created_at, updated_at)
            values (:id, :workspace, :document, :version, :format, :user, 'REQUESTED', now(), now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("document", of)
        .param("version", version)
        .param("format", format.name())
        .param("user", ada)
        .update();
    records.send(
        "collab.canvas.v1",
        of.toString(),
        new ExportRequested(
            new EventHeader(UUID.randomUUID(), Instant.now(), workspace, ada.toString()),
            id,
            of,
            version,
            format,
            page,
            scale,
            ada));
    return id;
  }

  // What came of it

  private static List<String> asked(UUID document, long version) {
    return asked.stream().filter(it -> state(it).equals(document + " " + version)).toList();
  }

  private String thumbnailKey(UUID id) {
    return (String)
        jdbc.sql("select thumbnail_key from canvas.documents where id = ?")
            .param(id)
            .query()
            .singleRow()
            .get("thumbnail_key");
  }

  private Double due(UUID id) {
    return keys.opsForZSet().score(DUE, workspace + ":" + id);
  }

  private Map<String, Object> export(UUID id) {
    return jdbc.sql("select * from canvas.exports where id = ?").param(id).query().singleRow();
  }

  private static String read(String url) throws Exception {
    try (var browser = HttpClient.newHttpClient()) {
      return browser
          .send(
              HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString())
          .body();
    }
  }
}
