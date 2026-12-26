package com.schippernaasttilde.collab.canvas.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** Of a thread, or of one comment in it. */
@ValueObject
public record CommentId(UUID value) {}
