package com.schippernaasttilde.collab.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecord;
import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecord;
import com.schippernaasttilde.collab.auth.application.port.out.SessionRecord;
import com.schippernaasttilde.collab.auth.application.port.out.UserRecord;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecord;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import com.schippernaasttilde.collab.auth.domain.model.UserStatus;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every value in a record differs, so that a swap of two fields shows. */
class AuthRecordMapperTests {

  @ParameterizedTest
  @EnumSource
  void keepsAUser(UserStatus status) {
    var stored =
        new UserRecord(
            id(1),
            "issuer",
            "subject",
            "ada@example.com",
            true,
            "Ada",
            id(2),
            "Europe/Brussels",
            status.name(),
            at(3),
            at(4),
            at(5),
            6L);
    var user = UserRecordMapper.toDomain(stored);
    assertSame(user.state(), stored);
    assertThat(UserRecordMapper.toRecord(user)).isEqualTo(stored);
  }

  @Test
  void keepsAWorkspace() {
    var stored =
        new WorkspaceRecord(
            id(1),
            "Acme",
            "acme",
            id(2),
            true,
            "A court case",
            id(3),
            at(4),
            at(5),
            at(6),
            at(7),
            8L);
    var workspace = WorkspaceRecordMapper.toDomain(stored);
    assertSame(workspace.state(), stored);
    assertThat(WorkspaceRecordMapper.toRecord(workspace)).isEqualTo(stored);
  }

  @Test
  void keepsWhatAWorkspaceDoesNotHaveYet() {
    var stored =
        new WorkspaceRecord(
            id(1), "Acme", "acme", id(2), false, null, null, null, null, at(6), at(7), null);
    assertThat(WorkspaceRecordMapper.toRecord(WorkspaceRecordMapper.toDomain(stored)))
        .isEqualTo(stored);
  }

  @ParameterizedTest
  @EnumSource
  void keepsAMembership(WorkspaceRole role) {
    var stored = new MembershipRecord(id(1), id(2), role, id(3), at(4));
    var membership = MembershipRecordMapper.toDomain(stored);
    assertSame(membership.state(), stored);
    assertThat(MembershipRecordMapper.toRecord(membership)).isEqualTo(stored);
  }

  @Test
  void keepsAnInvitation() {
    var stored =
        new InvitationRecord(
            id(1),
            id(2),
            "ada@example.com",
            WorkspaceRole.GUEST,
            id(3),
            at(4),
            at(5),
            at(6),
            at(7),
            at(8));
    var invitation = InvitationRecordMapper.toDomain(stored);
    assertSame(invitation.state(), stored);
    assertThat(InvitationRecordMapper.toRecord(invitation)).isEqualTo(stored);
  }

  @Test
  void keepsASession() {
    var stored =
        new SessionRecord(
            id(1),
            id(2),
            "browser",
            "keycloak session",
            "keycloak token",
            at(3),
            "hash",
            "token",
            Map.of("old hash", at(4)),
            at(5),
            at(6),
            7);
    var session = SessionRecordMapper.toDomain(stored);
    assertSame(session.state(), stored);
    assertThat(SessionRecordMapper.toRecord(session)).isEqualTo(stored);
  }

  @Test
  void hasTheSameRolesOnBothSides() {
    assertThat(Arrays.stream(Role.values()).map(Enum::name))
        .containsExactlyElementsOf(Arrays.stream(WorkspaceRole.values()).map(Enum::name).toList());
  }

  /** By name, because a swap in both directions would cancel out. */
  private static void assertSame(Object state, Object stored) {
    assertThat(state).usingRecursiveComparison().withEnumStringComparison().isEqualTo(stored);
  }

  private static UUID id(int value) {
    return new UUID(0, value);
  }

  private static Instant at(int second) {
    return Instant.ofEpochSecond(second);
  }
}
