package com.schippernaasttilde.collab.auth.config;

import com.schippernaasttilde.collab.auth.application.service.IssueServiceTokenHandler;
import com.schippernaasttilde.collab.auth.application.service.ManageInvitationsHandler;
import com.schippernaasttilde.collab.auth.application.service.ManageMembersHandler;
import com.schippernaasttilde.collab.auth.application.service.ManageProfileHandler;
import com.schippernaasttilde.collab.auth.application.service.ManageSessionHandler;
import com.schippernaasttilde.collab.auth.application.service.ManageWorkspacesHandler;
import com.schippernaasttilde.collab.auth.application.service.RestorePolicy;
import com.schippernaasttilde.collab.auth.application.service.SessionTokenCipher;
import com.schippernaasttilde.collab.auth.application.service.SignInHandler;
import com.schippernaasttilde.collab.auth.application.service.StoredInvitationRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredMembershipRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredSessionRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredUserRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredWorkspaceRepository;
import com.schippernaasttilde.collab.auth.application.service.UserProvisioning;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceAccess;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceEventRecorder;
import com.schippernaasttilde.collab.auth.domain.factory.InvitationFactory;
import com.schippernaasttilde.collab.auth.domain.factory.SessionFactory;
import com.schippernaasttilde.collab.auth.domain.factory.UserFactory;
import com.schippernaasttilde.collab.auth.domain.factory.WorkspaceFactory;
import com.schippernaasttilde.collab.auth.domain.model.InvitationPolicy;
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
  UserFactory.class,
  WorkspaceFactory.class,
  InvitationFactory.class,
  SessionTokenCipher.class,
  SessionFactory.class,
  UserProvisioning.class,
  ManageInvitationsHandler.class,
  ManageMembersHandler.class,
  ManageProfileHandler.class,
  WorkspaceAccess.class,
  WorkspaceEventRecorder.class,
  ManageWorkspacesHandler.class,
  SignInHandler.class,
  ManageSessionHandler.class,
  IssueServiceTokenHandler.class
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
