package com.schippernaasttilde.collab.messaging.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.in.AddMembersUseCase.AddMembers;
import com.schippernaasttilde.collab.messaging.application.port.in.AddReactionUseCase.AddReaction;
import com.schippernaasttilde.collab.messaging.application.port.in.CreateChannelUseCase.CreateChannel;
import com.schippernaasttilde.collab.messaging.application.port.in.EditMessageUseCase.EditMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.port.in.OpenDmUseCase.OpenDm;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveReactionUseCase.RemoveReaction;
import com.schippernaasttilde.collab.messaging.application.port.in.SendMessageUseCase.SendMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.UpdateChannelUseCase.UpdateChannel;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Commands check whether everything is there. Limits and allowed characters are for the domain. */
class MessagingCommandsTests {

  private final UUID ada = UUID.randomUUID();
  private final UUID grace = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();
  private final List<UUID> withNull = Arrays.asList(grace, null);

  @Test
  void aNewChannelReportsEverythingThatIsWrong() {
    assertThat(errors(channel(" ", withNull)))
        .containsExactly(InvalidField.CHANNEL_NAME, InvalidField.MEMBER_IDS);
    assertThat(errors(channel(null, List.of()))).containsExactly(InvalidField.CHANNEL_NAME);
    assertThat(channel("general", List.of(grace, ada, grace)).get().memberIds())
        .containsExactly(grace, ada);
    assertThat(channel("No Capitals", List.of()).isValid()).as("a rule of the domain").isTrue();
  }

  @Test
  void aDmNeedsSomeoneElse() {
    for (var people : List.of(List.<UUID>of(), List.of(ada), List.of(ada, ada), withNull)) {
      assertThat(errors(OpenDm.validateThenCreate(ada, target, people)))
          .containsExactly(InvalidField.DM_MEMBERS);
    }
    assertThat(errors(OpenDm.validateThenCreate(ada, target, null)))
        .containsExactly(InvalidField.DM_MEMBERS);
    assertThat(OpenDm.validateThenCreate(ada, target, List.of(ada, grace)).get().others())
        .containsExactly(grace);
  }

  @Test
  void anUpdateLeavesOutWhatStaysAsItIs() {
    var archive = UpdateChannel.validateThenCreate(ada, target, null, null, true).get();
    assertThat(archive).isEqualTo(new UpdateChannel(ada, target, null, null, true));
    assertThat(UpdateChannel.validateThenCreate(ada, target, null, "", null).isValid()).isTrue();
    assertThat(errors(UpdateChannel.validateThenCreate(ada, target, " ", null, null)))
        .containsExactly(InvalidField.CHANNEL_NAME);
  }

  @Test
  void aMessageHasTextOrFiles() {
    assertThat(errors(message(null, " ", List.of())))
        .containsExactly(InvalidField.CLIENT_ID, InvalidField.TEXT);
    assertThat(errors(message(target, null, List.of()))).containsExactly(InvalidField.TEXT);
    assertThat(errors(message(target, "hi", withNull))).containsExactly(InvalidField.ASSET_IDS);
    assertThat(message(target, "hi", List.of()).isValid()).isTrue();
    assertThat(message(target, null, List.of(grace, ada, grace)).get().assetIds())
        .containsExactly(grace, ada);
  }

  @Test
  void anEditMayBeBlankBecauseTheMessageMayHaveFiles() {
    assertThat(errors(EditMessage.validateThenCreate(ada, target, null)))
        .containsExactly(InvalidField.TEXT);
    assertThat(EditMessage.validateThenCreate(ada, target, "").isValid()).isTrue();
  }

  @Test
  void reactionsAndNewMembersAreThere() {
    assertThat(errors(AddReaction.validateThenCreate(ada, target, " ")))
        .containsExactly(InvalidField.EMOJI);
    assertThat(errors(RemoveReaction.validateThenCreate(ada, target, null)))
        .containsExactly(InvalidField.EMOJI);
    assertThat(errors(AddMembers.validateThenCreate(ada, target, withNull)))
        .containsExactly(InvalidField.USER_IDS);
  }

  /** Anyone can call the constructor of a record. */
  @Test
  void constructorsRefuseWhatValidationRefuses() {
    var open = ChannelVisibility.PUBLIC;
    refuses(() -> new CreateChannel(ada, target, " ", null, open, Set.of()));
    refuses(() -> new CreateChannel(ada, target, "general", null, open, null));
    refuses(() -> new OpenDm(ada, target, Set.of()));
    refuses(() -> new OpenDm(ada, target, Set.of(ada, grace)));
    refuses(() -> new UpdateChannel(ada, target, "", null, null));
    refuses(() -> new SendMessage(ada, target, null, "hi", null, Set.of()));
    refuses(() -> new SendMessage(ada, target, target, "", null, Set.of()));
    refuses(() -> new EditMessage(ada, target, null));
    refuses(() -> new AddReaction(ada, target, ""));
    refuses(() -> new RemoveReaction(ada, target, ""));
    refuses(() -> new AddMembers(ada, target, null));
  }

  private static void refuses(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
    assertThatIllegalArgumentException().isThrownBy(call);
  }

  private Validation<Seq<InvalidField>, CreateChannel> channel(
      String name, Collection<UUID> members) {
    return CreateChannel.validateThenCreate(
        ada, target, name, null, ChannelVisibility.PUBLIC, members);
  }

  private Validation<Seq<InvalidField>, SendMessage> message(
      UUID clientId, String text, Collection<UUID> assets) {
    return SendMessage.validateThenCreate(ada, target, clientId, text, null, assets);
  }

  private static Seq<InvalidField> errors(Validation<Seq<InvalidField>, ?> command) {
    return command.getError();
  }
}
