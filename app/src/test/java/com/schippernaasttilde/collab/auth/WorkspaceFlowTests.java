package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** Users, workspaces, members and invitations through the REST API, up to Kafka and Redis. */
@SpringBootTest(properties = "namastack.outbox.polling.fixed.interval=100ms")
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
@SuppressWarnings("unchecked") // JsonPath
class WorkspaceFlowTests {

  private static final String WORKSPACES = "/api/v1/workspaces";

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  @DynamicPropertySource
  static void kafka(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://workspace-flow");
  }

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired StringRedisTemplate redisTemplate;
  @Autowired WorkspaceDirectory directory;

  private UUID ada;
  private UUID grace;
  private UUID workspace;

  @BeforeEach
  void createWorkspace() throws Exception {
    ada = user("Ada", true);
    grace = user("Grace", true);
    workspace = create(ada, "Acme", slug());
  }

  @Test
  void makesTheCreatorTheOwner() throws Exception {
    assertThat(directory.roleOf(ada, workspace)).contains(WorkspaceRole.OWNER);
    assertThat(directory.isMember(grace, workspace)).isFalse();
    var me = json(call(ada, HttpMethod.GET, "/api/v1/users/me", null));
    assertThat((String) JsonPath.read(me, "$.user.displayName")).isEqualTo("Ada");
    assertThat((List<String>) JsonPath.read(me, "$.workspaces[*].role")).containsExactly("OWNER");
    assertThat(audit(ada)).containsExactly("MEMBER_ADDED", "WORKSPACE_CREATED");
  }

  @Test
  void sendsEveryChangeOfTheMembersToKafkaInOrder() {
    invite(ada, "MEMBER", grace);
    setRole(ada, grace, "ADMIN");
    assertThat(remove(ada, grace)).hasStatus(204);
    assertThat(call(ada, HttpMethod.DELETE, path(""), null)).hasStatus(204);

    var records = receive(5);

    assertThat(records)
        .extracting(it -> it.getSchema().getName())
        .containsExactly(
            "MemberAdded", "MemberAdded", "RoleChanged", "MemberRemoved", "WorkspaceDeleted");
    var changed = (com.schippernaasttilde.collab.events.RoleChanged) records.get(2);
    assertThat(changed.getUserId()).isEqualTo(grace);
    assertThat(changed.getRole()).hasToString("ADMIN");
    assertThat(changed.getHeader().getWorkspaceId()).isEqualTo(workspace);
    assertThat(changed.getHeader().getActorId()).isEqualTo(ada.toString());
    assertThat(
            records.stream()
                .map(it -> ((org.apache.avro.generic.GenericRecord) it.get(0)).get("eventId")))
        .doesNotHaveDuplicates();
  }

  @Test
  void tellsRedisWhoseAccessChanged() {
    var messages = new CopyOnWriteArrayList<String>();
    try (var connection = redisTemplate.getConnectionFactory().getConnection();
        var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      executor.submit(() ->
          connection.subscribe(
              (message, pattern) -> messages.add(new String(message.getBody())),
              "collab:auth:access-changed".getBytes()));
      await()
          .until(() ->
              redisTemplate.execute(
                      (org.springframework.data.redis.core.RedisCallback<Long>)
                          it -> it.publish("collab:auth:access-changed".getBytes(), new byte[0]))
                  > 0);
      invite(ada, "MEMBER", grace);
      setRole(ada, grace, "GUEST");
      assertThat(remove(ada, ada)).hasStatus(409); // rolled back, so it tells nobody
      assertThat(remove(grace, grace)).hasStatus(204);

      assertThat(call(ada, HttpMethod.DELETE, path(""), null)).hasStatus(204);

      var expected = "{\"userId\":\"%s\",\"workspaceId\":\"%s\"}".formatted(grace, workspace);
      var everyone = "{\"userId\":null,\"workspaceId\":\"%s\"}".formatted(workspace);
      await()
          .untilAsserted(() ->
              assertThat(messages.stream().filter(it -> !it.isEmpty()))
                  .containsExactly(expected, expected, everyone));
      connection.getSubscription().unsubscribe();
    }
  }

  @Test
  void hidesAWorkspaceFromOthers() {
    for (var answer :
        List.of(
            call(grace, HttpMethod.GET, path("/members"), null),
            call(grace, HttpMethod.GET, path("/audit"), null),
            call(grace, HttpMethod.GET, path("/invitations"), null),
            call(grace, HttpMethod.PATCH, path(""), "{\"name\":\"Mine\"}"),
            call(grace, HttpMethod.PUT, path("/legal-hold"), "{\"enabled\":false}"),
            call(grace, HttpMethod.DELETE, path(""), null),
            remove(grace, ada),
            remove(grace, grace),
            role(grace, ada, "GUEST"),
            invitation(grace, "MEMBER", "x@example.com"))) {
      assertProblem(answer, 404, "NOT_FOUND");
    }
    assertThat(mvc.get().uri(path("/members"))).hasStatus(401);
  }

  @Test
  void letsMembersLookButNotManage() {
    invite(ada, "MEMBER", grace);

    assertThat(call(grace, HttpMethod.GET, path("/members"), null)).hasStatusOk();
    for (var answer :
        List.of(
            call(grace, HttpMethod.GET, path("/audit"), null),
            call(grace, HttpMethod.GET, path("/invitations"), null),
            call(grace, HttpMethod.PATCH, path(""), "{\"name\":\"Mine\"}"),
            call(grace, HttpMethod.DELETE, path(""), null),
            remove(grace, ada),
            role(grace, grace, "OWNER"),
            invitation(grace, "MEMBER", "x@example.com"))) {
      assertProblem(answer, 403, "NOT_PERMITTED");
    }
  }

  @Test
  void letsAdminsManageEveryoneButOwners() {
    invite(ada, "ADMIN", grace);
    var linus = user("Linus", true);

    invite(grace, "MEMBER", linus);
    assertProblem(role(grace, linus, "OWNER"), 403, "NOT_PERMITTED");
    assertProblem(role(grace, ada, "MEMBER"), 403, "NOT_PERMITTED");
    assertProblem(remove(grace, ada), 403, "NOT_PERMITTED");
    assertProblem(invitation(grace, "OWNER", "x@example.com"), 403, "NOT_PERMITTED");
    assertProblem(call(grace, HttpMethod.DELETE, path(""), null), 403, "NOT_PERMITTED");
    assertThat(remove(grace, linus)).hasStatus(204);
  }

  @Test
  void keepsTheLastOwnerAndLeavesNoTrace() throws Exception {
    var before = traces();

    assertProblem(remove(ada, ada), 409, "LAST_OWNER");
    assertProblem(role(ada, ada, "MEMBER"), 409, "LAST_OWNER");

    assertThat(directory.roleOf(ada, workspace)).contains(WorkspaceRole.OWNER);
    assertThat(traces()).isEqualTo(before);
  }

  @Test
  void neverLosesBothOwnersAtTheSameMoment() throws Exception {
    for (int round = 0; round < 10; round++) {
      workspace = create(ada, "Acme", slug());
      invite(ada, "OWNER", grace);

      var statuses = atOnce(() -> remove(ada, ada), () -> remove(grace, grace));

      assertThat(statuses).containsExactlyInAnyOrder(204, 409);
      assertThat(directory.memberIds(workspace)).hasSize(1);
    }
  }

  @Test
  void givesASlugToOneWorkspaceOnly() throws Exception {
    var slug = slug();
    create(ada, "First", slug);
    assertProblem(createCall(grace, "Second", slug), 409, "SLUG_TAKEN");

    for (int round = 0; round < 5; round++) {
      var contested = slug();
      assertThat(
              atOnce(
                  () -> createCall(ada, "A", contested), () -> createCall(grace, "B", contested)))
          .containsExactlyInAnyOrder(201, 409);
    }
  }

  @Test
  void invitesStrangersAndAddsUsersWithAVerifiedAddress() throws Exception {
    var unverified = user("Mallory", false);
    var stranger = UUID.randomUUID() + "@example.com";

    var result =
        json(
            invitation(
                ada, "GUEST", email(grace), email(unverified), stranger, stranger.toUpperCase()));

    assertThat((List<String>) JsonPath.read(result, "$.added")).containsExactly(email(grace));
    assertThat((List<String>) JsonPath.read(result, "$.invited"))
        .containsExactly(email(unverified), stranger);
    assertThat(directory.isMember(unverified, workspace)).isFalse();

    // Again, with another role: still one invitation, and Grace keeps the first role.
    invitation(ada, "MEMBER", stranger, email(grace));
    var pending = json(call(ada, HttpMethod.GET, path("/invitations"), null));
    assertThat(
            (List<String>) JsonPath.read(pending, "$.items[?(@.email == '" + stranger + "')].role"))
        .containsExactly("MEMBER");
    assertThat(directory.roleOf(grace, workspace)).contains(WorkspaceRole.GUEST);

    String id = JsonPath.read(pending, "$.items[0].id");
    assertThat(call(ada, HttpMethod.DELETE, path("/invitations/" + id), null)).hasStatus(204);
    assertProblem(call(ada, HttpMethod.DELETE, path("/invitations/" + id), null), 404, "NOT_FOUND");
  }

  @Test
  void invitesNobodyWhenAnAddressIsInvalid() {
    var before = traces();

    assertThat(invitation(ada, "MEMBER", email(grace), "nope", "x@example.com", "@"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly("emails[1]", "emails[3]");

    assertThat(traces()).isEqualTo(before);
  }

  @Test
  void keepsAWorkspaceUnderLegalHold() throws Exception {
    var hold = path("/legal-hold");
    assertThat(call(ada, HttpMethod.PUT, hold, "{\"enabled\":true}")).hasStatus(400);
    assertThat(call(ada, HttpMethod.PUT, hold, "{\"enabled\":true,\"reason\":\"Case 12\"}"))
        .hasStatus(204);

    assertThat(directory.isUnderLegalHold(workspace)).isTrue();
    assertProblem(call(ada, HttpMethod.DELETE, path(""), null), 409, "LEGAL_HOLD");

    assertThat(call(ada, HttpMethod.PUT, hold, "{\"enabled\":false}")).hasStatus(204);
    assertThat(call(ada, HttpMethod.PUT, hold, "{\"enabled\":false}")).hasStatus(204);
    assertThat(audit(ada))
        .containsExactly(
            "LEGAL_HOLD_LIFTED", "LEGAL_HOLD_SET", "MEMBER_ADDED", "WORKSPACE_CREATED");
    assertThat(call(ada, HttpMethod.DELETE, path(""), null)).hasStatus(204);
    assertThat(directory.isMember(ada, workspace)).isFalse();
    assertProblem(call(ada, HttpMethod.GET, path("/members"), null), 404, "NOT_FOUND");
  }

  @Test
  void restoresADeletedWorkspace() throws Exception {
    invite(ada, "MEMBER", grace);
    assertThat(deleted(ada)).isEmpty();
    assertProblem(restore(ada), 404, "NOT_FOUND"); // it is not deleted
    assertThat(call(ada, HttpMethod.DELETE, path(""), null)).hasStatus(204);

    assertThat(deleted(ada)).containsExactly(workspace.toString());
    assertThat(deleted(grace)).as("not an owner").isEmpty();
    assertProblem(restore(grace), 404, "NOT_FOUND");
    var list = json(call(ada, HttpMethod.GET, WORKSPACES + "/deleted", null));
    assertThat((String) JsonPath.read(list, "$.items[0].deletedBy")).isEqualTo("Ada");
    var deletedAt = Instant.parse(JsonPath.read(list, "$.items[0].deletedAt"));
    assertThat(Instant.parse(JsonPath.read(list, "$.items[0].restorableUntil")))
        .isEqualTo(deletedAt.plus(Duration.ofDays(30)));

    assertThat(restore(ada)).hasStatus(204);
    assertThat(deleted(ada)).isEmpty();
    assertThat(directory.isMember(grace, workspace)).isTrue();
    assertThat(audit(ada)).startsWith("WORKSPACE_RESTORED", "WORKSPACE_DELETED");
  }

  @Test
  void doesNotRestoreWhatMayBeHalfErased() throws Exception {
    assertThat(call(ada, HttpMethod.DELETE, path(""), null)).hasStatus(204);
    jdbc.sql("update auth.workspaces set deleted_at = now() - interval '30 days' where id = ?")
        .param(workspace)
        .update();
    assertThat(deleted(ada)).isEmpty();
    assertProblem(restore(ada), 404, "NOT_FOUND");
  }

  private MvcTestResult restore(UUID user) {
    return call(user, HttpMethod.POST, path("/restore"), null);
  }

  private List<String> deleted(UUID user) throws Exception {
    return JsonPath.read(
        json(call(user, HttpMethod.GET, WORKSPACES + "/deleted", null)), "$.items[*].id");
  }

  @Test
  void pagesAndSearchesMembers() throws Exception {
    invite(ada, "MEMBER", grace, user("Alan", true), user("barbara", true), user("Ada", true));

    var names = new ArrayList<String>();
    String cursor = null;
    do {
      var uri = path("/members?limit=2") + (cursor == null ? "" : "&cursor=" + cursor);
      var page = json(call(ada, HttpMethod.GET, uri, null));
      names.addAll(JsonPath.read(page, "$.items[*].user.displayName"));
      cursor = JsonPath.read(page, "$.nextCursor");
    } while (cursor != null);
    assertThat(names).containsExactly("Ada", "Ada", "Alan", "barbara", "Grace");

    var found = json(call(ada, HttpMethod.GET, path("/members?query=BAR"), null));
    assertThat((List<String>) JsonPath.read(found, "$.items[*].user.displayName"))
        .containsExactly("barbara");
    assertThat(json(call(ada, HttpMethod.GET, path("/members?query=%25"), null)))
        .contains("\"items\":[]");
    assertProblem(
        call(ada, HttpMethod.GET, path("/members?cursor=x.y"), null), 400, "INVALID_CURSOR");
    assertThat(call(ada, HttpMethod.GET, path("/members?limit=201"), null)).hasStatus(400);
  }

  @Test
  void pagesTheAuditLog() throws Exception {
    invite(ada, "MEMBER", grace);

    var first = json(call(ada, HttpMethod.GET, path("/audit?limit=2"), null));
    assertThat((List<String>) JsonPath.read(first, "$.items[*].action"))
        .containsExactly("MEMBER_ADDED", "MEMBER_ADDED");
    assertThat((String) JsonPath.read(first, "$.items[0].targetId")).isEqualTo(grace.toString());
    var next = path("/audit?limit=2&cursor=") + JsonPath.read(first, "$.nextCursor");
    var second = json(call(ada, HttpMethod.GET, next, null));
    assertThat((List<String>) JsonPath.read(second, "$.items[*].action"))
        .containsExactly("WORKSPACE_CREATED");
    var created = call(ada, HttpMethod.GET, path("/audit?action=WORKSPACE_CREATED"), null);
    assertThat((List<String>) JsonPath.read(json(created), "$.items[*].action"))
        .containsExactly("WORKSPACE_CREATED");
  }

  @Test
  void showsOnlyUsersOfTheSameWorkspaces() throws Exception {
    var uri = "/api/v1/users?ids=" + ada + "&ids=" + grace;
    assertThat((List<String>) JsonPath.read(json(call(ada, HttpMethod.GET, uri, null)), "$..id"))
        .containsExactly(ada.toString());

    invite(ada, "GUEST", grace);

    assertThat((List<String>) JsonPath.read(json(call(ada, HttpMethod.GET, uri, null)), "$..id"))
        .containsExactlyInAnyOrder(ada.toString(), grace.toString());
  }

  @Test
  void changesOnlyTheGivenPartsOfAProfile() throws Exception {
    var me = "/api/v1/users/me";
    assertThat(call(ada, HttpMethod.PATCH, me, "{\"timezone\":\"Asia/Tokyo\"}")).hasStatus(204);
    assertThat(call(ada, HttpMethod.PATCH, me, "{\"displayName\":\"Countess\"}")).hasStatus(204);

    var body = json(call(ada, HttpMethod.GET, me, null));
    assertThat((String) JsonPath.read(body, "$.user.displayName")).isEqualTo("Countess");
    assertThat((String) JsonPath.read(body, "$.user.timezone")).isEqualTo("Asia/Tokyo");

    var tooLong = "x".repeat(81);
    assertThat(
            errors(
                HttpMethod.PATCH,
                me,
                "{\"displayName\":\"" + tooLong + "\",\"timezone\":\"Mars\"}"))
        .containsExactly("INVALID_DISPLAY_NAME", "INVALID_TIMEZONE");
    assertThat(errors(HttpMethod.PATCH, me, "{\"displayName\":\" \",\"timezone\":\"\"}"))
        .containsExactly("INVALID_DISPLAY_NAME", "INVALID_TIMEZONE");
  }

  @Test
  void refusesIncompleteRequests() throws Exception {
    var before = traces();
    assertThat(errors(HttpMethod.POST, WORKSPACES, "{\"name\":\" \",\"slug\":\"\"}"))
        .containsExactly("INVALID_WORKSPACE_NAME", "INVALID_SLUG");
    assertThat(errors(HttpMethod.PATCH, path(""), "{\"name\":\" \"}"))
        .containsExactly("INVALID_WORKSPACE_NAME");
    assertThat(errors(HttpMethod.PUT, path("/legal-hold"), "{\"enabled\":true}"))
        .containsExactly("INVALID_LEGAL_HOLD_REASON");
    assertThat(
            errors(
                HttpMethod.POST,
                path("/invitations"),
                "{\"emails\":[\"x@example.com\",\" \"],\"role\":\"MEMBER\"}"))
        .containsExactly("INVALID_EMAIL");
    assertThat(traces()).isEqualTo(before);
  }

  private List<String> errors(HttpMethod method, String uri, String body) throws Exception {
    var result = call(ada, method, uri, body);
    assertThat(result).hasStatus(400);
    return JsonPath.read(result.getResponse().getContentAsString(), "$.errors[*].code");
  }

  // Requests

  private MvcTestResult call(UUID user, HttpMethod method, String uri, String body) {
    var token = signer.accessToken(user, UUID.randomUUID(), "Test", Map.of()); // roles unused
    var request =
        mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token.value());
    if (body != null) {
      request = request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return request.exchange();
  }

  private String path(String rest) {
    return WORKSPACES + "/" + workspace + rest;
  }

  private MvcTestResult createCall(UUID user, String name, String slug) {
    var body = "{\"name\":\"%s\",\"slug\":\"%s\"}".formatted(name, slug);
    return call(user, HttpMethod.POST, WORKSPACES, body);
  }

  private UUID create(UUID user, String name, String slug) throws Exception {
    var created = createCall(user, name, slug);
    assertThat(created).hasStatus(201);
    return UUID.fromString(JsonPath.read(json(created), "$.id"));
  }

  private MvcTestResult invitation(UUID actor, String role, String... emails) {
    var body =
        "{\"role\":\"%s\",\"emails\":[\"%s\"]}".formatted(role, String.join("\",\"", emails));
    return call(actor, HttpMethod.POST, path("/invitations"), body);
  }

  /** Users with a verified address are members at once. */
  private void invite(UUID actor, String role, UUID... users) {
    var emails = List.of(users).stream().map(this::email).toArray(String[]::new);
    assertThat(invitation(actor, role, emails)).hasStatusOk();
  }

  private MvcTestResult role(UUID actor, UUID user, String role) {
    var body = "{\"role\":\"" + role + "\"}";
    return call(actor, HttpMethod.PATCH, path("/members/" + user), body);
  }

  private void setRole(UUID actor, UUID user, String role) {
    assertThat(role(actor, user, role)).hasStatus(204);
  }

  private MvcTestResult remove(UUID actor, UUID user) {
    return call(actor, HttpMethod.DELETE, path("/members/" + user), null);
  }

  private List<String> audit(UUID actor) throws Exception {
    return JsonPath.read(json(call(actor, HttpMethod.GET, path("/audit"), null)), "$..action");
  }

  private static String json(MvcTestResult result) throws Exception {
    assertThat(result).hasStatus2xxSuccessful();
    return result.getResponse().getContentAsString();
  }

  private static void assertProblem(MvcTestResult result, int status, String code) {
    assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
  }

  private static List<Integer> atOnce(Callable<MvcTestResult> first, Callable<MvcTestResult> second)
      throws Exception {
    var barrier = new CyclicBarrier(2);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var running = new ArrayList<java.util.concurrent.Future<Integer>>();
      for (var call : List.of(first, second)) {
        running.add(
            executor.submit(() -> {
              barrier.await();
              return call.call().getResponse().getStatus();
            }));
      }
      return List.of(running.get(0).get(), running.get(1).get());
    }
  }

  // The world around it

  private static String slug() {
    return "w-" + UUID.randomUUID();
  }

  private UUID user(String name, boolean verified) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.users
              (id, idp_issuer, idp_subject, email, email_verified, display_name, updated_at)
            values (:id, 'test', :subject, :email, :verified, :name, now())
            """)
        .param("id", id)
        .param("subject", id.toString())
        .param("email", id + "@example.com")
        .param("verified", verified)
        .param("name", name)
        .update();
    return id;
  }

  private String email(UUID user) {
    return user + "@example.com";
  }

  /** Members, invitations and audit entries of the workspace, and its stored events. */
  private List<Integer> traces() {
    return List.of(
            "auth.workspace_members where workspace_id = :id",
            "auth.invitations where workspace_id = :id",
            "auth.audit_log where workspace_id = :id",
            "modulith.outbox_record where record_key = cast(:id as text)")
        .stream()
        .map(it -> "select count(*) from " + it)
        .map(it -> jdbc.sql(it).param("id", workspace).query(Integer.class).single())
        .toList();
  }

  private List<SpecificRecord> receive(int expected) {
    var records = new ArrayList<SpecificRecord>();
    var config =
        Map.<String, Object>of(
            "bootstrap.servers",
            kafka.getBootstrapServers(),
            "group.id",
            UUID.randomUUID().toString(),
            "auto.offset.reset",
            "earliest",
            "schema.registry.url",
            "mock://workspace-flow",
            "specific.avro.reader",
            true,
            "key.deserializer",
            StringDeserializer.class,
            "value.deserializer",
            KafkaAvroDeserializer.class,
            "value.subject.name.strategy",
            "io.confluent.kafka.serializers.subject.TopicRecordNameStrategy");
    try (var consumer = new KafkaConsumer<String, SpecificRecord>(config)) {
      consumer.subscribe(List.of("collab.workspaces.v1"));
      await()
          .atMost(Duration.ofSeconds(30))
          .until(() -> {
            for (var message : consumer.poll(Duration.ofMillis(200))) {
              if (workspace.toString().equals(message.key())) {
                records.add(message.value());
              }
            }
            return records.size() >= expected;
          });
    }
    return records;
  }
}
