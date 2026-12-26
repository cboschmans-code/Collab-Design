package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.events.AssetOwnerType;
import com.schippernaasttilde.collab.events.AssetUploaded;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.worker.adapter.out.imaging.Programs;
import com.schippernaasttilde.collab.worker.application.port.in.retention.RunRetention;
import io.micrometer.core.instrument.MeterRegistry;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.MountableFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * The app and the worker together, with everything between them. ClamAV knows one virus here, the
 * EICAR test file, so that it starts at once. Libvips runs in the image that we deploy with.
 */
@SpringBootTest(properties = "namastack.outbox.polling.fixed.interval=100ms")
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
class WorkerFlowTests {

  private static final String UPLOADS = "collab-uploads";
  private static final String THUMBNAILS = "collab-thumbnails";

  /** In two parts, or virus scanners complain about this source file. */
  private static final byte[] EICAR =
      ("X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-" + "ANTIVIRUS-TEST-FILE!$H+H*").getBytes();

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

  @Container
  static final GenericContainer<?> clamav =
      new GenericContainer<>("clamav/clamav:1.5.5")
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("clamav/clamd.conf"), "/signatures/clamd.conf")
          .withCopyFileToContainer(
              MountableFile.forClasspathResource("clamav/test.ndb"), "/signatures/test.ndb")
          .withCommand("clamd", "--config-file=/signatures/clamd.conf")
          .withExposedPorts(3310);

  private static GenericContainer<?> image;
  private static ConfigurableApplicationContext worker;
  private static S3Client s3;

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://worker-flow");
    registry.add("S3_ENDPOINT", () -> "http://localhost:" + storage.getMappedPort(8333));
  }

  @Autowired ApplicationContext app;
  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired KafkaTemplate<Object, Object> records;

  private final HttpClient browser = HttpClient.newHttpClient();
  private UUID workspace;
  private UUID ada;

  @BeforeEach
  void prepare() {
    if (worker == null) {
      createBuckets();
      image =
          new GenericContainer<>(
                  new ImageFromDockerfile("collab-app-base-test", false)
                      .withFileFromPath(".", Path.of("../deploy/images/app-base")))
              .withFileSystemBind(scratch.toString(), scratch.toString(), BindMode.READ_WRITE)
              .withCommand("sleep", "infinity");
      image.start();
      worker = startWorker();
    }
    workspace = workspace("now()", false, null);
    ada = member(workspace);
  }

  private void createBuckets() {
    s3 =
        S3Client.builder()
            .endpointOverride(URI.create("http://localhost:" + storage.getMappedPort(8333)))
            .region(Region.US_EAST_1)
            .forcePathStyle(true)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test-secret")))
            .build();
    await()
        .ignoreExceptions()
        .atMost(Duration.ofSeconds(30))
        .until(() -> s3.createBucket(it -> it.bucket(UPLOADS)) != null);
    s3.createBucket(it -> it.bucket(THUMBNAILS));
  }

  private ConfigurableApplicationContext startWorker() {
    Programs inTheImage = WorkerFlowTests::run;
    return WorkerInstance.start(
        app,
        List.of(
            "--WORKER_TMP_DIR=" + scratch,
            "--CLAMD_HOST=localhost",
            "--CLAMD_PORT=" + clamav.getMappedPort(3310),
            "--CLAMD_TIMEOUT=PT5S"),
        beans ->
            beans.registerBean(
                "programsInTheImage", Programs.class, () -> inTheImage, it -> it.setPrimary(true)));
  }

  private static Optional<String> run(List<String> command) {
    try {
      var result = image.execInContainer(command.toArray(String[]::new));
      return result.getExitCode() == 0 ? Optional.of(result.getStdout()) : Optional.empty();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @AfterAll
  static void stop() {
    if (worker != null) {
      worker.close();
      image.stop();
    }
  }

  @Test
  void makesThumbnailsOfImages() throws Exception {
    var png = upload("wide.png", "image/png", image(2000, 1000, "png"));
    var jpeg = upload("photo.jpg", "image/jpeg", turned(image(1600, 1200, "jpg")));
    var gif = upload("small.gif", "image/gif", image(100, 50, "gif"));

    assertThat(result(png))
        .containsEntry("status", "READY")
        .containsEntry("width", 2000)
        .containsEntry("height", 1000)
        .containsEntry("content_type", "image/png");
    assertThat((String) result(png).get("sha256")).hasSize(64);
    assertThat(thumbnailSizes(png)).containsExactly("256x128", "1024x512");

    assertThat(result(jpeg)).containsEntry("width", 1200).containsEntry("height", 1600);
    assertThat(thumbnailSizes(jpeg)).as("upright").containsExactly("192x256", "768x1024");
    assertThat(new String(thumbnail(jpeg, 256))).doesNotContain("Exif");

    assertThat(result(gif)).containsEntry("status", "READY");
    assertThat(thumbnailSizes(gif)).as("not enlarged").containsExactly("100x50", "100x50");

    var url =
        mvc.get()
            .uri("/api/v1/assets/" + png + "/thumbnail?size=256&redirect=false")
            .header(HttpHeaders.AUTHORIZATION, token())
            .exchange();
    assertThat(url).hasStatusOk();
    var answer =
        browser.send(
            HttpRequest.newBuilder(
                    URI.create(JsonPath.read(url.getResponse().getContentAsString(), "$.url")))
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(answer.headers().firstValue("content-type")).contains("image/webp");
    assertThat(answer.body()).isEqualTo(thumbnail(png, 256));
    assertThat(scratch).as("temporary files are gone").isEmptyDirectory();
  }

  @Test
  void drawsTheFirstPageOfAPdf() throws Exception {
    var pdf = upload("report.pdf", "application/pdf", pdf(false));
    var secret = upload("secret.pdf", "application/pdf", pdf(true));

    assertThat(result(pdf)).containsEntry("status", "READY").containsEntry("width", null);
    assertThat(thumbnailSizes(pdf)).containsExactly("198x256", "792x1024");
    assertThat(result(secret)).containsEntry("status", "READY");
    assertThat(keys(secret)).isEmpty();
  }

  @Test
  void acceptsWhatItCannotDraw() throws Exception {
    var broken = java.util.Arrays.copyOf(image(20, 20, "png"), 20);
    var damaged = upload("damaged.png", "image/png", broken);
    var lying = upload("page.png", "image/png", "<!DOCTYPE html><html></html>".getBytes());
    var text = upload("notes.txt", "text/plain", "hello".getBytes());

    assertThat(result(damaged)).containsEntry("status", "READY");
    assertThat(keys(damaged)).isEmpty();
    assertThat(result(lying)).containsEntry("content_type", "application/octet-stream");
    assertThat(result(text)).containsEntry("content_type", "text/plain");
  }

  /** Avatars are not found; the file of a channel is, unless it was deleted during the scan. */
  @Test
  void makesFilesFindable() throws Exception {
    var avatar = upload("me.txt", "text/plain", "me".getBytes());
    var file = scan(ada);
    var deleted = UUID.randomUUID();
    jdbc.sql("insert into worker.search_removals values (?, now() + interval '1 minute')")
        .param(deleted)
        .update();
    scan(deleted, ada);

    await().until(() -> exists("worker.search_entries", file));
    assertThat(result(avatar)).containsEntry("status", "READY");
    assertThat(result(deleted)).containsEntry("status", "READY");
    assertThat(
            jdbc.sql("select title, author_id, kind from worker.search_entries where id = ?")
                .param(file)
                .query()
                .singleRow())
        .containsEntry("title", "plan.txt")
        .containsEntry("author_id", ada)
        .containsEntry("kind", "FILE");
    assertThat(exists("worker.search_entries", avatar)).isFalse();
    assertThat(exists("worker.search_entries", deleted)).isFalse();
  }

  private UUID scan(UUID uploader) {
    return scan(UUID.randomUUID(), uploader);
  }

  private UUID scan(UUID id, UUID uploader) {
    asset(id, workspace, uploader, "SCANNING", null);
    records.send(
        "collab.assets.v1",
        id.toString(),
        new AssetUploaded(
            new EventHeader(UUID.randomUUID(), Instant.now(), workspace, uploader.toString()),
            id,
            AssetOwnerType.CHANNEL,
            UUID.randomUUID(),
            workspace + "/" + id + "/original",
            "plan.txt",
            "text/plain",
            1L));
    return id;
  }

  @Test
  void quarantinesAVirus() throws Exception {
    var id = upload("invoice.pdf", "application/pdf", EICAR);

    assertThat(result(id)).containsEntry("status", "QUARANTINED");
    await()
        .untilAsserted(
            () -> assertThat(stored(UPLOADS, id)).allMatch(it -> it.endsWith("/upload")));
    assertThat(worker.getBean(MeterRegistry.class).get("worker.scan.infected").counter().count())
        .isEqualTo(1);
  }

  @Test
  void triesAgainWhenTheScannerWasAway() throws Exception {
    var docker = clamav.getDockerClient();
    docker.pauseContainerCmd(clamav.getContainerId()).exec();
    UUID id;
    try {
      id = upload("later.txt", "text/plain", "later".getBytes());
      Thread.sleep(6_000); // the first attempt fails after 5
      assertThat(row(id)).containsEntry("status", "SCANNING");
    } finally {
      docker.unpauseContainerCmd(clamav.getContainerId()).exec();
    }
    assertThat(result(id)).containsEntry("status", "READY");
  }

  /** A missing file goes to the dead-letter topic, and the uploader hears about it. */
  @Test
  void givesUpOnWhatIsNotThere() {
    var id = asset(workspace, ada, "SCANNING", null);
    var meters = worker.getBean(MeterRegistry.class);
    var deadLetters = meters.get("worker.dlt.messages").tag("topic", "collab.assets.v1").counter();
    var before = deadLetters.count();

    records.send(
        "collab.assets.v1",
        id.toString(),
        new AssetUploaded(
            new EventHeader(UUID.randomUUID(), Instant.now(), workspace, null),
            id,
            AssetOwnerType.CHANNEL,
            UUID.randomUUID(),
            "not/there",
            "a.txt",
            "text/plain",
            5L));

    assertThat(result(id)).containsEntry("status", "FAILED");
    assertThat(deadLetters.count()).isEqualTo(before + 1);
  }

  @Test
  void purgesWhatIsLongGone() {
    var held = workspace("now()", true, null);
    var old = asset(workspace, ada, "DELETED", "now() - interval '31 days'");
    var recent = asset(workspace, ada, "DELETED", "now() - interval '29 days'");
    var kept = asset(held, ada, "DELETED", "now() - interval '31 days'");
    var message = message(workspace, ada, "now() - interval '31 days'", null);
    var live = message(workspace, ada, null, null);
    notification(ada, "91 days");
    notification(ada, "89 days");

    worker.getBean(RunRetention.class).runDaily();

    assertThat(exists("assets.assets", old)).isFalse();
    assertThat(stored(UPLOADS, old)).isEmpty();
    assertThat(stored(THUMBNAILS, old)).isEmpty();
    for (var it : List.of(recent, kept)) {
      assertThat(exists("assets.assets", it)).isTrue();
      assertThat(stored(UPLOADS, it)).hasSize(1);
    }
    assertThat(exists("messaging.messages", message)).isFalse();
    assertThat(exists("messaging.messages", live)).isTrue();
    assertThat(count("select count(*) from worker.notifications where user_id = ?", ada))
        .isEqualTo(1);
    assertThat(
            jdbc.sql(
                    """
                    select details ->> 'kind' || ' ' || (details ->> 'count') from auth.audit_log
                    where workspace_id = ? and action = 'RETENTION_PURGED'
                    """)
                .param(workspace)
                .query(String.class)
                .list())
        .containsExactlyInAnyOrder("files 1", "messages 1");
  }

  @Test
  void purgesWorkspacesThatWereDeletedLongAgo() {
    var gone = workspace("now() - interval '31 days'", false, "x");
    var recent = workspace("now() - interval '29 days'", false, "x");
    var grace = member(gone);
    var file = asset(gone, grace, "READY", null);
    var avatar = asset(gone, grace, "READY", null);
    jdbc.sql("update assets.assets set owner_type = 'USER' where id = ?").param(avatar).update();
    var root = message(gone, grace, null, null);
    var reply = message(gone, grace, null, root);
    var other = message(recent, grace, null, null);

    worker.getBean(RunRetention.class).runDaily();

    assertThat(count("select count(*) from worker.search_removals where id = ?", gone)).isOne();
    assertThat(exists("auth.workspaces", gone)).isFalse();
    assertThat(count("select count(*) from auth.workspace_members where user_id = ?", grace))
        .isZero();
    assertThat(exists("auth.users", grace)).isTrue();
    assertThat(exists("assets.assets", file)).isFalse();
    assertThat(stored(UPLOADS, file)).isEmpty();
    assertThat(exists("assets.assets", avatar)).isTrue();
    assertThat(exists("messaging.messages", root)).isFalse();
    assertThat(exists("messaging.messages", reply)).isFalse();
    assertThat(count("select count(*) from messaging.channels where workspace_id = ?", gone))
        .isZero();
    assertThat(exists("auth.workspaces", recent)).isTrue();
    assertThat(exists("messaging.messages", other)).isTrue();
  }

  @Test
  void cleansUpEveryHour() {
    var forgotten = asset(workspace, ada, "PENDING_UPLOAD", null);
    var busy = asset(workspace, ada, "PENDING_UPLOAD", null);
    jdbc.sql("update assets.assets set created_at = now() - interval '25 hours' where id = ?")
        .param(forgotten)
        .update();
    var event = UUID.randomUUID();
    jdbc.sql("insert into worker.processed_events values ('x', ?, now() - interval '15 days')")
        .param(event)
        .update();

    worker.getBean(RunRetention.class).runHourlyCleanup();

    assertThat(row(forgotten)).containsEntry("status", "DELETED");
    assertThat(row(busy)).containsEntry("status", "PENDING_UPLOAD");
    assertThat(count("select count(*) from worker.processed_events where event_id = ?", event))
        .isZero();
  }

  // Files

  private static byte[] image(int width, int height, String format) throws Exception {
    var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var pen = image.createGraphics();
    pen.setColor(Color.ORANGE);
    pen.fillRect(0, 0, width / 2, height);
    pen.dispose();
    var out = new ByteArrayOutputStream();
    ImageIO.write(image, format, out);
    return out.toByteArray();
  }

  /** Adds the Exif data of a camera that was held upright: orientation 6. */
  private static byte[] turned(byte[] jpeg) {
    var exif =
        HexFormat.of()
            .parseHex(
                "ffe10022"
                    + "457869660000"
                    + "4d4d002a00000008"
                    + "0001"
                    + "011200030000000100060000"
                    + "00000000");
    var out = new ByteArrayOutputStream();
    out.write(jpeg, 0, 2);
    out.writeBytes(exif);
    out.write(jpeg, 2, jpeg.length - 2);
    return out.toByteArray();
  }

  private static byte[] pdf(boolean secret) throws Exception {
    try (var document = new PDDocument()) {
      document.addPage(new PDPage()); // US letter
      if (secret) {
        document.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));
      }
      var out = new ByteArrayOutputStream();
      document.save(out);
      return out.toByteArray();
    }
  }

  private List<String> thumbnailSizes(UUID asset) throws Exception {
    var sizes = new ArrayList<String>();
    for (int side : List.of(256, 1024)) {
      var file = Files.createTempFile(scratch.getParent(), "thumbnail", ".webp");
      Files.write(file, thumbnail(asset, side));
      try {
        image.copyFileToContainer(MountableFile.forHostPath(file), "/tmp/check.webp");
        sizes.add(
            run(List.of("vipsheader", "-f", "width", "/tmp/check.webp")).orElseThrow().strip()
                + "x"
                + run(List.of("vipsheader", "-f", "height", "/tmp/check.webp"))
                    .orElseThrow()
                    .strip());
      } finally {
        Files.delete(file);
      }
    }
    return sizes;
  }

  private byte[] thumbnail(UUID asset, int side) {
    return s3.getObjectAsBytes(
            it -> it.bucket(THUMBNAILS).key(workspace + "/" + asset + "/" + side + ".webp"))
        .asByteArray();
  }

  private static List<String> stored(String bucket, UUID asset) {
    return s3.listObjectsV2Paginator(it -> it.bucket(bucket)).contents().stream()
        .map(S3Object::key)
        .filter(it -> it.contains(asset.toString()))
        .toList();
  }

  // The browser. An avatar, because it needs no channel.

  private UUID upload(String name, String type, byte[] content) throws Exception {
    var ticket =
        json(
            mvc.post()
                .uri("/api/v1/assets/uploads")
                .header(HttpHeaders.AUTHORIZATION, token())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"workspaceId": "%s", "ownerType": "USER", "ownerId": "%s", "fileName": "%s",
                     "contentType": "%s", "sizeBytes": %d}
                    """
                        .formatted(workspace, ada, name, type, content.length))
                .exchange());
    var put =
        HttpRequest.newBuilder(URI.create(JsonPath.read(ticket, "$.uploadUrl")))
            .header("Content-Type", type)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(content))
            .build();
    assertThat(browser.send(put, HttpResponse.BodyHandlers.discarding()).statusCode())
        .isEqualTo(200);
    String id = JsonPath.read(ticket, "$.assetId");
    json(
        mvc.post()
            .uri("/api/v1/assets/" + id + "/complete")
            .header(HttpHeaders.AUTHORIZATION, token())
            .exchange());
    return UUID.fromString(id);
  }

  private static String json(MvcTestResult result) throws Exception {
    assertThat(result).hasStatus2xxSuccessful();
    return result.getResponse().getContentAsString();
  }

  private String token() {
    return "Bearer "
        + signer
            .accessToken(new UserId(ada), new SessionId(UUID.randomUUID()), "Test", Map.of())
            .value();
  }

  private Map<String, Object> result(UUID asset) {
    await("result for " + asset)
        .atMost(Duration.ofSeconds(40))
        .until(() -> !"SCANNING".equals(row(asset).get("status")));
    return row(asset);
  }

  // The database

  private Map<String, Object> row(UUID asset) {
    return jdbc.sql("select * from assets.assets where id = ?").param(asset).query().singleRow();
  }

  private List<String> keys(UUID asset) {
    return jdbc.sql("select unnest(thumbnail_keys) from assets.assets where id = ?")
        .param(asset)
        .query(String.class)
        .list();
  }

  private boolean exists(String table, UUID id) {
    return count("select count(*) from " + table + " where id = ?", id) == 1;
  }

  private int count(String sql, UUID id) {
    return jdbc.sql(sql).param(id).query(Integer.class).single();
  }

  /**
   * @param deleted anything but null when {@code at} is the moment it was deleted
   */
  private UUID workspace(String at, boolean legalHold, String deleted) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.workspaces
              (id, name, slug, created_by, updated_at, legal_hold, deleted_at)
            values (:id, 'Acme', :slug, :id, now(), :hold, %s)
            """
                .formatted(deleted == null ? "null" : at))
        .param("id", id)
        .param("slug", "w-" + id)
        .param("hold", legalHold)
        .update();
    return id;
  }

  private UUID member(UUID of) {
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
            "insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, 'OWNER')")
        .params(of, id)
        .update();
    return id;
  }

  private UUID asset(UUID of, UUID uploader, String status, String deletedAt) {
    return asset(UUID.randomUUID(), of, uploader, status, deletedAt);
  }

  private UUID asset(UUID id, UUID of, UUID uploader, String status, String deletedAt) {
    var folder = of + "/" + id + "/";
    s3.putObject(it -> it.bucket(UPLOADS).key(folder + "original"), RequestBody.fromString("x"));
    s3.putObject(it -> it.bucket(THUMBNAILS).key(folder + "256.webp"), RequestBody.fromString("x"));
    jdbc.sql(
            """
            insert into assets.assets (id, workspace_id, owner_type, owner_id, uploaded_by,
              file_name, content_type, size_bytes, object_key, status, thumbnail_keys, deleted_at,
              updated_at)
            values (:id, :workspace, 'CHANNEL', :id, :user, 'a.txt', 'text/plain', 5, :key, :status,
              array[:thumbnail], %s, now())
            """
                .formatted(deletedAt))
        .param("id", id)
        .param("workspace", of)
        .param("user", uploader)
        .param("key", folder + "original")
        .param("status", status)
        .param("thumbnail", folder + "256.webp")
        .update();
    return id;
  }

  private UUID message(UUID of, UUID author, String deletedAt, UUID root) {
    var id = UUID.randomUUID();
    if (root == null) {
      jdbc.sql(
              """
              insert into messaging.channels
                (id, workspace_id, kind, name, visibility, created_by, updated_at)
              values (:id, :workspace, 'CHANNEL', :name, 'PUBLIC', :user, now())
              """)
          .param("id", id)
          .param("workspace", of)
          .param("name", "c-" + id)
          .param("user", author)
          .update();
      jdbc.sql(
              """
              insert into messaging.channel_members (channel_id, user_id, workspace_id, role)
              values (?, ?, ?, 'OWNER')
              """)
          .params(id, author, of)
          .update();
    } else {
      jdbc.sql("insert into messaging.thread_participants (root_id, user_id) values (?, ?)")
          .params(root, author)
          .update();
    }
    jdbc.sql(
            """
            insert into messaging.messages (id, workspace_id, channel_id, thread_root_id, author_id,
              client_id, text, deleted_at, updated_at)
            values (:id, :workspace, :channel, :root, :user, :id, 'hi', %s, now())
            """
                .formatted(deletedAt))
        .param("id", id)
        .param("workspace", of)
        .param("channel", root == null ? id : root)
        .param("root", root, java.sql.Types.OTHER)
        .param("user", author)
        .update();
    jdbc.sql("insert into messaging.reactions (message_id, user_id, emoji) values (?, ?, ':x:')")
        .params(id, author)
        .update();
    return id;
  }

  private void notification(UUID user, String age) {
    jdbc.sql(
            """
            insert into worker.notifications
              (id, workspace_id, user_id, kind, title, body, link, source_event_id, created_at)
            values (gen_random_uuid(), ?, ?, 'DM', 't', 'b', '/', gen_random_uuid(),
              now() - cast(? as interval))
            """)
        .params(workspace, user, age)
        .update();
  }
}
