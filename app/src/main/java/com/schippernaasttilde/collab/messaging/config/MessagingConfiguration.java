package com.schippernaasttilde.collab.messaging.config;

import com.schippernaasttilde.collab.messaging.application.service.AddMembersHandler;
import com.schippernaasttilde.collab.messaging.application.service.AddReactionHandler;
import com.schippernaasttilde.collab.messaging.application.service.ChangeRoleHandler;
import com.schippernaasttilde.collab.messaging.application.service.ChannelAnnouncer;
import com.schippernaasttilde.collab.messaging.application.service.ChannelMemberGate;
import com.schippernaasttilde.collab.messaging.application.service.ChannelNames;
import com.schippernaasttilde.collab.messaging.application.service.ChatPolicy;
import com.schippernaasttilde.collab.messaging.application.service.CreateChannelHandler;
import com.schippernaasttilde.collab.messaging.application.service.DeleteMessageHandler;
import com.schippernaasttilde.collab.messaging.application.service.EditMessageHandler;
import com.schippernaasttilde.collab.messaging.application.service.MarkReadHandler;
import com.schippernaasttilde.collab.messaging.application.service.MessageTexts;
import com.schippernaasttilde.collab.messaging.application.service.MuteChannelHandler;
import com.schippernaasttilde.collab.messaging.application.service.OpenDmHandler;
import com.schippernaasttilde.collab.messaging.application.service.QueryChatHandler;
import com.schippernaasttilde.collab.messaging.application.service.ReactionChanges;
import com.schippernaasttilde.collab.messaging.application.service.RemoveFromWorkspaceHandler;
import com.schippernaasttilde.collab.messaging.application.service.RemoveMemberHandler;
import com.schippernaasttilde.collab.messaging.application.service.RemoveReactionHandler;
import com.schippernaasttilde.collab.messaging.application.service.SendMessageHandler;
import com.schippernaasttilde.collab.messaging.application.service.TellWorkspaceChangedHandler;
import com.schippernaasttilde.collab.messaging.application.service.TrackPresenceHandler;
import com.schippernaasttilde.collab.messaging.application.service.UpdateChannelHandler;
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
  MessageTexts.class,
  ChannelAnnouncer.class,
  ChannelNames.class,
  ChannelMemberGate.class,
  ReactionChanges.class,
  CreateChannelHandler.class,
  OpenDmHandler.class,
  UpdateChannelHandler.class,
  AddMembersHandler.class,
  ChangeRoleHandler.class,
  MuteChannelHandler.class,
  RemoveMemberHandler.class,
  RemoveFromWorkspaceHandler.class,
  TellWorkspaceChangedHandler.class,
  SendMessageHandler.class,
  EditMessageHandler.class,
  DeleteMessageHandler.class,
  AddReactionHandler.class,
  RemoveReactionHandler.class,
  MarkReadHandler.class,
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
