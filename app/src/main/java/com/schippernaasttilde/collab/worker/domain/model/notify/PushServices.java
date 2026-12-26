package com.schippernaasttilde.collab.worker.domain.model.notify;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * The push services of browsers. We call the address that a browser registers, so any other address
 * would let a user reach what only we can reach.
 *
 * @param hosts names, or {@code *.name} for every host below it
 */
@ValueObject
public record PushServices(List<String> hosts) {

  public boolean include(URI endpoint) {
    var host = endpoint.getHost();
    return "https".equals(endpoint.getScheme())
        && host != null
        && endpoint.getUserInfo() == null
        && (endpoint.getPort() == -1 || endpoint.getPort() == 443)
        && hosts.stream().anyMatch(it -> matches(host.toLowerCase(Locale.ROOT), it));
  }

  private static boolean matches(String host, String allowed) {
    return allowed.startsWith("*.") ? host.endsWith(allowed.substring(1)) : host.equals(allowed);
  }
}
