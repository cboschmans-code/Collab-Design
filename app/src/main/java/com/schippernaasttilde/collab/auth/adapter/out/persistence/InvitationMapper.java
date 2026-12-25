package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Invitation;
import org.mapstruct.Mapper;

@Mapper
interface InvitationMapper {
  InvitationEntity toEntity(Invitation.State state);

  Invitation.State toState(InvitationEntity entity);
}
