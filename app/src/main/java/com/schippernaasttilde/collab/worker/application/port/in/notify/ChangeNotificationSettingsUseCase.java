package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import io.vavr.control.Either;
import java.time.LocalTime;
import java.util.UUID;

@UseCase
public interface ChangeNotificationSettingsUseCase {

  Either<WorkerFailure, Void> handle(ChangeNotificationSettings command);

  /**
   * @param quietFrom null, as the other one, when there are no quiet hours
   */
  record ChangeNotificationSettings(
      UUID userId, boolean pushEnabled, LocalTime quietFrom, LocalTime quietTo) {}
}
