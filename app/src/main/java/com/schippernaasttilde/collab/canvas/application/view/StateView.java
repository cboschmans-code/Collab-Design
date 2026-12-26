package com.schippernaasttilde.collab.canvas.application.view;

import java.io.InputStream;
import java.util.UUID;

/**
 * A stored state. The content is read from the database while it is sent, so close it.
 *
 * @param version 0 for a document without content
 */
public record StateView(UUID workspaceId, long version, long sizeBytes, InputStream content) {}
