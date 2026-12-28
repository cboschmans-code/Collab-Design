package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** With the caller's own id, they leave. */
@UseCase
public interface RemoveMemberUseCase {

  Either<MessagingFailure, Void> handle(RemoveMember command);

  record RemoveMember(UUID userId, UUID channelId, UUID memberId) {}
}
