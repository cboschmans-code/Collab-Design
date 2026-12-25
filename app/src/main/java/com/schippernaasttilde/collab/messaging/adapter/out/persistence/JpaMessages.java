package com.schippernaasttilde.collab.messaging.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface JpaMessages extends JpaRepository<MessageEntity, UUID> {

  Optional<MessageEntity> findByAuthorIdAndClientId(UUID authorId, UUID clientId);
}
