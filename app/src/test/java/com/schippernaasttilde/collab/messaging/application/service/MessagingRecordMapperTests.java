package com.schippernaasttilde.collab.messaging.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.out.ChannelMemberRecord;
import com.schippernaasttilde.collab.messaging.application.port.out.ChannelRecord;
import com.schippernaasttilde.collab.messaging.application.port.out.MessageRecord;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelKind;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every value in a record differs, so that a swap of two fields shows. */
class MessagingRecordMapperTests {

  @ParameterizedTest
  @EnumSource
  void keepsAChannel(ChannelVisibility visibility) {
    var stored =
        new ChannelRecord(
            id(1),
            id(2),
            ChannelKind.CHANNEL.name(),
            "general",
            "All about it",
            visibility,
            null,
            id(3),
            at(4),
            at(5),
            at(6),
            7L);
    var channel = ChannelRecordMapper.toDomain(stored);
    assertSame(channel.state(), stored);
    assertThat(ChannelRecordMapper.toRecord(channel)).isEqualTo(stored);
  }

  @Test
  void keepsADm() {
    var stored =
        new ChannelRecord(
            id(1),
            id(2),
            ChannelKind.DM.name(),
            null,
            null,
            ChannelVisibility.PRIVATE,
            "a,b",
            id(3),
            null,
            at(5),
            at(6),
            null);
    var dm = ChannelRecordMapper.toDomain(stored);
    assertSame(dm.state(), stored);
    assertThat(ChannelRecordMapper.toRecord(dm)).isEqualTo(stored);
  }

  @Test
  void keepsAMessage() {
    var stored =
        new MessageRecord(
            id(1),
            id(2),
            id(3),
            id(4),
            id(5),
            id(6),
            "Hello",
            List.of(id(7), id(8)),
            true,
            List.of(id(9), id(10)),
            at(11),
            at(12),
            at(13),
            at(14),
            15L);
    var message = MessageRecordMapper.toDomain(stored);
    assertSame(message.state(), stored);
    assertThat(MessageRecordMapper.toRecord(message)).isEqualTo(stored);
  }

  @Test
  void keepsWhatANewMessageDoesNotHave() {
    var stored =
        new MessageRecord(
            id(1), id(2), id(3), null, id(5), id(6), "Hello", List.of(), false, List.of(), null,
            null, at(13), at(14), null);
    assertThat(MessageRecordMapper.toRecord(MessageRecordMapper.toDomain(stored)))
        .isEqualTo(stored);
  }

  @ParameterizedTest
  @EnumSource
  void keepsAMember(ChannelView.Role role) {
    var member = ChannelMemberRecordMapper.toDomain(new ChannelMemberRecord(id(1), role, true));
    assertThat(member.userId().value()).isEqualTo(id(1));
    assertThat(member.muted()).isTrue();
    assertThat(ChannelMemberRecordMapper.toRecord(member.role())).isEqualTo(role);
  }

  @Test
  void hasTheSameEnumsOnBothSides() {
    assertThat(names(ChannelRole.values())).isEqualTo(names(ChannelView.Role.values()));
    assertThat(names(Visibility.values())).isEqualTo(names(ChannelVisibility.values()));
    assertThat(names(WorkspaceRole.values())).isEqualTo(names(WorkspaceMembership.Role.values()));
    assertThat(names(com.schippernaasttilde.collab.auth.WorkspaceRole.values()))
        .isEqualTo(names(WorkspaceMembership.Role.values()));
  }

  private static List<String> names(Enum<?>[] values) {
    return Arrays.stream(values).map(Enum::name).toList();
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
