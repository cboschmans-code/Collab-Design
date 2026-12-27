package com.schippernaasttilde.collab.worker.application.service.push;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class PushSubscriptionRecordMapper {

  private PushSubscriptionRecordMapper() {}

  static PushSubscriptionRecord toRecord(PushSubscription subscription) {
    return new PushSubscriptionRecord(
        subscription.id(),
        subscription.userId(),
        subscription.endpoint(),
        subscription.p256dh(),
        subscription.auth());
  }

  static PushSubscription toDomain(PushSubscriptionRecord stored) {
    return new PushSubscription(
        stored.id(), stored.userId(), stored.endpoint(), stored.p256dh(), stored.auth());
  }
}
