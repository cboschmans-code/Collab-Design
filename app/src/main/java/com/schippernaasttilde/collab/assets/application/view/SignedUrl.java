package com.schippernaasttilde.collab.assets.application.view;

import java.net.URI;
import java.time.Instant;

public record SignedUrl(URI url, Instant expiresAt) {}
