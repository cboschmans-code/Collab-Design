package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles: search in the worker module needs it. */
@Service
class ChannelAccessService implements CheckChannelAccess {

  private final ChannelGate gate;
  private final ChannelMemberRepository members;
  private final WorkspaceMembership workspaces;
  private final ChatQueries queries;

  ChannelAccessService(
      ChannelGate gate,
      ChannelMemberRepository members,
      WorkspaceMembership workspaces,
      ChatQueries queries) {
    this.gate = gate;
    this.members = members;
    this.workspaces = workspaces;
    this.queries = queries;
  }

  @Override
  public boolean canRead(UUID userId, UUID channelId) {
    return gate.find(userId, channelId).filter(ChannelGate.Access::canRead).isPresent();
  }

  @Override
  public boolean canPost(UUID userId, UUID channelId) {
    return gate.find(userId, channelId)
        .filter(it -> ChannelAccessPolicy.canPost(it.channel(), it.role(), it.member()))
        .isPresent();
  }

  @Override
  public Set<UUID> readableChannelIds(UUID userId, UUID workspaceId) {
    return workspaces
        .roleOf(new UserId(userId), new WorkspaceId(workspaceId))
        .map(role -> queries.channelIds(userId, workspaceId, role != WorkspaceRole.GUEST))
        .orElseGet(Set::of);
  }

  @Override
  public List<UUID> memberIds(UUID channelId) {
    return members.findAll(new ChannelId(channelId)).stream()
        .map(it -> it.userId().value())
        .toList();
  }
}
