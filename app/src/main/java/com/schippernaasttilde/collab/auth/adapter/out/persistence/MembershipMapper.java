package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.MembershipRecord;
import org.mapstruct.Mapper;

@Mapper
interface MembershipMapper {
  MembershipEntity toEntity(MembershipRecord membership);

  MembershipRecord toRecord(MembershipEntity entity);
}
