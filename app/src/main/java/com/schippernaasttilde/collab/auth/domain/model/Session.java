package com.schippernaasttilde.collab.auth.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** One signed-in browser. Tokens in it are encrypted, except for the hashes. */
@AggregateRoot
public final class Session {

  /**
   * Plain values, for storing a session and reading it back. The version is 0 until then.
   *
   * @param identitySession the {@code sid} of the Keycloak session this one belongs to
   * @param retired the hashes that were replaced within the grace window, and when
   */
  public record State(
      UUID id,
      UUID userId,
      String userAgent,
      String identitySession,
      String identityToken,
      Instant identityCheckedAt,
      String currentHash,
      String currentToken,
      Map<String, Instant> retired,
      Instant createdAt,
      Instant lastUsedAt,
      long version) {}

  @Identity private final SessionId id;
  private final UserId userId;
  private final String userAgent;
  private final String identitySession;
  private String identityToken;
  private Instant identityCheckedAt;
  private RefreshTokenHash currentHash;
  private String currentToken;
  private final Map<RefreshTokenHash, Instant> retired = new LinkedHashMap<>();
  private final Instant createdAt;
  private Instant lastUsedAt;
  private final long version;

  private Session(State state) {
    id = new SessionId(state.id());
    userId = new UserId(state.userId());
    userAgent = state.userAgent();
    identitySession = state.identitySession();
    identityToken = state.identityToken();
    identityCheckedAt = state.identityCheckedAt();
    currentHash = new RefreshTokenHash(state.currentHash());
    currentToken = state.currentToken();
    state.retired().forEach((hash, at) -> retired.put(new RefreshTokenHash(hash), at));
    createdAt = state.createdAt();
    lastUsedAt = state.lastUsedAt();
    version = state.version();
  }

  public static Session start(
      SessionId id,
      UserId userId,
      String userAgent,
      String identitySession,
      String encryptedIdentityToken,
      RefreshTokenHash tokenHash,
      String encryptedToken,
      Instant now) {
    return new Session(
        new State(
            id.value(),
            userId.value(),
            userAgent,
            identitySession,
            encryptedIdentityToken,
            now,
            tokenHash.value(),
            encryptedToken,
            Map.of(),
            now,
            now,
            0));
  }

  /** Reads back what {@link #state()} returned. */
  public static Session restore(State state) {
    return new Session(state);
  }

  /** Replaces the refresh token. The old one stays usable for the grace window. */
  public void rotate(
      RefreshTokenHash newHash, String newEncryptedToken, Duration graceWindow, Instant now) {
    retired.values().removeIf(at -> at.plus(graceWindow).isBefore(now));
    retired.put(currentHash, now);
    currentHash = newHash;
    currentToken = newEncryptedToken;
    lastUsedAt = now;
  }

  /** Keycloak confirmed that the user may still be signed in, and may have sent a new token. */
  public void confirmIdentity(String newEncryptedIdentityToken, Instant now) {
    identityToken = newEncryptedIdentityToken;
    identityCheckedAt = now;
  }

  public boolean isCurrent(RefreshTokenHash hash) {
    return currentHash.equals(hash);
  }

  public boolean wasRetiredWithin(RefreshTokenHash hash, Duration graceWindow, Instant now) {
    var at = retired.get(hash);
    return at != null && !at.plus(graceWindow).isBefore(now);
  }

  public boolean identityUncheckedFor(Duration duration, Instant now) {
    return identityCheckedAt.plus(duration).isBefore(now);
  }

  public SessionId id() {
    return id;
  }

  public UserId userId() {
    return userId;
  }

  public String encryptedIdentityToken() {
    return identityToken;
  }

  public String encryptedToken() {
    return currentToken;
  }

  public State state() {
    var retiredHashes = new LinkedHashMap<String, Instant>();
    retired.forEach((hash, at) -> retiredHashes.put(hash.value(), at));
    return new State(
        id.value(),
        userId.value(),
        userAgent,
        identitySession,
        identityToken,
        identityCheckedAt,
        currentHash.value(),
        currentToken,
        retiredHashes,
        createdAt,
        lastUsedAt,
        version);
  }
}
