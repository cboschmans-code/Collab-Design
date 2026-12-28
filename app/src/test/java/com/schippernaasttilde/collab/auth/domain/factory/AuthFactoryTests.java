package com.schippernaasttilde.collab.auth.domain.factory;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.InvitationPolicy;
import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the factories add to the factory methods of the domain: ids, the time and settings. */
class AuthFactoryTests {

  private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private long lastId;

  @Test
  void createsAWorkspace() {
    var factory = new WorkspaceFactory(this::nextId, CLOCK);

    var state = factory.create("Team", "team", new UserId(id(11))).get().state();

    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.name()).isEqualTo("Team");
    assertThat(state.slug()).isEqualTo("team");
    assertThat(state.createdAt()).isEqualTo(NOW);
  }

  @Test
  void leavesValidationToTheAggregate() {
    var factory = new WorkspaceFactory(this::nextId, CLOCK);

    assertThat(factory.create("", "", new UserId(id(11))).getError()).hasSize(2);
  }

  @Test
  void createsAUser() {
    var factory = new UserFactory(this::nextId, CLOCK);

    var user =
        factory.create(new IdentityLink("issuer", "subject"), "ada@example.com", true, "Ada").get();

    assertThat(user.id()).isEqualTo(new UserId(id(1)));
    assertThat(user.isEmailVerified()).isTrue();
    assertThat(user.state().createdAt()).isEqualTo(NOW);
  }

  @Test
  void sendsAnInvitationThatExpiresAfterTheTimeOfTheSettings() {
    var factory =
        new InvitationFactory(new InvitationPolicy(Duration.ofDays(7)), this::nextId, CLOCK);

    var state =
        factory
            .send(
                new WorkspaceId(id(11)),
                new EmailAddress("ada@example.com"),
                Role.MEMBER,
                new UserId(id(12)))
            .state();

    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.createdAt()).isEqualTo(NOW);
    assertThat(state.expiresAt()).isEqualTo(NOW.plus(Duration.ofDays(7)));
  }

  @Test
  void startsASessionWithEncryptedTokens() {
    var factory =
        new SessionFactory(
            (token, session) -> token + " for " + session.value(), this::nextId, CLOCK);

    var started = factory.start(new UserId(id(11)), "Firefox", "keycloak", "identity-token");

    var state = started.session().state();
    var context = id(1).toString();
    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.createdAt()).isEqualTo(NOW);
    assertThat(state.userAgent()).isEqualTo("Firefox");
    assertThat(state.identitySession()).isEqualTo("keycloak");
    assertThat(state.identityToken()).isEqualTo("identity-token for " + context);
    assertThat(state.currentToken()).isEqualTo(started.token() + " for " + context);
    assertThat(state.currentHash()).isEqualTo(RefreshTokenHash.of(started.token()).value());
    assertThat(started.toString()).doesNotContain(started.token());
  }

  private UUID nextId() {
    return id(++lastId);
  }

  private static UUID id(long number) {
    return new UUID(0, number);
  }
}
