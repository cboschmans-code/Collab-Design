package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

@UseCase
public interface ManageChannelMembers {

  /** With only the caller's own id, they join. */
  Either<MessagingFailure, Void> add(AddMembers command);

  Either<MessagingFailure, Void> changeRole(ChangeRole command);

  /** Only for the caller. Also in DMs and archived channels. */
  Either<MessagingFailure, Void> mute(MuteChannel command);

  /** With the caller's own id, they leave. */
  Either<MessagingFailure, Void> remove(RemoveMember command);

  /**
   * Tells everyone who was in a workspace that it was deleted or restored: whichever it is by now.
   * Can be repeated.
   */
  Either<MessagingFailure, Void> tellWorkspaceChanged(TellWorkspaceChanged command);

  /** Takes someone who left the workspace out of its channels. Can be repeated. */
  Either<MessagingFailure, Void> removeFromWorkspace(RemoveFromWorkspace command);

  record AddMembers(UUID userId, UUID channelId, Set<UUID> newMembers) {

    public AddMembers {
      if (!Input.areIds(newMembers)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, AddMembers> validateThenCreate(
        UUID userId, UUID channelId, Collection<UUID> newMembers) {
      return Input.ids(newMembers, InvalidField.USER_IDS)
          .map(it -> new AddMembers(userId, channelId, it))
          .<Seq<InvalidField>>mapError(List::of);
    }
  }

  record ChangeRole(UUID userId, UUID channelId, UUID memberId, ChannelView.Role role) {}

  record MuteChannel(UUID userId, UUID channelId, boolean muted) {}

  record RemoveMember(UUID userId, UUID channelId, UUID memberId) {}

  record TellWorkspaceChanged(UUID workspaceId) {}

  record RemoveFromWorkspace(UUID userId, UUID workspaceId, Instant leftAt) {}
}
