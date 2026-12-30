package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

@UseCase
public interface MarkAllNotificationsReadUseCase {

  void handle(MarkAllNotificationsRead command);

  record MarkAllNotificationsRead(UUID userId) {}
}
