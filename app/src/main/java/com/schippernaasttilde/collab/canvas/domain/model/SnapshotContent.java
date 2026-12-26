package com.schippernaasttilde.collab.canvas.domain.model;

import java.util.List;

/**
 * What there is to store of a new snapshot.
 *
 * @param projection null when it is missing or not valid
 * @param schemaVersion of the projection, 0 without one
 * @param streamId the last entry of the Redis stream that is in it, null without collaboration
 */
public record SnapshotContent(
    byte[] state,
    String projection,
    int schemaVersion,
    List<UserId> editors,
    String yjsVersion,
    String streamId) {}
