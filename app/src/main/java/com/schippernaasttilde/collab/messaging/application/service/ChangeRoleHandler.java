package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.ChangeRoleUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class ChangeRoleHandler implements ChangeRoleUseCase {

  private final ChannelGate gate;
  private final ChannelMemberRepository members;
  private final ChannelMemberGate memberGate;

  public ChangeRoleHandler(
      ChannelGate gate, ChannelMemberRepository members, ChannelMemberGate memberGate) {
    this.gate = gate;
    this.members = members;
    this.memberGate = memberGate;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(ChangeRole command) {
    var newRole = ChannelMemberRecordMapper.toDomain(command.role());
    return gate.lockForChange(command.userId(), command.channelId())
        .<Void>flatMap(access ->
            ChannelMemberGate.manageable(access, false)
                .flatMap(channel -> memberGate.member(channel, command.memberId()))
                .flatMap(member ->
                    newRole == ChannelRole.OWNER
                        ? Either.<MessagingError, ChannelMember>right(member)
                        : memberGate.keepAnOwner(access, member))
                .map(member -> {
                  members.changeRole(access.channel().id(), member.userId(), newRole);
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
  }
}
