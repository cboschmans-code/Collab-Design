package com.schippernaasttilde.collab.auth.adapter.out.crypto;

import com.schippernaasttilde.collab.auth.application.port.out.ServiceClients;
import com.schippernaasttilde.collab.auth.config.AuthProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

/** Canvas sync is the only client. Its secret is configured as an Argon2 hash. */
@Component
@Profile("app")
class Argon2ServiceClients implements ServiceClients {

  private final AuthProperties.SyncClient sync;
  private final Argon2PasswordEncoder encoder =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  Argon2ServiceClients(AuthProperties properties) {
    sync = properties.syncClient();
  }

  @Override
  public boolean matches(String clientId, String clientSecret) {
    return sync.id().equals(clientId) && encoder.matches(clientSecret, sync.secretHash());
  }
}
