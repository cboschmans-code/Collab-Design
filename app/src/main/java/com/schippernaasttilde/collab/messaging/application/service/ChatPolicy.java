package com.schippernaasttilde.collab.messaging.application.service;

import java.time.Duration;

/** The limits from the configuration. */
public record ChatPolicy(int maxTextLength, Duration editWindow, int maxDmMembers) {}
