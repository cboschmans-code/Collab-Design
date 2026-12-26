package com.schippernaasttilde.collab.worker.application.view;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** The last hit of a page: the next page starts after it. */
public record SearchPosition(BigDecimal rank, Instant createdAt, UUID id) {}
