package com.schippernaasttilde.collab.auth.config;

import com.schippernaasttilde.collab.auth.application.service.ServiceTokenService;
import com.schippernaasttilde.collab.auth.application.service.SessionService;
import com.schippernaasttilde.collab.auth.application.service.SignInService;
import com.schippernaasttilde.collab.auth.application.service.UserProvisioning;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Sign-in only exists in the app role. The application layer may not use {@code @Profile}, so its
 * services are imported here instead of being found by component scanning.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(AuthProperties.class)
@Import({
  UserProvisioning.class,
  SignInService.class,
  SessionService.class,
  ServiceTokenService.class
})
class AuthConfiguration {

  @Bean
  SessionPolicy sessionPolicy(AuthProperties properties) {
    return new SessionPolicy(properties.sessionTtl(), properties.keycloakRefreshInterval());
  }

  /** The endpoints that check something else than an access token. */
  @Bean
  @Order(1)
  SecurityFilterChain signInSecurity(HttpSecurity http) {
    return http.securityMatcher(
            "/api/v1/auth/login",
            "/api/v1/auth/callback",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            "/api/v1/auth/backchannel-logout",
            "/api/v1/auth/token",
            "/api/v1/auth/.well-known/jwks.json")
        .csrf(AbstractHttpConfigurer::disable) // SameSite=Strict cookie and X-Requested-With
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(it -> it.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(it -> it.anyRequest().permitAll())
        .build();
  }
}
