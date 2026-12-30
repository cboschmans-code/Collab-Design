package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/** Can be repeated, and may arrive late. */
@UseCase
public interface IndexMessageUseCase {

  void handle(IndexMessage command);

  /**
   * @param text empty when the message only has files
   */
  record IndexMessage(
      UUID workspaceId, UUID messageId, UUID channelId, UUID authorId, String text, Instant at) {}
}
