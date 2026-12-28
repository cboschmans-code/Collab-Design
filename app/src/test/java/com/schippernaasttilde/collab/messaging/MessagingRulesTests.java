package com.schippernaasttilde.collab.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelTopic;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.service.BroadcastMentionPolicy;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import com.schippernaasttilde.collab.messaging.domain.service.MentionParser;
import com.schippernaasttilde.collab.messaging.domain.service.NotificationAudiencePolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MessagingRulesTests {

  private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
  private static final Duration WINDOW = Duration.ofHours(24);
  private static final Mentions NOBODY = new Mentions(Set.of(), false);

  private final UserId ada = user();
  private final UserId grace = user();
  private final UserId linus = user();

  @ParameterizedTest
  @ValueSource(
      strings = {"👍", "❤️", "👩‍💻", "👍🏽", "🇳🇱", "1️⃣", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", ":tada:", ":+1:"})
  void acceptsEmoji(String emoji) {
    assertThat(Emoji.validateThenCreate(emoji).isValid()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "1", "#", "a", "👍👍", "👍a", ":Tada:", "::", "<b>", "\u200D", " "})
  void refusesWhatIsNotOneEmoji(String emoji) {
    assertThat(Emoji.validateThenCreate(emoji).isInvalid()).isTrue();
  }

  @Test
  void aDmHasALimitedNumberOfPeople() {
    var people = java.util.stream.Stream.generate(() -> new UserId(UUID.randomUUID())).limit(4);
    var four = people.toList();
    assertThat(DmKey.validateThenCreate(four, 4).isValid()).isTrue();
    assertThat(DmKey.validateThenCreate(four, 3).isInvalid()).isTrue();
    var alone = List.of(four.getFirst(), four.getFirst());
    assertThat(DmKey.validateThenCreate(alone, 4).isInvalid()).isTrue();
  }

  /** Anyone can call the constructor of a record. */
  @Test
  void constructorsRefuseWhatValidationRefuses() {
    assertThatIllegalArgumentException().isThrownBy(() -> new Emoji("not an emoji"));
    assertThatIllegalArgumentException().isThrownBy(() -> new ChannelTopic("a".repeat(251)));
    assertThatIllegalArgumentException().isThrownBy(() -> new MessageText("a\0b"));
  }

  @Test
  void refusesTextThatCannotBeStored() {
    for (var text : List.of("", " \n", "a\0b", "a\uD83D", "12345678901")) {
      assertThat(MessageText.validateThenCreate(text, false, 10).isInvalid()).as(text).isTrue();
    }
    assertThat(MessageText.validateThenCreate(" 👍 ", false, 10).get().value()).isEqualTo(" 👍 ");
    assertThat(MessageText.validateThenCreate(" ", true, 10).get().value()).isEmpty();
    assertThat(MessageText.validateThenCreate("12345678901", true, 10).isInvalid()).isTrue();
    assertThat(new MessageText("secret")).asString().doesNotContain("secret");
  }

  @Test
  void reportsEveryInvalidField() {
    var errors =
        Channel.validateThenCreate(
                new ChannelId(UUID.randomUUID()),
                new WorkspaceId(UUID.randomUUID()),
                "No Capitals",
                "x".repeat(251),
                Visibility.PUBLIC,
                ada,
                NOW)
            .getError();
    assertThat(errors).hasSize(2);
  }

  @Test
  void findsMentions() {
    var text = "hi <@%s>, <@%s> and <@%s> <@nobody>";
    var found =
        MentionParser.parse(
            new MessageText(text.formatted(ada.value(), grace.value(), ada.value())));
    assertThat(found.users()).containsExactly(ada, grace);
    assertThat(found.everyone()).isFalse();
  }

  @ParameterizedTest
  @CsvSource({
    "@here look, true",
    "hi @channel!, true",
    "me@here.com, false",
    "@hereby, false",
    "@channel-list, false",
    "here, false"
  })
  void findsEveryone(String text, boolean expected) {
    assertThat(MentionParser.parse(new MessageText(text)).everyone()).isEqualTo(expected);
  }

  @Test
  void onlyOwnersAndAdminsAddressALargeChannel() {
    var policy = new BroadcastMentionPolicy(20);
    assertThat(policy.mayAddressEveryone(20, false, WorkspaceRole.GUEST)).isTrue();
    assertThat(policy.mayAddressEveryone(21, false, WorkspaceRole.MEMBER)).isFalse();
    assertThat(policy.mayAddressEveryone(21, true, WorkspaceRole.MEMBER)).isTrue();
    assertThat(policy.mayAddressEveryone(21, false, WorkspaceRole.ADMIN)).isTrue();
  }

  @Test
  void notifiesTheRightPeople() {
    var members = List.of(member(ada, false), member(grace, false), member(linus, true));

    assertThat(audience(NOBODY, false, members, Set.of())).isEmpty();
    assertThat(audience(NOBODY, true, members, Set.of())).containsExactly(grace);
    assertThat(audience(NOBODY, false, members, Set.of(ada, grace, linus))).containsExactly(grace);
    assertThat(audience(new Mentions(Set.of(ada, linus), false), false, members, Set.of()))
        .containsExactly(linus);
    assertThat(audience(new Mentions(Set.of(), true), false, members, Set.of()))
        .containsExactly(grace);
    assertThat(audience(new Mentions(Set.of(linus), true), true, members, Set.of(linus)))
        .containsExactly(grace, linus);
    assertThat(audience(NOBODY, false, members, Set.of(user()))).as("has left").isEmpty();
  }

  private List<UserId> audience(
      Mentions mentions, boolean dm, List<ChannelMember> members, Set<UserId> thread) {
    var message = post(channel(Visibility.PUBLIC), null, mentions).get();
    return NotificationAudiencePolicy.audience(message, dm, members, thread);
  }

  @Test
  void theDmKeyDoesNotDependOnTheOrder() {
    assertThat(DmKey.validateThenCreate(List.of(ada, grace, linus), 9).get())
        .isEqualTo(DmKey.validateThenCreate(List.of(linus, ada, grace, ada), 9).get())
        .isNotEqualTo(DmKey.validateThenCreate(List.of(ada, grace), 9).get());
  }

  @Test
  void decidesWhoReadsAndPosts() {
    var open = channel(Visibility.PUBLIC);
    var closed = channel(Visibility.PRIVATE);
    var inside = member(ada, false);

    assertThat(ChannelAccessPolicy.canRead(open, WorkspaceRole.MEMBER, null)).isTrue();
    assertThat(ChannelAccessPolicy.canRead(open, WorkspaceRole.GUEST, null)).isFalse();
    assertThat(ChannelAccessPolicy.canRead(open, WorkspaceRole.GUEST, inside)).isTrue();
    assertThat(ChannelAccessPolicy.canRead(closed, WorkspaceRole.OWNER, null)).isFalse();
    assertThat(ChannelAccessPolicy.canRead(closed, WorkspaceRole.GUEST, inside)).isTrue();

    assertThat(ChannelAccessPolicy.canPost(open, WorkspaceRole.MEMBER, null)).isTrue();
    open.update(null, null, true, NOW);
    assertThat(ChannelAccessPolicy.canPost(open, WorkspaceRole.OWNER, inside)).isFalse();
    assertThat(ChannelAccessPolicy.canRead(open, WorkspaceRole.MEMBER, null)).isTrue();
  }

  @Test
  void adminsCannotLetThemselvesIntoPrivateChannels() {
    var closed = channel(Visibility.PRIVATE);
    assertThat(ChannelAccessPolicy.canAddOthers(closed, WorkspaceRole.ADMIN, null, true)).isFalse();
    assertThat(ChannelAccessPolicy.canAddOthers(closed, WorkspaceRole.ADMIN, null, false)).isTrue();
    var dm = dm();
    assertThat(ChannelAccessPolicy.canAddOthers(dm, WorkspaceRole.OWNER, null, false)).isFalse();
    assertThat(ChannelAccessPolicy.canManage(dm, WorkspaceRole.OWNER, null)).isFalse();
  }

  @Test
  void onlyTheAuthorEditsAndOnlyForADay() {
    var message = post(channel(Visibility.PUBLIC), null, NOBODY).get();
    var text = new MessageText("better");

    assertThat(message.edit(grace, text, NOBODY, WINDOW, NOW).getLeft())
        .isEqualTo(new NotPermitted());
    assertThat(message.edit(ada, new MessageText("hello"), NOBODY, WINDOW, NOW).get()).isFalse();
    assertThat(message.edit(ada, text, NOBODY, WINDOW, NOW.plus(WINDOW)).get()).isTrue();
    assertThat(message.edit(ada, text, NOBODY, WINDOW, NOW.plus(WINDOW).plusMillis(1)).getLeft())
        .isInstanceOf(MessagingError.MessageError.EditWindowClosed.class);
    assertThat(message.delete(grace, false, NOW).getLeft()).isEqualTo(new NotPermitted());
    assertThat(message.delete(grace, true, NOW).isRight()).isTrue();
    assertThat(message.edit(ada, text, NOBODY, WINDOW, NOW).getLeft())
        .isInstanceOf(MessagingError.MessageError.AlreadyDeleted.class);
  }

  @Test
  void refusesRepliesInTheWrongPlace() {
    var channel = channel(Visibility.PUBLIC);
    var root = post(channel, null, NOBODY).get();
    var reply = post(channel, root, NOBODY).get();

    assertThat(post(channel, reply, NOBODY).getLeft())
        .isInstanceOf(MessagingError.MessageError.ReplyToReply.class);
    assertThat(post(channel(Visibility.PUBLIC), root, NOBODY).getLeft())
        .isInstanceOf(MessagingError.MessageError.MessageNotFound.class);
    channel.update(null, null, true, NOW);
    assertThat(post(channel, root, NOBODY).getLeft())
        .isInstanceOf(MessagingError.ChannelError.Archived.class);
  }

  @Test
  void aRefusedUpdateChangesNothing() {
    var channel = channel(Visibility.PUBLIC);
    var before = channel.state();
    assertThat(channel.update("NO", "a topic", true, NOW).getLeft())
        .isInstanceOf(InvalidRequest.class);
    assertThat(channel.state()).isEqualTo(before);
    assertThat(dm().update(null, "a topic", null, NOW).getLeft())
        .isInstanceOf(MessagingError.ChannelError.DmNotEditable.class);
  }

  private io.vavr.control.Either<MessagingError, Message> post(
      Channel channel, Message root, Mentions mentions) {
    return Message.post(
        new MessageId(UUID.randomUUID()),
        channel,
        root,
        ada,
        new ClientMessageId(UUID.randomUUID()),
        new MessageText("hello"),
        mentions,
        List.of(),
        NOW);
  }

  private Channel channel(Visibility visibility) {
    return Channel.validateThenCreate(
            new ChannelId(UUID.randomUUID()),
            new WorkspaceId(UUID.randomUUID()),
            "general",
            null,
            visibility,
            ada,
            NOW)
        .get();
  }

  private Channel dm() {
    return Channel.dm(
        new ChannelId(UUID.randomUUID()),
        new WorkspaceId(UUID.randomUUID()),
        DmKey.validateThenCreate(List.of(ada, grace), 9).get(),
        ada,
        NOW);
  }

  private static ChannelMember member(UserId user, boolean muted) {
    return new ChannelMember(user, ChannelRole.MEMBER, muted);
  }

  private static UserId user() {
    return new UserId(UUID.randomUUID());
  }
}
