package com.schippernaasttilde.collab.worker.domain.model.notify;

import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidPushSubscription;
import io.vavr.control.Validation;
import java.net.URI;
import java.util.Base64;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A browser that wants pushes.
 *
 * @param endpoint where to send them, which also identifies it
 * @param p256dh the browser's public key, base64url
 * @param auth a secret shared with the browser, base64url
 */
@ValueObject
public record PushSubscription(UUID id, UUID userId, String endpoint, String p256dh, String auth) {

  private static final int MAX_ENDPOINT = 2048;
  private static final int POINT_BYTES = 65;
  private static final int SECRET_BYTES = 16;

  /** Not whether we know the push service: that is configuration, and may change. */
  public PushSubscription {
    if (!isValid(endpoint, p256dh, auth)) {
      throw new IllegalArgumentException("Not a push subscription"); // its values are secret
    }
  }

  public static Validation<InvalidInput, PushSubscription> validateThenCreate(
      UUID id, UUID userId, String endpoint, String p256dh, String auth, PushServices services) {
    return isValid(endpoint, p256dh, auth) && isKnown(endpoint, services)
        ? Validation.valid(new PushSubscription(id, userId, endpoint, p256dh, auth))
        : Validation.invalid(new InvalidPushSubscription());
  }

  private static boolean isValid(String endpoint, String p256dh, String auth) {
    return endpoint != null
        && endpoint.length() <= MAX_ENDPOINT
        && size(p256dh) == POINT_BYTES
        && size(auth) == SECRET_BYTES;
  }

  private static boolean isKnown(String endpoint, PushServices services) {
    try {
      return services.include(URI.create(endpoint));
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static int size(String base64) {
    try {
      return base64 == null ? 0 : Base64.getUrlDecoder().decode(base64).length;
    } catch (IllegalArgumentException e) {
      return 0;
    }
  }
}
