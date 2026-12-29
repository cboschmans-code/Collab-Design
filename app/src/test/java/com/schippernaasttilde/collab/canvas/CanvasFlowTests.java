package com.schippernaasttilde.collab.canvas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.canvas.application.port.in.RetainCanvas;
import com.schippernaasttilde.collab.worker.WorkerInstance;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** Documents over real HTTP, because of the large uploads, with a worker for search. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "namastack.outbox.polling.fixed.interval=100ms")
@PostgresTest
@Testcontainers
@SuppressWarnings("unchecked") // JsonPath
class CanvasFlowTests {

  private static final int MB = 1_048_576;

  /** What sync listens to. */
  private static final List<String> TOLD = new CopyOnWriteArrayList<>();

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  private static ConfigurableApplicationContext worker;
  private static RedisMessageListenerContainer listener;

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://canvas-flow");
  }

  @Autowired ApplicationContext app;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired StringRedisTemplate redisClient;
  @Autowired DocumentAccess access;
  @Autowired CanvasSnapshots snapshots;
  @Autowired CanvasRetention retention;
  @Autowired RetainCanvas thinning;
  @LocalServerPort int port;

  private final HttpClient browser = HttpClient.newHttpClient();
  private UUID workspace;
  private UUID ada;
  private UUID grace;
  private UUID guest;
  private UUID admin;
  private UUID owner;
  private UUID outsider;

  private record Answer(int status, byte[] bytes, HttpResponse<byte[]> response) {
    String text() {
      return new String(bytes, StandardCharsets.UTF_8);
    }

    <T> T read(String path) {
      return JsonPath.read(text(), path);
    }
  }

  @BeforeEach
  void createWorkspace() {
    if (listener == null) {
      listener = new RedisMessageListenerContainer();
      listener.setConnectionFactory(redisClient.getConnectionFactory());
      listener.addMessageListener(
          (message, pattern) -> TOLD.add(new String(message.getChannel()) + " " + message),
          new PatternTopic("collab:canvas:*"));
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
    ada = member("MEMBER");
    grace = member("MEMBER");
    guest = member("GUEST");
    admin = member("ADMIN");
    owner = member("OWNER");
    outsider = user();
  }

  @AfterAll
  static void stop() throws Exception {
    if (worker != null) {
      worker.close();
      worker = null;
    }
    listener.destroy();
    listener = null;
  }

  @Test
  void createsAndFindsDocuments() {
    var created = ok(create(ada, " Road map "), 201);
    assertThat(created.<String>read("$.title")).isEqualTo("Road map");
    assertThat(created.<String>read("$.myAccess")).isEqualTo("EDIT");
    assertThat(created.<Boolean>read("$.canManage")).isTrue();
    assertThat(created.<Boolean>read("$.collaborationEnabled")).isFalse();
    assertThat(created.<Object>read("$.syncUrl")).isNull();
    var id = id(created);

    problem(create(guest, "Mine"), 403, "NOT_PERMITTED");
    problem(create(outsider, "Mine"), 404, "WORKSPACE_NOT_FOUND");
    problem(create(ada, " "), 400, "INVALID_REQUEST");
    problem(get(outsider, "/workspaces/" + workspace + "/documents"), 404, "WORKSPACE_NOT_FOUND");
    for (var it : List.of(grace, guest, admin, outsider)) {
      problem(get(it, "/documents/" + id), 404, "DOCUMENT_NOT_FOUND");
    }
    assertThat(ok(get(owner, "/documents/" + id), 200).<String>read("$.myAccess"))
        .isEqualTo("VIEW");

    var second = id(create(ada, "100% done"));
    assertThat(titles(ada, "")).containsExactly("100% done", "Road map");
    assertThat(titles(ada, "?query=ROAD")).containsExactly("Road map");
    assertThat(titles(ada, "?query=%25")).as("no wildcard").containsExactly("100% done");
    assertThat(titles(owner, "?ownedByMe=true")).isEmpty();
    assertThat(titles(owner, "")).hasSize(2);
    assertThat(titles(admin, "")).isEmpty();

    var page = ok(get(ada, "/workspaces/" + workspace + "/documents?limit=1"), 200);
    assertThat(page.<List<String>>read("$.items[*].id")).containsExactly(second.toString());
    assertThat(titles(ada, "?limit=1&cursor=" + page.read("$.nextCursor")))
        .containsExactly("Road map");
  }

  @Test
  void sharesDocuments() {
    var id = id(create(ada, "Plan"));
    var channel = channel(ada, admin, guest);
    var path = "/documents/" + id;
    problem(share(grace, id, user(grace, "EDITOR")), 404, "DOCUMENT_NOT_FOUND");
    problem(share(owner, id), 204, null);
    assertThat(share(ada, id, user(grace, "VIEWER")).status()).isEqualTo(204);

    assertThat(ok(get(grace, path), 200).<String>read("$.myAccess")).isEqualTo("VIEW");
    assertThat(ok(get(grace, path), 200).<Boolean>read("$.canManage")).isFalse();
    problem(share(grace, id, user(guest, "EDITOR")), 403, "NOT_PERMITTED");
    problem(rename(grace, id, "Mine"), 403, "NOT_PERMITTED");
    problem(call("DELETE", grace, path, null), 403, "NOT_PERMITTED");

    problem(share(ada, id, user(ada, "VIEWER")), 409, "OWNER_ACCESS_FIXED");
    problem(share(ada, id, user(outsider, "VIEWER")), 404, "SUBJECT_NOT_FOUND");
    problem(share(ada, id, user(grace, "VIEWER"), user(grace, "EDITOR")), 400, "INVALID_REQUEST");
    var foreign = channel(grace);
    problem(share(ada, id, grant("CHANNEL", foreign, "VIEWER")), 404, "SUBJECT_NOT_FOUND");
    assertThat(ok(get(grace, path), 200).<String>read("$.myAccess"))
        .as("a refused change changes nothing")
        .isEqualTo("VIEW");

    assertThat(share(ada, id, user(grace, "EDITOR"), grant("CHANNEL", channel, "VIEWER")).status())
        .isEqualTo(204);
    assertThat(ok(get(admin, path), 200).<String>read("$.myAccess")).isEqualTo("VIEW");
    problem(get(guest, path), 404, "DOCUMENT_NOT_FOUND");
    assertThat(titles(admin, "")).containsExactly("Plan");
    assertThat(titles(guest, "")).isEmpty();
    var grants = ok(get(ada, path + "/grants"), 200);
    assertThat(grants.<List<String>>read("$.items[?(@.subjectType == 'USER')].name"))
        .containsExactly("Test");
    assertThat(grants.<List<String>>read("$.items[?(@.subjectType == 'CHANNEL')].name"))
        .containsExactly("c-" + channel);
    assertThat(
            ok(get(grace, path + "/grants"), 200)
                .<List<String>>read("$.items[?(@.subjectType == 'CHANNEL')].name"))
        .as("not the name of a private channel")
        .allMatch(it -> it == null);

    assertThat(share(ada, id, "{\"subjectType\": \"WORKSPACE\", \"role\": \"VIEWER\"}").status())
        .isEqualTo(204);
    assertThat(titles(grace, "")).containsExactly("Plan");
    assertThat(titles(guest, "")).isEmpty();
    assertThat(auditActions(ada)).contains("DOCUMENT_SHARING_CHANGED");
  }

  @Test
  void editorsShareToo() {
    var id = id(create(ada, "Plan"));
    var path = "/documents/" + id;
    ok(share(ada, id, user(grace, "EDITOR"), user(guest, "EDITOR")), 204);
    assertThat(ok(get(grace, path), 200).<Boolean>read("$.canShare")).isTrue();
    assertThat(ok(get(grace, path), 200).<Boolean>read("$.canManage")).isFalse();
    assertThat(ok(get(guest, path), 200).<Boolean>read("$.canShare")).isFalse();

    var everyone =
        new String[] {user(grace, "EDITOR"), user(guest, "EDITOR"), user(admin, "VIEWER")};
    problem(share(guest, id, everyone), 403, "NOT_PERMITTED");
    ok(share(grace, id, everyone), 204);
    assertThat(ok(get(admin, path), 200).<String>read("$.myAccess")).isEqualTo("VIEW");
    problem(share(grace, id, user(ada, "VIEWER")), 409, "OWNER_ACCESS_FIXED");
    problem(call("DELETE", grace, path, null), 403, "NOT_PERMITTED");
  }

  @Test
  void tellsPeopleAndSync() {
    var id = id(create(ada, "Plan"));
    var channel = channel(ada, admin, guest);
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    awaitTold("permissions-changed", id, grace.toString());
    ok(share(ada, id, user(grace, "VIEWER"), grant("CHANNEL", channel, "EDITOR")), 204);
    awaitTold("permissions-changed", id, "\"userIds\":null");
    ok(rename(ada, id, "Plan B"), 204);
    awaitTold("document-events", id, "Plan B");
    ok(call("DELETE", ada, "/documents/" + id, null), 204);
    awaitTold("document-events", id, "document.deleted");

    var shared = events(id, "DocumentShared");
    assertThat(shared).hasSize(2);
    assertThat(shared.get(0)).contains(grace.toString()).doesNotContain(admin.toString());
    assertThat(shared.get(1))
        .contains(admin.toString())
        .doesNotContain(grace.toString(), guest.toString());
    assertThat(events(id, "CanvasUpdated")).hasSize(2);
    assertThat(events(id, "DocumentDeleted")).hasSize(1);
  }

  @Test
  void changesOwnership() {
    var id = id(create(ada, "Plan"));
    var path = "/documents/" + id + "/transfer-ownership";
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    problem(give(grace, path, grace), 403, "NOT_PERMITTED");
    problem(give(ada, path, outsider), 404, "SUBJECT_NOT_FOUND");
    problem(give(ada, path, guest), 409, "GUEST_CANNOT_OWN");
    problem(give(admin, path, admin), 404, "DOCUMENT_NOT_FOUND");
    problem(give(owner, path, owner), 403, "NOT_PERMITTED");

    assertThat(give(ada, path, ada).status()).as("already the owner").isEqualTo(204);
    assertThat(give(ada, path, grace).status()).isEqualTo(204);
    assertThat(ok(get(ada, "/documents/" + id), 200).<String>read("$.myAccess")).isEqualTo("EDIT");
    problem(give(ada, path, ada), 403, "NOT_PERMITTED");

    leave(grace);
    assertThat(give(admin, path, ada).status()).as("the owner has left").isEqualTo(204);
    assertThat(ok(get(ada, "/documents/" + id), 200).<String>read("$.ownerId"))
        .isEqualTo(ada.toString());
  }

  @Test
  void forgetsWhoLeft() {
    var id = id(create(ada, "Plan"));
    ok(share(ada, id, user(grace, "EDITOR")), 204);
    assertThat(access.readableDocumentIds(grace, workspace)).containsExactly(id);
    ok(call("DELETE", admin, "/workspaces/" + workspace + "/members/" + grace, null), 204);
    problem(get(grace, "/documents/" + id), 404, "DOCUMENT_NOT_FOUND");
    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(ok(get(ada, "/documents/" + id + "/grants"), 200).<List<?>>read("$.items"))
                .isEmpty());
    assertThat(access.readableDocumentIds(grace, workspace)).isEmpty();
    join(grace, "MEMBER");
    problem(get(grace, "/documents/" + id), 404, "DOCUMENT_NOT_FOUND");
  }

  /** What is missing or null is refused before any use case runs. */
  @Test
  void refusesIncompleteRequests() {
    var id = id(create(ada, "Plan"));
    var path = "/documents/" + id;
    for (var body : List.of("", "not json", "[]", "{}")) {
      problem(
          call("POST", ada, "/workspaces/" + workspace + "/documents", body),
          400,
          "INVALID_REQUEST");
      problem(call("PATCH", ada, path, body), 400, "INVALID_REQUEST");
      problem(call("PUT", ada, path + "/grants", body), 400, "INVALID_REQUEST");
      problem(call("POST", ada, path + "/versions", body), 400, "INVALID_REQUEST");
    }
    for (var grants : List.of("null", "{\"subjectType\": \"USER\", \"role\": \"VIEWER\"}")) {
      var refused = share(ada, id, grants);
      problem(refused, 400, "INVALID_REQUEST");
      assertThat(refused.<List<String>>read("$.errors[*].code")).containsExactly("INVALID_GRANTS");
    }
    var blank = create(outsider, " ");
    problem(blank, 400, "INVALID_REQUEST");
    assertThat(blank.<List<String>>read("$.errors[*].field")).containsExactly("title");
  }

  @Test
  void savesWithoutCollaboration() {
    var id = id(create(ada, "Plan"));
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    var empty = ok(get(ada, "/documents/" + id + "/state"), 200);
    assertThat(empty.bytes()).isEmpty();
    assertThat(version(empty)).isEqualTo("0");

    var saved = ok(save(ada, id, 0, bytes(100), projection(id, "Budget")), 200);
    assertThat(saved.<Integer>read("$.snapshotVersion")).isEqualTo(1);
    assertThat(saved.<Boolean>read("$.overSoftLimit")).isFalse();
    var stale = save(ada, id, 0, bytes(100), null);
    problem(stale, 409, "STALE_BASE_VERSION");
    assertThat(stale.<Integer>read("$.currentVersion")).isEqualTo(1);
    problem(save(grace, id, 1, bytes(100), null), 403, "NOT_PERMITTED");
    problem(save(ada, id, 1, new byte[0], null), 400, "INVALID_REQUEST");

    var state = ok(get(grace, "/documents/" + id + "/state"), 200);
    assertThat(state.bytes()).isEqualTo(bytes(100));
    assertThat(version(state)).isEqualTo("1");

    problem(collaborate(ada, true), 403, "NOT_PERMITTED");
    assertThat(collaborate(admin, true).status()).isEqualTo(204);
    awaitTold("collab-flag-changed", workspace, "true");
    problem(save(ada, id, 1, bytes(100), null), 423, "COLLABORATION_ON");
    assertThat(ok(get(ada, "/documents/" + id), 200).<String>read("$.syncUrl"))
        .startsWith("ws")
        .endsWith("/ws/canvas");
  }

  @Test
  void onlySyncUsesTheInternalApi() {
    var id = id(create(ada, "Plan"));
    var path = "/internal/canvas/documents/" + id;
    var body = "{\"userId\": \"%s\"}".formatted(ada);
    assertThat(send("GET", token(ada), path + "/state", null, null).status()).isIn(401, 403);
    assertThat(send("GET", null, path + "/state", null, null).status()).isEqualTo(401);
    assertThat(send("GET", serviceToken(), "/api/v1/documents/" + id, null, null).status())
        .isIn(401, 403);

    var decision = ok(internal("POST", path + "/access", body), 200);
    assertThat(decision.<String>read("$.access")).isEqualTo("EDIT");
    assertThat(decision.<String>read("$.workspaceId")).isEqualTo(workspace.toString());
    assertThat(
            ok(internal("POST", path + "/access", body.replace("" + ada, "" + grace)), 200)
                .<String>read("$.access"))
        .isEqualTo("NONE");
    var unknown = "/internal/canvas/documents/" + UUID.randomUUID();
    assertThat(ok(internal("POST", unknown + "/access", body), 200).<String>read("$.access"))
        .isEqualTo("NONE");
    problem(internal("GET", unknown + "/state", null), 404, "DOCUMENT_NOT_FOUND");

    var batch =
        ok(
            internal(
                "POST",
                "/internal/canvas/documents/access-batch",
                "{\"documentId\": \"%s\", \"userIds\": [\"%s\", \"%s\", \"%s\"]}"
                    .formatted(id, ada, owner, outsider)),
            200);
    assertThat(batch.<Map<String, String>>read("$"))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(ada.toString(), "EDIT", owner.toString(), "VIEW", outsider.toString(), "NONE"));
  }

  @Test
  void storesSnapshotsOnce() throws Exception {
    var id = id(create(ada, "Plan"));
    var state = bytes(9 * MB);
    Callable<Answer> store = () -> store(id, 0, state, projection(id, "Budget"), "1-1");
    try (var threads = Executors.newFixedThreadPool(3)) {
      for (var it : threads.invokeAll(List.of(store, store, store))) {
        assertThat(ok(it.get(), 201).<Integer>read("$.snapshotVersion")).isEqualTo(1);
      }
    }
    assertThat(snapshotCount(id)).isEqualTo(1);
    var stale = store(id, 0, bytes(10), null, "1-2");
    problem(stale, 409, "STALE_BASE_VERSION");
    assertThat(stale.<Integer>read("$.currentVersion")).isEqualTo(1);

    var loaded = ok(internal("GET", "/internal/canvas/documents/" + id + "/state", null), 200);
    assertThat(loaded.bytes()).isEqualTo(state);
    assertThat(version(loaded)).isEqualTo("1");
    assertThat(loaded.response().headers().firstValue("X-Workspace-Id"))
        .contains(workspace.toString());
    assertThat(snapshots.latest(id).orElseThrow().projectionJson()).contains("Budget");
  }

  /** The requests come from the contract test of canvas sync, byte for byte. */
  @Test
  void answersWhatSyncReallySends() throws IOException {
    var id = id(create(ada, "Plan"));
    var ids =
        Map.of(
            "11111111-1111-4111-8111-111111111111", id,
            "33333333-3333-4333-8333-333333333333", ada,
            "44444444-4444-4444-8444-444444444444", owner,
            "55555555-5555-4555-8555-555555555555", outsider);
    List<Map<String, Object>> recorded;
    try (var file = getClass().getResourceAsStream("/recordings/canvas-internal.json")) {
      recorded = JsonPath.parse(file).read("$[*]");
    }
    assertThat(recorded).hasSizeGreaterThan(8);
    var answers = new ArrayList<Answer>();
    for (var it : recorded) {
      // One byte per character, so that the state survives. The ids are all as long.
      var path = (String) it.get("path");
      var body =
          new String(
              Base64.getDecoder().decode((String) it.get("body")), StandardCharsets.ISO_8859_1);
      for (var each : ids.entrySet()) {
        path = path.replace(each.getKey(), each.getValue().toString());
        body = body.replace(each.getKey(), each.getValue().toString());
      }
      var bytes = body.isEmpty() ? null : body.getBytes(StandardCharsets.ISO_8859_1);
      var type = (String) it.get("contentType");
      var answer = send((String) it.get("method"), serviceToken(), path, type, bytes);
      answers.add(ok(answer, (Integer) it.get("status")));
    }
    assertThat(answers.getFirst().<String>read("$.access")).isEqualTo("EDIT");
    assertThat(snapshotCount(id)).isEqualTo(2);
    assertThat(
            jdbc.sql(
                    """
                    select projection is not null from canvas.snapshots
                    where document_id = ? and editor_ids = array[?] order by version
                    """)
                .params(id, ada)
                .query(Boolean.class)
                .list())
        .as("the first projection was accepted, the second left out")
        .containsExactly(true, false);
  }

  @Test
  void limitsTheSizeOfAState() {
    var id = id(create(ada, "Plan"));
    var over = store(id, 0, bytes(10 * MB + 1), projection(id, "Budget"), "1-1");
    problem(over, 413, "STATE_OVER_SOFT_LIMIT");
    assertThat(over.<Integer>read("$.snapshotVersion")).as("stored all the same").isEqualTo(1);
    problem(
        store(id, 1, bytes(20 * MB + 1), projection(id, "Budget"), "1-2"), 413, "STATE_TOO_LARGE");
    assertThat(snapshotCount(id)).isEqualTo(1);
  }

  @Test
  void storesAStateWithoutAValidProjection() {
    var id = id(create(ada, "Plan"));
    assertThat(store(id, 0, bytes(10), "{\"pages\": 1}", "1-1").status()).isEqualTo(201);
    assertThat(
            jdbc.sql("select projection_status from canvas.documents where id = ?")
                .param(id)
                .query(String.class)
                .single())
        .isEqualTo("INVALID");
    assertThat(store(id, 1, bytes(10), projection(id, "a"), "1-2").status()).isEqualTo(201);
  }

  @Test
  void keepsNamedVersions() {
    var id = id(create(ada, "Plan"));
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    var path = "/documents/" + id + "/versions";
    problem(call("POST", ada, path, "{\"name\": \"First\"}"), 404, "VERSION_NOT_FOUND");
    ok(save(ada, id, 0, bytes(10), projection(id, "one")), 200);
    ok(save(ada, id, 1, bytes(20), projection(id, "two")), 200);
    problem(call("POST", grace, path, "{\"name\": \"Mine\"}"), 403, "NOT_PERMITTED");
    var named = ok(call("POST", ada, path, "{\"name\": \" First \"}"), 201);
    assertThat(named.<String>read("$.name")).isEqualTo("First");
    assertThat(named.<Integer>read("$.version")).isEqualTo(2);

    var list = ok(get(grace, path), 200);
    assertThat(list.<List<String>>read("$.items[*].kind")).containsExactly("NAMED", "AUTO");
    var page = ok(get(grace, path + "?limit=1"), 200);
    assertThat(
            ok(get(grace, path + "?limit=1&cursor=" + page.read("$.nextCursor")), 200)
                .<List<Integer>>read("$.items[*].version"))
        .containsExactly(1);
    assertThat(ok(get(grace, path + "/1/state"), 200).bytes()).isEqualTo(bytes(10));
    problem(get(grace, path + "/9/state"), 404, "VERSION_NOT_FOUND");
    problem(get(guest, path + "/1/state"), 404, "DOCUMENT_NOT_FOUND");
  }

  @Test
  void copiesDocuments() {
    var id = id(create(ada, "Plan"));
    ok(save(ada, id, 0, bytes(10), projection(id, "Budget")), 200);
    ok(share(ada, id, user(grace, "VIEWER"), user(guest, "VIEWER")), 204);
    problem(call("POST", guest, "/documents/" + id + "/duplicate", null), 403, "NOT_PERMITTED");

    var copy = ok(call("POST", grace, "/documents/" + id + "/duplicate", null), 201);
    assertThat(copy.<String>read("$.title")).isEqualTo("Plan (copy)");
    assertThat(copy.<String>read("$.ownerId")).isEqualTo(grace.toString());
    problem(get(ada, "/documents/" + id(copy)), 404, "DOCUMENT_NOT_FOUND");
    assertThat(ok(get(grace, "/documents/" + id(copy) + "/state"), 200).bytes())
        .isEqualTo(bytes(10));
    assertThat(snapshots.latest(id(copy)).orElseThrow().projectionJson())
        .contains(id(copy).toString(), "Budget")
        .doesNotContain(id.toString());
  }

  @Test
  void searchFindsTheLatestTitleAndText() {
    startWorker();
    var id = id(create(ada, "Zebra"));
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    awaitFound(ada, "zebra", id);
    ok(save(ada, id, 0, bytes(10), projection(id, "giraffe")), 200);
    awaitFound(grace, "giraffe", id);
    ok(rename(ada, id, "Okapi"), 204);
    awaitFound(grace, "okapi", id);
    assertThat(found(grace, "giraffe")).as("a rename keeps the text").containsExactly(id + "");
    assertThat(found(grace, "zebra")).isEmpty();
    assertThat(found(admin, "okapi")).isEmpty();
    ok(call("DELETE", ada, "/documents/" + id, null), 204);
    await().atMost(Duration.ofSeconds(20)).until(() -> found(ada, "okapi").isEmpty());
  }

  @Test
  void theWorkerHasTheModuleApi() {
    startWorker();
    var id = id(create(ada, "Plan"));
    ok(save(ada, id, 0, bytes(10), projection(id, "a")), 200);
    assertThat(worker.getBean(DocumentAccess.class).accessOf(ada, id))
        .isEqualTo(DocumentAccessLevel.EDIT);
    assertThat(worker.getBean(CanvasSnapshots.class).latest(id).orElseThrow().yjsState())
        .isEqualTo(bytes(10));
  }

  @Test
  void keepsFewerOldSnapshots() {
    var id = id(create(ada, "Plan"));
    for (int i = 0; i < 5; i++) {
      ok(save(ada, id, i, bytes(10), projection(id, "a")), 200);
    }
    jdbc.sql(
            """
            update canvas.snapshots set created_at = date_trunc('hour', now() - interval '2 days')
              + version * interval '1 minute' where document_id = ?
            """)
        .param(id)
        .update();
    jdbc.sql(
            """
            update canvas.snapshots set kind = 'NAMED', name = 'x', created_by = ?
            where document_id = ? and version = 1
            """)
        .params(ada, id)
        .update();
    hold(true);
    thinning.thinSnapshots();
    assertThat(snapshotCount(id)).as("under legal hold").isEqualTo(5);
    hold(false);
    thinning.thinSnapshots();
    assertThat(
            jdbc.sql("select version from canvas.snapshots where document_id = ? order by version")
                .param(id)
                .query(Long.class)
                .list())
        .containsExactly(1L, 5L);
  }

  @Test
  void purgesDeletedDocuments() {
    var id = id(create(ada, "Plan"));
    var kept = id(create(ada, "Kept"));
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    ok(save(ada, id, 0, bytes(10), projection(id, "a")), 200);
    jdbc.sql("update canvas.documents set thumbnail_key = 'thumb' where id = ?").param(id).update();
    ok(call("DELETE", ada, "/documents/" + id, null), 204);
    problem(get(ada, "/documents/" + id), 404, "DOCUMENT_NOT_FOUND");
    var soon = Instant.now().plusSeconds(60);

    var deleted = new ArrayList<String>();
    assertThat(retention.purgeDeletedBefore(soon, Set.of(workspace), deleted::addAll))
        .doesNotContainKey(workspace);
    assertThat(retention.purgeDeletedBefore(soon, Set.of(), deleted::addAll))
        .containsEntry(workspace, 1);
    assertThat(deleted).contains("thumb");
    assertThat(snapshotCount(id)).isZero();
    assertThat(get(ada, "/documents/" + kept).status()).isEqualTo(200);
    assertThat(retention.purgeWorkspace(workspace, deleted::addAll)).isEqualTo(1);
  }

  @Test
  void filesFollowTheAccessToTheirDocument() {
    var id = id(create(ada, "Plan"));
    var asset = asset(id);
    assertThat(get(ada, "/assets/" + asset).status()).isEqualTo(200);
    assertThat(get(grace, "/assets/" + asset).status()).isEqualTo(404);
    ok(share(ada, id, user(grace, "VIEWER")), 204);
    assertThat(get(grace, "/assets/" + asset).status()).isEqualTo(200);
  }

  @Test
  void twoPeopleCannotSaveOverEachOther() throws Exception {
    var id = id(create(ada, "Plan"));
    ok(share(ada, id, user(grace, "EDITOR")), 204);
    Callable<Answer> one = () -> save(ada, id, 0, bytes(10), null);
    Callable<Answer> two = () -> save(grace, id, 0, bytes(20), null);
    var statuses = new ArrayList<Integer>();
    try (var threads = Executors.newFixedThreadPool(2)) {
      for (var it : threads.invokeAll(List.of(one, two))) {
        statuses.add(it.get().status());
      }
    }
    assertThat(statuses).containsExactlyInAnyOrder(200, 409);
  }

  // Requests

  private Answer create(UUID user, String title) {
    return call(
        "POST", user, "/workspaces/" + workspace + "/documents", "{\"title\": \"" + title + "\"}");
  }

  private Answer rename(UUID user, UUID id, String title) {
    return call("PATCH", user, "/documents/" + id, "{\"title\": \"" + title + "\"}");
  }

  private Answer share(UUID user, UUID id, String... grants) {
    return call(
        "PUT",
        user,
        "/documents/" + id + "/grants",
        "{\"items\": [" + String.join(",", grants) + "]}");
  }

  private static String user(UUID id, String role) {
    return grant("USER", id, role);
  }

  private static String grant(String type, UUID id, String role) {
    return "{\"subjectType\": \"%s\", \"subjectId\": \"%s\", \"role\": \"%s\"}"
        .formatted(type, id, role);
  }

  private Answer give(UUID user, String path, UUID to) {
    return call("POST", user, path, "{\"userId\": \"" + to + "\"}");
  }

  private Answer collaborate(UUID user, boolean on) {
    return call(
        "PUT",
        user,
        "/workspaces/" + workspace + "/canvas-settings",
        "{\"collaborationEnabled\": " + on + "}");
  }

  private List<String> titles(UUID user, String query) {
    return ok(get(user, "/workspaces/" + workspace + "/documents" + query), 200)
        .read("$.items[*].title");
  }

  private Answer save(UUID user, UUID id, long base, byte[] state, String projection) {
    var form =
        new Form().file("state", state).text("baseVersion", "" + base).text("yjsVersion", "13.6");
    if (projection != null) {
      form.json("projection", projection);
    }
    return send("PUT", token(user), "/api/v1/documents/" + id + "/state", form.type(), form.end());
  }

  private Answer store(UUID id, long base, byte[] state, String projection, String streamId) {
    var form =
        new Form()
            .file("state", state)
            .json(
                "meta",
                """
                {"baseVersion": %d, "editorIds": ["%s"], "yjsVersion": "13.6", "streamId": "%s"}
                """
                    .formatted(base, ada, streamId));
    if (projection != null) {
      form.json("projection", projection);
    }
    return send(
        "POST",
        serviceToken(),
        "/internal/canvas/documents/" + id + "/snapshots",
        form.type(),
        form.end());
  }

  private static final class Form {
    private final String boundary = UUID.randomUUID().toString();
    private final ByteArrayOutputStream body = new ByteArrayOutputStream();

    Form file(String name, byte[] content) {
      return part(
          name, "; filename=\"" + name + "\"\r\nContent-Type: application/octet-stream", content);
    }

    Form json(String name, String content) {
      return part(
          name,
          "; filename=\"" + name + "\"\r\nContent-Type: application/json",
          content.getBytes(StandardCharsets.UTF_8));
    }

    Form text(String name, String content) {
      return part(name, "", content.getBytes(StandardCharsets.UTF_8));
    }

    private Form part(String name, String more, byte[] content) {
      body.writeBytes(
          ("--%s\r\nContent-Disposition: form-data; name=\"%s\"%s\r\n\r\n"
                  .formatted(boundary, name, more))
              .getBytes(StandardCharsets.UTF_8));
      body.writeBytes(content);
      body.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
      return this;
    }

    String type() {
      return "multipart/form-data; boundary=" + boundary;
    }

    byte[] end() {
      body.writeBytes(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
      return body.toByteArray();
    }
  }

  private Answer get(UUID user, String path) {
    return call("GET", user, path, null);
  }

  private Answer call(String method, UUID user, String path, String body) {
    return send(
        method,
        token(user),
        "/api/v1" + path,
        body == null ? null : "application/json",
        body == null ? null : body.getBytes(StandardCharsets.UTF_8));
  }

  private Answer internal(String method, String path, String body) {
    return send(
        method,
        serviceToken(),
        path,
        body == null ? null : "application/json",
        body == null ? null : body.getBytes(StandardCharsets.UTF_8));
  }

  private String token(UUID user) {
    return signer.accessToken(user, UUID.randomUUID(), "Test", Map.of()).value();
  }

  private String serviceToken() {
    return signer.serviceToken("canvas-sync").value();
  }

  private Answer send(String method, String token, String path, String type, byte[] body) {
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(30))
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofByteArray(body));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    if (type != null) {
      request.header("Content-Type", type);
    }
    try {
      var response = browser.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
      return new Answer(response.statusCode(), response.body(), response);
    } catch (Exception e) {
      throw new AssertionError(method + " " + path, e);
    }
  }

  private static Answer ok(Answer answer, int status) {
    assertThat(answer.status()).as(() -> answer.text()).isEqualTo(status);
    return answer;
  }

  private static void problem(Answer answer, int status, String code) {
    ok(answer, status);
    if (code != null) {
      assertThat(answer.<String>read("$.code")).isEqualTo(code);
    }
  }

  private static UUID id(Answer created) {
    return UUID.fromString(ok(created, 201).read("$.id"));
  }

  private static String version(Answer state) {
    return state.response().headers().firstValue("X-Snapshot-Version").orElseThrow();
  }

  /** Always the same ones, that do not compress. */
  private static byte[] bytes(int size) {
    var bytes = new byte[size];
    new Random(size).nextBytes(bytes);
    return bytes;
  }

  private static String projection(UUID id, String text) {
    return """
    {"documentId": "%s", "schemaVersion": 1, "pages": [{"id": "p", "name": "Page", "layers": [
      {"id": "l", "type": "text", "name": "Layer", "parentId": null, "bounds": [0, 0, 1, 1],
       "text": ["%s"]}]}]}
    """
        .formatted(id, text);
  }

  // The world around it

  private void startWorker() {
    if (worker == null) {
      worker = WorkerInstance.start(app, List.of(), beans -> {});
    }
  }

  private List<String> found(UUID user, String query) {
    return ok(get(user, "/workspaces/" + workspace + "/search?q=" + query), 200)
        .read("$.items[*].id");
  }

  private void awaitFound(UUID user, String query, UUID id) {
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() -> assertThat(found(user, query)).containsExactly(id.toString()));
  }

  private static void awaitTold(String channel, UUID id, String text) {
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() ->
            assertThat(TOLD)
                .anyMatch(it ->
                    it.startsWith("collab:canvas:" + channel + " ")
                        && it.contains(id.toString())
                        && it.contains(text)));
  }

  /** What is in the outbox, in order. */
  private List<String> events(UUID document, String type) {
    return jdbc.sql(
            """
            select payload from modulith.outbox_record
            where record_key = :key and (record_type like :type or payload like :type)
            order by created_at
            """)
        .param("key", document.toString())
        .param("type", "%" + type + "%")
        .query(String.class)
        .list();
  }

  private List<String> auditActions(UUID actor) {
    return jdbc.sql("select action from auth.audit_log where workspace_id = ? and actor_id = ?")
        .params(workspace, actor)
        .query(String.class)
        .list();
  }

  private int snapshotCount(UUID document) {
    return jdbc.sql("select count(*) from canvas.snapshots where document_id = ?")
        .param(document)
        .query(Integer.class)
        .single();
  }

  private void hold(boolean on) {
    jdbc.sql("update auth.workspaces set legal_hold = ? where id = ?")
        .params(on, workspace)
        .update();
  }

  private UUID asset(UUID document) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into assets.assets
              (id, workspace_id, owner_type, owner_id, uploaded_by, file_name, content_type,
               size_bytes, object_key, status, updated_at)
            values (:id, :workspace, 'DOCUMENT', :document, :uploader, 'a.png', 'image/png',
                    5, :id::text, 'READY', now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("document", document)
        .param("uploader", ada)
        .update();
    return id;
  }

  private UUID channel(UUID... members) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into messaging.channels
              (id, workspace_id, kind, name, visibility, created_by, updated_at)
            values (:id, :workspace, 'CHANNEL', 'c-' || :id::text, 'PRIVATE', :by, now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("by", members[0])
        .update();
    for (var it : members) {
      jdbc.sql(
              """
              insert into messaging.channel_members (channel_id, user_id, workspace_id, role)
              values (?, ?, ?, 'MEMBER')
              """)
          .params(id, it, workspace)
          .update();
    }
    return id;
  }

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
    join(id, role);
    return id;
  }

  private void join(UUID user, String role) {
    jdbc.sql("insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, ?)")
        .params(workspace, user, role)
        .update();
  }

  private void leave(UUID user) {
    jdbc.sql("delete from auth.workspace_members where workspace_id = ? and user_id = ?")
        .params(workspace, user)
        .update();
  }
}
