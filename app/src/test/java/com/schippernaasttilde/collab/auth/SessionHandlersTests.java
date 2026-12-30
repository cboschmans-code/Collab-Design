package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.NotFound;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionInvalid;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.SessionRevoked;
import com.schippernaasttilde.collab.auth.application.port.in.LogoutUseCase.Logout;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase.RefreshSession;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase.Refreshed;
import com.schippernaasttilde.collab.auth.application.port.in.RevokeSessionUseCase.RevokeSession;
import com.schippernaasttilde.collab.auth.application.port.out.SecretCipher;
import com.schippernaasttilde.collab.auth.application.port.out.TokenSigner;
import com.schippernaasttilde.collab.auth.application.service.LogoutHandler;
import com.schippernaasttilde.collab.auth.application.service.QuerySessionsHandler;
import com.schippernaasttilde.collab.auth.application.service.RefreshSessionHandler;
import com.schippernaasttilde.collab.auth.application.service.RevokeSessionHandler;
import com.schippernaasttilde.collab.auth.application.service.SessionEnding;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.testing.FakeIdentityProvider;
import com.schippernaasttilde.collab.auth.testing.InMemorySessions;
import com.schippernaasttilde.collab.auth.testing.InMemoryUsers;
import com.schippernaasttilde.collab.auth.testing.NoMembers;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SessionHandlersTests {

  private static final String FIRST_TOKEN = "first-token";

  private Instant now = Instant.parse("2027-01-04T09:00:00Z");
  private final InMemorySessions sessions = new InMemorySessions();
  private final InMemoryUsers users = new InMemoryUsers();
  private final FakeIdentityProvider keycloak = new FakeIdentityProvider();
  private final UserId ada = new UserId(UUID.randomUUID());
  private final SessionId sessionId = new SessionId(UUID.randomUUID());
  private RefreshSessionHandler refreshing;
  private RevokeSessionHandler revoking;
  private LogoutHandler loggingOut;
  private QuerySessionsHandler listing;

  @BeforeEach
  void signIn() {
    var clock = new TestClock();
    var cipher = new PlainCipher();
    var ending = new SessionEnding(sessions);
    refreshing =
        new RefreshSessionHandler(
            sessions,
            users,
            new NoMembers(),
            keycloak,
            new FakeSigner(),
            cipher,
            ending,
            new SessionPolicy(Duration.ofDays(30), Duration.ofMinutes(15)),
            clock);
    revoking = new RevokeSessionHandler(sessions, keycloak, cipher, ending);
    loggingOut = new LogoutHandler(sessions, keycloak, ending);
    listing = new QuerySessionsHandler(sessions);
    users.save(
        User.validateThenCreate(
                ada, new IdentityLink("idp", "ada"), "ada@example.com", true, "Ada Lovelace", now)
            .get());
    sessions.save(
        Session.start(
            sessionId,
            ada,
            "browser",
            "sid",
            cipher.encrypt("idp-0", sessionId.value().toString()),
            RefreshTokenHash.of(FIRST_TOKEN),
            cipher.encrypt(FIRST_TOKEN, sessionId.value().toString()),
            now));
  }

  @Test
  void rotatesTheTokenOnEveryUse() {
    var second = refresh(FIRST_TOKEN);
    var third = refresh(second);

    assertThat(second).isNotEqualTo(FIRST_TOKEN);
    assertThat(third).isNotEqualTo(second);
  }

  @Test
  void givesASecondTabTheSameTokenWithinTheGraceWindow() {
    var second = refresh(FIRST_TOKEN);
    now = now.plusSeconds(10);

    assertThat(refresh(FIRST_TOKEN)).isEqualTo(second);
  }

  @Test
  void givesTheLatestTokenWhenItWasRotatedTwiceWithinTheGraceWindow() {
    var third = refresh(refresh(FIRST_TOKEN));

    assertThat(refresh(FIRST_TOKEN)).isEqualTo(third);
  }

  @Test
  void endsTheSessionWhenATokenIsReusedAfterTheGraceWindow() {
    var second = refresh(FIRST_TOKEN);
    now = now.plusSeconds(11);

    assertThat(refreshing.handle(new RefreshSession(FIRST_TOKEN)).getLeft())
        .isInstanceOf(SessionRevoked.class);
    assertThat(refreshing.handle(new RefreshSession(second)).getLeft())
        .isInstanceOf(SessionInvalid.class);
  }

  @Test
  void detectsReuseLongAfterwards() {
    var latest = refresh(FIRST_TOKEN);
    for (int i = 0; i < 20; i++) {
      now = now.plus(Duration.ofHours(12));
      latest = refresh(latest);
    }

    assertThat(refreshing.handle(new RefreshSession(FIRST_TOKEN)).getLeft())
        .isInstanceOf(SessionRevoked.class);
  }

  @Test
  void rotatesOnceWhenTwoTabsRefreshAtTheSameMoment() {
    var other = new String[1];
    sessions.beforeNextSave = () -> other[0] = refresh(FIRST_TOKEN);

    assertThat(refresh(FIRST_TOKEN)).isEqualTo(other[0]);
  }

  @Test
  void survivesAnotherTabUsingUpTheKeycloakToken() {
    now = now.plus(Duration.ofMinutes(16));
    var other = new String[1];
    keycloak.beforeNextRefresh = () -> other[0] = refresh(FIRST_TOKEN);

    assertThat(refresh(FIRST_TOKEN)).isEqualTo(other[0]);
    assertThat(keycloak.refreshes).isEqualTo(1);
  }

  @Test
  void asksKeycloakOnlyEveryFifteenMinutes() {
    var second = refresh(FIRST_TOKEN);
    assertThat(keycloak.refreshes).isZero();

    now = now.plus(Duration.ofMinutes(16));
    refresh(refresh(second));

    assertThat(keycloak.refreshes).isEqualTo(1);
  }

  @Test
  void endsTheSessionWhenKeycloakRefuses() {
    keycloak.sessionEnded = true;
    now = now.plus(Duration.ofMinutes(16));

    assertThat(refreshing.handle(new RefreshSession(FIRST_TOKEN)).getLeft())
        .isInstanceOf(SessionInvalid.class);
    assertThat(sessions.findById(sessionId)).isEmpty();
  }

  @Test
  void keepsWorkingWithoutKeycloakForAnHour() {
    keycloak.reachable = false;
    now = now.plus(Duration.ofMinutes(59));
    var second = refresh(FIRST_TOKEN);

    now = now.plus(Duration.ofMinutes(2));
    assertThatThrownBy(() -> refreshing.handle(new RefreshSession(second)))
        .isInstanceOf(DependencyUnavailable.class);

    keycloak.reachable = true;
    assertThat(refreshing.handle(new RefreshSession(second)).isRight()).isTrue();
  }

  @Test
  void hidesTheSessionsOfOthers() {
    var stranger = UUID.randomUUID();

    assertThat(revoking.handle(new RevokeSession(stranger, sessionId.value())).getLeft())
        .isInstanceOf(NotFound.class);
    assertThat(revoking.handle(new RevokeSession(ada.value(), sessionId.value())).isRight())
        .isTrue();
    assertThat(listing.listSessions(ada.value())).isEmpty();
  }

  @Test
  void keepsASessionThatKeycloakCannotEndNow() {
    keycloak.reachable = false;
    assertThatThrownBy(() -> revoking.handle(new RevokeSession(ada.value(), sessionId.value())))
        .isInstanceOf(DependencyUnavailable.class);
    assertThat(listing.listSessions(ada.value())).hasSize(1);

    keycloak.reachable = true;
    assertThat(revoking.handle(new RevokeSession(ada.value(), sessionId.value())).isRight())
        .isTrue();
    assertThat(keycloak.sessionEnded).isTrue();
  }

  @Test
  void signsOutWithoutKeycloak() {
    keycloak.reachable = false;

    assertThat(loggingOut.handle(new Logout(FIRST_TOKEN))).isEmpty();
    assertThat(sessions.findById(sessionId)).isEmpty();
  }

  @Test
  void signsOutWithoutASession() {
    assertThat(loggingOut.handle(new Logout(null))).isPresent();
    assertThat(loggingOut.handle(new Logout(" "))).isPresent();
    assertThat(loggingOut.handle(new Logout("unknown"))).isPresent();
    assertThat(sessions.findById(sessionId)).isPresent();
  }

  private String refresh(String token) {
    return token(refreshing.handle(new RefreshSession(token)).get());
  }

  private String token(Refreshed refreshed) {
    return refreshed.refreshToken().value();
  }

  private final class TestClock extends Clock {
    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private static final class PlainCipher implements SecretCipher {
    @Override
    public String encrypt(String secret, String context) {
      return context + "|" + secret;
    }

    @Override
    public String decrypt(String encrypted, String context) {
      assertThat(encrypted).startsWith(context + "|");
      return encrypted.substring(context.length() + 1);
    }
  }

  private final class FakeSigner implements TokenSigner {
    @Override
    public SignedToken accessToken(
        UUID userId, UUID id, String displayName, Map<UUID, WorkspaceRole> workspaces) {
      return new SignedToken("access", now.plusSeconds(600), Duration.ofMinutes(10));
    }

    @Override
    public SignedToken serviceToken(String clientId) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Map<String, Object> publicKeys() {
      return Map.of();
    }
  }
}
