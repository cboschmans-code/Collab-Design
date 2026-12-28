package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Only for the caller. Also in DMs and archived channels. */
@UseCase
public interface MuteChannelUseCase {

  Either<MessagingFailure, Void> handle(MuteChannel command);

  record MuteChannel(UUID userId, UUID channelId, boolean muted) {}
}
