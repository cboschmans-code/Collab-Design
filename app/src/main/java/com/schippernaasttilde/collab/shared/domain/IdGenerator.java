package com.schippernaasttilde.collab.shared.domain;

import java.util.UUID;

/** Creates entity ids. They are UUIDv7, so they sort by creation time. */
@FunctionalInterface
public interface IdGenerator {

  UUID next();
}
