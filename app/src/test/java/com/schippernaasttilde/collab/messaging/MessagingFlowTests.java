package com.schippernaasttilde.collab.messaging;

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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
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

/** Chat over REST, down to the events on Kafka. */
@SpringBootTest(
    properties = {"namastack.outbox.polling.fixed.interval=100ms", "CHAT_SEND_RATE=1000"})
@AutoConfigureMockMvc
@PostgresTest
@Testcontainers
@SuppressWarnings("unchecked") // JsonPath
class MessagingFlowTests {

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  @DynamicPropertySource
  static void containers(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
    registry.add("SCHEMA_REGISTRY_URL", () -> "mock://messaging-flow");
  }

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired ChannelAccess access;
  @Autowired MessagingRetention retention;

  private UUID workspace;
  private UUID ada;
  private UUID grace;
  private UUID guest;
  private UUID admin;
  private UUID outsider;

  @BeforeEach
  void createWorkspace() {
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
    member("OWNER");
    outsider = user();
  }

  @Test
  void createsChannels() throws Exception {
    var created =
        json(
            post(
                ada,
                "/workspaces/" + workspace + "/channels",
                """
                {"name": "general", "topic": " All of us ", "visibility": "PUBLIC",
                 "memberIds": ["%s", "%s"]}
                """
                    .formatted(guest, ada)),
            201);
    assertThat((String) JsonPath.read(created, "$.topic")).isEqualTo("All of us");
    assertThat((Integer) JsonPath.read(created, "$.memberCount")).isEqualTo(2);
    assertThat((String) JsonPath.read(created, "$.membership.role")).isEqualTo("OWNER");
    var id = id(created);

    assertProblem(create(grace, "general", "PRIVATE"), 409, "CHANNEL_NAME_TAKEN");
    assertProblem(create(guest, "mine", "PRIVATE"), 403, "NOT_PERMITTED");
    assertProblem(create(outsider, "mine", "PRIVATE"), 404, "WORKSPACE_NOT_FOUND");
    assertProblem(create(ada, "team", "PRIVATE", outsider), 404, "MEMBER_NOT_FOUND");
    assertThat(create(ada, "No Capitals", "PUBLIC"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].code")
        .asArray()
        .containsExactly("INVALID_CHANNEL_NAME");

    var hidden = channel(ada, "secret", "PRIVATE");
    assertThat(names(grace, false)).containsExactly("general");
    assertThat(names(ada, true)).containsExactly("general", "secret");
    assertThat(names(guest, true)).containsExactly("general");
    assertThat(names(guest, false)).isEmpty();
    for (var other : List.of(grace, guest, admin, outsider)) {
      assertProblem(get(other, "/channels/" + hidden), 404, "CHANNEL_NOT_FOUND");
    }
    assertProblem(get(outsider, "/channels/" + id), 404, "CHANNEL_NOT_FOUND");
    assertThat(mvc.get().uri("/api/v1/channels/" + id)).hasStatus(401);
  }

  @Test
  void changesChannels() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    channel(ada, "random", "PUBLIC");
    var path = "/channels/" + id;

    assertProblem(patch(grace, path, "{\"name\": \"mine\"}"), 403, "NOT_PERMITTED");
    assertProblem(patch(ada, path, "{\"name\": \"random\"}"), 409, "CHANNEL_NAME_TAKEN");
    assertThat(patch(ada, path, "{\"name\": \"all\", \"topic\": \"x\"}")).hasStatus(204);
    assertThat(patch(admin, path, "{\"archived\": true}")).hasStatus(204);
    var changed = json(get(grace, path), 200);
    assertThat((String) JsonPath.read(changed, "$.name")).isEqualTo("all");
    assertThat((Boolean) JsonPath.read(changed, "$.archived")).isTrue();

    assertProblem(send(ada, id, "too late"), 409, "CHANNEL_ARCHIVED");
    assertThat(access.canRead(ada, id)).isTrue();
    assertThat(access.canPost(ada, id)).isFalse();
    assertThat(patch(ada, path, "{\"archived\": false}")).hasStatus(204);
    assertThat(send(ada, id, "back again")).hasStatus(201);
  }

  @Test
  void managesMembers() throws Exception {
    var open = channel(ada, "general", "PUBLIC");
    var closed = channel(ada, "secret", "PRIVATE");

    assertThat(add(grace, open, grace)).hasStatus(204);
    assertThat(add(grace, open, grace)).as("again").hasStatus(204);
    assertProblem(add(grace, open, guest), 403, "NOT_PERMITTED");
    assertProblem(add(guest, open, guest), 404, "CHANNEL_NOT_FOUND");
    assertProblem(add(grace, closed, grace), 404, "CHANNEL_NOT_FOUND");
    assertProblem(add(admin, closed, admin), 404, "CHANNEL_NOT_FOUND");
    assertProblem(add(ada, closed, outsider), 404, "MEMBER_NOT_FOUND");
    assertThat(add(ada, closed, grace, guest)).hasStatus(204);

    var first = json(get(guest, "/channels/" + closed + "/members?limit=2"), 200);
    assertThat((List<String>) JsonPath.read(first, "$.items[*].userId")).hasSize(2);
    var second =
        json(
            get(
                guest,
                "/channels/"
                    + closed
                    + "/members?limit=2&cursor="
                    + JsonPath.read(first, "$.nextCursor")),
            200);
    var everyone = new ArrayList<String>(JsonPath.read(first, "$.items[*].userId"));
    everyone.addAll(JsonPath.read(second, "$.items[*].userId"));
    assertThat(everyone)
        .containsExactlyInAnyOrder(ada.toString(), grace.toString(), guest.toString());
    assertThat((String) JsonPath.read(second, "$.nextCursor")).isNull();
    assertProblem(get(ada, "/channels/" + closed + "/members?cursor=x"), 400, "INVALID_CURSOR");

    assertProblem(remove(grace, closed, guest), 403, "NOT_PERMITTED");
    assertThat(remove(guest, closed, guest)).as("leaves").hasStatus(204);
    assertProblem(remove(ada, closed, guest), 404, "MEMBER_NOT_FOUND");
    assertProblem(remove(ada, closed, ada), 409, "LAST_CHANNEL_OWNER");
    assertProblem(role(ada, closed, ada, "MEMBER"), 409, "LAST_CHANNEL_OWNER");
    assertThat(role(ada, closed, grace, "OWNER")).hasStatus(204);
    assertThat(remove(ada, closed, ada)).hasStatus(204);
    assertProblem(get(ada, "/channels/" + closed), 404, "CHANNEL_NOT_FOUND");
  }

  @Test
  void twoOwnersCannotLeaveAtTheSameTime() throws Exception {
    var id = channel(ada, "general", "PRIVATE", grace);
    assertThat(role(ada, id, grace, "OWNER")).hasStatus(204);

    var results = atOnce(() -> remove(ada, id, ada), () -> remove(grace, id, grace));

    assertThat(results.stream().map(it -> it.getResponse().getStatus()))
        .containsExactlyInAnyOrder(204, 409);
  }

  @Test
  void opensOneDmForTheSamePeople() throws Exception {
    var results = atOnce(() -> dm(ada, grace), () -> dm(grace, ada), () -> dm(ada, grace, ada));
    var ids = new ArrayList<UUID>();
    for (var it : results) {
      ids.add(id(json(it, 200)));
    }
    assertThat(Set.copyOf(ids)).hasSize(1);
    var dm = ids.getFirst();
    assertThat(id(json(dm(ada, grace, admin), 200))).isNotEqualTo(dm);
    assertThat(
            (List<String>) JsonPath.read(json(get(grace, "/channels/" + dm), 200), "$.dmUserIds"))
        .containsExactlyInAnyOrder(ada.toString(), grace.toString());

    assertProblem(get(admin, "/channels/" + dm), 404, "CHANNEL_NOT_FOUND");
    assertProblem(patch(admin, "/channels/" + dm, "{\"topic\": \"x\"}"), 404, "CHANNEL_NOT_FOUND");
    assertProblem(patch(ada, "/channels/" + dm, "{\"topic\": \"x\"}"), 403, "NOT_PERMITTED");
    assertProblem(add(ada, dm, admin), 409, "DM_NOT_EDITABLE");
    assertProblem(remove(ada, dm, ada), 409, "DM_NOT_EDITABLE");
    assertProblem(dm(ada, ada), 400, "INVALID_REQUEST");
    assertProblem(dm(ada, outsider), 404, "MEMBER_NOT_FOUND");
  }

  @Test
  void guestsOnlyStartDmsWithPeopleInTheirChannels() throws Exception {
    assertProblem(dm(guest, ada), 403, "NOT_PERMITTED");
    channel(ada, "project", "PRIVATE", guest);
    assertThat(dm(guest, ada)).hasStatus(200);
    assertProblem(dm(guest, ada, grace), 403, "NOT_PERMITTED");
    assertThat(dm(grace, guest)).hasStatus(200);
    assertThat(dm(guest, grace)).as("grace started it").hasStatus(200);
  }

  @Test
  void sendsAMessageOnce() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var client = UUID.randomUUID();
    var body = "{\"clientId\": \"%s\", \"text\": \"hi <@%s>\"}".formatted(client, grace);
    Callable<MvcTestResult> send = () -> post(ada, "/channels/" + id + "/messages", body);

    var ids = new ArrayList<UUID>();
    for (var it : atOnce(send, send, send)) {
      ids.add(id(json(it, 201)));
    }

    assertThat(Set.copyOf(ids)).hasSize(1);
    assertThat(storedEvents(id, "MessageCreated")).isEqualTo(1);
    var message = json(get(grace, "/channels/" + id + "/messages"), 200);
    assertThat((List<String>) JsonPath.read(message, "$.items[0].mentions"))
        .containsExactly(grace.toString());
  }

  @Test
  void refusedMessagesLeaveNothingBehind() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var root = message(ada, id, "root");
    var reply = reply(grace, id, root, "reply");
    var asset = asset(id, grace, "READY");
    var before = json(get(ada, "/channels/" + id + "/messages"), 200);

    assertProblem(send(ada, id, "deeper", reply), 409, "REPLY_TO_REPLY");
    assertProblem(send(ada, id, "lost", UUID.randomUUID()), 404, "MESSAGE_NOT_FOUND");
    assertProblem(send(ada, id, " "), 400, "INVALID_REQUEST");
    assertProblem(send(ada, id, "\\u0000"), 400, "INVALID_REQUEST");
    assertProblem(send(guest, id, "hello"), 404, "CHANNEL_NOT_FOUND");
    assertProblem(attach(ada, id, root, asset), 409, "ATTACHMENT_NOT_ALLOWED");

    assertThat(json(get(ada, "/channels/" + id + "/messages"), 200)).isEqualTo(before);
    assertThat(storedEvents(id, "MessageCreated")).isEqualTo(2);
  }

  /** What is missing or null is refused before any use case runs. */
  @Test
  void refusesIncompleteRequests() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var message = message(ada, id, "hi");
    var channels = "/workspaces/" + workspace + "/channels";
    var dms = "/workspaces/" + workspace + "/dms";
    for (var body : List.of("", "not json", "[]", "{}", "{\"visibility\": \"PUBLIC\"}")) {
      assertProblem(post(ada, channels, body), 400, "INVALID_REQUEST");
      assertProblem(post(ada, dms, body), 400, "INVALID_REQUEST");
      assertProblem(post(ada, "/channels/" + id + "/members", body), 400, "INVALID_REQUEST");
      assertProblem(post(ada, "/channels/" + id + "/messages", body), 400, "INVALID_REQUEST");
      assertProblem(patch(ada, "/messages/" + message, body), 400, "INVALID_REQUEST");
    }
    var ids = "{\"userIds\": [null]}";
    assertProblem(post(ada, dms, ids), 400, "INVALID_REQUEST");
    assertProblem(post(ada, "/channels/" + id + "/members", ids), 400, "INVALID_REQUEST");
    assertProblem(
        post(
            ada,
            channels,
            "{\"name\": \"team\", \"visibility\": \"PUBLIC\", \"memberIds\": [null]}"),
        400,
        "INVALID_REQUEST");
    assertThat(create(ada, " ", "PUBLIC"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].field")
        .asArray()
        .containsExactly("name");

    var nine = java.util.stream.Stream.generate(UUID::randomUUID).limit(9).toArray(UUID[]::new);
    assertThat(dm(ada, nine))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[*].code")
        .asArray()
        .containsExactly("INVALID_DM_MEMBERS");
  }

  @Test
  void attachesFilesOfTheChannel() throws Exception {
    var id = channel(ada, "general", "PRIVATE");
    var asset = asset(id, ada, "READY");
    assertProblem(attach(ada, id, null, asset(id, ada, "SCANNING")), 409, "ATTACHMENT_NOT_ALLOWED");
    var sent = json(attach(ada, id, null, asset), 201);
    assertThat((List<String>) JsonPath.read(sent, "$.assetIds")).containsExactly(asset.toString());

    // Assets asks this module who may see it.
    assertThat(get(ada, "/assets/" + asset)).hasStatusOk();
    assertThat(get(grace, "/assets/" + asset)).hasStatus(404);
    add(ada, id, grace);
    assertThat(get(grace, "/assets/" + asset)).hasStatusOk();
  }

  @Test
  void sendsJustAFile() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var sent = json(attach(ada, id, null, asset(id, ada, "READY"), " "), 201);
    assertThat(JsonPath.<String>read(sent, "$.text")).isEmpty();
    var message = id(sent);
    assertThat(patch(ada, "/messages/" + message, "{\"text\": \"look\"}")).hasStatus(204);
    assertThat(patch(ada, "/messages/" + message, "{\"text\": \"\"}")).hasStatus(204);
    var plain = message(ada, id, "plain");
    assertProblem(patch(ada, "/messages/" + plain, "{\"text\": \"\"}"), 400, "INVALID_REQUEST");
  }

  @Test
  void findsTheThreadOfAReply() throws Exception {
    var id = channel(ada, "general", "PRIVATE", grace);
    var root = message(ada, id, "root");
    var reply = reply(grace, id, root, "reply");
    var found = json(get(ada, "/messages/" + reply), 200);
    assertThat(JsonPath.<String>read(found, "$.threadRootId")).isEqualTo(root.toString());
    assertThat(JsonPath.<String>read(found, "$.channelId")).isEqualTo(id.toString());
    assertProblem(get(guest, "/messages/" + reply), 404, "MESSAGE_NOT_FOUND");
  }

  @Test
  void keepsThreads() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var root = message(ada, id, "root");
    var replies = new ArrayList<String>();
    for (int i = 0; i < 3; i++) {
      replies.add(reply(grace, id, root, "reply " + i).toString());
      Thread.sleep(2); // ids within one millisecond are in no particular order
    }

    var page = json(get(ada, "/channels/" + id + "/messages"), 200);
    assertThat((List<String>) JsonPath.read(page, "$.items[*].id"))
        .containsExactly(root.toString());
    assertThat((Integer) JsonPath.read(page, "$.items[0].replyCount")).isEqualTo(3);
    assertThat((List<String>) JsonPath.read(page, "$.items[0].participantIds"))
        .containsExactly(ada.toString(), grace.toString());
    var first = json(get(ada, "/messages/" + root + "/replies?limit=2"), 200);
    var rest =
        json(
            get(
                ada,
                "/messages/"
                    + root
                    + "/replies?limit=2&cursor="
                    + JsonPath.read(first, "$.nextCursor")),
            200);
    var found = new ArrayList<String>(JsonPath.read(first, "$.items[*].id"));
    found.addAll(JsonPath.read(rest, "$.items[*].id"));
    assertThat(found).isEqualTo(replies);
    assertProblem(get(guest, "/messages/" + root + "/replies"), 404, "MESSAGE_NOT_FOUND");
  }

  @Test
  void pagesThroughHistory() throws Exception {
    var id = channel(ada, "general", "PUBLIC");
    assertPage(id, "", "", false, false);
    var ids = new ArrayList<UUID>();
    for (int i = 0; i < 7; i++) {
      ids.add(message(ada, id, "" + i));
      Thread.sleep(2);
    }

    assertPage(id, "?limit=3", "654", true, false);
    assertPage(id, "?limit=3&before=" + ids.get(4), "321", true, true);
    assertPage(id, "?limit=3&before=" + ids.get(2), "10", false, true);
    assertPage(id, "?limit=3&before=" + ids.get(0), "", false, true);
    assertPage(id, "?limit=3&after=" + ids.get(1), "432", true, true);
    assertPage(id, "?limit=3&after=" + ids.get(3), "654", true, false);
    assertPage(id, "?limit=3&after=" + ids.get(6), "", true, false);
    assertPage(id, "?limit=4&around=" + ids.get(3), "5432", true, true);
    assertPage(id, "?limit=20&around=" + ids.get(3), "6543210", false, false);
    var both = "?before=" + ids.get(4) + "&after=" + ids.get(1);
    assertProblem(get(ada, "/channels/" + id + "/messages" + both), 400, "INVALID_REQUEST");
    assertProblem(get(ada, "/channels/" + id + "/messages?limit=201"), 400, "INVALID_REQUEST");
  }

  private void assertPage(UUID channel, String query, String texts, boolean older, boolean newer)
      throws Exception {
    var page = json(get(ada, "/channels/" + channel + "/messages" + query), 200);
    assertThat(String.join("", (List<String>) JsonPath.read(page, "$.items[*].text")))
        .as(query)
        .isEqualTo(texts);
    assertThat((Boolean) JsonPath.read(page, "$.hasOlder")).as("older " + query).isEqualTo(older);
    assertThat((Boolean) JsonPath.read(page, "$.hasNewer")).as("newer " + query).isEqualTo(newer);
  }

  @Test
  void editsAndDeletes() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var message = message(ada, id, "first");
    var path = "/messages/" + message;

    assertProblem(patch(grace, path, "{\"text\": \"mine\"}"), 403, "NOT_PERMITTED");
    assertThat(patch(ada, path, "{\"text\": \"second\"}")).hasStatus(204);
    var edited = json(get(grace, "/channels/" + id + "/messages"), 200);
    assertThat((String) JsonPath.read(edited, "$.items[0].text")).isEqualTo("second");
    assertThat((String) JsonPath.read(edited, "$.items[0].editedAt")).isNotNull();

    assertProblem(delete(grace, path), 403, "NOT_PERMITTED");
    assertThat(delete(admin, path)).hasStatus(204);
    assertProblem(delete(ada, path), 409, "MESSAGE_DELETED");
    assertProblem(patch(ada, path, "{\"text\": \"third\"}"), 409, "MESSAGE_DELETED");
    assertProblem(put(ada, path + "/reactions/:tada:", null), 409, "MESSAGE_DELETED");
    var deleted = json(get(grace, "/channels/" + id + "/messages"), 200);
    assertThat((String) JsonPath.read(deleted, "$.items[0].text")).isEmpty();
    assertThat((Boolean) JsonPath.read(deleted, "$.items[0].deleted")).isTrue();
  }

  @Test
  void refusesAnEditAfterADay() throws Exception {
    var message = message(ada, channel(ada, "general", "PUBLIC"), "old");
    jdbc.sql("update messaging.messages set created_at = now() - interval '25 hours' where id = ?")
        .param(message)
        .update();
    assertProblem(
        patch(ada, "/messages/" + message, "{\"text\": \"new\"}"), 409, "EDIT_WINDOW_CLOSED");
  }

  @Test
  void collectsReactions() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var path = "/messages/" + message(ada, id, "hi") + "/reactions/";

    assertThat(put(ada, path + "👩‍💻", null)).hasStatus(204);
    assertThat(put(ada, path + "👩‍💻", null)).hasStatus(204);
    assertThat(put(grace, path + "👩‍💻", null)).hasStatus(204);
    assertThat(put(grace, path + ":+1:", null)).hasStatus(204);
    assertProblem(put(ada, path + "nope", null), 400, "INVALID_REQUEST");
    assertProblem(put(guest, path + ":+1:", null), 404, "MESSAGE_NOT_FOUND");

    var page = json(get(ada, "/channels/" + id + "/messages"), 200);
    assertThat((List<String>) JsonPath.read(page, "$.items[0].reactions[*].emoji"))
        .containsExactly("👩‍💻", ":+1:");
    assertThat((List<Integer>) JsonPath.read(page, "$.items[0].reactions[*].count"))
        .containsExactly(2, 1);
    assertThat((List<Boolean>) JsonPath.read(page, "$.items[0].reactions[*].mine"))
        .containsExactly(true, false);
    assertThat(delete(ada, path + "👩‍💻")).hasStatus(204);
    assertThat(delete(ada, path + "👩‍💻")).as("again").hasStatus(204);
    page = json(get(ada, "/channels/" + id + "/messages"), 200);
    assertThat((List<Integer>) JsonPath.read(page, "$.items[0].reactions[*].count"))
        .containsExactly(1, 1);
  }

  @Test
  void limitsReactions() throws Exception {
    var path = "/messages/" + message(ada, channel(ada, "general", "PUBLIC"), "hi") + "/reactions/";
    for (int i = 0; i < 30; i++) {
      assertThat(put(ada, path + ":+1:", null)).hasStatus(204);
    }
    assertProblem(put(ada, path + ":+1:", null), 429, "RATE_LIMITED");
  }

  @Test
  void countsWhatIsUnread() throws Exception {
    var id = channel(ada, "general", "PUBLIC");
    message(ada, id, "before grace came");
    add(grace, id, grace);
    assertUnread(grace, 0, 0);
    Thread.sleep(2);

    var first = message(ada, id, "one");
    Thread.sleep(2);
    message(ada, id, "two <@" + grace + ">");
    message(grace, id, "my own");
    reply(ada, id, first, "in a thread");
    var last = message(ada, id, "@here three");
    var gone = message(ada, id, "deleted");
    assertThat(delete(ada, "/messages/" + gone)).hasStatus(204);
    assertUnread(grace, 3, 2);

    assertThat(read(grace, id, first)).hasStatus(204);
    assertUnread(grace, 2, 2);
    assertThat(read(grace, id, last)).hasStatus(204);
    assertUnread(grace, 0, 0);
    assertThat(read(grace, id, first)).as("never back").hasStatus(204);
    assertUnread(grace, 0, 0);
    assertProblem(read(grace, id, new UUID(-1, -1)), 404, "MESSAGE_NOT_FOUND");
  }

  @Test
  void mutesAChannelForOnePerson() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    message(ada, id, "@here before");
    assertUnread(grace, 1, 1);

    assertThat(mute(grace, id, true)).hasStatus(204);
    assertThat(mute(grace, id, true)).as("again").hasStatus(204);
    assertMuted(grace, true);
    assertMuted(ada, false);
    assertUnread(grace, 1, 0);
    message(ada, id, "<@" + grace + ">");
    assertUnread(grace, 2, 1);

    assertThat(mute(grace, id, false)).hasStatus(204);
    assertMuted(grace, false);
    assertUnread(grace, 2, 2);

    assertThat(mute(grace, id, true)).hasStatus(204);
    assertThat(remove(grace, id, grace)).hasStatus(204);
    assertProblem(mute(grace, id, true), 404, "CHANNEL_NOT_FOUND"); // though they can read it
    assertThat(add(grace, id, grace)).hasStatus(204);
    assertMuted(grace, false);
  }

  @Test
  void mutesDmsAndArchivedChannels() throws Exception {
    var dm = id(json(dm(ada, grace), 200));
    assertThat(mute(grace, dm, true)).hasStatus(204);
    var closed = channel(ada, "secret", "PRIVATE", guest);
    assertThat(patch(ada, "/channels/" + closed, "{\"archived\": true}")).hasStatus(204);
    assertThat(mute(guest, closed, true)).hasStatus(204);
    assertProblem(mute(grace, closed, true), 404, "CHANNEL_NOT_FOUND");
    assertProblem(mute(outsider, closed, true), 404, "CHANNEL_NOT_FOUND");
    assertThat(put(guest, "/channels/" + closed + "/mute", "{}")).hasStatus(400);
  }

  private MvcTestResult mute(UUID user, UUID channel, boolean muted) {
    return put(user, "/channels/" + channel + "/mute", "{\"muted\": " + muted + "}");
  }

  private void assertMuted(UUID user, boolean muted) throws Exception {
    var channels = json(get(user, "/workspaces/" + workspace + "/channels"), 200);
    assertThat((Boolean) JsonPath.read(channels, "$.items[0].membership.muted")).isEqualTo(muted);
  }

  private void assertUnread(UUID user, int unread, int mentions) throws Exception {
    var channels = json(get(user, "/workspaces/" + workspace + "/channels"), 200);
    assertThat((Integer) JsonPath.read(channels, "$.items[0].membership.unreadCount"))
        .isEqualTo(unread);
    assertThat((Integer) JsonPath.read(channels, "$.items[0].membership.mentionCount"))
        .isEqualTo(mentions);
  }

  @Test
  void answersOtherModules() throws Exception {
    var open = channel(ada, "general", "PUBLIC");
    var closed = channel(ada, "secret", "PRIVATE", guest);

    assertThat(access.readableChannelIds(ada, workspace)).containsExactlyInAnyOrder(open, closed);
    assertThat(access.readableChannelIds(grace, workspace)).containsExactly(open);
    assertThat(access.readableChannelIds(guest, workspace)).containsExactly(closed);
    assertThat(access.readableChannelIds(outsider, workspace)).isEmpty();
    assertThat(access.memberIds(closed)).containsExactlyInAnyOrder(ada, guest);
    assertThat(access.canPost(grace, open)).isTrue();
    assertThat(access.canRead(grace, UUID.randomUUID())).isFalse();
  }

  @Test
  void whoLeavesTheWorkspaceLeavesItsChannels() throws Exception {
    var id = channel(ada, "secret", "PRIVATE", grace);
    var dm = id(json(dm(ada, grace), 200));

    assertThat(delete(admin, "/workspaces/" + workspace + "/members/" + grace)).hasStatus(204);

    assertProblem(get(grace, "/channels/" + id), 404, "CHANNEL_NOT_FOUND");
    await().atMost(Duration.ofSeconds(10)).until(() -> access.memberIds(id).equals(List.of(ada)));
    assertThat(access.memberIds(dm)).containsExactly(ada);

    join(grace, "MEMBER");
    assertProblem(get(grace, "/channels/" + id), 404, "CHANNEL_NOT_FOUND");
    assertThat(id(json(dm(grace, ada), 200))).isEqualTo(dm);
    assertThat(access.memberIds(dm)).containsExactlyInAnyOrder(ada, grace);
  }

  @Test
  void purgesWhatWasDeleted() throws Exception {
    var id = channel(ada, "general", "PUBLIC");
    var root = message(ada, id, "root");
    var kept = reply(ada, id, root, "kept");
    var gone = reply(ada, id, root, "gone");
    put(ada, "/messages/" + root + "/reactions/:+1:", null);
    delete(ada, "/messages/" + root);
    delete(ada, "/messages/" + gone);
    var later = Instant.now().plusSeconds(60);

    retention.purgeDeletedBefore(Instant.now().minusSeconds(60), Set.of());
    retention.purgeDeletedBefore(later, Set.of(workspace));
    assertThat(texts(id)).containsExactlyInAnyOrder("root", "kept", "gone");

    assertThat(retention.purgeDeletedBefore(later, Set.of()).get(workspace))
        .isGreaterThanOrEqualTo(2);
    assertThat(texts(id)).containsExactlyInAnyOrder("", "kept");
    var page = json(get(ada, "/channels/" + id + "/messages"), 200);
    assertThat((Integer) JsonPath.read(page, "$.items[0].replyCount")).isEqualTo(1);
    assertThat(retention.purgeDeletedBefore(later, Set.of())).as("nothing left to do").isEmpty();

    delete(ada, "/messages/" + kept);
    retention.purgeDeletedBefore(later, Set.of());
    retention.purgeDeletedBefore(later, Set.of());
    assertThat(texts(id)).isEmpty();
  }

  @Test
  void tellsOtherModulesThroughKafka() throws Exception {
    var id = channel(ada, "general", "PUBLIC", grace);
    var root = message(ada, id, "hi <@" + grace + "> and <@" + outsider + ">");
    var reply = reply(grace, id, root, "hello");
    patch(grace, "/messages/" + reply, "{\"text\": \"hello!\"}");
    delete(admin, "/messages/" + reply);
    patch(ada, "/channels/" + id, "{\"topic\": \"no event\"}");
    patch(ada, "/channels/" + id, "{\"archived\": true}");

    var events = events(id, 6);
    var created = (com.schippernaasttilde.collab.events.ChannelChanged) events.get(0);
    assertThat(created.getName()).isEqualTo("general");
    assertThat(created.getHeader().getWorkspaceId()).isEqualTo(workspace);
    var sent = (com.schippernaasttilde.collab.events.MessageCreated) events.get(1);
    assertThat(sent.getMessageId()).isEqualTo(root);
    assertThat(sent.getMentionedUserIds()).containsExactly(grace);
    assertThat(sent.getNotifyUserIds()).containsExactly(grace);
    var answered = (com.schippernaasttilde.collab.events.MessageCreated) events.get(2);
    assertThat(answered.getThreadRootId()).isEqualTo(root);
    assertThat(answered.getNotifyUserIds()).containsExactly(ada);
    var edited = (com.schippernaasttilde.collab.events.MessageEdited) events.get(3);
    assertThat(edited.getText()).isEqualTo("hello!");
    var deleted = (com.schippernaasttilde.collab.events.MessageDeleted) events.get(4);
    assertThat(deleted.getHeader().getActorId()).isEqualTo(admin.toString());
    var archived = (com.schippernaasttilde.collab.events.ChannelChanged) events.get(5);
    assertThat(archived.getArchived()).isTrue();
  }

  // The browser

  private MvcTestResult create(UUID user, String name, String visibility, UUID... members) {
    return post(
        user,
        "/workspaces/" + workspace + "/channels",
        "{\"name\": \"%s\", \"visibility\": \"%s\", \"memberIds\": %s}"
            .formatted(name, visibility, array(members)));
  }

  private UUID channel(UUID user, String name, String visibility, UUID... members)
      throws Exception {
    return id(json(create(user, name, visibility, members), 201));
  }

  private MvcTestResult dm(UUID user, UUID... others) {
    return post(user, "/workspaces/" + workspace + "/dms", "{\"userIds\": " + array(others) + "}");
  }

  private MvcTestResult add(UUID user, UUID channel, UUID... members) {
    return post(user, "/channels/" + channel + "/members", "{\"userIds\": " + array(members) + "}");
  }

  private MvcTestResult role(UUID user, UUID channel, UUID member, String role) {
    return patch(
        user, "/channels/" + channel + "/members/" + member, "{\"role\": \"" + role + "\"}");
  }

  private MvcTestResult remove(UUID user, UUID channel, UUID member) {
    return delete(user, "/channels/" + channel + "/members/" + member);
  }

  private MvcTestResult read(UUID user, UUID channel, UUID message) {
    return put(
        user, "/channels/" + channel + "/read", "{\"lastReadMessageId\": \"" + message + "\"}");
  }

  private MvcTestResult send(UUID user, UUID channel, String text) {
    return send(user, channel, text, null);
  }

  private MvcTestResult send(UUID user, UUID channel, String text, UUID root) {
    return post(
        user,
        "/channels/" + channel + "/messages",
        "{\"clientId\": \"%s\", \"text\": \"%s\"%s}"
            .formatted(UUID.randomUUID(), text, threadRoot(root)));
  }

  private MvcTestResult attach(UUID user, UUID channel, UUID root, UUID asset) {
    return attach(user, channel, root, asset, "see this");
  }

  private MvcTestResult attach(UUID user, UUID channel, UUID root, UUID asset, String text) {
    return post(
        user,
        "/channels/" + channel + "/messages",
        "{\"clientId\": \"%s\", \"text\": \"%s\", \"assetIds\": [\"%s\"]%s}"
            .formatted(UUID.randomUUID(), text, asset, threadRoot(root)));
  }

  private static String threadRoot(UUID root) {
    return root == null ? "" : ", \"threadRootId\": \"" + root + "\"";
  }

  private UUID message(UUID user, UUID channel, String text) throws Exception {
    return id(json(send(user, channel, text), 201));
  }

  private UUID reply(UUID user, UUID channel, UUID root, String text) throws Exception {
    return id(json(send(user, channel, text, root), 201));
  }

  private List<String> names(UUID user, boolean joined) throws Exception {
    var channels = get(user, "/workspaces/" + workspace + "/channels?joined=" + joined);
    return JsonPath.read(json(channels, 200), "$.items[*].name");
  }

  private MvcTestResult get(UUID user, String path) {
    return call(HttpMethod.GET, user, path, null);
  }

  private MvcTestResult post(UUID user, String path, String body) {
    return call(HttpMethod.POST, user, path, body);
  }

  private MvcTestResult put(UUID user, String path, String body) {
    return call(HttpMethod.PUT, user, path, body);
  }

  private MvcTestResult patch(UUID user, String path, String body) {
    return call(HttpMethod.PATCH, user, path, body);
  }

  private MvcTestResult delete(UUID user, String path) {
    return call(HttpMethod.DELETE, user, path, null);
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

  @SafeVarargs
  private static List<MvcTestResult> atOnce(Callable<MvcTestResult>... calls) throws Exception {
    try (var threads = Executors.newFixedThreadPool(calls.length)) {
      var results = new ArrayList<MvcTestResult>();
      for (var it : threads.invokeAll(List.of(calls))) {
        results.add(it.get());
      }
      return results;
    }
  }

  private static String array(UUID... ids) {
    var quoted = new ArrayList<String>();
    for (var it : ids) {
      quoted.add("\"" + it + "\"");
    }
    return quoted.toString();
  }

  private static UUID id(String json) {
    return UUID.fromString(JsonPath.read(json, "$.id"));
  }

  private static String json(MvcTestResult result, int status) throws Exception {
    assertThat(result).hasStatus(status);
    return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
  }

  private static void assertProblem(MvcTestResult result, int status, String code) {
    assertThat(result).hasStatus(status).bodyJson().extractingPath("$.code").isEqualTo(code);
  }

  // The world around it

  private List<String> texts(UUID channel) {
    return jdbc.sql("select text from messaging.messages where channel_id = ?")
        .param(channel)
        .query(String.class)
        .list();
  }

  private int storedEvents(UUID channel, String type) {
    return jdbc.sql(
            """
            select count(*) from modulith.outbox_record
            where record_key = :key and (record_type like :type or payload like :type)
            """)
        .param("key", channel.toString())
        .param("type", "%" + type + "%")
        .query(Integer.class)
        .single();
  }

  private List<SpecificRecord> events(UUID channel, int expected) {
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
            "mock://messaging-flow",
            "specific.avro.reader",
            true,
            "key.deserializer",
            StringDeserializer.class,
            "value.deserializer",
            KafkaAvroDeserializer.class);
    try (var consumer = new KafkaConsumer<String, SpecificRecord>(config)) {
      consumer.subscribe(List.of("collab.messages.v1"));
      await()
          .atMost(Duration.ofSeconds(20))
          .until(() -> {
            for (var it : consumer.poll(Duration.ofMillis(200))) {
              if (channel.toString().equals(it.key())) {
                records.add(it.value());
              }
            }
            return records.size() >= expected;
          });
    }
    return records;
  }

  private UUID asset(UUID channel, UUID uploader, String status) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into assets.assets
              (id, workspace_id, owner_type, owner_id, uploaded_by, file_name, content_type,
               size_bytes, object_key, status, updated_at)
            values (:id, :workspace, 'CHANNEL', :channel, :uploader, 'a.txt', 'text/plain',
                    5, :id::text, :status, now())
            """)
        .param("id", id)
        .param("workspace", workspace)
        .param("channel", channel)
        .param("uploader", uploader)
        .param("status", status)
        .update();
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
}
