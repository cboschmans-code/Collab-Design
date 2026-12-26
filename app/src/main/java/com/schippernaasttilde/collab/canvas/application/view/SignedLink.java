package com.schippernaasttilde.collab.canvas.application.view;

import java.net.URI;
import java.time.Instant;

/** Works for everyone who has it, until it expires. */
public record SignedLink(URI url, Instant expiresAt) {}
