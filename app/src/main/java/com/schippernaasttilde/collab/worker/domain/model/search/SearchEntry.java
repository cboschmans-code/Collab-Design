package com.schippernaasttilde.collab.worker.domain.model.search;

import java.time.Instant;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * One thing that can be found.
 *
 * @param id of the message, document or asset
 * @param containerId whose readers can find it
 * @param authorId null when unknown
 * @param sourceVersion only a higher one replaces the content
 */
@ValueObject
public record SearchEntry(
    UUID id,
    UUID workspaceId,
    Kind kind,
    UUID containerId,
    ContainerKind containerKind,
    UUID authorId,
    String title,
    String body,
    long sourceVersion,
    Instant createdAt) {

  public enum Kind {
    MESSAGE,
    DOCUMENT,
    FILE
  }

  public enum ContainerKind {
    CHANNEL,
    DOCUMENT
  }
}
