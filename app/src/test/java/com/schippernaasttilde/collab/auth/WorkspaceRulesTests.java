package com.schippernaasttilde.collab.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidSlug;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidWorkspaceName;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.LastOwner;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.LegalHold;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotFound;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import com.schippernaasttilde.collab.auth.domain.model.InvitationId;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceSlug;
import com.schippernaasttilde.collab.auth.domain.service.OwnershipPolicy;
import com.schippernaasttilde.collab.auth.domain.service.RolePolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class WorkspaceRulesTests {

  private static final Instant NOW = Instant.parse("2027-01-04T09:00:00Z");
  private static final Duration MONTH = Duration.ofDays(30);

  private final UserId ada = new UserId(UUID.randomUUID());
  private final EmailAddress grace = new EmailAddress("grace@example.com");

  @ParameterizedTest
  @CsvSource({
    "OWNER, OWNER, true",
    "OWNER, GUEST, true",
    "ADMIN, OWNER, false",
    "ADMIN, ADMIN, true",
    "ADMIN, MEMBER, true",
    "MEMBER, GUEST, false",
    "GUEST, GUEST, false"
  })
  void onlyOwnersDecideAboutOwners(Role actor, Role role, boolean allowed) {
    assertThat(RolePolicy.mayGrantOrRemove(actor, role).isRight()).isEqualTo(allowed);
  }

  @Test
  void onlyOwnersDeleteAndSetALegalHold() {
    assertThat(RolePolicy.mayActAsOwner(Role.OWNER).isRight()).isTrue();
    assertThat(RolePolicy.mayActAsOwner(Role.ADMIN).isLeft()).isTrue();
  }

  @Test
  void keepsTheLastOwner() {
    assertThat(OwnershipPolicy.mayLose(Role.OWNER, 1).getLeft()).isEqualTo(new LastOwner());
    assertThat(OwnershipPolicy.mayLose(Role.OWNER, 2).isRight()).isTrue();
    assertThat(OwnershipPolicy.mayLose(Role.ADMIN, 1).isRight()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ab", "Acme", "a b c", "acme\n", "é-team", "acme/x"})
  void refusesSlugsThatDoNotFitInAUrl(String slug) {
    assertThat(WorkspaceSlug.validateThenCreate(slug).isInvalid()).isTrue();
  }

  @Test
  void reportsEveryInvalidFieldTogether() {
    var workspace =
        Workspace.validateThenCreate(new WorkspaceId(UUID.randomUUID()), " ", "A", ada, NOW);

    assertThat(workspace.getError()).containsExactly(new InvalidWorkspaceName(), new InvalidSlug());
  }

  @Test
  void cannotBeDeletedUnderALegalHold() {
    var workspace =
        Workspace.validateThenCreate(new WorkspaceId(UUID.randomUUID()), "Acme", "acme", ada, NOW)
            .get();
    assertThat(workspace.placeLegalHold(" ", ada, NOW).isLeft()).isTrue();
    workspace.placeLegalHold("Case 12", ada, NOW);

    assertThat(workspace.delete(ada, NOW).getLeft()).isEqualTo(new LegalHold());

    workspace.liftLegalHold(ada, NOW);
    assertThat(workspace.delete(ada, NOW).isRight()).isTrue();
  }

  @Test
  void acceptsAnInvitationOnceInTimeAndForTheSameAddress() {
    var other = new EmailAddress("other@example.com");

    assertThat(invitation().accept(ada, other, NOW).getLeft()).isEqualTo(new NotFound());
    assertThat(invitation().accept(ada, grace, NOW.plus(MONTH)).isLeft()).isTrue();
    var invitation = invitation();
    assertThat(invitation.accept(ada, grace, NOW.plus(MONTH).minusMillis(1)).isRight()).isTrue();
    assertThat(invitation.accept(ada, grace, NOW).isLeft()).isTrue();
    assertThat(invitation.revoke(ada, NOW).isLeft()).isTrue();
  }

  private Invitation invitation() {
    return Invitation.send(
        new InvitationId(UUID.randomUUID()),
        new WorkspaceId(UUID.randomUUID()),
        grace,
        Role.MEMBER,
        ada,
        MONTH,
        NOW);
  }
}
