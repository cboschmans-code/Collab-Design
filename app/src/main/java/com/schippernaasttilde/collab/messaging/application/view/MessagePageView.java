package com.schippernaasttilde.collab.messaging.application.view;

import java.util.List;

/** Newest first. */
public record MessagePageView(List<MessageView> items, boolean hasOlder, boolean hasNewer) {}
