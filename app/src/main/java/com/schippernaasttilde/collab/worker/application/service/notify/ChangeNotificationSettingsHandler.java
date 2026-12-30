package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.notify.ChangeNotificationSettingsUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.ChangeNotificationSettingsUseCase.ChangeNotificationSettings;
import com.schippernaasttilde.collab.worker.application.service.WorkerFailures;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import io.vavr.control.Either;
import java.time.Clock;

public class ChangeNotificationSettingsHandler implements ChangeNotificationSettingsUseCase {

  private final NotificationSettingsRepository settings;
  private final Clock clock;

  public ChangeNotificationSettingsHandler(NotificationSettingsRepository settings, Clock clock) {
    this.settings = settings;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<WorkerFailure, Void> handle(ChangeNotificationSettings command) {
    return NotificationSettings.validateThenCreate(
            command.pushEnabled(), command.quietFrom(), command.quietTo())
        .toEither()
        .mapLeft(WorkerFailures::of)
        .<Void>map(valid -> {
          settings.save(command.userId(), valid, clock.instant());
          return null;
        });
  }
}
