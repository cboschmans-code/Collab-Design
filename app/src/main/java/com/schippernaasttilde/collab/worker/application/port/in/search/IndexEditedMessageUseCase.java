package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/** Can be repeated, and may arrive late. */
@UseCase
public interface IndexEditedMessageUseCase {

  void handle(IndexEditedMessage command);

  /**
   * @param text empty when the message only has files
   */
  record IndexEditedMessage(UUID messageId, String text, Instant at) {}
}
