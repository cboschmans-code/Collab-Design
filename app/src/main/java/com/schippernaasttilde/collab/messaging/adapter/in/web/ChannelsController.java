package com.schippernaasttilde.collab.messaging.adapter.in.web;

import static com.schippernaasttilde.collab.messaging.adapter.in.web.MessagingProblems.valid;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannels;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannels.CreateChannel;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannels.OpenDm;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannels.UpdateChannel;
import com.schippernaasttilde.collab.messaging.application.port.in.QueryChat;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackPresence;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackReading;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackReading.MarkRead;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class ChannelsController implements com.schippernaasttilde.contracts.messaging.api.ChannelsApi {

  private final ManageChannels channels;
  private final QueryChat chat;
  private final TrackReading reading;
  private final TrackPresence presence;

  ChannelsController(
      ManageChannels channels, QueryChat chat, TrackReading reading, TrackPresence presence) {
    this.channels = channels;
    this.chat = chat;
    this.reading = reading;
    this.presence = presence;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.ChannelList> listChannels(
      UUID workspaceId, Boolean joined) {
    var userId = CurrentUser.get().id();
    var found =
        joined
            ? chat.joinedChannels(userId, workspaceId)
            : chat.joinableChannels(userId, workspaceId);
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.messaging.model.ChannelList(
            found.getOrElseThrow(MessagingProblems::exception).stream()
                .map(ApiModels::channel)
                .toList()));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.Channel> createChannel(
      UUID workspaceId, com.schippernaasttilde.contracts.messaging.model.NewChannel request) {
    var created =
        valid(
                CreateChannel.validateThenCreate(
                    CurrentUser.get().id(),
                    workspaceId,
                    request.getName(),
                    request.getTopic(),
                    ChannelVisibility.valueOf(request.getVisibility().name()),
                    ApiModels.orEmpty(request.getMemberIds())))
            .flatMap(channels::create)
            .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(ApiModels.channel(created));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.Channel> openDm(
      UUID workspaceId, com.schippernaasttilde.contracts.messaging.model.NewDm request) {
    return ResponseEntity.ok(
        ApiModels.channel(
            valid(
                    OpenDm.validateThenCreate(
                        CurrentUser.get().id(), workspaceId, request.getUserIds()))
                .flatMap(channels::createOrGetDm)
                .getOrElseThrow(MessagingProblems::exception)));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.Channel> getChannel(
      UUID id) {
    return ResponseEntity.ok(
        ApiModels.channel(
            chat.channel(CurrentUser.get().id(), id).getOrElseThrow(MessagingProblems::exception)));
  }

  @Override
  public ResponseEntity<Void> updateChannel(
      UUID id, com.schippernaasttilde.contracts.messaging.model.ChannelUpdate request) {
    valid(
            UpdateChannel.validateThenCreate(
                CurrentUser.get().id(),
                id,
                request.getName(),
                request.getTopic(),
                request.getArchived()))
        .flatMap(channels::update)
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> markRead(
      UUID id, com.schippernaasttilde.contracts.messaging.model.ReadMarker request) {
    reading
        .markRead(new MarkRead(CurrentUser.get().id(), id, request.getLastReadMessageId()))
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.PresenceList> listPresence(
      UUID workspaceId) {
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.messaging.model.PresenceList(
            presence
                .online(CurrentUser.get().id(), workspaceId)
                .getOrElseThrow(MessagingProblems::exception)
                .stream()
                .map(ApiModels::presence)
                .toList()));
  }
}
