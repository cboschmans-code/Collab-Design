package com.schippernaasttilde.collab.assets.application.service;

import java.time.Duration;

public record UploadPolicy(long maxSizeBytes, Duration scanTimeout) {}
