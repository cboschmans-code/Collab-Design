package com.schippernaasttilde.collab.worker.application.service.push;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecords;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredPushSubscriptionRepository implements PushSubscriptionRepository {

  private final PushSubscriptionRecords records;

  StoredPushSubscriptionRepository(PushSubscriptionRecords records) {
    this.records = records;
  }

  @Override
  public List<PushSubscription> findAll(UUID userId) {
    return records.findAll(userId).stream().map(PushSubscriptionRecordMapper::toDomain).toList();
  }

  @Override
  public void save(PushSubscription subscription, String userAgent, Instant at) {
    records.save(PushSubscriptionRecordMapper.toRecord(subscription), userAgent, at);
  }

  @Override
  public void delete(UUID userId, String endpoint) {
    records.delete(userId, endpoint);
  }

  @Override
  public void markSuccess(UUID id, Instant at) {
    records.markSuccess(id, at);
  }
}
