package com.schippernaasttilde.collab.assets.domain.model;

import java.time.Duration;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record UploadPolicy(long maxSizeBytes, Duration scanTimeout) {}
