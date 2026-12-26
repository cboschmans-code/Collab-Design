package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

/** One that nobody gave a name, so that it can go when it gets old. */
@ValueObject
public record AutomaticSnapshot(long version, Instant createdAt) {}
