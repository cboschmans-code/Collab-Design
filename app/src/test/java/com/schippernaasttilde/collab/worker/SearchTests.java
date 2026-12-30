package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.schippernaasttilde.collab.PostgresTest;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;

/** The APIs of the worker module that the app serves. Without Redis or Kafka. */
@SpringBootTest
@AutoConfigureMockMvc
@PostgresTest
class SearchTests {

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired TokenSigner signer;
  @Autowired SearchIndex index;
  @Autowired TransactionTemplate transaction;

  private final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
  private UUID workspace;
  private UUID ada;
  private UUID general;
  private UUID secret;

  @BeforeEach
  void prepare() {
    workspace = UUID.randomUUID();
    ada = user();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, updated_at)
            values (:id, 'Acme', :slug, :id, now())
            """)
        .param("id", workspace)
        .param("slug", "w-" + workspace)
        .update();
    join(ada, "MEMBER");
    general = channel("PUBLIC");
    secret = channel("PRIVATE");
  }

  @Test
  void findsOnlyWhatSomeoneCanRead() {
    var open = message(general, "the budget is fine");
    message(secret, "the budget is a lie");
    var guest = user();
    join(guest, "GUEST");

    assertThat(ids(search(ada, "q=budget"))).containsExactly(open.toString());
    assertThat(ids(search(ada, "q=budget&containerId=" + secret))).isEmpty();
    assertThat(ids(search(guest, "q=budget"))).as("guests see only their channels").isEmpty();
    assertThat(get(user(), search("q=budget")))
        .hasStatus(404)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("WORKSPACE_NOT_FOUND");
    assertThat(mvc.get().uri(search("q=budget"))).hasStatus(401);
  }

  @Test
  void ignoresAccentsAndCaseAndLanguage() {
    var french = message(general, "On se voit au Café à midi");
    var dutch = message(general, "Wij gaan naar het cafe, één koffie graag");
    var file = file("Résumé_final.pdf");

    assertThat(ids(search(ada, "q=cafe")))
        .containsExactlyInAnyOrder(french.toString(), dutch.toString());
    assertThat(ids(search(ada, "q=CAFÉ"))).hasSize(2);
    assertThat(ids(search(ada, "q=een koffie"))).containsExactly(dutch.toString());
    assertThat(ids(search(ada, "q=resume"))).containsExactly(file.toString());
    assertThat((String) JsonPath.read(search(ada, "q=cafe midi"), "$.items[0].snippet"))
        .contains("<mark>Café</mark>");
  }

  @Test
  void findsFilesByPartOfTheirName() {
    var file = file("invoice-2026.pdf");
    var hit = message(general, "where is the invoice");

    assertThat(ids(search(ada, "q=invoice")))
        .as("full-text hits first")
        .containsExactly(hit.toString(), file.toString());
    assertThat(ids(search(ada, "q=invioce&kind=FILE"))).as("a typo").hasSizeLessThanOrEqualTo(1);
    assertThat(ids(search(ada, "q=20"))).containsExactly(file.toString());
    assertThat(ids(search(ada, "q=%25"))).as("not a wildcard").isEmpty();
    assertThat(ids(search(ada, "q=_"))).isEmpty();
  }

  @Test
  void filtersAndPages() {
    var grace = user();
    for (int i = 0; i < 5; i++) {
      add(entry(SearchEntry.Kind.MESSAGE, general, grace, null, "lunch", now.minusSeconds(i)));
    }
    message(general, "lunch");

    var found = new ArrayList<String>();
    var page = search(ada, "q=lunch&limit=2");
    found.addAll(ids(page));
    while (JsonPath.read(page, "$.nextCursor") != null) {
      page = search(ada, "q=lunch&limit=2&cursor=" + JsonPath.read(page, "$.nextCursor"));
      found.addAll(ids(page));
    }
    assertThat(found).hasSize(6).doesNotHaveDuplicates();

    assertThat(ids(search(ada, "q=lunch&authorId=" + grace))).hasSize(5);
    assertThat(ids(search(ada, "q=lunch&kind=DOCUMENT"))).isEmpty();
    assertThat(ids(search(ada, "q=lunch&before=" + now.minusSeconds(3)))).hasSize(1);
    assertThat(ids(search(ada, "q=lunch&authorId=" + grace + "&after=" + now.minusSeconds(3))))
        .hasSize(3);
  }

  @Test
  void refusesWhatItCannotSearch() {
    for (var it : List.of("q=", "q=%20", "q=x&cursor=nonsense", "q=x&kind=THING", "q=x&limit=0")) {
      assertThat(get(ada, search(it))).as(it).hasStatus(400);
    }
    for (var it :
        List.of("q=!!", "q=%22open", "q=-x", "q=a%00b", "q='", "q=%3C-%3E %26 |", "q=%5C")) {
      assertThat(get(ada, search(it))).as(it).hasStatusOk();
    }
  }

  @Test
  void keepsTheNewestAndForgetsWhatWasRemoved() {
    var id = UUID.randomUUID();
    var first = entry(id, SearchEntry.Kind.MESSAGE, general, ada, null, "first", now);
    add(first);
    transaction.executeWithoutResult(it -> index.updateBody(id, "second", now.toEpochMilli() + 1));
    add(first);
    transaction.executeWithoutResult(it -> index.updateBody(id, "older", now.toEpochMilli() - 1));
    assertThat(ids(search(ada, "q=second"))).containsExactly(id.toString());
    assertThat(ids(search(ada, "q=first"))).isEmpty();

    remove(id, now.plusMillis(5));
    add(first);
    assertThat(ids(search(ada, "q=first"))).as("a late event").isEmpty();

    file("in the channel.txt");
    remove(general, now.minusSeconds(60));
    assertThat(ids(search(ada, "q=channel"))).isEmpty();
    file("added later.txt");
    assertThat(ids(search(ada, "q=later"))).hasSize(1);
    remove(workspace, now.plusSeconds(60));
    message(general, "after the end");
    assertThat(ids(search(ada, "q=end"))).isEmpty();
  }

  @Test
  void neverBringsBackWhatIsRemovedAtTheSameTime() throws Exception {
    for (int i = 0; i < 30; i++) {
      var it = entry(SearchEntry.Kind.MESSAGE, general, ada, null, "race", now);
      CompletableFuture.allOf(
              CompletableFuture.runAsync(() -> add(it)),
              CompletableFuture.runAsync(() -> remove(it.id(), now)))
          .get(20, TimeUnit.SECONDS);
    }
    assertThat(ids(search(ada, "q=race"))).isEmpty();
  }

  /** The target of the module doc. */
  @Test
  void isFastWithManyEntries() {
    jdbc.sql(
            """
            insert into worker.search_entries (id, workspace_id, kind, container_id, container_kind,
              title, body, source_version, created_at, updated_at)
            select gen_random_uuid(), :workspace, case when i % 10 = 0 then 'FILE' else 'MESSAGE' end,
              case when i % 2 = 0 then :general else :secret end, 'CHANNEL',
              case when i % 10 = 0 then 'report-' || i || '.pdf' end,
              case when i % 10 <> 0 then 'we talk about word' || (i % 1000) || ' and topic'
                || (i % 7) || ' at the meeting of ' || i end,
              1, now() - make_interval(secs => i), now()
            from generate_series(1, 100000) i
            """)
        .param("workspace", workspace)
        .param("general", general)
        .param("secret", secret)
        .update();
    jdbc.sql("analyze worker.search_entries").update();
    var queries =
        List.of(
            "word42",
            "topic3",
            "meeting",
            "report-77",
            "word42 topic1",
            "nothing",
            "re",
            "we talk");
    var times = new ArrayList<Long>();
    for (int round = 0; round < 6; round++) {
      for (var it : queries) {
        var start = System.nanoTime();
        assertThat(get(ada, search("q=" + it))).hasStatusOk();
        if (round > 0) { // the first round warms up
          times.add((System.nanoTime() - start) / 1_000_000);
        }
      }
    }
    times.sort(null);
    System.out.println("Search times in ms: " + times);
    assertThat(times.get(times.size() * 95 / 100)).as("p95 in ms of %s", times).isLessThan(300);
  }

  // Notifications

  @Test
  void listsAndReadsNotifications() {
    var grace = user();
    for (int i = 0; i < 3; i++) {
      notification(ada, i);
    }
    var hers = notification(grace, 0);

    var page = json(get(ada, "/api/v1/notifications?limit=2"));
    assertThat(ids(page)).hasSize(2);
    assertThat((Integer) JsonPath.read(page, "$.unreadCount")).isEqualTo(3);
    var rest =
        json(
            get(
                ada,
                "/api/v1/notifications?limit=2&cursor=" + JsonPath.read(page, "$.nextCursor")));
    assertThat(ids(rest)).hasSize(1).doesNotContainAnyElementsOf(ids(page));
    assertThat((Object) JsonPath.read(rest, "$.nextCursor")).isNull();

    var read = "{\"ids\": [\"" + ids(page).getFirst() + "\", \"" + hers + "\"]}";
    assertThat(send(ada, "/api/v1/notifications/read", read)).hasStatus(204);
    assertThat(ids(json(get(ada, "/api/v1/notifications?unread=true")))).hasSize(2);
    assertThat(ids(json(get(grace, "/api/v1/notifications?unread=true"))))
        .as("not hers")
        .hasSize(1);

    assertThat(send(ada, "/api/v1/notifications/read", "{\"all\": true}")).hasStatus(204);
    var after = json(get(ada, "/api/v1/notifications"));
    assertThat((Integer) JsonPath.read(after, "$.unreadCount")).isZero();
    assertThat((String) JsonPath.read(after, "$.items[0].readAt")).isNotNull();
    for (var it :
        List.of(
            "{}", "{\"ids\": []}", "{\"ids\": [null]}", read.replace("}", ", \"all\": true}"))) {
      assertThat(send(ada, "/api/v1/notifications/read", it)).as(it).hasStatus(400);
    }
    assertThat(send(ada, "/api/v1/notifications/read", "{\"ids\": [null]}"))
        .bodyJson()
        .extractingPath("$.errors[0].code")
        .isEqualTo("INVALID_NOTIFICATIONS");
  }

  @Test
  void changesSettings() {
    var path = "/api/v1/notifications/settings";
    assertThat(json(get(ada, path))).contains("\"pushEnabled\":true");

    assertThat(
            put(ada, "{\"pushEnabled\": false, \"quietFrom\": \"22:00\", \"quietTo\": \"07:30\"}"))
        .hasStatus(204);
    var saved = json(get(ada, path));
    assertThat((Boolean) JsonPath.read(saved, "$.pushEnabled")).isFalse();
    assertThat((String) JsonPath.read(saved, "$.quietFrom")).isEqualTo("22:00");
    assertThat((String) JsonPath.read(saved, "$.quietTo")).isEqualTo("07:30");

    assertThat(put(ada, "{\"pushEnabled\": true, \"quietFrom\": \"22:00\"}"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[0].code")
        .isEqualTo("INVALID_QUIET_HOURS");
    assertThat(put(ada, "{\"pushEnabled\": true, \"quietFrom\": \"25:00\", \"quietTo\": \"1\"}"))
        .hasStatus(400);
    assertThat(put(ada, "{\"pushEnabled\": true}")).hasStatus(204);
    assertThat((Object) JsonPath.read(json(get(ada, path)), "$.quietFrom")).isNull();
  }

  @Test
  void registersBrowsers() {
    var path = "/api/v1/notifications/push-subscriptions";
    var grace = user();
    var endpoint = "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
    String key =
        JsonPath.read(json(get(ada, "/api/v1/notifications/vapid-public-key")), "$.publicKey");
    var body =
        """
        {"endpoint": "%s", "expirationTime": null, "keys": {"p256dh": "%s", "auth": "BTBZMqHH6r4Tts7J_aSIgg"}}
        """;

    assertThat(send(ada, path, body.formatted(endpoint, key))).hasStatus(204);
    assertThat(send(ada, path, body.formatted(endpoint, key))).hasStatus(204);
    assertThat(browsers(ada)).isEqualTo(1);
    assertThat(send(grace, path, body.formatted(endpoint, key))).hasStatus(204);
    assertThat(browsers(ada)).as("someone else signed in here").isZero();
    assertThat(delete(ada, path + "?endpoint=" + endpoint)).hasStatus(204);
    assertThat(browsers(grace)).as("only one's own").isEqualTo(1);
    assertThat(delete(grace, path + "?endpoint=" + endpoint)).hasStatus(204);
    assertThat(browsers(grace)).isZero();

    assertThat(send(ada, path, body.formatted("https://localhost:8081/actuator", key)))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[0].code")
        .isEqualTo("INVALID_PUSH_SUBSCRIPTION");
    for (var it :
        List.of(send(ada, path, body.formatted(" ", key)), delete(ada, path + "?endpoint="))) {
      assertThat(it)
          .hasStatus(400)
          .bodyJson()
          .extractingPath("$.errors[0].code")
          .isEqualTo("INVALID_PUSH_SUBSCRIPTION");
    }
  }

  private int browsers(UUID user) {
    return jdbc.sql("select count(*) from worker.push_subscriptions where user_id = ?")
        .param(user)
        .query(Integer.class)
        .single();
  }

  // Requests

  private String search(String query) {
    return "/api/v1/workspaces/" + workspace + "/search?" + query;
  }

  private String search(UUID user, String query) {
    return json(get(user, search(query)));
  }

  private static List<String> ids(String page) {
    return JsonPath.read(page, "$.items[*].id");
  }

  private MvcTestResult get(UUID user, String uri) {
    return mvc.get()
        .uri(
            java.net.URI.create(
                uri.replace(" ", "%20")
                    .replace("|", "%7C")
                    .replace("é", "%C3%A9")
                    .replace("É", "%C3%89")))
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .exchange();
  }

  private MvcTestResult delete(UUID user, String uri) {
    return mvc.delete().uri(uri).header(HttpHeaders.AUTHORIZATION, token(user)).exchange();
  }

  private MvcTestResult send(UUID user, String uri, String body) {
    return mvc.post()
        .uri(uri)
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private MvcTestResult put(UUID user, String body) {
    return mvc.put()
        .uri("/api/v1/notifications/settings")
        .header(HttpHeaders.AUTHORIZATION, token(user))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private static String json(MvcTestResult result) {
    assertThat(result).hasStatusOk();
    try {
      return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    } catch (java.io.UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private String token(UUID user) {
    return "Bearer " + signer.accessToken(user, UUID.randomUUID(), "Test", Map.of()).value();
  }

  // The index

  private UUID message(UUID channel, String text) {
    var it = entry(SearchEntry.Kind.MESSAGE, channel, ada, null, text, now);
    add(it);
    return it.id();
  }

  private UUID file(String name) {
    var it = entry(SearchEntry.Kind.FILE, general, ada, name, null, now);
    add(it);
    return it.id();
  }

  private SearchEntry entry(
      SearchEntry.Kind kind, UUID container, UUID author, String title, String body, Instant at) {
    return entry(UUID.randomUUID(), kind, container, author, title, body, at);
  }

  private SearchEntry entry(
      UUID id,
      SearchEntry.Kind kind,
      UUID container,
      UUID author,
      String title,
      String body,
      Instant at) {
    return new SearchEntry(
        id,
        workspace,
        kind,
        container,
        SearchEntry.ContainerKind.CHANNEL,
        author,
        title,
        body,
        at.toEpochMilli(),
        at);
  }

  private void add(SearchEntry it) {
    transaction.executeWithoutResult(status -> index.upsert(it, it.createdAt()));
  }

  private void remove(UUID id, Instant at) {
    transaction.executeWithoutResult(status -> index.remove(id, at));
  }

  // The database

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

  private void join(UUID user, String role) {
    jdbc.sql("insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, ?)")
        .params(workspace, user, role)
        .update();
  }

  private UUID channel(String visibility) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into messaging.channels
              (id, workspace_id, kind, name, visibility, created_by, updated_at)
            values (?, ?, 'CHANNEL', ?, ?, ?, now())
            """)
        .params(id, workspace, "c-" + id, visibility, ada)
        .update();
    return id;
  }

  private UUID notification(UUID user, int age) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into worker.notifications
              (id, workspace_id, user_id, kind, title, body, link, source_event_id, created_at)
            values (?, ?, ?, 'DM', 't', 'b', '/', gen_random_uuid(), now() - make_interval(secs => ?))
            """)
        .params(id, workspace, user, age)
        .update();
    return id;
  }
}
