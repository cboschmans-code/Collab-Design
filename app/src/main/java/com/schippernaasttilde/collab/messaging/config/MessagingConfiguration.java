package com.schippernaasttilde.collab.messaging.config;

import com.schippernaasttilde.collab.messaging.application.service.ChannelMembershipService;
import com.schippernaasttilde.collab.messaging.application.service.ChannelService;
import com.schippernaasttilde.collab.messaging.application.service.ChatPolicy;
import com.schippernaasttilde.collab.messaging.application.service.ChatQueryService;
import com.schippernaasttilde.collab.messaging.application.service.MessageService;
import com.schippernaasttilde.collab.messaging.application.service.PresenceService;
import com.schippernaasttilde.collab.messaging.application.service.ReactionService;
import com.schippernaasttilde.collab.messaging.application.service.ReadStateService;
import com.schippernaasttilde.collab.messaging.domain.service.BroadcastMentionPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;

/**
 * What only the app role needs. The module API, for access checks and retention, is found by
 * component scanning and exists in both roles.
 */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableConfigurationProperties(MessagingProperties.class)
@Import({
  ChannelService.class,
  ChannelMembershipService.class,
  MessageService.class,
  ReactionService.class,
  ReadStateService.class,
  PresenceService.class,
  ChatQueryService.class
})
class MessagingConfiguration {

  @Bean
  ChatPolicy chatPolicy(MessagingProperties properties) {
    return new ChatPolicy(
        properties.maxTextLength(), properties.editWindow(), properties.maxDmMembers());
  }

  @Bean
  BroadcastMentionPolicy broadcastMentionPolicy(MessagingProperties properties) {
    return new BroadcastMentionPolicy(properties.broadcastMentionMinMembers());
  }
}
