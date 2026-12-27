package com.schippernaasttilde.collab.worker.application.port.out.push;

import java.util.UUID;

/**
 * A browser that wants pushes, as stored.
 *
 * @param endpoint where to send them, which also identifies it
 * @param p256dh the browser's public key, base64url
 * @param auth a secret shared with the browser, base64url
 */
public record PushSubscriptionRecord(
    UUID id, UUID userId, String endpoint, String p256dh, String auth) {}
