package com.schippernaasttilde.collab.worker.domain.model.assetprocessing;

import java.util.Optional;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What the first bytes of a file say about it.
 *
 * @param actual the best guess
 * @param conclusive empty when the guess does not contradict or confirm what the browser said:
 *     plain text, or a zip that may be an Office file
 */
@ValueObject
public record DetectedType(String actual, Optional<String> conclusive) {}
