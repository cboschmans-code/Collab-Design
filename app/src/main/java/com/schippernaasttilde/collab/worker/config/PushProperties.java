package com.schippernaasttilde.collab.worker.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * In both roles, but only the worker has the private key and the subject.
 *
 * @param serviceHosts push services that browsers may register
 */
@ConfigurationProperties("collab.push")
public record PushProperties(
    String publicKey, String privateKey, String subject, List<String> serviceHosts) {}
