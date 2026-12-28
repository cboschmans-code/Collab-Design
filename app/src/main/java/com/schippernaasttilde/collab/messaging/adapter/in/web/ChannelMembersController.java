package com.schippernaasttilde.collab.messaging.adapter.in.web;

import static com.schippernaasttilde.collab.messaging.adapter.in.web.MessagingProblems.valid;

import com.schippernaasttilde.collab.messaging.application.port.in.AddMembersUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.AddMembersUseCase.AddMembers;
import com.schippernaasttilde.collab.messaging.application.port.in.ChangeRoleUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.ChangeRoleUseCase.ChangeRole;
import com.schippernaasttilde.collab.messaging.application.port.in.MuteChannelUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MuteChannelUseCase.MuteChannel;
import com.schippernaasttilde.collab.messaging.application.port.in.QueryChat;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveMemberUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveMemberUseCase.RemoveMember;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class ChannelMembersController
    implements com.schippernaasttilde.contracts.messaging.api.ChannelMembersApi {

  private final AddMembersUseCase addMembers;
  private final ChangeRoleUseCase changeRole;
  private final MuteChannelUseCase muteChannel;
  private final RemoveMemberUseCase removeMember;
  private final QueryChat chat;

  ChannelMembersController(
      AddMembersUseCase addMembers,
      ChangeRoleUseCase changeRole,
      MuteChannelUseCase muteChannel,
      RemoveMemberUseCase removeMember,
      QueryChat chat) {
    this.addMembers = addMembers;
    this.changeRole = changeRole;
    this.muteChannel = muteChannel;
    this.removeMember = removeMember;
    this.chat = chat;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.ChannelMemberList>
      listChannelMembers(UUID id, String cursor, Integer limit) {
    var after =
        cursor == null
            ? null
            : Cursors.decode(
                cursor,
                2,
                it -> new MemberPosition(Instant.parse(it.get(0)), UUID.fromString(it.get(1))));
    var found =
        chat.members(CurrentUser.get().id(), id, after, limit + 1)
            .getOrElseThrow(MessagingProblems::exception);
    var page = found.subList(0, Math.min(found.size(), limit));
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.messaging.model.ChannelMemberList(
                page.stream().map(ApiModels::member).toList())
            .nextCursor(
                found.size() > limit
                    ? Cursors.encode(
                        page.getLast().joinedAt().toString(), page.getLast().userId().toString())
                    : null));
  }

  @Override
  public ResponseEntity<Void> addChannelMembers(
      UUID id, com.schippernaasttilde.contracts.messaging.model.NewChannelMembers request) {
    valid(AddMembers.validateThenCreate(CurrentUser.get().id(), id, request.getUserIds()))
        .flatMap(addMembers::handle)
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> muteChannel(
      UUID id, com.schippernaasttilde.contracts.messaging.model.ChannelMute request) {
    muteChannel
        .handle(new MuteChannel(CurrentUser.get().id(), id, request.getMuted()))
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> changeChannelRole(
      UUID id,
      UUID userId,
      com.schippernaasttilde.contracts.messaging.model.ChannelRoleChange request) {
    changeRole
        .handle(
            new ChangeRole(
                CurrentUser.get().id(),
                id,
                userId,
                ChannelView.Role.valueOf(request.getRole().name())))
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> removeChannelMember(UUID id, UUID userId) {
    removeMember
        .handle(new RemoveMember(CurrentUser.get().id(), id, userId))
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }
}
