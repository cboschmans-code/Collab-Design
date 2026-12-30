package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.SignedJWT;
import com.schippernaasttilde.collab.PostgresTest;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.resource.RealmResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;

/**
 * Signs in through the real login form of a real Keycloak. The browser is played by hand: Keycloak
 * redirects to the public URL, which nobody serves here, and the test calls that path itself.
 */
@SpringBootTest(
    webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "KEYCLOAK_REFRESH_INTERVAL=PT0S") // every refresh asks Keycloak
@AutoConfigureMockMvc
@PostgresTest
@org.testcontainers.junit.jupiter.Testcontainers
class SignInFlowTests {

  private static final String AUTH = "/api/v1/auth";

  @Container
  static final KeycloakContainer keycloak =
      new KeycloakContainer("quay.io/keycloak/keycloak:26.8.4")
          .withRealmImportFile("keycloak/collab-test-realm.json")
          .withAccessToHost(true);

  @Container @ServiceConnection
  static final GenericContainer<?> redis =
      new GenericContainer<>("redis:8.12.2").withExposedPorts(6379);

  @DynamicPropertySource
  static void keycloak(DynamicPropertyRegistry registry) {
    registry.add("OIDC_ISSUER", () -> keycloak.getAuthServerUrl() + "/realms/collab-test");
  }

  @Autowired MockMvcTester mvc;
  @Autowired JdbcClient jdbc;
  @Autowired StringRedisTemplate redisTemplate;
  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  @BeforeEach
  @AfterEach
  void enableEveryone() {
    setEnabled("ada", true);
  }

  @Test
  void signsInRefreshesAndSignsOut() throws Exception {
    var refreshCookie = signIn("ada", "/w/acme?x=1");

    var refreshed = refresh(refreshCookie);
    assertThat(refreshed).hasStatusOk();
    var body = refreshed.getResponse().getContentAsString();
    assertThat((String) JsonPath.read(body, "$.user.displayName")).isEqualTo("Ada Lovelace");
    assertThat((String) JsonPath.read(body, "$.user.email")).isEqualTo("ada@example.com");

    String accessToken = JsonPath.read(body, "$.accessToken");
    var claims = SignedJWT.parse(accessToken).getJWTClaimsSet();
    assertThat(claims.getIssuer()).isEqualTo("http://localhost:8000/api/v1/auth");
    assertThat(claims.getAudience()).containsExactly("collab");
    assertThat(claims.getStringClaim("name")).isEqualTo("Ada Lovelace");
    assertThat(claims.getSubject()).isEqualTo(JsonPath.read(body, "$.user.id"));
    assertThat(claims.getExpirationTime().getTime() - claims.getIssueTime().getTime())
        .isEqualTo(600_000);

    assertThat(sessions(accessToken))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.items[?(@.current == true)].id")
        .asArray()
        .containsExactly(claims.getStringClaim("sid"));

    var latest = refreshed.getResponse().getCookie("collab_refresh");
    var loggedOut = post("/logout", latest);
    assertThat(loggedOut)
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.endSessionUrl")
        .asString()
        .startsWith(keycloak.getAuthServerUrl());
    assertThat(loggedOut.getResponse().getCookie("collab_refresh").getMaxAge()).isZero();
    assertThat(refresh(latest)).hasStatus(401);
  }

  @Test
  void putsWorkspaceRolesInTheToken() throws Exception {
    var cookie = signIn("ada", "/");
    var ada =
        jdbc.sql("select id from auth.users where email = 'ada@example.com'")
            .query(UUID.class)
            .single();
    var workspace = workspace("acme", false);
    var deleted = workspace("gone", true);
    for (var id : List.of(workspace, deleted)) {
      jdbc.sql(
              "insert into auth.workspace_members (workspace_id, user_id, role) values (?, ?, 'ADMIN')")
          .params(id, ada)
          .update();
    }

    var claims = SignedJWT.parse(accessToken(refresh(cookie))).getJWTClaimsSet();

    assertThat(claims.getJSONObjectClaim("ws")).isEqualTo(Map.of(workspace.toString(), "admin"));
  }

  @Test
  void acceptsInvitationsForAVerifiedAddressAtSignIn() throws Exception {
    var workspace = workspace("invited", false);
    var expired = workspace("expired", false);
    var deleted = workspace("deleted", true);
    invite(workspace, "grace@example.com", 1);
    invite(expired, "grace@example.com", -1);
    invite(deleted, "grace@example.com", 1);

    signIn("grace", "/");
    signIn("grace", "/");

    assertThat(workspacesOf("grace@example.com")).containsExactly(workspace);
    assertThat(
            jdbc.sql("select action from auth.audit_log where workspace_id = ? order by action")
                .param(workspace)
                .query(String.class)
                .list())
        .containsExactly("INVITATION_ACCEPTED", "MEMBER_ADDED");
  }

  @Test
  void leavesInvitationsForAnUnverifiedAddress() throws Exception {
    var workspace = workspace("unverified", false);
    invite(workspace, "mallory@example.com", 1);

    signIn("mallory", "/");
    assertThat(workspacesOf("mallory@example.com")).isEmpty();

    var account = realm().users().search("mallory").getFirst();
    account.setEmailVerified(true);
    realm().users().get(account.getId()).update(account);
    signIn("mallory", "/");
    assertThat(workspacesOf("mallory@example.com")).containsExactly(workspace);
  }

  @Test
  void keepsOneUserAcrossSignIns() throws Exception {
    signIn("grace", "/");
    jdbc.sql("update auth.users set display_name = 'Amazing Grace' where email like 'grace@%'")
        .update();
    signIn("grace", "/");

    assertThat(
            jdbc.sql("select display_name from auth.users where email = 'grace@example.com'")
                .query(String.class)
                .list())
        .containsExactly("Amazing Grace");
  }

  /** A browser that restores its tabs signs in from all of them at once, also the first time. */
  @Test
  void signsInFromSeveralTabsAtOnce() throws Exception {
    try (var tabs = Executors.newFixedThreadPool(6)) {
      var signIns =
          IntStream.range(0, 18).mapToObj(it -> tabs.submit(() -> signIn("ada", "/"))).toList();
      for (var it : signIns) {
        assertThat(it.get(30, TimeUnit.SECONDS)).isNotNull();
      }
    }
  }

  @Test
  void setsCookiesThatOtherSitesAndScriptsCannotUse() throws Exception {
    var callback = callback("ada", "/");

    assertThat(callback.getHeader(HttpHeaders.SET_COOKIE))
        .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth");
    assertThat(mvc.post().uri(AUTH + "/refresh").cookie(callback.getCookie("collab_refresh")))
        .hasStatus(403);
  }

  @Test
  void refusesACallbackInAnotherBrowser() throws Exception {
    var login = startLogin("/");
    var location = submitLoginForm(login.getRedirectedUrl(), "ada");

    var result = mvc.get().uri(pathOf(location)).cookie(new Cookie("collab_login", "other"));
    assertThat(result)
        .hasStatus(400)
        .hasContentTypeCompatibleWith(MediaType.TEXT_HTML)
        .bodyText()
        .contains("LOGIN_EXPIRED");

    // The sign-in is used up, so the right browser is too late as well.
    assertThat(mvc.get().uri(pathOf(location)).cookie(login.getCookie("collab_login")))
        .hasStatus(400);
  }

  /** Someone without a session gets the answer that the page knows, not a bad request. */
  @Test
  void answersWhoHasNothingToShow() {
    assertThat(mvc.get().uri(AUTH + "/callback").param("code", "a").param("state", "b"))
        .hasStatus(400)
        .bodyText()
        .contains("LOGIN_EXPIRED");
    assertThat(mvc.post().uri(AUTH + "/refresh").header("X-Requested-With", "collab"))
        .hasStatus(401)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("SESSION_INVALID");
    assertThat(mvc.post().uri(AUTH + "/logout").header("X-Requested-With", "collab"))
        .hasStatus(200);
    assertThat(
            mvc.post()
                .uri(AUTH + "/backchannel-logout")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("logout_token", " "))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("INVALID_LOGOUT_TOKEN");
  }

  @Test
  void refusesToReturnToAnotherSite() {
    assertThat(mvc.get().uri(AUTH + "/login").param("returnTo", "https://evil.example"))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.errors[0].code")
        .isEqualTo("INVALID_RETURN_TO");
  }

  @Test
  void endsTheSessionWhenATokenIsReused() throws Exception {
    var first = signIn("ada", "/");
    var second = refresh(first).getResponse().getCookie("collab_refresh");
    forgetGraceWindow();

    assertThat(refresh(first))
        .hasStatus(401)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("SESSION_REVOKED");
    assertThat(refresh(second)).hasStatus(401);
  }

  @Test
  void refusesARefreshOnceTheKeycloakAccountIsDisabled() throws Exception {
    var cookie = signIn("ada", "/");
    setEnabled("ada", false);

    assertThat(refresh(cookie))
        .hasStatus(401)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("SESSION_INVALID");
  }

  @Test
  void signsOutWhenTheKeycloakSessionEnds() throws Exception {
    Testcontainers.exposeHostPorts(port);
    var client = realm().clients().findByClientId("collab").getFirst();
    client
        .getAttributes()
        .put(
            "backchannel.logout.url",
            "http://host.testcontainers.internal:" + port + AUTH + "/backchannel-logout");
    realm().clients().get(client.getId()).update(client);
    signIn("grace", "/");
    var grace =
        jdbc.sql("select id from auth.users where email = 'grace@example.com'")
            .query(UUID.class)
            .single();
    var key = "collab:auth:user-sessions:" + grace;
    assertThat(redisTemplate.opsForSet().size(key)).isPositive();

    realm().users().get(realm().users().search("grace").getFirst().getId()).logout();

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() -> assertThat(redisTemplate.opsForSet().size(key)).isZero());
  }

  /** Otherwise that browser signs in again by itself. */
  @Test
  void revokingASessionEndsItInKeycloakToo() throws Exception {
    var cookie = signIn("grace", "/");
    var refreshed = refresh(cookie);
    var token = accessToken(refreshed);
    var keycloakUser = realm().users().get(realm().users().search("grace").getFirst().getId());
    var before = keycloakUser.getUserSessions().size();
    String id =
        JsonPath.<List<String>>read(
                sessions(token).getResponse().getContentAsString(),
                "$.items[?(@.current == true)].id")
            .getFirst();

    assertThat(
            mvc.delete()
                .uri(AUTH + "/sessions/" + id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
        .hasStatus(204);

    assertThat(keycloakUser.getUserSessions()).hasSize(before - 1);
    assertThat(refresh(refreshed.getResponse().getCookie("collab_refresh"))).hasStatus(401);
  }

  @Test
  void refusesAForgedLogoutToken() {
    assertThat(
            mvc.post()
                .uri(AUTH + "/backchannel-logout")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("logout_token", "eyJhbGciOiJub25lIn0.eyJzaWQiOiJ4In0."))
        .hasStatus(400)
        .bodyJson()
        .extractingPath("$.code")
        .isEqualTo("INVALID_LOGOUT_TOKEN");
  }

  // The browser

  private Cookie signIn(String user, String returnTo) throws Exception {
    var callback = callback(user, returnTo);
    assertThat(callback.getStatus()).isEqualTo(302);
    assertThat(callback.getRedirectedUrl()).isEqualTo(returnTo);
    return callback.getCookie("collab_refresh");
  }

  private MockHttpServletResponse callback(String user, String returnTo) throws Exception {
    var login = startLogin(returnTo);
    var location = submitLoginForm(login.getRedirectedUrl(), user);
    assertThat(location).startsWith("http://localhost:8000" + AUTH + "/callback?");
    return mvc.get()
        .uri(pathOf(location))
        .cookie(login.getCookie("collab_login"))
        .exchange()
        .getResponse();
  }

  private MockHttpServletResponse startLogin(String returnTo) {
    var login = mvc.get().uri(AUTH + "/login").param("returnTo", returnTo).exchange();
    assertThat(login).hasStatus(302);
    return login.getResponse();
  }

  /** Users have their own name as password. Returns where Keycloak sends the browser. */
  private String submitLoginForm(String authorizeUrl, String user) throws Exception {
    var page = send(HttpRequest.newBuilder(URI.create(authorizeUrl)).build());
    var action = Pattern.compile("action=\"([^\"]+)\"").matcher(page.body());
    assertThat(action.find()).as(page.body()).isTrue();
    var cookies = new HashMap<String, String>();
    page.headers()
        .allValues("set-cookie")
        .forEach(it -> {
          var pair = it.split(";", 2)[0].split("=", 2);
          cookies.put(pair[0], pair[1]);
        });
    var answer =
        send(
            HttpRequest.newBuilder(URI.create(action.group(1).replace("&amp;", "&")))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header(
                    "Cookie",
                    cookies.entrySet().stream()
                        .map(it -> it.getKey() + "=" + it.getValue())
                        .collect(Collectors.joining("; ")))
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "username=" + encode(user) + "&password=" + encode(user)))
                .build());
    assertThat(answer.statusCode()).as(answer.body()).isEqualTo(302);
    return answer.headers().firstValue("location").orElseThrow();
  }

  private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
    return http.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private static URI pathOf(String url) {
    var uri = URI.create(url);
    return URI.create(uri.getRawPath() + "?" + uri.getRawQuery());
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

  private MvcTestResult refresh(Cookie cookie) {
    return post("/refresh", cookie);
  }

  private MvcTestResult post(String path, Cookie cookie) {
    return mvc.post()
        .uri(AUTH + path)
        .cookie(cookie)
        .header("X-Requested-With", "collab")
        .exchange();
  }

  private MvcTestResult sessions(String accessToken) {
    return mvc.get()
        .uri(AUTH + "/sessions")
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
        .exchange();
  }

  private static String accessToken(MvcTestResult refreshed) throws Exception {
    return JsonPath.read(refreshed.getResponse().getContentAsString(), "$.accessToken");
  }

  // The world around it

  private RealmResource realm() {
    return keycloak.getKeycloakAdminClient().realm("collab-test");
  }

  private void setEnabled(String username, boolean enabled) {
    var user = realm().users().search(username).getFirst();
    user.setEnabled(enabled);
    realm().users().get(user.getId()).update(user);
  }

  /** As if the last rotation was longer ago. */
  private void forgetGraceWindow() {
    for (var key : redisTemplate.keys("collab:auth:session:*")) {
      redisTemplate.opsForHash().keys(key).stream()
          .filter(field -> field.toString().startsWith("retired:"))
          .forEach(field -> redisTemplate.opsForHash().delete(key, field));
    }
  }

  private void invite(UUID workspace, String email, int daysLeft) {
    jdbc.sql(
            """
            insert into auth.invitations
              (id, workspace_id, email, role, invited_by, expires_at, updated_at)
            values (:id, :workspace, :email, 'MEMBER', :id, now() + make_interval(days => :days), now())
            """)
        .param("id", UUID.randomUUID())
        .param("workspace", workspace)
        .param("email", email)
        .param("days", daysLeft)
        .update();
  }

  private List<UUID> workspacesOf(String email) {
    return jdbc.sql(
            """
            select workspace_id
            from auth.workspace_members m
            join auth.users u on u.id = m.user_id
            where u.email = cast(? as citext)
            """)
        .param(email)
        .query(UUID.class)
        .list();
  }

  private UUID workspace(String slug, boolean deleted) {
    var id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into auth.workspaces (id, name, slug, created_by, deleted_at, updated_at)
            values (:id, :slug, :slug, :id, case when :deleted then now() end, now())
            """)
        .param("id", id)
        .param("slug", slug)
        .param("deleted", deleted)
        .update();
    return id;
  }
}
