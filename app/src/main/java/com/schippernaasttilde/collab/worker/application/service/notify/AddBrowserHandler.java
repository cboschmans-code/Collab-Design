package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.notify.AddBrowserUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.AddBrowserUseCase.AddBrowser;
import com.schippernaasttilde.collab.worker.application.service.WorkerFailures;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushServices;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;
import io.vavr.control.Either;
import java.time.Clock;

public class AddBrowserHandler implements AddBrowserUseCase {

  private final PushSubscriptionRepository subscriptions;
  private final PushServices pushServices;
  private final IdGenerator ids;
  private final Clock clock;

  public AddBrowserHandler(
      PushSubscriptionRepository subscriptions,
      PushServices pushServices,
      IdGenerator ids,
      Clock clock) {
    this.subscriptions = subscriptions;
    this.pushServices = pushServices;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<WorkerFailure, Void> handle(AddBrowser command) {
    return PushSubscription.validateThenCreate(
            ids.next(),
            command.userId(),
            command.endpoint(),
            command.p256dh(),
            command.auth(),
            pushServices)
        .toEither()
        .mapLeft(WorkerFailures::of)
        .<Void>map(valid -> {
          subscriptions.save(valid, command.userAgent(), clock.instant());
          return null;
        });
  }
}
