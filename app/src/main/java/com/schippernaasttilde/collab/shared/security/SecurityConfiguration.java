package com.schippernaasttilde.collab.shared.security;

import com.schippernaasttilde.collab.shared.web.Problems;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/**
 * Closed by default. Actuator has its own port, which the ingress does not expose; everything else
 * needs one of our tokens, which the auth module validates. The worker has no {@link JwtDecoder},
 * so there every call gets a 401.
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

  private static final String USER = "USER";
  private static final String SERVICE = "SERVICE";

  @Bean
  SecurityFilterChain defaultSecurity(
      HttpSecurity http, JsonMapper json, ObjectProvider<JwtDecoder> tokens) {
    var unauthenticated = problem(json, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
    var forbidden = problem(json, HttpStatus.FORBIDDEN, "NOT_PERMITTED");
    var decoder = tokens.getIfAvailable();
    if (decoder != null) {
      http.oauth2ResourceServer(it ->
          it.jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(authorities()))
              .authenticationEntryPoint((request, response, e) -> unauthenticated.write(response))
              .accessDeniedHandler((request, response, e) -> forbidden.write(response)));
    }
    return http.csrf(AbstractHttpConfigurer::disable) // bearer tokens, no session cookie
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(it -> it.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(it ->
            // Not a new request, but one that failed and is on its way to /error. Checked again,
            // calls with a service token would end as a 403, and those without a token as a 401.
            it.dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(EndpointRequest.toAnyEndpoint())
                .permitAll()
                // The token comes in the first STOMP frame, which the messaging module checks.
                .requestMatchers("/ws/chat")
                .permitAll()
                .requestMatchers("/internal/**")
                .hasRole(SERVICE)
                .anyRequest()
                .hasRole(USER))
        .exceptionHandling(it ->
            it.authenticationEntryPoint((request, response, e) -> unauthenticated.write(response))
                .accessDeniedHandler((request, response, e) -> forbidden.write(response)))
        .build();
  }

  /** Stops Spring Boot from creating a default user with a generated password. */
  @Bean
  AuthenticationManager noLocalUsers() {
    return authentication -> null;
  }

  /** A service token opens /internal and nothing else; a user's token everything but that. */
  private static JwtAuthenticationConverter authorities() {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(token ->
        List.of(
            new SimpleGrantedAuthority(
                "ROLE_" + ("internal".equals(token.getClaimAsString("scope")) ? SERVICE : USER))));
    return converter;
  }

  @FunctionalInterface
  private interface ProblemWriter {
    void write(HttpServletResponse response) throws IOException;
  }

  private static ProblemWriter problem(JsonMapper json, HttpStatus status, String code) {
    return response -> {
      response.setStatus(status.value());
      response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      json.writeValue(response.getOutputStream(), Problems.of(status, code));
    };
  }
}
