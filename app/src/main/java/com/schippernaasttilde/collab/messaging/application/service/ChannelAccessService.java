package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.ChannelDirectory.ChannelName;
import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import java.util.List;
import java.util.Optional;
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
  private final PermissionCache cache;

  ChannelAccessService(
      ChannelGate gate,
      ChannelMemberRepository members,
      WorkspaceMembership workspaces,
      ChatQueries queries,
      PermissionCache cache) {
    this.gate = gate;
    this.members = members;
    this.workspaces = workspaces;
    this.queries = queries;
    this.cache = cache;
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
    return cache
        .readableChannels(userId, workspaceId)
        .orElseGet(() -> {
          var readable =
              workspaces
                  .roleOf(new UserId(userId), new WorkspaceId(workspaceId))
                  .map(role -> queries.channelIds(userId, workspaceId, role != WorkspaceRole.GUEST))
                  .orElseGet(Set::of);
          cache.storeReadableChannels(userId, workspaceId, readable);
          return readable;
        });
  }

  @Override
  public List<UUID> memberIds(UUID channelId) {
    return members.findAll(new ChannelId(channelId)).stream()
        .map(it -> it.userId().value())
        .toList();
  }

  @Override
  public Optional<ChannelName> nameOf(UUID channelId) {
    return queries.nameOf(channelId);
  }

  @Override
  public Set<UUID> joinedChannelIds(UUID userId) {
    return queries.joinedChannelIds(
        userId,
        workspaces.workspacesOf(new UserId(userId)).stream().map(WorkspaceId::value).toList());
  }

  @Override
  public boolean isInWorkspace(UUID userId, UUID workspaceId) {
    return workspaces.roleOf(new UserId(userId), new WorkspaceId(workspaceId)).isPresent();
  }

  @Override
  public void forget(UUID userId, UUID workspaceId) {
    cache.evict(userId, workspaceId);
  }
}
