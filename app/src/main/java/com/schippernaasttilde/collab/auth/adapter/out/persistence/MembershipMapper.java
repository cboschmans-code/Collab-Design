package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.Membership;
import org.mapstruct.Mapper;

@Mapper
interface MembershipMapper {
  MembershipEntity toEntity(Membership.State state);

  Membership.State toState(MembershipEntity entity);
}
