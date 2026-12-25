package com.schippernaasttilde.collab.auth.application.port.out;

/** The services that may ask for a service token. */
public interface ServiceClients {
  boolean matches(String clientId, String clientSecret);
}
