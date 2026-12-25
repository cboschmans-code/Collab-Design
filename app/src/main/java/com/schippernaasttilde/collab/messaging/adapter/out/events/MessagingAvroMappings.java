package com.schippernaasttilde.collab.messaging.adapter.out.events;

import com.schippernaasttilde.collab.messaging.ChannelChanged;
import com.schippernaasttilde.collab.messaging.MessageCreated;
import com.schippernaasttilde.collab.messaging.MessageDeleted;
import com.schippernaasttilde.collab.messaging.MessageEdited;
import com.schippernaasttilde.collab.shared.events.AvroMapping;
import com.schippernaasttilde.collab.shared.events.EventHeaders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Avro records have the same names as our events, so they are written out in full here. */
@Configuration(proxyBeanMethods = false)
class MessagingAvroMappings {

  @Bean
  AvroMapping<MessageCreated> messageCreatedToAvro() {
    return new AvroMapping<>(
        MessageCreated.class,
        it ->
            new com.schippernaasttilde.collab.events.MessageCreated(
                EventHeaders.of(it, it.workspaceId(), it.authorId()),
                it.messageId(),
                it.channelId(),
                it.threadRootId(),
                it.authorId(),
                it.text(),
                it.mentionedUserIds(),
                it.notifyUserIds(),
                it.assetIds()));
  }

  @Bean
  AvroMapping<MessageEdited> messageEditedToAvro() {
    return new AvroMapping<>(
        MessageEdited.class,
        it ->
            new com.schippernaasttilde.collab.events.MessageEdited(
                EventHeaders.of(it, it.workspaceId(), it.actorId()),
                it.messageId(),
                it.channelId(),
                it.text(),
                it.mentionedUserIds()));
  }

  @Bean
  AvroMapping<MessageDeleted> messageDeletedToAvro() {
    return new AvroMapping<>(
        MessageDeleted.class,
        it ->
            new com.schippernaasttilde.collab.events.MessageDeleted(
                EventHeaders.of(it, it.workspaceId(), it.actorId()),
                it.messageId(),
                it.channelId()));
  }

  @Bean
  AvroMapping<ChannelChanged> channelChangedToAvro() {
    return new AvroMapping<>(
        ChannelChanged.class,
        it ->
            new com.schippernaasttilde.collab.events.ChannelChanged(
                EventHeaders.of(it, it.workspaceId(), it.actorId()),
                it.channelId(),
                it.name(),
                com.schippernaasttilde.collab.events.ChannelVisibility.valueOf(
                    it.visibility().name()),
                it.archived()));
  }
}
