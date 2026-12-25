package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface JpaChannels extends JpaRepository<ChannelEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<ChannelEntity> findWithLockById(UUID id);

  Optional<ChannelEntity> findByWorkspaceIdAndDmKey(UUID workspaceId, String dmKey);

  boolean existsByWorkspaceIdAndName(UUID workspaceId, String name);
}
