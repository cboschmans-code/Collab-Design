package com.schippernaasttilde.collab.auth.config;

import com.schippernaasttilde.collab.auth.application.service.BackchannelLogoutHandler;
import com.schippernaasttilde.collab.auth.application.service.ChangeMemberRoleHandler;
import com.schippernaasttilde.collab.auth.application.service.CompleteLoginHandler;
import com.schippernaasttilde.collab.auth.application.service.CreateWorkspaceHandler;
import com.schippernaasttilde.collab.auth.application.service.DeleteWorkspaceHandler;
import com.schippernaasttilde.collab.auth.application.service.InvitationChanges;
import com.schippernaasttilde.collab.auth.application.service.InviteMembersHandler;
import com.schippernaasttilde.collab.auth.application.service.IssueServiceTokenHandler;
import com.schippernaasttilde.collab.auth.application.service.LogoutHandler;
import com.schippernaasttilde.collab.auth.application.service.MemberChanges;
import com.schippernaasttilde.collab.auth.application.service.PendingInvitations;
import com.schippernaasttilde.collab.auth.application.service.QueryInvitationsHandler;
import com.schippernaasttilde.collab.auth.application.service.QueryMembersHandler;
import com.schippernaasttilde.collab.auth.application.service.QuerySessionsHandler;
import com.schippernaasttilde.collab.auth.application.service.QueryUsersHandler;
import com.schippernaasttilde.collab.auth.application.service.QueryWorkspacesHandler;
import com.schippernaasttilde.collab.auth.application.service.RefreshSessionHandler;
import com.schippernaasttilde.collab.auth.application.service.RemoveWorkspaceMemberHandler;
import com.schippernaasttilde.collab.auth.application.service.RenameWorkspaceHandler;
import com.schippernaasttilde.collab.auth.application.service.RestorePolicy;
import com.schippernaasttilde.collab.auth.application.service.RestoreWorkspaceHandler;
import com.schippernaasttilde.collab.auth.application.service.RevokeInvitationHandler;
import com.schippernaasttilde.collab.auth.application.service.RevokeSessionHandler;
import com.schippernaasttilde.collab.auth.application.service.SessionEnding;
import com.schippernaasttilde.collab.auth.application.service.SessionTokenCipher;
import com.schippernaasttilde.collab.auth.application.service.SetLegalHoldHandler;
import com.schippernaasttilde.collab.auth.application.service.StartLoginHandler;
import com.schippernaasttilde.collab.auth.application.service.StoredInvitationRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredMembershipRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredSessionRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredUserRepository;
import com.schippernaasttilde.collab.auth.application.service.StoredWorkspaceRepository;
import com.schippernaasttilde.collab.auth.application.service.UpdateProfileHandler;
import com.schippernaasttilde.collab.auth.application.service.UserProvisioning;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceAccess;
import com.schippernaasttilde.collab.auth.application.service.WorkspaceChanges;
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
  WorkspaceAccess.class,
  WorkspaceEventRecorder.class,
  WorkspaceChanges.class,
  MemberChanges.class,
  InvitationChanges.class,
  PendingInvitations.class,
  SessionEnding.class,
  CreateWorkspaceHandler.class,
  RenameWorkspaceHandler.class,
  DeleteWorkspaceHandler.class,
  RestoreWorkspaceHandler.class,
  SetLegalHoldHandler.class,
  QueryWorkspacesHandler.class,
  ChangeMemberRoleHandler.class,
  RemoveWorkspaceMemberHandler.class,
  QueryMembersHandler.class,
  InviteMembersHandler.class,
  RevokeInvitationHandler.class,
  QueryInvitationsHandler.class,
  UpdateProfileHandler.class,
  QueryUsersHandler.class,
  StartLoginHandler.class,
  CompleteLoginHandler.class,
  RefreshSessionHandler.class,
  LogoutHandler.class,
  BackchannelLogoutHandler.class,
  RevokeSessionHandler.class,
  QuerySessionsHandler.class,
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
