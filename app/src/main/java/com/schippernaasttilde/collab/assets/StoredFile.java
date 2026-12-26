package com.schippernaasttilde.collab.assets;

import java.util.UUID;

/**
 * Where a file is in object storage.
 *
 * @param thumbnailKey of the largest one, in the thumbnails bucket; null when there is none
 */
public record StoredFile(
    UUID id, String objectKey, String contentType, long sizeBytes, String thumbnailKey) {}
