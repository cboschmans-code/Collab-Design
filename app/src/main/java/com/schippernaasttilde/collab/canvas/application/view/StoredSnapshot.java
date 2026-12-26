package com.schippernaasttilde.collab.canvas.application.view;

/**
 * @param overSoftLimit stored, but the document is getting too large
 */
public record StoredSnapshot(long version, boolean overSoftLimit) {}
