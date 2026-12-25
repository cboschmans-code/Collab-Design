package com.schippernaasttilde.collab.assets;

import java.util.Set;
import java.util.UUID;

/** Plain Java on purpose: module APIs do not expose Vavr types. */
public sealed interface AttachmentCheck {

  record Attachable() implements AttachmentCheck {}

  record NotAttachable(Set<UUID> assetIds) implements AttachmentCheck {}
}
