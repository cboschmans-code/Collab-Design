package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ChangeRoleUseCase {

  Either<MessagingFailure, Void> handle(ChangeRole command);

  record ChangeRole(UUID userId, UUID channelId, UUID memberId, ChannelView.Role role) {}
}
