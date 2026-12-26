package com.schippernaasttilde.collab.canvas.application.service;

import java.time.Duration;

/**
 * @param timeout after which we no longer expect an answer from the worker
 */
public record ExportPolicy(Duration timeout, Duration keepFor) {}
