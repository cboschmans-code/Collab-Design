package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.InvitationRecord;
import org.mapstruct.Mapper;

@Mapper
interface InvitationMapper {
  InvitationEntity toEntity(InvitationRecord invitation);

  InvitationRecord toRecord(InvitationEntity entity);
}
