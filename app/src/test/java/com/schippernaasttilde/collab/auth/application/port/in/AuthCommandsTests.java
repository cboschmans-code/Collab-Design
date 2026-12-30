package com.schippernaasttilde.collab.auth.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Email;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.auth.application.port.in.BackchannelLogoutUseCase.BackchannelLogout;
import com.schippernaasttilde.collab.auth.application.port.in.CompleteLoginUseCase.CompleteLogin;
import com.schippernaasttilde.collab.auth.application.port.in.CreateWorkspaceUseCase.CreateWorkspace;
import com.schippernaasttilde.collab.auth.application.port.in.InviteMembersUseCase.InviteMembers;
import com.schippernaasttilde.collab.auth.application.port.in.LogoutUseCase.Logout;
import com.schippernaasttilde.collab.auth.application.port.in.RecordAuditUseCase.RecordAudit;
import com.schippernaasttilde.collab.auth.application.port.in.RefreshSessionUseCase.RefreshSession;
import com.schippernaasttilde.collab.auth.application.port.in.RenameWorkspaceUseCase.RenameWorkspace;
import com.schippernaasttilde.collab.auth.application.port.in.SetLegalHoldUseCase.SetLegalHold;
import com.schippernaasttilde.collab.auth.application.port.in.StartLoginUseCase.StartLogin;
import com.schippernaasttilde.collab.auth.application.port.in.UpdateProfileUseCase.UpdateProfile;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Commands check whether everything is there. Limits and allowed characters are for the domain. */
class AuthCommandsTests {

  private static final List<String> BLANK = Arrays.asList(null, "", " ");

  private final UUID ada = UUID.randomUUID();
  private final UUID acme = UUID.randomUUID();
  private final UUID avatar = UUID.randomUUID();

  @Test
  void aWorkspaceHasANameAndASlug() {
    for (var blank : BLANK) {
      refuses(
          CreateWorkspace.validateThenCreate(ada, blank, blank), Field.WORKSPACE_NAME, Field.SLUG);
      refuses(() -> new CreateWorkspace(ada, "Acme", blank));
      refuses(RenameWorkspace.validateThenCreate(ada, acme, blank), Field.WORKSPACE_NAME);
      refuses(() -> new RenameWorkspace(ada, acme, blank));
    }
    assertThat(CreateWorkspace.validateThenCreate(ada, "x".repeat(500), "A slug").isValid())
        .as("rules of the domain")
        .isTrue();
    assertThat(CreateWorkspace.validateThenCreate(ada, "Acme", "acme").get())
        .isEqualTo(new CreateWorkspace(ada, "Acme", "acme"));
    assertThat(RenameWorkspace.validateThenCreate(ada, acme, "Acme").get())
        .isEqualTo(new RenameWorkspace(ada, acme, "Acme"));
  }

  @Test
  void aLegalHoldNeedsAReasonOnlyToSetIt() {
    for (var blank : BLANK) {
      refuses(SetLegalHold.validateThenCreate(ada, acme, true, blank), Field.LEGAL_HOLD_REASON);
      refuses(() -> new SetLegalHold(ada, acme, true, blank));
      assertThat(SetLegalHold.validateThenCreate(ada, acme, false, blank).isValid()).isTrue();
    }
    assertThat(SetLegalHold.validateThenCreate(ada, acme, true, "Case 12").get())
        .isEqualTo(new SetLegalHold(ada, acme, true, "Case 12"));
  }

  @Test
  void anInvitationTellsWhichAddressesAreMissing() {
    refuses(invite(Arrays.asList("a@example.com", null, "nope", " ")), new Email(1), new Email(3));
    refuses(invite(null), Field.EMAILS);
    refuses(() -> new InviteMembers(ada, acme, List.of(" "), WorkspaceRole.MEMBER));
    var repeated = List.of("a@example.com", "a@example.com", "nope");
    assertThat(invite(repeated).get().emails())
        .as("errors of the domain tell the position too")
        .isEqualTo(repeated);
  }

  @Test
  void aProfileKeepsWhatIsNotGiven() {
    assertThat(UpdateProfile.validateThenCreate(ada, null, null, null).isValid()).isTrue();
    refuses(
        UpdateProfile.validateThenCreate(ada, " ", null, ""), Field.DISPLAY_NAME, Field.TIMEZONE);
    refuses(() -> new UpdateProfile(ada, null, null, " "));
    assertThat(UpdateProfile.validateThenCreate(ada, "Ada", avatar, "Europe/Brussels").get())
        .isEqualTo(new UpdateProfile(ada, "Ada", avatar, "Europe/Brussels"));
  }

  @Test
  void signingInNeedsWhatKeycloakAndTheBrowserSend() {
    for (var blank : BLANK) {
      refuses(
          CompleteLogin.validateThenCreate(blank, blank, blank, null),
          Field.LOGIN_CODE,
          Field.LOGIN_STATE,
          Field.LOGIN_BROWSER);
      refuses(() -> new CompleteLogin("code", "state", blank, "agent"));
      refuses(RefreshSession.validateThenCreate(blank), Field.TOKEN);
      refuses(() -> new RefreshSession(blank));
      refuses(BackchannelLogout.validateThenCreate(blank), Field.TOKEN);
      refuses(() -> new BackchannelLogout(blank));
    }
    assertThat(CompleteLogin.validateThenCreate("code", "state", "browser", null).get())
        .as("without a user agent")
        .isEqualTo(new CompleteLogin("code", "state", "browser", null));
  }

  @Test
  void commandsDoNotShowSecrets() {
    var secret = "s3cret";
    assertThat(
            Stream.of(
                new StartLogin("/", secret),
                new CompleteLogin(secret, secret, secret, "agent"),
                new RefreshSession(secret),
                new Logout(secret),
                new BackchannelLogout(secret)))
        .allSatisfy(it -> assertThat(it.toString()).doesNotContain(secret));
  }

  @Test
  void anAuditEntryHasAnAction() {
    for (var blank : BLANK) {
      refuses(RecordAudit.validateThenCreate(acme, null, blank, Map.of()), Field.AUDIT_ACTION);
      refuses(() -> new RecordAudit(acme, null, blank, Map.of()));
    }
    assertThat(RecordAudit.validateThenCreate(acme, null, "PURGED", Map.of("a", "1")).get())
        .as("by the system")
        .isEqualTo(new RecordAudit(acme, null, "PURGED", Map.of("a", "1")));
  }

  private Validation<Seq<InvalidField>, InviteMembers> invite(List<String> emails) {
    return InviteMembers.validateThenCreate(ada, acme, emails, WorkspaceRole.MEMBER);
  }

  private static void refuses(Validation<Seq<InvalidField>, ?> command, InvalidField... fields) {
    assertThat(command.isInvalid()).isTrue();
    assertThat(command.getError()).containsExactly(fields);
  }

  private static void refuses(ThrowingCallable making) {
    assertThatIllegalArgumentException().isThrownBy(making);
  }
}
