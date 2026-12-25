package com.schippernaasttilde.collab.assets.domain.model;

import java.util.List;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * What the worker found.
 *
 * @param detectedContentType null when the content does not tell
 */
@ValueObject
public record ProcessingResult(
    ScanStatus scanStatus,
    List<String> thumbnailKeys,
    Integer width,
    Integer height,
    String sha256,
    String detectedContentType) {}
