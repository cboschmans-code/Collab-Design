package com.schippernaasttilde.collab.messaging.config;

import com.schippernaasttilde.collab.messaging.application.service.ChatPolicy;
import com.schippernaasttilde.collab.messaging.application.service.ManageChannelMembersHandler;
import com.schippernaasttilde.collab.messaging.application.service.ManageChannelsHandler;
import com.schippernaasttilde.collab.messaging.application.service.PostMessagesHandler;
import com.schippernaasttilde.collab.messaging.application.service.QueryChatHandler;
import com.schippernaasttilde.collab.messaging.application.service.ReactHandler;
import com.schippernaasttilde.collab.messaging.application.service.TrackPresenceHandler;
import com.schippernaasttilde.collab.messaging.application.service.TrackReadingHandler;
import com.schippernaasttilde.collab.messaging.domain.factory.ChannelFactory;
import com.schippernaasttilde.collab.messaging.domain.factory.MessageFactory;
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
  ChannelFactory.class,
  MessageFactory.class,
  ManageChannelsHandler.class,
  ManageChannelMembersHandler.class,
  PostMessagesHandler.class,
  ReactHandler.class,
  TrackReadingHandler.class,
  TrackPresenceHandler.class,
  QueryChatHandler.class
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
