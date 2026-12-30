package com.schippernaasttilde.collab.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.events.AssetProcessed;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.events.ScanStatus;
import com.schippernaasttilde.collab.events.ThumbnailCreated;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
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
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Uploads and downloads against real storage. The test plays the browser and the worker. */
@SpringBootTest(
    properties = {
      "namastack.outbox.polling.fixed.interval=100ms",
      "ASSETS_WORKSPACE_QUOTA_BYTES=1000",
      "ASSETS_UPLOADS_PER_MINUTE=20"
    })
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
@SuppressWarnings("unchecked") // JsonPath
class AssetsFlowTests {

  private static final String ASSETS = "/api/v1/assets";
  private static final String RESULTS = "collab.jobs-results.v1";
  private static final byte[] FILE = "a clean file".getBytes();
  private static final byte[] EVIL = "a nasty file".getBytes();

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  /** The stand-in of compose.yaml. */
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

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://assets-flow");
    registry.add("S3_ENDPOINT", AssetsFlowTests::storageUrl);
  }

  /** What messaging will supply. */
  @TestConfiguration(proxyBeanMethods = false)
  static class Channels {

    static final Map<UUID, Set<UUID>> MEMBERS = new ConcurrentHashMap<>();

    @Bean
    AssetAccessPolicy channels() {
      return new AssetAccessPolicy() {
        @Override
        public OwnerType ownerType() {
          return OwnerType.CHANNEL;
        }

        @Override
        public boolean canRead(UUID userId, UUID ownerId) {
          return MEMBERS.getOrDefault(ownerId, Set.of()).contains(userId);
        }

        @Override
        public boolean canUpload(UUID userId, UUID ownerId) {
          return canRead(userId, ownerId);
        }
      };
    }
  }

  private static S3Client s3;

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired KafkaTemplate<Object, Object> worker;
  @Autowired AssetsApi api;
  @Autowired AssetRetention retention;
  @Autowired com.schippernaasttilde.collab.assets.application.port.in.CleanUpScans scans;

  private final HttpClient browser = HttpClient.newHttpClient();
  private UUID workspace;
  private UUID channel;
  private UUID ada;
  private UUID grace;
  private UUID outsider;

  @BeforeAll
  static void createBuckets() {
    s3 =
        S3Client.builder()
            .endpointOverride(URI.create(storageUrl()))
            .region(Region.US_EAST_1)
            .forcePathStyle(true)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("test", "test-secret")))
            .build();
    await()
        .ignoreExceptions()
        .atMost(Duration.ofSeconds(30))
        .until(() -> s3.createBucket(it -> it.bucket("collab-uploads")) != null);
    s3.createBucket(it -> it.bucket("collab-thumbnails"));
  }

  private static String storageUrl() {
    return "http://localhost:" + storage.getMappedPort(8333);
  }

  @BeforeEach
  void createWorkspace() {
    workspace = UUID.randomUUID();
    channel = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', :slug, :id, now())
            """)
        .param("id", workspace)
        .param("slug", "w-" + workspace)
        .update();
    ada = member("MEMBER");
    grace = member("MEMBER");
    outsider = user();
    Channels.MEMBERS.put(channel, Set.of(ada, grace));
  }

  @Test
  void bringsAFileFromOneBrowserToAnother() throws Exception {
    var ticket = json(request(ada, "Überblick.txt", "text/plain", FILE.length), 201);
    var id = UUID.fromString(JsonPath.read(ticket, "$.assetId"));
    assertProblem(get(grace, id, "/download"), 409, "ASSET_NOT_READY");
    assertThat(put(ticket, "text/plain", FILE)).isEqualTo(200);

    var completed = json(complete(ada, id), 200);
    assertThat((String) JsonPath.read(completed, "$.status")).isEqualTo("SCANNING");
    json(complete(ada, id), 200);
    assertProblem(get(grace, id, "/download"), 409, "ASSET_NOT_READY");

    var event = (com.schippernaasttilde.collab.events.AssetUploaded) events(id, 1).getFirst();
    assertThat(event.getHeader().getWorkspaceId()).isEqualTo(workspace);
    assertThat(event.getOwnerId()).isEqualTo(channel);
    assertThat(
            s3.getObjectAsBytes(it -> it.bucket("collab-uploads").key(event.getObjectKey()))
                .asByteArray())
        .isEqualTo(FILE);

    var thumbnail = workspace + "/" + id + "/256.webp";
    s3.putObject(it -> it.bucket("collab-thumbnails").key(thumbnail), RequestBody.fromBytes(FILE));
    report(id, ScanStatus.CLEAN, List.of(thumbnail));

    var found = json(get(grace, id, ""), 200);
    assertThat((Integer) JsonPath.read(found, "$.width")).isEqualTo(4);
    assertThat((Boolean) JsonPath.read(found, "$.hasThumbnail")).isTrue();
    var redirect = get(grace, id, "/download");
    assertThat(redirect).hasStatus(302);
    var file = fetch(redirect.getResponse().getHeader(HttpHeaders.LOCATION));
    assertThat(file.body()).isEqualTo(FILE);
    assertThat(file.headers().firstValue("content-disposition"))
        .contains("attachment; filename*=UTF-8''%C3%9Cberblick.txt");
    String url =
        JsonPath.read(json(get(grace, id, "/thumbnail?size=256&redirect=false"), 200), "$.url");
    assertThat(fetch(url).headers().firstValue("content-type")).contains("image/webp");
    assertProblem(get(grace, id, "/thumbnail?size=1024"), 404, "THUMBNAIL_NOT_FOUND");
    assertProblem(get(grace, id, "/thumbnail?size=7"), 404, "THUMBNAIL_NOT_FOUND");

    assertThat(events(id, 1)).as("completing twice").hasSize(1);
  }

  @Test
  void neverServesAFileThatWasReplacedAfterTheScan() throws Exception {
    var ticket = json(request(ada, "a.txt", "text/plain", FILE.length), 201);
    var id = UUID.fromString(JsonPath.read(ticket, "$.assetId"));
    put(ticket, "text/plain", FILE);
    json(complete(ada, id), 200);
    report(id, ScanStatus.CLEAN, List.of());

    assertThat(put(ticket, "text/plain", EVIL)).as("the URL still works").isEqualTo(200);
    json(complete(ada, id), 200);

    String url = JsonPath.read(json(get(grace, id, "/download?redirect=false"), 200), "$.url");
    assertThat(fetch(url).body()).isEqualTo(FILE);
  }

  @Test
  void onlyAcceptsTheAnnouncedTypeAndSize() throws Exception {
    var ticket = json(request(ada, "a.txt", "text/plain", FILE.length), 201);
    var id = UUID.fromString(JsonPath.read(ticket, "$.assetId"));

    assertThat(put(ticket, "text/html", FILE)).isEqualTo(403);
    assertThat(put(ticket, "text/plain", "much longer than that".getBytes())).isEqualTo(403);
    assertProblem(complete(ada, id), 409, "UPLOAD_INCOMPLETE");
    assertThat(storedEvents(id)).isZero();

    assertThat(put(ticket, "text/plain", FILE)).isEqualTo(200);
    assertThat(complete(ada, id)).hasStatusOk();
  }

  @Test
  void refusesInvalidUploads() {
    assertThat(request(ada, "/", "nope", 0))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].code")
        .asArray()
        .containsExactly("INVALID_FILE_NAME", "INVALID_CONTENT_TYPE", "INVALID_FILE_SIZE");
    assertThat(request(ada, " ", "", 5))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].code")
        .asArray()
        .containsExactly("INVALID_FILE_NAME", "INVALID_CONTENT_TYPE");
    assertProblem(request(outsider, "a.txt", "text/plain", 5), 403, "NOT_PERMITTED");
    Channels.MEMBERS.put(channel, Set.of(ada, outsider));
    assertProblem(request(outsider, "a.txt", "text/plain", 5), 403, "NOT_PERMITTED");
    assertProblem(request(grace, "a.txt", "text/plain", 5), 403, "NOT_PERMITTED");
  }

  @Test
  void keepsAWorkspaceWithinItsQuota() throws Exception {
    json(request(ada, "a.txt", "text/plain", 600), 201);
    assertProblem(request(grace, "b.txt", "text/plain", 401), 413, "QUOTA_EXCEEDED");
    json(request(grace, "b.txt", "text/plain", 400), 201);
  }

  @Test
  void limitsUploadsPerUser() {
    for (int i = 0; i < 20; i++) {
      assertThat(request(ada, "a.txt", "text/plain", 1)).hasStatus(201);
    }
    var refused = request(ada, "a.txt", "text/plain", 1);
    assertProblem(refused, 429, "RATE_LIMITED");
    assertThat(Integer.parseInt(refused.getResponse().getHeader(HttpHeaders.RETRY_AFTER)))
        .isBetween(1, 5);
    assertThat(request(grace, "a.txt", "text/plain", 1)).hasStatus(201);
  }

  @Test
  void hidesFilesFromThoseWhoCannotReadTheChannel() throws Exception {
    var id = ready(ada);

    for (var path : List.of("", "/download", "/thumbnail")) {
      assertProblem(get(outsider, id, path), 404, "ASSET_NOT_FOUND");
    }
    assertProblem(complete(grace, id), 404, "ASSET_NOT_FOUND");
    assertProblem(delete(outsider, id), 404, "ASSET_NOT_FOUND");
    var several = ASSETS + "?ids=" + id + "&ids=" + UUID.randomUUID();
    assertThat((List<String>) JsonPath.read(json(call(outsider, several), 200), "$.items"))
        .isEmpty();
    assertThat((List<String>) JsonPath.read(json(call(grace, several), 200), "$.items[*].id"))
        .containsExactly(id.toString());
    assertThat(mvc.get().uri(ASSETS + "/" + id)).hasStatus(401);
  }

  @Test
  void quarantinesInfectedFiles() throws Exception {
    var id = scanning(ada);
    report(id, ScanStatus.INFECTED, List.of());

    assertProblem(get(ada, id, "/download"), 409, "ASSET_NOT_READY");
    assertThat(attach(ada, id)).isEqualTo(new AttachmentCheck.NotAttachable(Set.of(id)));
    assertThat(delete(ada, id)).hasStatus(204);
  }

  @Test
  void attachesOnlyOwnReadyFilesOfTheChannel() throws Exception {
    var id = ready(ada);
    var pending =
        UUID.fromString(
            JsonPath.read(json(request(ada, "b.txt", "text/plain", 5), 201), "$.assetId"));

    assertThat(attach(ada, id)).isEqualTo(new AttachmentCheck.Attachable());
    assertThat(attach(grace, id)).isEqualTo(new AttachmentCheck.NotAttachable(Set.of(id)));
    assertThat(attach(ada, id, pending))
        .isEqualTo(new AttachmentCheck.NotAttachable(Set.of(pending)));
    assertThat(
            api.checkAttachable(workspace, ada, OwnerType.CHANNEL, UUID.randomUUID(), List.of(id)))
        .isEqualTo(new AttachmentCheck.NotAttachable(Set.of(id)));
    assertThat(api.find(List.of(id))).extracting(AssetSummary::fileName).containsExactly("a.txt");
  }

  @Test
  void deletesAndPurges() throws Exception {
    var id = ready(ada);
    assertProblem(delete(grace, id), 403, "NOT_PERMITTED");
    assertThat(delete(member("ADMIN"), id)).hasStatus(204);
    assertProblem(delete(ada, id), 409, "ILLEGAL_ASSET_TRANSITION");
    assertThat(get(grace, id, "")).bodyJson().extractingPath("$.status").isEqualTo("DELETED");
    var deleted = (com.schippernaasttilde.collab.events.AssetDeleted) events(id, 2).getLast();

    var keys = new ArrayList<String>();
    var later = Instant.now().plusSeconds(60);
    retention.purgeDeletedBefore(Instant.now().minusSeconds(60), Set.of(), keys::addAll);
    retention.purgeDeletedBefore(later, Set.of(workspace), keys::addAll);
    assertThat(keys).noneMatch(it -> it.contains(id.toString()));

    assertThatThrownBy(() ->
            retention.purgeDeletedBefore(
                later,
                Set.of(),
                it -> {
                  throw new IllegalStateException("storage is down");
                }))
        .hasMessage("storage is down");
    assertThat(api.find(List.of(id))).as("found again by the next run").hasSize(1);

    assertThat(retention.purgeDeletedBefore(later, Set.of(), keys::addAll).get(workspace))
        .isEqualTo(1);
    assertThat(keys).contains(deleted.getObjectKey(), workspace + "/" + id + "/upload");
    assertThat(api.find(List.of(id))).isEmpty();
  }

  @Test
  void givesUpOnWhatTakesTooLong() throws Exception {
    var stuck = scanning(ada);
    var busy = scanning(ada);
    var forgotten =
        UUID.fromString(
            JsonPath.read(json(request(ada, "b.txt", "text/plain", 5), 201), "$.assetId"));
    jdbc.sql("update assets.assets set updated_at = now() - interval '16 minutes' where id = ?")
        .param(stuck)
        .update();

    scans.failStuckScans();
    assertThat(status(stuck)).isEqualTo("FAILED");
    assertThat(status(busy)).isEqualTo("SCANNING");

    assertThat(retention.expireStaleUploads(Instant.now().minusSeconds(3600))).isZero();
    assertThat(retention.expireStaleUploads(Instant.now().plusSeconds(60))).isPositive();
    assertThat(status(forgotten)).isEqualTo("DELETED");
    assertThat(status(busy)).isEqualTo("SCANNING");
  }

  @Test
  void showsAvatarsToPeopleOfTheSameWorkspaces() throws Exception {
    var ticket = json(request(ada, OwnerType.USER, ada, "me.png", "image/png", FILE.length), 201);
    var id = UUID.fromString(JsonPath.read(ticket, "$.assetId"));

    assertThat(get(grace, id, "")).hasStatusOk();
    assertThat(get(outsider, id, "")).hasStatus(404);
    assertProblem(
        request(grace, OwnerType.USER, ada, "me.png", "image/png", 5), 403, "NOT_PERMITTED");
    assertProblem(
        request(ada, OwnerType.DOCUMENT, channel, "me.png", "image/png", 5), 403, "NOT_PERMITTED");
  }

  /** A record that cannot be read must not stop the ones behind it. */
  @Test
  void setsUnreadableRecordsAside() throws Exception {
    var id = scanning(ada);
    var poison = UUID.randomUUID().toString();
    try (var producer =
        new KafkaProducer<>(
            Map.of("bootstrap.servers", (Object) kafka.getBootstrapServers()),
            new StringSerializer(),
            new ByteArraySerializer())) {
      for (int partition = 0; partition < worker.partitionsFor(RESULTS).size(); partition++) {
        producer.send(new ProducerRecord<>(RESULTS, partition, poison, "not avro".getBytes()));
      }
    }
    worker.send(
        RESULTS,
        UUID.randomUUID().toString(),
        new ThumbnailCreated(header(), UUID.randomUUID(), 1L, "of/a/document")); // for Canvas

    report(id, ScanStatus.CLEAN, List.of());
    awaitDeadLetter(poison);
  }

  /** Trying again does not complete it. */
  @Test
  void setsIncompleteResultsAside() throws Exception {
    var id = scanning(ada);
    var key = UUID.randomUUID().toString();
    worker.send(
        RESULTS,
        key,
        new AssetProcessed(header(), id, ScanStatus.CLEAN, List.of(" "), 4, 3, "abc", null));
    awaitDeadLetter(key);
    assertThat(status(id)).isEqualTo("SCANNING");
  }

  private void awaitDeadLetter(String key) {
    try (var consumer =
        new KafkaConsumer<>(
            consumerConfig(), new StringDeserializer(), new ByteArrayDeserializer())) {
      consumer.subscribe(List.of(RESULTS + ".dlt"));
      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> {
            for (var it : consumer.poll(Duration.ofMillis(200))) {
              if (key.equals(it.key())) {
                return true;
              }
            }
            return false;
          });
    }
  }

  // The browser

  private MvcTestResult request(UUID user, String fileName, String contentType, long size) {
    return request(user, OwnerType.CHANNEL, channel, fileName, contentType, size);
  }

  private MvcTestResult request(
      UUID user, OwnerType type, UUID owner, String fileName, String contentType, long size) {
    var body =
        """
        {"workspaceId": "%s", "ownerType": "%s", "ownerId": "%s", "fileName": "%s",
         "contentType": "%s", "sizeBytes": %d}
        """
            .formatted(workspace, type, owner, fileName, contentType, size);
    return mvc.post()
        .uri(ASSETS + "/uploads")
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private int put(String ticket, String contentType, byte[] body) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create(JsonPath.read(ticket, "$.uploadUrl")))
            .header("Content-Type", contentType)
            .PUT(HttpRequest.BodyPublishers.ofByteArray(body))
            .build();
    return browser.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
  }

  private HttpResponse<byte[]> fetch(String url) throws Exception {
    var answer =
        browser.send(
            HttpRequest.newBuilder(URI.create(url)).build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(answer.statusCode()).isEqualTo(200);
    return answer;
  }

  private MvcTestResult call(UUID user, String uri) {
    return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, token(user)).exchange();
  }

  private MvcTestResult get(UUID user, UUID asset, String path) {
    return call(user, ASSETS + "/" + asset + path);
  }

  private MvcTestResult complete(UUID user, UUID asset) {
    return mvc.post()
        .uri(ASSETS + "/" + asset + "/complete")
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .exchange();
  }

  private MvcTestResult delete(UUID user, UUID asset) {
    return mvc.method(HttpMethod.DELETE)
        .uri(ASSETS + "/" + asset)
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .exchange();
  }

  private String token(UUID user) {
    var token = signer.accessToken(user, UUID.randomUUID(), "Test", Map.of());
    return "Bearer " + token.value();
  }

  private static String json(MvcTestResult result, int status) throws Exception {
    assertThat(result).hasStatus(status);
    return result.getResponse().getContentAsString();
  }

  private static void assertProblem(MvcTestResult result, int status, String code) {
    assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
  }

  private UUID scanning(UUID user) throws Exception {
    var ticket = json(request(user, "a.txt", "text/plain", FILE.length), 201);
    put(ticket, "text/plain", FILE);
    var id = UUID.fromString(JsonPath.read(ticket, "$.assetId"));
    json(complete(user, id), 200);
    return id;
  }

  private UUID ready(UUID user) throws Exception {
    var id = scanning(user);
    report(id, ScanStatus.CLEAN, List.of());
    return id;
  }

  private AttachmentCheck attach(UUID user, UUID... assets) {
    return api.checkAttachable(workspace, user, OwnerType.CHANNEL, channel, List.of(assets));
  }

  // The worker

  private void report(UUID asset, ScanStatus result, List<String> thumbnails) {
    worker.send(
        RESULTS,
        channel.toString(),
        new AssetProcessed(header(), asset, result, thumbnails, 4, 3, "abc", null));
    await().atMost(Duration.ofSeconds(20)).until(() -> !status(asset).equals("SCANNING"));
  }

  private EventHeader header() {
    return new EventHeader(UUID.randomUUID(), Instant.now(), workspace, null);
  }

  private String status(UUID asset) {
    return jdbc.sql("select status from assets.assets where id = ?")
        .param(asset)
        .query(String.class)
        .single();
  }

  private int storedEvents(UUID asset) {
    return jdbc.sql("select count(*) from modulith.outbox_record where record_key = ?")
        .param(asset.toString())
        .query(Integer.class)
        .single();
  }

  private static Map<String, Object> consumerConfig() {
    return Map.of(
        "bootstrap.servers", kafka.getBootstrapServers(),
        "group.id", UUID.randomUUID().toString(),
        "auto.offset.reset", "earliest");
  }

  private List<SpecificRecord> events(UUID asset, int expected) {
    var records = new ArrayList<SpecificRecord>();
    var config = new java.util.HashMap<>(consumerConfig());
    config.put("schema.registry.url", "mock://assets-flow");
    config.put("specific.avro.reader", true);
    config.put("key.deserializer", StringDeserializer.class);
    config.put("value.deserializer", KafkaAvroDeserializer.class);
    try (var consumer = new KafkaConsumer<String, SpecificRecord>(config)) {
      consumer.subscribe(List.of("collab.assets.v1"));
      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> {
            for (var it : consumer.poll(Duration.ofMillis(200))) {
              if (asset.toString().equals(it.key())) {
                records.add(it.value());
              }
            }
            return records.size() >= expected;
          });
    }
    return records;
  }

  // The world around it

  private UUID user() {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.users (id, idp_issuer, idp_subject, email, display_name, updated_at)
            values (:id, 'test', :name, :name || '@example.com', 'Test', now())
            """)
        .param("id", id)
        .param("name", id.toString())
        .update();
    return id;
  }

  private UUID member(String role) {
    var id = user();
    jdbc.sql("insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, ?)")
        .params(workspace, id, role)
        .update();
    return id;
  }
}
