package com.schippernaasttilde.collab.shared.security;

import com.schippernaasttilde.collab.shared.web.Problems;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/**
 * Closed by default. Actuator has its own port, which the ingress does not expose; everything else
 * needs a signed-in user. Until the auth module adds token validation, every API call gets a 401.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  @Bean
  SecurityFilterChain defaultSecurity(HttpSecurity http, JsonMapper json) {
    return http.csrf(AbstractHttpConfigurer::disable) // bearer tokens, no session cookie
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(it -> it.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(it ->
            it.requestMatchers(EndpointRequest.toAnyEndpoint())
                .permitAll()
                .anyRequest()
                .authenticated())
        .exceptionHandling(it -> it.authenticationEntryPoint(unauthorized(json)))
        .build();
  }

  /** Stops Spring Boot from creating a default user with a generated password. */
  @Bean
  AuthenticationManager noLocalUsers() {
    return authentication -> null;
  }

  private static AuthenticationEntryPoint unauthorized(JsonMapper json) {
    return (request, response, exception) -> {
      response.setStatus(HttpStatus.UNAUTHORIZED.value());
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      json.writeValue(
          response.getOutputStream(), Problems.of(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED"));
    };
  }
}
