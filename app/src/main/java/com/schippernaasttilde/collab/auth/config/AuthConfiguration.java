package com.schippernaasttilde.collab.auth.config;

import com.schippernaasttilde.collab.auth.application.service.InvitationPolicy;
import com.schippernaasttilde.collab.auth.application.service.InvitationService;
import com.schippernaasttilde.collab.auth.application.service.MembershipService;
import com.schippernaasttilde.collab.auth.application.service.RestorePolicy;
import com.schippernaasttilde.collab.auth.application.service.ServiceTokenService;
import com.schippernaasttilde.collab.auth.application.service.SessionService;
import com.schippernaasttilde.collab.auth.application.service.SignInService;
import com.schippernaasttilde.collab.auth.application.service.StoredInvitationRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredMembershipRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredSessionRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredUserRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredWorkspaceRepository;
import com.schippernaasttilde.collab.auth.application.service.UserProfileService;
import com.schippernaasttilde.collab.auth.application.service.UserProvisioning;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceAccess;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceEventRecorder;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceService;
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
 * Everything but the module API only exists in the app role. The application layer may not use
 * {@code @Profile}, so its services are imported here instead of being found by component scanning.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(AuthProperties.class)
@Import({
  StoredUserRepository.class,
  StoredWorkspaceRepository.class,
  StoredMembershipRepository.class,
  StoredInvitationRepository.class,
  StoredSessionRepository.class,
  UserProvisioning.class,
  InvitationService.class,
  MembershipService.class,
  UserProfileService.class,
  WorkspaceAccess.class,
  WorkspaceEventRecorder.class,
  WorkspaceService.class,
  SignInService.class,
  SessionService.class,
  ServiceTokenService.class
})
class AuthConfiguration {

  @Bean
  SessionPolicy sessionPolicy(AuthProperties properties) {
    return new SessionPolicy(properties.sessionTtl(), properties.keycloakRefreshInterval());
  }

  @Bean
  InvitationPolicy invitationPolicy(AuthProperties properties) {
    return new InvitationPolicy(properties.invitationTtl());
  }

  @Bean
  RestorePolicy restorePolicy(AuthProperties properties) {
    return new RestorePolicy(properties.restoreWindow());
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
