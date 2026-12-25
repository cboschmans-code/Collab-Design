package com.schippernaasttilde.collab.auth;

import java.util.UUID;

public record UserSummary(
    UUID id,
    String displayName,
    String email,
    UUID avatarAssetId,
    String timezone,
    boolean active) {}
